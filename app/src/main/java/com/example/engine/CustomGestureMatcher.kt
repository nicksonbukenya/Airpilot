package com.example.engine

import com.example.data.CustomAirGesture
import com.example.data.CustomGestureTriggerKind
import com.example.data.MotionDirectionToken
import com.example.data.MotionSample
import com.example.data.PilotMode
import com.example.data.ProximityPulseToken
import kotlin.math.abs
import kotlin.math.hypot

object CustomGestureMatcher {

  /**
   * Encodes a sequence of directional tokens (e.g. [DOWN, RIGHT]) into a 12-point
   * normalized direction vector signature string ("dx,dy;dx,dy;...").
   */
  fun encodeDirectionTokens(tokens: List<MotionDirectionToken>): String {
    if (tokens.isEmpty()) return ""
    val samples =
      tokens.flatMap { token ->
        val vec =
          when (token) {
            MotionDirectionToken.LEFT -> MotionSample(-1f, 0f)
            MotionDirectionToken.RIGHT -> MotionSample(1f, 0f)
            MotionDirectionToken.UP -> MotionSample(0f, -1f)
            MotionDirectionToken.DOWN -> MotionSample(0f, 1f)
          }
        listOf(vec, vec, vec)
      }
    return encodeMotionSamples(samples)
  }

  fun formatDirectionTokens(tokens: List<MotionDirectionToken>): String {
    return tokens.joinToString(" • ") { "${it.symbol} ${it.label}" }
  }

  fun encodeProximityTokens(tokens: List<ProximityPulseToken>): String {
    return tokens.joinToString("-") { it.code }
  }

  fun formatProximityTokens(tokens: List<ProximityPulseToken>): String {
    return tokens.joinToString(" • ") { it.label }
  }

  /**
   * Converts raw recorded motion samples into a fixed 12-step normalized vector signature.
   */
  fun encodeMotionSamples(samples: List<MotionSample>): String {
    val resampled = resampleAndNormalize(samples, targetCount = 12)
    return resampled.joinToString(";") {
      "${"%.3f".format(it.dx)},${"%.3f".format(it.dy)}"
    }
  }

  fun extractDirectionTokensFromSamples(samples: List<MotionSample>): List<MotionDirectionToken> {
    if (samples.isEmpty()) return emptyList()
    val tokens = mutableListOf<MotionDirectionToken>()
    val chunkSize = (samples.size / 4).coerceAtLeast(1)
    var i = 0
    while (i < samples.size) {
      val end = (i + chunkSize).coerceAtMost(samples.size)
      var sx = 0f
      var sy = 0f
      for (k in i until end) {
        sx += samples[k].dx
        sy += samples[k].dy
      }
      if (hypot(sx, sy) > 0.08f) {
        val token =
          if (abs(sx) >= abs(sy)) {
            if (sx < 0f) MotionDirectionToken.LEFT else MotionDirectionToken.RIGHT
          } else {
            if (sy < 0f) MotionDirectionToken.UP else MotionDirectionToken.DOWN
          }
        if (tokens.lastOrNull() != token) {
          tokens.add(token)
        }
      }
      i = end
    }
    return tokens.take(4)
  }

  fun decodeMotionSignature(signature: String): List<MotionSample> {
    if (signature.isBlank()) return emptyList()
    return signature.split(";").mapNotNull { pair ->
      val parts = pair.split(",")
      if (parts.size != 2) null
      else {
        val dx = parts[0].toFloatOrNull()
        val dy = parts[1].toFloatOrNull()
        if (dx != null && dy != null) MotionSample(dx, dy) else null
      }
    }
  }

  fun matchCameraTrajectory(
    liveSamples: List<MotionSample>,
    customGestures: List<CustomAirGesture>,
    activeMode: PilotMode,
  ): CustomAirGesture? {
    if (liveSamples.size < 4) return null
    val normalizedLive = resampleAndNormalize(liveSamples, targetCount = 12)
    if (normalizedLive.isEmpty()) return null

    var bestGesture: CustomAirGesture? = null
    var bestScore = 0f

    for (gesture in customGestures) {
      if (!gesture.isEnabled || gesture.triggerKind != CustomGestureTriggerKind.CAMERA_TRAJECTORY) {
        continue
      }
      if (gesture.modeScope != "ALL" && gesture.modeScope != activeMode.name) {
        continue
      }
      val template = decodeMotionSignature(gesture.patternSignature)
      if (template.size != normalizedLive.size) continue

      val score = cosineSequenceSimilarity(normalizedLive, template)
      val requiredThreshold = (0.86f - gesture.sensitivityOverride * 0.16f).coerceIn(0.68f, 0.84f)
      if (score >= requiredThreshold && score > bestScore) {
        bestScore = score
        bestGesture = gesture
      }
    }
    return bestGesture
  }

  fun matchProximityRhythm(
    capturedTokens: List<ProximityPulseToken>,
    customGestures: List<CustomAirGesture>,
    activeMode: PilotMode,
  ): CustomAirGesture? {
    if (capturedTokens.isEmpty()) return null
    val code = encodeProximityTokens(capturedTokens)
    return customGestures.firstOrNull { gesture ->
      gesture.isEnabled &&
        gesture.triggerKind == CustomGestureTriggerKind.PROXIMITY_RHYTHM &&
        (gesture.modeScope == "ALL" || gesture.modeScope == activeMode.name) &&
        gesture.patternSignature == code
    }
  }

  private fun resampleAndNormalize(samples: List<MotionSample>, targetCount: Int): List<MotionSample> {
    val valid = samples.filter { hypot(it.dx, it.dy) > 0.01f }
    if (valid.isEmpty()) return emptyList()
    return List(targetCount) { idx ->
      val pos = (idx.toFloat() / (targetCount - 1).coerceAtLeast(1)) * (valid.size - 1)
      val lo = pos.toInt().coerceIn(0, valid.lastIndex)
      val hi = (lo + 1).coerceIn(0, valid.lastIndex)
      val frac = pos - lo
      val dx = valid[lo].dx * (1f - frac) + valid[hi].dx * frac
      val dy = valid[lo].dy * (1f - frac) + valid[hi].dy * frac
      val mag = hypot(dx, dy).coerceAtLeast(1e-4f)
      MotionSample(dx / mag, dy / mag)
    }
  }

  private fun cosineSequenceSimilarity(a: List<MotionSample>, b: List<MotionSample>): Float {
    if (a.size != b.size || a.isEmpty()) return 0f
    var sumDot = 0f
    for (i in a.indices) {
      sumDot += (a[i].dx * b[i].dx) + (a[i].dy * b[i].dy)
    }
    return sumDot / a.size.toFloat()
  }
}
