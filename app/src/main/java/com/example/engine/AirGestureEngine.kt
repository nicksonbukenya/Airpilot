package com.example.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.data.AirGestureType
import com.example.data.CustomAirGesture
import com.example.data.MotionSample
import com.example.data.PilotMode
import com.example.data.ProximityPulseToken
import kotlin.math.abs
import kotlin.math.hypot

class AirGestureEngine(
  context: Context,
  private val onGestureDetected: (AirGestureType) -> Unit,
  private val onCustomGestureDetected: (CustomAirGesture) -> Unit = {},
) : SensorEventListener {

  private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
  private val proximitySensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
  private val mainHandler = Handler(Looper.getMainLooper())

  var proximityEnabled: Boolean = true
  var sensitivity: Float = 0.65f
  var cooldownMs: Long = 750L
  @Volatile var customGestures: List<CustomAirGesture> = emptyList()
  @Volatile var activeMode: PilotMode = PilotMode.UNIVERSAL

  private var isListeningProximity = false
  private var nearStartMs = 0L
  private var isCurrentlyNear = false
  private var holdFiredForCurrentNear = false
  private var lastGestureTriggerMs = 0L
  private val proximitySequence = mutableListOf<ProximityPulseToken>()

  private val settleProximitySequenceRunnable = Runnable {
    val tokens = proximitySequence.toList()
    proximitySequence.clear()
    if (tokens.isEmpty() || AirPilotBus.isRecordingCustomGesture.value) return@Runnable

    val now = System.currentTimeMillis()
    if (now - lastGestureTriggerMs < cooldownMs) return@Runnable

    val customMatch =
      CustomGestureMatcher.matchProximityRhythm(tokens, customGestures, activeMode)
    if (customMatch != null) {
      lastGestureTriggerMs = now
      onCustomGestureDetected(customMatch)
      return@Runnable
    }

    val builtIn =
      when {
        tokens == listOf(ProximityPulseToken.WAVE) -> AirGestureType.WAVE_SINGLE
        tokens == listOf(ProximityPulseToken.WAVE, ProximityPulseToken.WAVE) ->
          AirGestureType.WAVE_DOUBLE
        tokens == listOf(ProximityPulseToken.HOLD) -> AirGestureType.PALM_HOLD
        else -> null
      }
    if (builtIn != null) {
      lastGestureTriggerMs = now
      onGestureDetected(builtIn)
    }
  }

  private val holdTriggerRunnable = Runnable {
    if (isCurrentlyNear && !holdFiredForCurrentNear) {
      holdFiredForCurrentNear = true
      if (AirPilotBus.isRecordingCustomGesture.value) {
        AirPilotBus.appendRecordedProximityToken(ProximityPulseToken.HOLD)
        return@Runnable
      }
      proximitySequence.add(ProximityPulseToken.HOLD)
      mainHandler.removeCallbacks(settleProximitySequenceRunnable)
      // If user has no custom proximity gestures starting with HOLD, trigger PALM_HOLD immediately
      val hasMultiHoldCustom =
        customGestures.any {
          it.isEnabled &&
            it.patternSignature.startsWith("H-") &&
            (it.modeScope == "ALL" || it.modeScope == activeMode.name)
        }
      if (!hasMultiHoldCustom && proximitySequence.size == 1) {
        settleProximitySequenceRunnable.run()
      } else {
        mainHandler.postDelayed(settleProximitySequenceRunnable, 700L)
      }
    }
  }

  fun startProximity() {
    AirPilotBus.updateSensorTelemetry {
      it.copy(
        proximityAvailable = proximitySensor != null,
        proximityMaxRangeCm = proximitySensor?.maximumRange ?: 5f,
      )
    }
    if (proximitySensor != null && proximityEnabled && !isListeningProximity) {
      sensorManager.registerListener(this, proximitySensor, SensorManager.SENSOR_DELAY_GAME)
      isListeningProximity = true
    }
  }

  fun stopProximity() {
    if (isListeningProximity) {
      sensorManager.unregisterListener(this)
      isListeningProximity = false
    }
    mainHandler.removeCallbacks(settleProximitySequenceRunnable)
    mainHandler.removeCallbacks(holdTriggerRunnable)
    proximitySequence.clear()
    isCurrentlyNear = false
    holdFiredForCurrentNear = false
    AirPilotBus.updateSensorTelemetry { it.copy(proximityNear = false) }
  }

  override fun onSensorChanged(event: SensorEvent?) {
    if (event == null || event.sensor.type != Sensor.TYPE_PROXIMITY || !proximityEnabled) return
    val maxRange = proximitySensor?.maximumRange ?: 5f
    val distance = event.values[0]
    val nearThreshold = minOf(maxRange * 0.65f, 4.0f).coerceAtLeast(0.5f)
    val nowNear = distance < nearThreshold
    val now = System.currentTimeMillis()

    AirPilotBus.updateSensorTelemetry {
      it.copy(
        proximityNear = nowNear,
        proximityDistanceCm = distance,
        proximityMaxRangeCm = maxRange,
        proximityAvailable = true,
      )
    }

    if (nowNear && !isCurrentlyNear) {
      isCurrentlyNear = true
      holdFiredForCurrentNear = false
      nearStartMs = now
      mainHandler.removeCallbacks(settleProximitySequenceRunnable)
      mainHandler.removeCallbacks(holdTriggerRunnable)
      mainHandler.postDelayed(holdTriggerRunnable, 700L)
    } else if (!nowNear && isCurrentlyNear) {
      isCurrentlyNear = false
      mainHandler.removeCallbacks(holdTriggerRunnable)
      val duration = now - nearStartMs
      if (!holdFiredForCurrentNear && duration in 25L..620L) {
        if (AirPilotBus.isRecordingCustomGesture.value) {
          AirPilotBus.appendRecordedProximityToken(ProximityPulseToken.WAVE)
          return
        }
        proximitySequence.add(ProximityPulseToken.WAVE)
        mainHandler.removeCallbacks(settleProximitySequenceRunnable)
        val hasLongerPrefix =
          customGestures.any {
            val currentCode = CustomGestureMatcher.encodeProximityTokens(proximitySequence)
            it.isEnabled &&
              (it.modeScope == "ALL" || it.modeScope == activeMode.name) &&
              it.patternSignature.startsWith("$currentCode-")
          }
        val settleDelay =
          when {
            proximitySequence.size >= 4 -> 40L
            hasLongerPrefix -> 650L
            proximitySequence.size == 1 -> 420L
            else -> 360L
          }
        mainHandler.postDelayed(settleProximitySequenceRunnable, settleDelay)
      } else if (holdFiredForCurrentNear && !AirPilotBus.isRecordingCustomGesture.value) {
        mainHandler.removeCallbacks(settleProximitySequenceRunnable)
        mainHandler.postDelayed(settleProximitySequenceRunnable, 550L)
      }
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
    // No-op
  }

  fun createCameraMotionAnalyzer(): ImageAnalysis.Analyzer = CameraFrameMotionAnalyzer()

  inner class CameraFrameMotionAnalyzer : ImageAnalysis.Analyzer {
    private val gridCols = 16
    private val gridRows = 12
    private var prevLumaGrid: IntArray? = null
    private var prevCentroidX = 0f
    private var prevCentroidY = 0f
    private var hasPrevCentroid = false
    private var accumDx = 0f
    private var accumDy = 0f
    private var motionFrames = 0
    private var quietFrames = 0
    private var staticCoverFrames = 0
    private val trajectoryBuffer = mutableListOf<MotionSample>()

    override fun analyze(image: ImageProxy) {
      try {
        val plane = image.planes.firstOrNull() ?: return
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return

        val currentGrid = IntArray(gridCols * gridRows)
        val cellW = (width / gridCols).coerceAtLeast(1)
        val cellH = (height / gridRows).coerceAtLeast(1)

        for (gy in 0 until gridRows) {
          val sampleY = (gy * cellH + cellH / 2).coerceAtMost(height - 1)
          for (gx in 0 until gridCols) {
            val sampleX = (gx * cellW + cellW / 2).coerceAtMost(width - 1)
            val idx = sampleY * rowStride + sampleX * pixelStride
            if (idx in 0 until buffer.limit()) {
              currentGrid[gy * gridCols + gx] = buffer.get(idx).toInt() and 0xFF
            }
          }
        }

        val previous = prevLumaGrid
        prevLumaGrid = currentGrid
        if (previous == null) return

        val diffThreshold = (42f - sensitivity * 26f).toInt().coerceIn(14, 38)
        var sumWeight = 0f
        var weightedX = 0f
        var weightedY = 0f
        var activeCells = 0

        for (gy in 0 until gridRows) {
          for (gx in 0 until gridCols) {
            val idx = gy * gridCols + gx
            val diff = abs(currentGrid[idx] - previous[idx])
            if (diff > diffThreshold) {
              activeCells++
              val w = diff.toFloat()
              sumWeight += w
              weightedX += gx * w
              weightedY += gy * w
            }
          }
        }

        val now = System.currentTimeMillis()
        val avgLuma = currentGrid.average()
        if (avgLuma < 22.0 && !AirPilotBus.isRecordingCustomGesture.value) {
          staticCoverFrames++
          if (staticCoverFrames == 14 && now - lastGestureTriggerMs >= cooldownMs) {
            lastGestureTriggerMs = now
            onGestureDetected(AirGestureType.PALM_HOLD)
          }
        } else {
          staticCoverFrames = 0
        }

        if (activeCells >= 5 && sumWeight > 0f) {
          quietFrames = 0
          val cx = weightedX / sumWeight / gridCols.toFloat()
          val cy = weightedY / sumWeight / gridRows.toFloat()

          if (hasPrevCentroid) {
            val rawDx = cx - prevCentroidX
            val rawDy = cy - prevCentroidY
            val (screenDx, screenDy) = mapToScreenSpace(rawDx, rawDy, image.imageInfo.rotationDegrees)

            val sample = MotionSample(screenDx, screenDy)
            if (AirPilotBus.isRecordingCustomGesture.value) {
              if (hypot(screenDx, screenDy) > 0.015f) {
                AirPilotBus.appendRecordedMotionSample(sample)
              }
            } else {
              if (hypot(screenDx, screenDy) > 0.012f) {
                trajectoryBuffer.add(sample)
                if (trajectoryBuffer.size > 28) trajectoryBuffer.removeAt(0)
              }
              accumDx += screenDx
              accumDy += screenDy
              motionFrames++
            }

            val mag = hypot(accumDx, accumDy)
            AirPilotBus.updateSensorTelemetry {
              it.copy(
                cameraActive = true,
                cameraMotionDx = screenDx.coerceIn(-1f, 1f),
                cameraMotionDy = screenDy.coerceIn(-1f, 1f),
                cameraMotionMagnitude = (mag * 2.5f).coerceIn(0f, 1f),
              )
            }

            if (!AirPilotBus.isRecordingCustomGesture.value) {
              val hasActiveCameraCustom =
                customGestures.any {
                  it.isEnabled &&
                    it.triggerKind.name == "CAMERA_TRAJECTORY" &&
                    (it.modeScope == "ALL" || it.modeScope == activeMode.name)
                }

              val swipeThreshold = (0.34f - sensitivity * 0.16f).coerceIn(0.14f, 0.30f)
              // If user has custom multi-direction camera gestures, wait briefly for trajectory completion
              if (!hasActiveCameraCustom && motionFrames >= 2 && mag >= swipeThreshold && now - lastGestureTriggerMs >= cooldownMs) {
                dispatchBuiltInSwipe(now)
              }
            }
          }
          prevCentroidX = cx
          prevCentroidY = cy
          hasPrevCentroid = true
        } else {
          hasPrevCentroid = false
          quietFrames++
          if (!AirPilotBus.isRecordingCustomGesture.value && quietFrames == 2 && (trajectoryBuffer.isNotEmpty() || motionFrames >= 2)) {
            if (now - lastGestureTriggerMs >= cooldownMs) {
              val customMatch =
                CustomGestureMatcher.matchCameraTrajectory(
                  trajectoryBuffer.toList(),
                  customGestures,
                  activeMode,
                )
              if (customMatch != null) {
                lastGestureTriggerMs = now
                trajectoryBuffer.clear()
                accumDx = 0f
                accumDy = 0f
                motionFrames = 0
                onCustomGestureDetected(customMatch)
              } else {
                val mag = hypot(accumDx, accumDy)
                val swipeThreshold = (0.34f - sensitivity * 0.16f).coerceIn(0.14f, 0.30f)
                if (motionFrames >= 2 && mag >= swipeThreshold) {
                  dispatchBuiltInSwipe(now)
                }
              }
            }
            trajectoryBuffer.clear()
            accumDx = 0f
            accumDy = 0f
            motionFrames = 0
          }
          if (quietFrames > 3) {
            accumDx *= 0.4f
            accumDy *= 0.4f
            motionFrames = 0
          }
          AirPilotBus.updateSensorTelemetry {
            it.copy(
              cameraActive = true,
              cameraMotionDx = 0f,
              cameraMotionDy = 0f,
              cameraMotionMagnitude = 0f,
            )
          }
        }
      } finally {
        image.close()
      }
    }

    private fun dispatchBuiltInSwipe(now: Long) {
      lastGestureTriggerMs = now
      val detected =
        if (abs(accumDx) >= abs(accumDy)) {
          if (accumDx < 0f) AirGestureType.AIR_SWIPE_LEFT else AirGestureType.AIR_SWIPE_RIGHT
        } else {
          if (accumDy < 0f) AirGestureType.AIR_SWIPE_UP else AirGestureType.AIR_SWIPE_DOWN
        }
      accumDx = 0f
      accumDy = 0f
      motionFrames = 0
      trajectoryBuffer.clear()
      hasPrevCentroid = false
      onGestureDetected(detected)
    }

    private fun mapToScreenSpace(dx: Float, dy: Float, rotationDegrees: Int): Pair<Float, Float> {
      return when (rotationDegrees) {
        90 -> -dy to -dx
        270 -> dy to dx
        180 -> dx to -dy
        else -> -dx to dy
      }
    }
  }
}
