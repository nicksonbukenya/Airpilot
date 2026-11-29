package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.PilotAction
import com.example.data.ShortcutActionType
import com.example.data.VoiceShortcut
import com.example.ui.AirPilotUiState

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun VoiceTypingScreen(
  uiState: AirPilotUiState,
  onRunTranscript: (String) -> Unit,
  onScratchpadChange: (String) -> Unit,
  onToggleDictation: () -> Unit,
  onOpenAccessibility: () -> Unit,
  onOpenImeSettings: () -> Unit,
  onShowImePicker: () -> Unit,
  onAddShortcut: (String, ShortcutActionType, String) -> Unit,
  onRemoveShortcut: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var customCommandInput by remember { mutableStateOf("") }
  var showAddShortcutDialog by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Universal Typing Setup across Every App
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(modifier = Modifier.padding(16.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.Keyboard,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Type Hands-Free in Every App",
              style = MaterialTheme.typography.titleLarge,
            )
          }
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text =
              "AirPilot supports two layers of universal typing: direct Accessibility text injection (works with any keyboard) and the AirPilot Voice Keyboard.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(12.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onOpenAccessibility,
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_lab_a11y_btn"),
              shape = RoundedCornerShape(14.dp),
            ) {
              if (uiState.readiness.accessibilityEnabled) {
                Icon(
                  imageVector = Icons.Default.CheckCircle,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
              }
              Text(
                text =
                  if (uiState.readiness.accessibilityEnabled) "Auto-Type On"
                  else "1. Accessibility",
                style = MaterialTheme.typography.labelLarge,
              )
            }

            OutlinedButton(
              onClick = {
                if (!uiState.readiness.voiceKeyboardEnabled) {
                  onOpenImeSettings()
                } else {
                  onShowImePicker()
                }
              },
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_lab_ime_btn"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Text(
                text =
                  when {
                    uiState.readiness.voiceKeyboardSelected -> "Voice KB Active"
                    uiState.readiness.voiceKeyboardEnabled -> "Switch Keyboard"
                    else -> "2. Voice Keyboard"
                  },
                style = MaterialTheme.typography.labelLarge,
              )
            }
          }
        }
      }
    }

    // 2. Live Hands-Free Typing & Voice Command Scratchpad
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(modifier = Modifier.padding(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Hands-Free Typing Sandbox",
              style = MaterialTheme.typography.titleMedium,
            )
            FilledTonalButton(
              onClick = onToggleDictation,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("sandbox_dictation_toggle"),
            ) {
              Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (uiState.isDictationMode) "Dictation On" else "Command Mode")
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          OutlinedTextField(
            value = uiState.scratchpadText,
            onValueChange = onScratchpadChange,
            label = { Text("Dictated output appears here (or in any open app)") },
            placeholder = { Text("Say \"Type I am on my way\" or tap a sample below") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth().testTag("hands_free_scratchpad"),
          )

          Spacer(modifier = Modifier.height(10.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = customCommandInput,
              onValueChange = { customCommandInput = it },
              label = { Text("Test a voice phrase") },
              placeholder = { Text("e.g. type see you soon") },
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("test_phrase_input"),
            )
            Button(
              onClick = {
                if (customCommandInput.isNotBlank()) {
                  onRunTranscript(customCommandInput)
                  customCommandInput = ""
                }
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("run_phrase_button"),
            ) {
              Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Run voice phrase",
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          val samplePhrases =
            listOf(
              "Type On my way now",
              "Dictation mode",
              "Delete last word",
              "New line",
              "Clear text",
              "Stop typing",
            )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            samplePhrases.forEach { phrase ->
              AssistChip(
                onClick = { onRunTranscript(phrase) },
                modifier = Modifier.minimumInteractiveComponentSize(),
                label = { Text("\"$phrase\"", style = MaterialTheme.typography.labelMedium) },
              )
            }
          }
        }
      }
    }

    // 3. Voice Command Phrasebook
    item {
      Text(
        text = "Voice Command Reference",
        style = MaterialTheme.typography.titleMedium,
      )
      Spacer(modifier = Modifier.height(8.dp))
      CommandCategoryCard(
        title = "Universal Typing & Editing",
        commands =
          listOf(
            "\"Type <message>\" — Insert text in active field",
            "\"Type <message> and send\" — Type and submit",
            "\"Dictation mode\" / \"Stop typing\" — Continuous typing",
            "\"Delete last word\" / \"Clear text\" / \"New line\"",
          ),
      )
      Spacer(modifier = Modifier.height(8.dp))
      CommandCategoryCard(
        title = "Driving & Navigation",
        commands =
          listOf(
            "\"Navigate to <place>\" — Start turn-by-turn Maps",
            "\"Play\" / \"Pause\" / \"Next track\" / \"Volume up\"",
            "\"Open Spotify\" / \"Open WhatsApp\" / \"Open Maps\"",
            "\"Go back\" / \"Go home\" / \"Switch app\"",
          ),
      )
      Spacer(modifier = Modifier.height(8.dp))
      CommandCategoryCard(
        title = "Cooking & Recipe Control",
        commands =
          listOf(
            "\"Scroll down\" / \"Scroll up\" — Turn recipe page",
            "\"Set timer for 5 minutes\" — Launch countdown timer",
            "\"Tap <button name>\" — Click any visible button",
            "\"Search <recipe>\" — Quick browser search",
          ),
      )
    }

    // 4. Custom Voice Shortcuts
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Custom Voice Shortcuts",
          style = MaterialTheme.typography.titleMedium,
        )
        FilledTonalButton(
          onClick = { showAddShortcutDialog = true },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("add_shortcut_button"),
        ) {
          Icon(
            imageVector = Icons.Default.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text("Add")
        }
      }
    }

    items(uiState.prefs.customShortcuts, key = { it.id }) { shortcut ->
      ShortcutCard(shortcut = shortcut, onDelete = { onRemoveShortcut(shortcut.id) })
    }
  }

  if (showAddShortcutDialog) {
    AddShortcutDialog(
      onDismiss = { showAddShortcutDialog = false },
      onSave = { phrase, type, payload ->
        onAddShortcut(phrase, type, payload)
        showAddShortcutDialog = false
      },
    )
  }
}

@Composable
private fun CommandCategoryCard(title: String, commands: List<String>) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Default.RecordVoiceOver,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
      }
      Spacer(modifier = Modifier.height(6.dp))
      commands.forEach { cmd ->
        Text(
          text = "• $cmd",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(vertical = 2.dp),
        )
      }
    }
  }
}

@Composable
private fun ShortcutCard(shortcut: VoiceShortcut, onDelete: () -> Unit) {
  val subtitle =
    when (shortcut.actionType) {
      ShortcutActionType.TYPE_TEXT -> "Types: \"${shortcut.payload}\""
      ShortcutActionType.PERFORM_ACTION -> {
        val label = runCatching { PilotAction.valueOf(shortcut.payload).label }.getOrDefault(shortcut.payload)
        "Action: $label"
      }
    }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Say \"${shortcut.phrase}\"",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(
        onClick = onDelete,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Icon(
          imageVector = Icons.Default.DeleteOutline,
          contentDescription = "Delete shortcut ${shortcut.phrase}",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddShortcutDialog(
  onDismiss: () -> Unit,
  onSave: (String, ShortcutActionType, String) -> Unit,
) {
  var phrase by remember { mutableStateOf("") }
  var type by remember { mutableStateOf(ShortcutActionType.TYPE_TEXT) }
  var textPayload by remember { mutableStateOf("") }
  var selectedAction by remember { mutableStateOf(PilotAction.SCROLL_DOWN) }
  var actionMenuExpanded by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New Voice Shortcut") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = phrase,
          onValueChange = { phrase = it },
          label = { Text("Trigger phrase") },
          placeholder = { Text("e.g. running late") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilledTonalButton(
            onClick = { type = ShortcutActionType.TYPE_TEXT },
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
          ) {
            Text(if (type == ShortcutActionType.TYPE_TEXT) "Type Text ✓" else "Type Text")
          }
          FilledTonalButton(
            onClick = { type = ShortcutActionType.PERFORM_ACTION },
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
          ) {
            Text(if (type == ShortcutActionType.PERFORM_ACTION) "Action ✓" else "Action")
          }
        }

        if (type == ShortcutActionType.TYPE_TEXT) {
          OutlinedTextField(
            value = textPayload,
            onValueChange = { textPayload = it },
            label = { Text("Text to type") },
            placeholder = { Text("e.g. Running 10 mins late, driving!") },
            modifier = Modifier.fillMaxWidth(),
          )
        } else {
          ExposedDropdownMenuBox(
            expanded = actionMenuExpanded,
            onExpandedChange = { actionMenuExpanded = it },
          ) {
            OutlinedTextField(
              value = selectedAction.label,
              onValueChange = {},
              readOnly = true,
              label = { Text("Action") },
              trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = actionMenuExpanded) },
              modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            ExposedDropdownMenu(
              expanded = actionMenuExpanded,
              onDismissRequest = { actionMenuExpanded = false },
            ) {
              PilotAction.entries.forEach { action ->
                DropdownMenuItem(
                  text = { Text(action.label) },
                  onClick = {
                    selectedAction = action
                    actionMenuExpanded = false
                  },
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val payload =
            if (type == ShortcutActionType.TYPE_TEXT) textPayload else selectedAction.name
          onSave(phrase, type, payload)
        },
        enabled =
          phrase.isNotBlank() &&
            (type == ShortcutActionType.PERFORM_ACTION || textPayload.isNotBlank()),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
