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
import kotlin.math.abs
import kotlin.math.hypot

class AirGestureEngine(
  context: Context,
  private val onGestureDetected: (AirGestureType) -> Unit,
) : SensorEventListener {

  private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
  private val proximitySensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
  private val mainHandler = Handler(Looper.getMainLooper())

  var proximityEnabled: Boolean = true
  var sensitivity: Float = 0.65f
  var cooldownMs: Long = 750L

  private var isListeningProximity = false
  private var nearStartMs = 0L
  private var isCurrentlyNear = false
  private var lastWaveTimestampMs = 0L
  private var lastGestureTriggerMs = 0L

  private val pendingSingleWaveRunnable = Runnable {
    val now = System.currentTimeMillis()
    if (now - lastGestureTriggerMs >= cooldownMs) {
      lastGestureTriggerMs = now
      onGestureDetected(AirGestureType.WAVE_SINGLE)
    }
  }

  private val holdTriggerRunnable = Runnable {
    if (isCurrentlyNear) {
      val now = System.currentTimeMillis()
      if (now - lastGestureTriggerMs >= cooldownMs) {
        lastGestureTriggerMs = now
        lastWaveTimestampMs = 0L
        onGestureDetected(AirGestureType.PALM_HOLD)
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
    mainHandler.removeCallbacks(pendingSingleWaveRunnable)
    mainHandler.removeCallbacks(holdTriggerRunnable)
    isCurrentlyNear = false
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
      nearStartMs = now
      mainHandler.removeCallbacks(holdTriggerRunnable)
      mainHandler.postDelayed(holdTriggerRunnable, 750L)
    } else if (!nowNear && isCurrentlyNear) {
      isCurrentlyNear = false
      mainHandler.removeCallbacks(holdTriggerRunnable)
      val duration = now - nearStartMs
      // Quick wave (hand hovered briefly < 550ms)
      if (duration in 30L..550L) {
        if (now - lastWaveTimestampMs in 120L..900L) {
          mainHandler.removeCallbacks(pendingSingleWaveRunnable)
          lastWaveTimestampMs = 0L
          if (now - lastGestureTriggerMs >= cooldownMs) {
            lastGestureTriggerMs = now
            onGestureDetected(AirGestureType.WAVE_DOUBLE)
          }
        } else {
          lastWaveTimestampMs = now
          mainHandler.removeCallbacks(pendingSingleWaveRunnable)
          mainHandler.postDelayed(pendingSingleWaveRunnable, 340L)
        }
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
    private var staticCoverFrames = 0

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

        // Sensitivity maps 0.2..1.0 -> luma diff threshold 36 down to 14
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
        // Check palm cover (very low brightness across frame)
        val avgLuma = currentGrid.average()
        if (avgLuma < 22.0) {
          staticCoverFrames++
          if (staticCoverFrames == 14 && now - lastGestureTriggerMs >= cooldownMs) {
            lastGestureTriggerMs = now
            onGestureDetected(AirGestureType.PALM_HOLD)
          }
        } else {
          staticCoverFrames = 0
        }

        if (activeCells >= 5 && sumWeight > 0f) {
          val cx = weightedX / sumWeight / gridCols.toFloat()
          val cy = weightedY / sumWeight / gridRows.toFloat()

          if (hasPrevCentroid) {
            // Adjust for camera sensor rotation so horizontal/vertical vectors align with screen
            val rawDx = cx - prevCentroidX
            val rawDy = cy - prevCentroidY
            val (screenDx, screenDy) = mapToScreenSpace(rawDx, rawDy, image.imageInfo.rotationDegrees)

            accumDx += screenDx
            accumDy += screenDy
            motionFrames++

            val mag = hypot(accumDx, accumDy)
            AirPilotBus.updateSensorTelemetry {
              it.copy(
                cameraActive = true,
                cameraMotionDx = screenDx.coerceIn(-1f, 1f),
                cameraMotionDy = screenDy.coerceIn(-1f, 1f),
                cameraMotionMagnitude = (mag * 2.5f).coerceIn(0f, 1f),
              )
            }

            val swipeThreshold = (0.34f - sensitivity * 0.16f).coerceIn(0.14f, 0.30f)
            if (motionFrames >= 2 && mag >= swipeThreshold && now - lastGestureTriggerMs >= cooldownMs) {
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
              hasPrevCentroid = false
              onGestureDetected(detected)
            }
          }
          prevCentroidX = cx
          prevCentroidY = cy
          hasPrevCentroid = true
        } else {
          hasPrevCentroid = false
          accumDx *= 0.4f
          accumDy *= 0.4f
          motionFrames = 0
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

    private fun mapToScreenSpace(dx: Float, dy: Float, rotationDegrees: Int): Pair<Float, Float> {
      // Front camera is horizontally mirrored for the user facing the display
      return when (rotationDegrees) {
        90 -> -dy to -dx
        270 -> dy to dx
        180 -> dx to -dy
        else -> -dx to dy
      }
    }
  }
}
