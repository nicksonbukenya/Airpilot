package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardVoice
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CommandLogEntry
import com.example.data.CommandSource
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.ui.AirPilotUiState
import com.example.ui.components.ModeSelectorRow
import com.example.ui.components.PilotReactorOrb
import com.example.ui.components.SystemReadinessCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CockpitScreen(
  uiState: AirPilotUiState,
  onTogglePilot: () -> Unit,
  onToggleDictation: () -> Unit,
  onSelectMode: (PilotMode) -> Unit,
  onQuickAction: (PilotAction) -> Unit,
  onClearHistory: () -> Unit,
  onRequestMic: () -> Unit,
  onRequestCamera: () -> Unit,
  onOpenAccessibility: () -> Unit,
  onOpenImeSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Atmospheric Mode Hero Header
    item {
      ModeHeroBanner(
        activeMode = uiState.prefs.activeMode,
        onSelectMode = onSelectMode,
      )
    }

    // 2. System Permissions & Accessibility Readiness
    item {
      SystemReadinessCard(
        readiness = uiState.readiness,
        onRequestMic = onRequestMic,
        onRequestCamera = onRequestCamera,
        onOpenAccessibility = onOpenAccessibility,
        onOpenImeSettings = onOpenImeSettings,
      )
    }

    // 3. Central Voice & Gesture Reactor Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(18.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            StatusBadgePill(
              text =
                if (!uiState.isNetworkOnline) "OFFLINE • LOCAL"
                else if (uiState.isVoiceListening) "MIC LIVE • ${"%.1f".format(uiState.micRmsDb)} dB"
                else "MIC STANDBY",
              active = uiState.isVoiceListening || !uiState.isNetworkOnline,
              useAmber = !uiState.isNetworkOnline,
            )
            StatusBadgePill(
              text =
                if (uiState.sensorTelemetry.proximityNear) "HAND NEAR"
                else if (uiState.sensorTelemetry.cameraActive) "CAM + PROX ARMED"
                else "${uiState.customGestures.count { it.isEnabled }} CUSTOM • LOCAL",
              active = uiState.sensorTelemetry.proximityNear || uiState.sensorTelemetry.cameraActive,
              useAmber = true,
            )
          }

          Spacer(modifier = Modifier.height(10.dp))

          PilotReactorOrb(
            isServiceRunning = uiState.isServiceRunning,
            isVoiceListening = uiState.isVoiceListening,
            isDictationMode = uiState.isDictationMode,
            micRmsDb = uiState.micRmsDb,
            telemetry = uiState.sensorTelemetry,
            onTogglePilot = onTogglePilot,
          )

          Spacer(modifier = Modifier.height(10.dp))

          // Live Partial / Last Transcript Readout
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
          ) {
            Column(modifier = Modifier.padding(12.dp)) {
              Text(
                text =
                  when {
                    uiState.partialTranscript.isNotBlank() -> "\"${uiState.partialTranscript}...\""
                    uiState.lastRecognizedText.isNotBlank() ->
                      "Heard: \"${uiState.lastRecognizedText}\""
                    else -> "Say \"Scroll down\", \"Go back\", \"Next song\", or \"Type hello\""
                  },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color =
                  if (uiState.partialTranscript.isNotBlank()) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurface,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = uiState.lastActionFeedback,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Spacer(modifier = Modifier.height(12.dp))

          // Primary Pilot + Dictation Controls
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = onTogglePilot,
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("pilot_action_button"),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor =
                    if (uiState.isServiceRunning) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primary,
                  contentColor =
                    if (uiState.isServiceRunning) MaterialTheme.colorScheme.onErrorContainer
                    else MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
              Text(
                text = if (uiState.isServiceRunning) "Pause Pilot" else "Activate Pilot",
                style = MaterialTheme.typography.labelLarge,
              )
            }

            FilledTonalButton(
              onClick = onToggleDictation,
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("toggle_dictation_button"),
              colors =
                ButtonDefaults.filledTonalButtonColors(
                  containerColor =
                    if (uiState.isDictationMode) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                  contentColor =
                    if (uiState.isDictationMode) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                ),
            ) {
              Icon(
                imageVector = Icons.Default.KeyboardVoice,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = if (uiState.isDictationMode) "Dictating" else "Dictate Mode",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          AnimatedVisibility(visible = uiState.hasFocusedEditable && uiState.focusedFieldPackage != null) {
            Surface(
              modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Default.Subtitles,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text =
                    "Input target: ${uiState.focusedFieldPackage} ${uiState.focusedFieldHint?.let { "($it)" } ?: ""}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }

    // 4. Quick Hands-Free Action Deck
    item {
      Text(
        text = "Quick Hands-Free Deck",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        QuickActionTile(
          label = "Scroll Down",
          icon = Icons.Default.ArrowDownward,
          testTag = "quick_scroll_down",
          onClick = { onQuickAction(PilotAction.SCROLL_DOWN) },
          modifier = Modifier.weight(1f),
        )
        QuickActionTile(
          label = "Scroll Up",
          icon = Icons.Default.ArrowUpward,
          testTag = "quick_scroll_up",
          onClick = { onQuickAction(PilotAction.SCROLL_UP) },
          modifier = Modifier.weight(1f),
        )
        QuickActionTile(
          label = "Back",
          icon = Icons.AutoMirrored.Filled.ArrowBack,
          testTag = "quick_go_back",
          onClick = { onQuickAction(PilotAction.GO_BACK) },
          modifier = Modifier.weight(1f),
        )
      }
      Spacer(modifier = Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        QuickActionTile(
          label = "Home",
          icon = Icons.Default.Home,
          testTag = "quick_go_home",
          onClick = { onQuickAction(PilotAction.GO_HOME) },
          modifier = Modifier.weight(1f),
        )
        QuickActionTile(
          label = "Play/Pause",
          icon = Icons.Default.PlayArrow,
          testTag = "quick_play_pause",
          onClick = { onQuickAction(PilotAction.MEDIA_PLAY_PAUSE) },
          modifier = Modifier.weight(1f),
        )
        QuickActionTile(
          label = "Next Track",
          icon = Icons.Default.SkipNext,
          testTag = "quick_next_track",
          onClick = { onQuickAction(PilotAction.MEDIA_NEXT) },
          modifier = Modifier.weight(1f),
        )
      }
    }

    // 5. Recent Command & Gesture Telemetry Log
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Live Execution Log",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onBackground,
        )
        if (uiState.commandHistory.isNotEmpty()) {
          IconButton(
            onClick = onClearHistory,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_history_button"),
          ) {
            Icon(
              imageVector = Icons.Default.DeleteSweep,
              contentDescription = "Clear command log",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    if (uiState.commandHistory.isEmpty()) {
      item {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Text(
            text = "No commands executed yet. Activate Pilot and speak or wave over the sensor.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(uiState.commandHistory, key = { it.id }) { entry ->
        CommandLogRow(entry = entry)
      }
    }
  }
}

@Composable
private fun ModeHeroBanner(
  activeMode: PilotMode,
  onSelectMode: (PilotMode) -> Unit,
) {
  val bannerRes =
    when (activeMode) {
      PilotMode.COOKING -> R.drawable.img_mode_cooking
      PilotMode.DRIVING,
      PilotMode.UNIVERSAL -> R.drawable.img_mode_driving
    }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Box(modifier = Modifier.fillMaxWidth()) {
      Image(
        painter = painterResource(id = bannerRes),
        contentDescription = "${activeMode.label} environment illustration",
        contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize(),
      )
      Box(
        modifier =
          Modifier.matchParentSize()
            .background(
              Brush.verticalGradient(
                colors =
                  listOf(
                    Color(0xCC090D16),
                    Color(0xE6090D16),
                  )
              )
            )
      )
      Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
          text = "${activeMode.label} Cockpit",
          style = MaterialTheme.typography.headlineSmall,
          color = Color(0xFFF1F5FB),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = activeMode.subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = Color(0xFFBAC8DF),
        )
        Spacer(modifier = Modifier.height(14.dp))
        ModeSelectorRow(activeMode = activeMode, onSelectMode = onSelectMode)
      }
    }
  }
}

@Composable
private fun StatusBadgePill(
  text: String,
  active: Boolean,
  useAmber: Boolean = false,
) {
  val color =
    when {
      !active -> MaterialTheme.colorScheme.onSurfaceVariant
      useAmber -> MaterialTheme.colorScheme.secondary
      else -> MaterialTheme.colorScheme.primary
    }
  val bg =
    when {
      !active -> MaterialTheme.colorScheme.surfaceContainer
      useAmber -> MaterialTheme.colorScheme.secondaryContainer
      else -> MaterialTheme.colorScheme.primaryContainer
    }
  Surface(
    shape = RoundedCornerShape(50),
    color = bg,
    border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = color,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
    )
  }
}

@Composable
private fun QuickActionTile(
  label: String,
  icon: ImageVector,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  OutlinedButton(
    onClick = onClick,
    modifier = modifier.height(54.dp).minimumInteractiveComponentSize().testTag(testTag),
    shape = RoundedCornerShape(14.dp),
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      modifier = Modifier.size(16.dp),
    )
    Spacer(modifier = Modifier.width(6.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun CommandLogRow(entry: CommandLogEntry) {
  val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
  val badgeColor =
    when (entry.source) {
      CommandSource.VOICE -> MaterialTheme.colorScheme.primary
      CommandSource.GESTURE -> MaterialTheme.colorScheme.secondary
      CommandSource.DICTATION -> MaterialTheme.colorScheme.tertiary
      CommandSource.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  Surface(
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)),
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = badgeColor.copy(alpha = 0.16f),
      ) {
        Text(
          text = entry.source.name,
          style = MaterialTheme.typography.labelSmall,
          color = badgeColor,
          modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
        )
      }
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = entry.trigger,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = entry.outcome,
          style = MaterialTheme.typography.bodySmall,
          color =
            if (entry.succeeded) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.error,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = timeFormatter.format(Date(entry.timestampMs)),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
