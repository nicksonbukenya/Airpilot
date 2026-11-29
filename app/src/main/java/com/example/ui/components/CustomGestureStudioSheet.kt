package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.CustomGestureTriggerKind
import com.example.data.MotionDirectionToken
import com.example.data.MotionSample
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.data.ProximityPulseToken
import com.example.engine.CustomGestureMatcher
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomGestureStudioSheet(
  activeMode: PilotMode,
  isRecordingLive: Boolean,
  recordedMotionSamples: List<MotionSample>,
  recordedProximityTokens: List<ProximityPulseToken>,
  onStartLiveRecording: () -> Unit,
  onStopLiveRecording: () -> Unit,
  onDismiss: () -> Unit,
  onSave: (
    name: String,
    modeScope: String,
    triggerKind: CustomGestureTriggerKind,
    patternSignature: String,
    motionTokens: String,
    action: PilotAction,
    actionPayload: String,
    sensitivityOverride: Float,
  ) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var triggerKind by remember { mutableStateOf(CustomGestureTriggerKind.CAMERA_TRAJECTORY) }
  var modeScope by remember { mutableStateOf("ALL") }
  var selectedAction by remember { mutableStateOf(PilotAction.OPEN_QUICK_SETTINGS) }
  var actionPayload by remember { mutableStateOf("") }
  var sensitivity by remember { mutableFloatStateOf(0.65f) }
  var actionMenuExpanded by remember { mutableStateOf(false) }

  // Camera path builder states
  val directionSteps = remember { mutableStateListOf<MotionDirectionToken>() }
  val drawnPoints = remember { mutableStateListOf<Offset>() }
  val drawnSamples = remember { mutableStateListOf<MotionSample>() }
  var usingLiveCameraSamples by remember { mutableStateOf(false) }

  // Proximity rhythm builder states
  val proximitySteps = remember { mutableStateListOf<ProximityPulseToken>() }
  var countdownSec by remember { mutableStateOf(0) }

  LaunchedEffect(isRecordingLive) {
    if (isRecordingLive) {
      countdownSec = 3
      while (countdownSec > 0 && isRecordingLive) {
        delay(900L)
        countdownSec--
      }
      onStopLiveRecording()
    }
  }

  LaunchedEffect(recordedProximityTokens) {
    if (triggerKind == CustomGestureTriggerKind.PROXIMITY_RHYTHM && recordedProximityTokens.isNotEmpty()) {
      proximitySteps.clear()
      proximitySteps.addAll(recordedProximityTokens)
    }
  }

  LaunchedEffect(recordedMotionSamples) {
    if (triggerKind == CustomGestureTriggerKind.CAMERA_TRAJECTORY && recordedMotionSamples.size >= 4) {
      usingLiveCameraSamples = true
      val extracted = CustomGestureMatcher.extractDirectionTokensFromSamples(recordedMotionSamples)
      if (extracted.isNotEmpty()) {
        directionSteps.clear()
        directionSteps.addAll(extracted)
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      if (isRecordingLive) onStopLiveRecording()
    }
  }

  val computedSignature: String
  val computedTokenDisplay: String
  if (triggerKind == CustomGestureTriggerKind.CAMERA_TRAJECTORY) {
    when {
      usingLiveCameraSamples && recordedMotionSamples.size >= 4 -> {
        computedSignature = CustomGestureMatcher.encodeMotionSamples(recordedMotionSamples)
        computedTokenDisplay =
          if (directionSteps.isNotEmpty()) CustomGestureMatcher.formatDirectionTokens(directionSteps)
          else "Live Camera Path (${recordedMotionSamples.size} pts)"
      }
      drawnSamples.size >= 4 -> {
        computedSignature = CustomGestureMatcher.encodeMotionSamples(drawnSamples)
        val extracted = CustomGestureMatcher.extractDirectionTokensFromSamples(drawnSamples)
        computedTokenDisplay =
          if (extracted.isNotEmpty()) CustomGestureMatcher.formatDirectionTokens(extracted)
          else "Custom Path (${drawnSamples.size} pts)"
      }
      else -> {
        computedSignature = CustomGestureMatcher.encodeDirectionTokens(directionSteps)
        computedTokenDisplay = CustomGestureMatcher.formatDirectionTokens(directionSteps)
      }
    }
  } else {
    computedSignature = CustomGestureMatcher.encodeProximityTokens(proximitySteps)
    computedTokenDisplay = CustomGestureMatcher.formatProximityTokens(proximitySteps)
  }

  val canSave = name.isNotBlank() && computedSignature.isNotBlank()

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "Define Custom Air Gesture",
        style = MaterialTheme.typography.headlineSmall,
      )
      Text(
        text = "Stored locally on device in Room SQLite — works offline with zero connectivity.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Gesture Name") },
        placeholder = { Text("e.g. Recipe Flip or Quick Mute") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("custom_gesture_name_input"),
      )

      // Trigger Engine Picker
      Text(
        text = "Sensor Engine",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CustomGestureTriggerKind.entries.forEach { kind ->
          val selected = triggerKind == kind
          FilledTonalButton(
            onClick = {
              triggerKind = kind
              if (isRecordingLive) onStopLiveRecording()
            },
            modifier =
              Modifier.weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("trigger_kind_${kind.name.lowercase()}"),
          ) {
            Icon(
              imageVector =
                if (kind == CustomGestureTriggerKind.CAMERA_TRAJECTORY) Icons.Default.CameraFront
                else Icons.Default.Sensors,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text =
                if (kind == CustomGestureTriggerKind.CAMERA_TRAJECTORY) "Camera Path"
                else "Proximity Pulse",
              maxLines = 1,
            )
          }
        }
      }

      if (triggerKind == CustomGestureTriggerKind.CAMERA_TRAJECTORY) {
        // Camera Trajectory Builder (Live Camera Record OR Interactive Trace Pad + Direction Steps)
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Air Motion Pattern",
                style = MaterialTheme.typography.titleSmall,
              )
              OutlinedButton(
                onClick = {
                  if (isRecordingLive) {
                    onStopLiveRecording()
                  } else {
                    drawnPoints.clear()
                    drawnSamples.clear()
                    directionSteps.clear()
                    usingLiveCameraSamples = false
                    onStartLiveRecording()
                  }
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("record_live_motion_button"),
              ) {
                Icon(
                  imageVector =
                    if (isRecordingLive) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                  contentDescription = null,
                  tint =
                    if (isRecordingLive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isRecordingLive) "Recording (${countdownSec}s)" else "Record Cam")
              }
            }

            // Interactive Trace Pad to sketch custom air-path
            val traceColor = MaterialTheme.colorScheme.primary
            Surface(
              modifier =
                Modifier.fillMaxWidth()
                  .height(128.dp)
                  .clip(RoundedCornerShape(14.dp))
                  .pointerInput(Unit) {
                    var lastPoint: Offset? = null
                    detectDragGestures(
                      onDragStart = { start ->
                        usingLiveCameraSamples = false
                        drawnPoints.clear()
                        drawnSamples.clear()
                        directionSteps.clear()
                        drawnPoints.add(start)
                        lastPoint = start
                      },
                      onDrag = { change, _ ->
                        change.consume()
                        val pos = change.position
                        drawnPoints.add(pos)
                        val prev = lastPoint
                        if (prev != null) {
                          drawnSamples.add(MotionSample(pos.x - prev.x, pos.y - prev.y))
                        }
                        lastPoint = pos
                      },
                    )
                  }
                  .testTag("custom_motion_trace_pad"),
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLowest,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (drawnPoints.isEmpty()) {
                  Text(
                    text = "Draw air path here OR tap directional steps below",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                  if (drawnPoints.size >= 2) {
                    val path = Path().apply {
                      moveTo(drawnPoints.first().x, drawnPoints.first().y)
                      for (i in 1 until drawnPoints.size) {
                        lineTo(drawnPoints[i].x, drawnPoints[i].y)
                      }
                    }
                    drawPath(
                      path = path,
                      color = traceColor,
                      style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                  }
                }
              }
            }

            // Directional Step Chips
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              MotionDirectionToken.entries.forEach { token ->
                AssistChip(
                  onClick = {
                    usingLiveCameraSamples = false
                    drawnPoints.clear()
                    drawnSamples.clear()
                    if (directionSteps.size < 4) directionSteps.add(token)
                  },
                  modifier =
                    Modifier.weight(1f)
                      .minimumInteractiveComponentSize()
                      .testTag("dir_step_${token.name.lowercase()}"),
                  label = { Text("${token.symbol} ${token.label}") },
                )
              }
              IconButton(
                onClick = {
                  usingLiveCameraSamples = false
                  drawnPoints.clear()
                  drawnSamples.clear()
                  if (directionSteps.isNotEmpty()) directionSteps.removeAt(directionSteps.lastIndex)
                },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.Backspace, contentDescription = "Remove last step")
              }
            }

            Text(
              text =
                if (computedTokenDisplay.isBlank()) "Sequence: (none selected)"
                else "Sequence: $computedTokenDisplay",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      } else {
        // Proximity Pulse Pattern Builder
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Proximity Wave / Hold Sequence",
                style = MaterialTheme.typography.titleSmall,
              )
              OutlinedButton(
                onClick = {
                  if (isRecordingLive) {
                    onStopLiveRecording()
                  } else {
                    proximitySteps.clear()
                    onStartLiveRecording()
                  }
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("record_proximity_button"),
              ) {
                Icon(
                  imageVector =
                    if (isRecordingLive) Icons.Default.Stop else Icons.Default.PanTool,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isRecordingLive) "Listening (${countdownSec}s)" else "Capture Live")
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              ProximityPulseToken.entries.forEach { token ->
                FilledTonalButton(
                  onClick = {
                    if (proximitySteps.size < 4) proximitySteps.add(token)
                  },
                  modifier =
                    Modifier.weight(1f)
                      .minimumInteractiveComponentSize()
                      .testTag("prox_step_${token.name.lowercase()}"),
                ) {
                  Text("+ ${token.label} (${token.code})")
                }
              }
              IconButton(
                onClick = {
                  if (proximitySteps.isNotEmpty()) proximitySteps.removeAt(proximitySteps.lastIndex)
                },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.Backspace, contentDescription = "Remove last pulse")
              }
            }

            Text(
              text =
                if (computedTokenDisplay.isBlank()) "Pattern: Tap + Wave or + Hold (1–4 steps)"
                else "Pattern: $computedTokenDisplay ($computedSignature)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
        }
      }

      // Target System Action Picker
      ExposedDropdownMenuBox(
        expanded = actionMenuExpanded,
        onExpandedChange = { actionMenuExpanded = it },
      ) {
        OutlinedTextField(
          value = "${selectedAction.label} (${selectedAction.category})",
          onValueChange = {},
          readOnly = true,
          label = { Text("System Action") },
          trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = actionMenuExpanded) },
          modifier = Modifier.menuAnchor().fillMaxWidth().testTag("custom_gesture_action_dropdown"),
        )
        ExposedDropdownMenu(
          expanded = actionMenuExpanded,
          onDismissRequest = { actionMenuExpanded = false },
        ) {
          PilotAction.entries.forEach { action ->
            DropdownMenuItem(
              text = { Text("${action.label} • ${action.category}") },
              onClick = {
                selectedAction = action
                actionMenuExpanded = false
              },
            )
          }
        }
      }

      if (selectedAction.supportsPayload) {
        OutlinedTextField(
          value = actionPayload,
          onValueChange = { actionPayload = it },
          label = {
            Text(
              if (selectedAction == PilotAction.SET_FIVE_MIN_TIMER) "Timer minutes (default 5)"
              else "Preset phrase to type",
            )
          },
          placeholder = {
            Text(
              if (selectedAction == PilotAction.SET_FIVE_MIN_TIMER) "5"
              else "On my way, driving hands-free!",
            )
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("custom_gesture_payload_input"),
        )
      }

      // Mode Scope
      Text(
        text = "Active Mode Scope",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        val scopes = listOf("ALL" to "All Modes") + PilotMode.entries.map { it.name to it.label }
        scopes.forEach { (scopeKey, label) ->
          AssistChip(
            onClick = { modeScope = scopeKey },
            modifier = Modifier.minimumInteractiveComponentSize(),
            leadingIcon =
              if (modeScope == scopeKey) {
                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
              } else null,
            label = { Text(label) },
          )
        }
      }

      Text(
        text = "Match Sensitivity: ${(sensitivity * 100).toInt()}%",
        style = MaterialTheme.typography.labelMedium,
      )
      Slider(
        value = sensitivity,
        onValueChange = { sensitivity = it },
        valueRange = 0.25f..1.0f,
      )

      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
        ) {
          Text("Cancel")
        }
        Button(
          onClick = {
            onSave(
              name,
              modeScope,
              triggerKind,
              computedSignature,
              computedTokenDisplay,
              selectedAction,
              actionPayload,
              sensitivity,
            )
          },
          enabled = canSave,
          modifier = Modifier.weight(1.5f).minimumInteractiveComponentSize().testTag("save_custom_gesture_button"),
        ) {
          Text("Save Local Rule")
        }
      }
    }
  }
}
