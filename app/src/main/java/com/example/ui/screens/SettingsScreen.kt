package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ThemeMode
import com.example.ui.AirPilotUiState

@Composable
fun SettingsScreen(
  uiState: AirPilotUiState,
  onVoiceFeedbackChange: (Boolean) -> Unit,
  onHapticFeedbackChange: (Boolean) -> Unit,
  onKeepScreenOnChange: (Boolean) -> Unit,
  onAutoPunctuationChange: (Boolean) -> Unit,
  onBackgroundCameraChange: (Boolean) -> Unit,
  onThemeModeChange: (ThemeMode) -> Unit,
  onResetGestureMappings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Text(
        text = "Pilot Preferences",
        style = MaterialTheme.typography.titleLarge,
      )
    }

    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          SettingSwitchRow(
            title = "Spoken Voice Confirmations (TTS)",
            subtitle = "Read brief feedback aloud while driving or cooking",
            checked = uiState.prefs.voiceFeedbackEnabled,
            testTag = "setting_voice_feedback",
            onCheckedChange = onVoiceFeedbackChange,
          )
          SettingSwitchRow(
            title = "Haptic Gesture Pulse",
            subtitle = "Short vibration pulse when an air gesture triggers",
            checked = uiState.prefs.hapticFeedbackEnabled,
            testTag = "setting_haptic_feedback",
            onCheckedChange = onHapticFeedbackChange,
          )
          SettingSwitchRow(
            title = "Keep Screen Awake in Cockpit",
            subtitle = "Prevents screen timeout while reading recipes or driving",
            checked = uiState.prefs.keepScreenOn,
            testTag = "setting_keep_screen_on",
            onCheckedChange = onKeepScreenOnChange,
          )
          SettingSwitchRow(
            title = "Auto-Capitalize & Punctuation",
            subtitle = "Formats dictated messages and spoken punctuation",
            checked = uiState.prefs.autoPunctuation,
            testTag = "setting_auto_punctuation",
            onCheckedChange = onAutoPunctuationChange,
          )
          SettingSwitchRow(
            title = "Background Camera Air-Swipes",
            subtitle = "Keep front-camera air swipes active inside other apps",
            checked = uiState.prefs.backgroundCameraEnabled,
            testTag = "setting_bg_camera",
            onCheckedChange = onBackgroundCameraChange,
          )
        }
      }
    }

    item {
      Text(
        text = "Display Theme",
        style = MaterialTheme.typography.titleMedium,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(modifier = Modifier.padding(8.dp)) {
          ThemeMode.entries.forEach { mode ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .minimumInteractiveComponentSize()
                  .clickable { onThemeModeChange(mode) }
                  .padding(horizontal = 12.dp, vertical = 8.dp)
                  .testTag("theme_option_${mode.name.lowercase()}"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(
                selected = uiState.prefs.themeMode == mode,
                onClick = { onThemeModeChange(mode) },
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = mode.label,
                style = MaterialTheme.typography.bodyLarge,
              )
            }
          }
        }
      }
    }

    item {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Reset Mode Gesture Preset",
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = "Restore recommended mappings for ${uiState.prefs.activeMode.label} mode",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(10.dp))
          OutlinedButton(
            onClick = onResetGestureMappings,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_gestures_button"),
          ) {
            Icon(imageVector = Icons.Default.RestartAlt, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Reset")
          }
        }
      }
    }
  }
}

@Composable
private fun SettingSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(text = title, style = MaterialTheme.typography.titleSmall)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
