package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PilotMode
import com.example.data.SensorTelemetryState
import com.example.ui.SystemReadinessState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PilotReactorOrb(
  isServiceRunning: Boolean,
  isVoiceListening: Boolean,
  isDictationMode: Boolean,
  micRmsDb: Float,
  telemetry: SensorTelemetryState,
  onTogglePilot: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "pilot_orb_pulse")
  val sweepPhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec = infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Restart),
      label = "sweep",
    )

  val normalizedRms by
    animateFloatAsState(
      targetValue = if (isVoiceListening) (micRmsDb / 10f).coerceIn(0.08f, 1f) else 0f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "rms_anim",
    )

  val coreScale by
    animateFloatAsState(
      targetValue = if (telemetry.proximityNear) 1.07f else 1f,
      animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
      label = "prox_scale",
    )

  val activeColor by
    animateColorAsState(
      targetValue =
        when {
          isDictationMode && isServiceRunning -> MaterialTheme.colorScheme.tertiary
          isServiceRunning -> MaterialTheme.colorScheme.primary
          else -> MaterialTheme.colorScheme.outline
        },
      label = "orb_color",
    )
  val gestureAccent = MaterialTheme.colorScheme.secondary

  Box(
    modifier = modifier.size(228.dp).scale(coreScale),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val center = Offset(size.width / 2f, size.height / 2f)
      val outerRadius = size.minDimension * 0.46f

      // Subtle outer radar track
      drawCircle(
        color = activeColor.copy(alpha = if (isServiceRunning) 0.22f else 0.14f),
        radius = outerRadius,
        center = center,
        style = Stroke(width = 2.dp.toPx()),
      )

      // Proximity near pulse ring
      if (telemetry.proximityNear) {
        drawCircle(
          color = gestureAccent.copy(alpha = 0.35f),
          radius = outerRadius * 0.92f,
          center = center,
          style = Stroke(width = 6.dp.toPx()),
        )
      }

      // Rotating radar arc when active
      if (isServiceRunning) {
        drawArc(
          brush =
            Brush.sweepGradient(
              colors = listOf(Color.Transparent, activeColor.copy(alpha = 0.75f), Color.Transparent),
              center = center,
            ),
          startAngle = sweepPhase,
          sweepAngle = 110f,
          useCenter = false,
          topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
          size = androidx.compose.ui.geometry.Size(outerRadius * 2f, outerRadius * 2f),
          style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
        )
      }

      // 32 radial acoustic bars driven by micRmsDb
      val bars = 32
      val innerBase = outerRadius * 0.72f
      for (i in 0 until bars) {
        val angleRad = (i.toFloat() / bars) * 2f * PI.toFloat()
        val waveMod =
          if (isVoiceListening) {
            0.35f + 0.65f * kotlin.math.abs(sin((i * 0.6f + sweepPhase * 0.04f)))
          } else {
            0.12f
          }
        val barLen = (4.dp.toPx()) + (22.dp.toPx() * normalizedRms * waveMod)
        val start =
          Offset(
            center.x + cos(angleRad) * innerBase,
            center.y + sin(angleRad) * innerBase,
          )
        val end =
          Offset(
            center.x + cos(angleRad) * (innerBase + barLen),
            center.y + sin(angleRad) * (innerBase + barLen),
          )
        drawLine(
          color = activeColor.copy(alpha = if (isVoiceListening) 0.85f else 0.25f),
          start = start,
          end = end,
          strokeWidth = 3.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }

      // Live Camera Motion Vector pointer if camera active
      if (telemetry.cameraActive && telemetry.cameraMotionMagnitude > 0.08f) {
        val vx = telemetry.cameraMotionDx * outerRadius * 0.55f
        val vy = telemetry.cameraMotionDy * outerRadius * 0.55f
        drawLine(
          color = gestureAccent,
          start = center,
          end = Offset(center.x + vx, center.y + vy),
          strokeWidth = 4.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }
    }

    // Center interactive hub button
    Surface(
      modifier =
        Modifier.size(126.dp)
          .clip(CircleShape)
          .minimumInteractiveComponentSize()
          .clickable(onClick = onTogglePilot)
          .testTag("pilot_master_toggle_button"),
      shape = CircleShape,
      color =
        if (isServiceRunning) activeColor.copy(alpha = 0.16f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(2.dp, activeColor.copy(alpha = if (isServiceRunning) 0.9f else 0.45f)),
    ) {
      Column(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector =
            when {
              isVoiceListening -> Icons.Default.Mic
              isServiceRunning -> Icons.Default.PanTool
              else -> Icons.Default.MicOff
            },
          contentDescription = if (isServiceRunning) "Pause AirPilot" else "Start AirPilot",
          tint = activeColor,
          modifier = Modifier.size(34.dp),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text =
            when {
              isDictationMode && isServiceRunning -> "DICTATING"
              isServiceRunning -> "PILOT ON"
              else -> "START PILOT"
            },
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
fun ModeSelectorRow(
  activeMode: PilotMode,
  onSelectMode: (PilotMode) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    PilotMode.entries.forEach { mode ->
      val selected = mode == activeMode
      val icon: ImageVector =
        when (mode) {
          PilotMode.DRIVING -> Icons.Default.DirectionsCar
          PilotMode.COOKING -> Icons.Default.Restaurant
          PilotMode.UNIVERSAL -> Icons.Default.Tune
        }
      Surface(
        modifier =
          Modifier.weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .minimumInteractiveComponentSize()
            .clickable { onSelectMode(mode) }
            .testTag("mode_pill_${mode.name.lowercase()}"),
        shape = RoundedCornerShape(14.dp),
        color =
          if (selected) MaterialTheme.colorScheme.primaryContainer
          else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
        border =
          BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color =
              if (selected) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
          ),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint =
              if (selected) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = mode.label,
            style = MaterialTheme.typography.labelLarge,
            color =
              if (selected) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemReadinessCard(
  readiness: SystemReadinessState,
  onRequestMic: () -> Unit,
  onRequestCamera: () -> Unit,
  onOpenAccessibility: () -> Unit,
  onOpenImeSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (readiness.isCoreReady && readiness.cameraGranted && readiness.voiceKeyboardEnabled) {
    Surface(
      modifier = modifier.fillMaxWidth(),
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Default.CheckCircle,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "All hands-free engines armed: Voice, Air Gestures & Global Control",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
      }
    }
    return
  }

  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Default.WarningAmber,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Hands-Free Permissions & System Control",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = "Enable these once so AirPilot can navigate, scroll, and type across every app.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(12.dp))
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ReadinessChip(
          label = if (readiness.micGranted) "Mic Ready" else "Allow Mic",
          ready = readiness.micGranted,
          icon = Icons.Default.Mic,
          testTag = "setup_mic_chip",
          onClick = onRequestMic,
        )
        ReadinessChip(
          label =
            if (readiness.accessibilityEnabled) "Global Control On"
            else "Enable Accessibility",
          ready = readiness.accessibilityEnabled,
          icon = Icons.Default.AccessibilityNew,
          testTag = "setup_accessibility_chip",
          onClick = onOpenAccessibility,
        )
        ReadinessChip(
          label = if (readiness.cameraGranted) "Camera Ready" else "Allow Camera",
          ready = readiness.cameraGranted,
          icon = Icons.Default.CameraAlt,
          testTag = "setup_camera_chip",
          onClick = onRequestCamera,
        )
        ReadinessChip(
          label =
            if (readiness.voiceKeyboardEnabled) "Voice Keyboard Ready"
            else "Enable Voice Keyboard",
          ready = readiness.voiceKeyboardEnabled,
          icon = Icons.Default.Keyboard,
          testTag = "setup_ime_chip",
          onClick = onOpenImeSettings,
        )
      }
    }
  }
}

@Composable
private fun ReadinessChip(
  label: String,
  ready: Boolean,
  icon: ImageVector,
  testTag: String,
  onClick: () -> Unit,
) {
  AssistChip(
    onClick = onClick,
    modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag),
    label = {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
      )
    },
    leadingIcon = {
      Icon(
        imageVector = if (ready) Icons.Default.CheckCircle else icon,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
    },
    colors =
      AssistChipDefaults.assistChipColors(
        containerColor =
          if (ready) MaterialTheme.colorScheme.tertiaryContainer
          else MaterialTheme.colorScheme.secondaryContainer,
        labelColor =
          if (ready) MaterialTheme.colorScheme.onTertiaryContainer
          else MaterialTheme.colorScheme.onSecondaryContainer,
        leadingIconContentColor =
          if (ready) MaterialTheme.colorScheme.tertiary
          else MaterialTheme.colorScheme.secondary,
      ),
  )
}
