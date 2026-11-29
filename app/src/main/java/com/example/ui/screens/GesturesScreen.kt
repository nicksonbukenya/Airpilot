package com.example.ui.screens

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.AirGestureType
import com.example.data.CustomAirGesture
import com.example.data.CustomGestureTriggerKind
import com.example.data.PilotAction
import com.example.data.SensorTelemetryState
import com.example.engine.AirGestureEngine
import com.example.ui.AirPilotUiState
import com.example.ui.components.CustomGestureStudioSheet
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GesturesScreen(
  uiState: AirPilotUiState,
  gestureEngine: AirGestureEngine,
  onToggleProximity: (Boolean) -> Unit,
  onToggleCameraGestures: (Boolean) -> Unit,
  onSensitivityChange: (Float) -> Unit,
  onCooldownChange: (Long) -> Unit,
  onUpdateMapping: (AirGestureType, PilotAction) -> Unit,
  onTestGesture: (AirGestureType) -> Unit,
  onTestCustomGesture: (CustomAirGesture) -> Unit,
  onToggleCustomGestureEnabled: (String, Boolean) -> Unit,
  onDeleteCustomGesture: (String) -> Unit,
  onStartCustomRecording: () -> Unit,
  onStopCustomRecording: () -> Unit,
  onSaveCustomGesture: (
    name: String,
    modeScope: String,
    triggerKind: CustomGestureTriggerKind,
    patternSignature: String,
    motionTokens: String,
    action: PilotAction,
    actionPayload: String,
    sensitivityOverride: Float,
  ) -> Unit,
  onRequestCameraPermission: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var editingGesture by remember { mutableStateOf<AirGestureType?>(null) }
  var showCustomStudio by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 0. Offline-First Local Mapping Engine Status Banner
    item {
      Surface(
        modifier = Modifier.fillMaxWidth().testTag("local_offline_banner"),
        shape = RoundedCornerShape(16.dp),
        color =
          if (!uiState.isNetworkOnline) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
          else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
        border =
          BorderStroke(
            1.dp,
            if (!uiState.isNetworkOnline) MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f),
          ),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector =
              if (!uiState.isNetworkOnline) Icons.Default.CloudOff else Icons.Default.Storage,
            contentDescription = null,
            tint =
              if (!uiState.isNetworkOnline) MaterialTheme.colorScheme.secondary
              else MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text =
                if (!uiState.isNetworkOnline) "Limited / Offline Mode • Local Engine Active"
                else "Offline-Ready Local Gesture Store",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                "${uiState.customGestures.count { it.isEnabled }} custom rules • ${uiState.builtInMappings.size} mapped gestures in SQLite",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // 1. Live Sensor & Front-Camera Motion Lab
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
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.Sensors,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Air Gesture Sensor Lab",
                style = MaterialTheme.typography.titleLarge,
              )
            }
            uiState.lastDetectedGesture?.let { event ->
              Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
              ) {
                Text(
                  text = event.gesture.title,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(12.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Proximity Wave Sensor",
                style = MaterialTheme.typography.titleSmall,
              )
              Text(
                text =
                  if (!uiState.sensorTelemetry.proximityAvailable && uiState.isServiceRunning) {
                    "Checking hardware proximity sensor"
                  } else if (uiState.sensorTelemetry.proximityNear) {
                    "Object detected near top bezel"
                  } else {
                    "Wave hand within 5 cm of earpiece sensor"
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = uiState.prefs.proximityGestureEnabled,
              onCheckedChange = onToggleProximity,
              modifier = Modifier.testTag("switch_proximity_gestures"),
            )
          }

          Spacer(modifier = Modifier.height(10.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Camera Air-Swipe Sensing",
                style = MaterialTheme.typography.titleSmall,
              )
              Text(
                text = "Tracks hand swipes 20–60 cm away on car dash or counter",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = uiState.prefs.cameraGestureEnabled,
              onCheckedChange = { wantEnable ->
                if (wantEnable && !uiState.readiness.cameraGranted) {
                  onRequestCameraPermission()
                }
                onToggleCameraGestures(wantEnable)
              },
              modifier = Modifier.testTag("switch_camera_gestures"),
            )
          }

          if (uiState.prefs.cameraGestureEnabled) {
            Spacer(modifier = Modifier.height(12.dp))
            if (uiState.readiness.cameraGranted) {
              CameraMotionPreviewCard(
                gestureEngine = gestureEngine,
                telemetry = uiState.sensorTelemetry,
                bindCameraInUi = !(uiState.isServiceRunning && uiState.prefs.backgroundCameraEnabled),
              )
            } else {
              Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "Grant Camera permission to activate air swipes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Button(
                    onClick = onRequestCameraPermission,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("grant_camera_button"),
                  ) {
                    Text("Allow")
                  }
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(14.dp))

          Text(
            text = "Motion Sensitivity: ${(uiState.prefs.gestureSensitivity * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Slider(
            value = uiState.prefs.gestureSensitivity,
            onValueChange = onSensitivityChange,
            valueRange = 0.2f..1.0f,
            modifier = Modifier.testTag("slider_gesture_sensitivity"),
          )

          Text(
            text = "Gesture Cooldown: ${uiState.prefs.gestureCooldownMs} ms",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Slider(
            value = uiState.prefs.gestureCooldownMs.toFloat(),
            onValueChange = { onCooldownChange(it.toLong()) },
            valueRange = 350f..1500f,
            modifier = Modifier.testTag("slider_gesture_cooldown"),
          )

          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = "Test Built-In Gesture",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(6.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            AirGestureType.entries.forEach { gesture ->
              AssistChip(
                onClick = { onTestGesture(gesture) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("test_gesture_${gesture.name.lowercase()}"),
                label = { Text(gesture.title, style = MaterialTheme.typography.labelLarge) },
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Default.TouchApp,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                },
              )
            }
          }
        }
      }
    }

    // 2. Custom User-Defined Air Gestures Section
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Custom Air Gestures",
            style = MaterialTheme.typography.titleMedium,
          )
          Text(
            text = "Define multi-step air paths & proximity rhythms locally",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        FilledTonalButton(
          onClick = { showCustomStudio = true },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("create_custom_gesture_button"),
        ) {
          Icon(
            imageVector = Icons.Default.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text("Define")
        }
      }
    }

    if (uiState.customGestures.isEmpty()) {
      item {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Text(
            text = "No custom air gestures yet. Tap Define to create an offline air-motion or wave-rhythm rule.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(uiState.customGestures, key = { it.id }) { custom ->
        CustomGestureRuleCard(
          gesture = custom,
          onTest = { onTestCustomGesture(custom) },
          onToggleEnabled = { enabled -> onToggleCustomGestureEnabled(custom.id, enabled) },
          onDelete = { onDeleteCustomGesture(custom.id) },
        )
      }
    }

    // 3. Built-In Gesture -> Action Mapping List
    item {
      Text(
        text = "Built-In Gesture Mappings (${uiState.prefs.activeMode.label})",
        style = MaterialTheme.typography.titleMedium,
      )
    }

    items(AirGestureType.entries, key = { it.name }) { gesture ->
      val mappedAction = uiState.builtInMappings[gesture] ?: PilotAction.SCROLL_DOWN
      GestureMappingCard(
        gesture = gesture,
        mappedAction = mappedAction,
        onClick = { editingGesture = gesture },
      )
    }
  }

  if (showCustomStudio) {
    CustomGestureStudioSheet(
      activeMode = uiState.prefs.activeMode,
      isRecordingLive = uiState.isRecordingCustomGesture,
      recordedMotionSamples = uiState.recordedMotionSamples,
      recordedProximityTokens = uiState.recordedProximityTokens,
      onStartLiveRecording = onStartCustomRecording,
      onStopLiveRecording = onStopCustomRecording,
      onDismiss = { showCustomStudio = false },
      onSave = { name, scope, kind, signature, tokens, action, payload, sensitivity ->
        onSaveCustomGesture(name, scope, kind, signature, tokens, action, payload, sensitivity)
        showCustomStudio = false
      },
    )
  }

  editingGesture?.let { targetGesture ->
    ModalBottomSheet(
      onDismissRequest = { editingGesture = null },
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
          text = "Assign Action for ${targetGesture.title}",
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = targetGesture.howToPerform,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        LazyColumn(
          modifier = Modifier.height(340.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(PilotAction.entries) { action ->
            val selected = uiState.builtInMappings[targetGesture] == action
            Surface(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .minimumInteractiveComponentSize()
                  .clickable {
                    onUpdateMapping(targetGesture, action)
                    editingGesture = null
                  },
              shape = RoundedCornerShape(14.dp),
              color =
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainer,
              border =
                if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                else null,
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = action.label,
                  style = MaterialTheme.typography.titleSmall,
                  color =
                    if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = action.category,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun CustomGestureRuleCard(
  gesture: CustomAirGesture,
  onTest: () -> Unit,
  onToggleEnabled: (Boolean) -> Unit,
  onDelete: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("custom_gesture_card_${gesture.id}"),
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border =
      BorderStroke(
        1.dp,
        if (gesture.isEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.outlineVariant,
      ),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.size(38.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector =
                if (gesture.triggerKind == CustomGestureTriggerKind.CAMERA_TRAJECTORY) {
                  Icons.Default.Swipe
                } else {
                  Icons.Default.PanTool
                },
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
          }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = gesture.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "${gesture.motionTokens} • ${gesture.modeScope}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Switch(
          checked = gesture.isEnabled,
          onCheckedChange = onToggleEnabled,
          modifier = Modifier.testTag("toggle_custom_gesture_${gesture.id}"),
        )
      }

      Spacer(modifier = Modifier.height(8.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          val actionLabel =
            if (gesture.actionPayload.isNotBlank()) "${gesture.action.label}: ${gesture.actionPayload}"
            else gesture.action.label
          Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "${gesture.triggerCount}×",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          IconButton(
            onClick = onTest,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("test_custom_${gesture.id}"),
          ) {
            Icon(
              imageVector = Icons.Default.PlayArrow,
              contentDescription = "Test ${gesture.name}",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_custom_${gesture.id}"),
          ) {
            Icon(
              imageVector = Icons.Default.DeleteOutline,
              contentDescription = "Delete ${gesture.name}",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CameraMotionPreviewCard(
  gestureEngine: AirGestureEngine,
  telemetry: SensorTelemetryState,
  bindCameraInUi: Boolean,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val previewView = remember { PreviewView(context) }
  val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

  DisposableEffect(lifecycleOwner, bindCameraInUi) {
    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
    var boundProvider: ProcessCameraProvider? = null
    if (bindCameraInUi) {
      cameraProviderFuture.addListener(
        {
          runCatching {
            val provider = cameraProviderFuture.get()
            boundProvider = provider
            val preview =
              Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis =
              ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { it.setAnalyzer(cameraExecutor, gestureEngine.createCameraMotionAnalyzer()) }
            provider.unbindAll()
            provider.bindToLifecycle(
              lifecycleOwner,
              CameraSelector.DEFAULT_FRONT_CAMERA,
              preview,
              analysis,
            )
          }
        },
        ContextCompat.getMainExecutor(context),
      )
    }
    onDispose {
      runCatching { boundProvider?.unbindAll() }
      cameraExecutor.shutdown()
    }
  }

  val accentColor = MaterialTheme.colorScheme.primary
  val vectorColor = MaterialTheme.colorScheme.secondary

  Box(
    modifier =
      Modifier.fillMaxWidth()
        .height(180.dp)
        .clip(RoundedCornerShape(16.dp)),
  ) {
    if (bindCameraInUi) {
      AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
      ) {
        Column(
          modifier = Modifier.fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Default.CameraFront,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(32.dp),
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = "Background Camera Gesture Engine Active",
            style = MaterialTheme.typography.labelMedium,
          )
        }
      }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
      val center = Offset(size.width / 2f, size.height / 2f)
      drawCircle(
        color = accentColor.copy(alpha = 0.4f),
        radius = 42.dp.toPx(),
        center = center,
        style = Stroke(width = 1.5.dp.toPx()),
      )
      if (telemetry.cameraMotionMagnitude > 0.05f) {
        val end =
          Offset(
            center.x + telemetry.cameraMotionDx * 90.dp.toPx(),
            center.y + telemetry.cameraMotionDy * 90.dp.toPx(),
          )
        drawLine(
          color = vectorColor,
          start = center,
          end = end,
          strokeWidth = 5.dp.toPx(),
          cap = StrokeCap.Round,
        )
        drawCircle(
          color = vectorColor,
          radius = 6.dp.toPx(),
          center = end,
        )
      }
    }

    Surface(
      modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
      shape = RoundedCornerShape(50),
      color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
    ) {
      Text(
        text = "OPTICAL FLOW • ${"%.0f".format(telemetry.cameraMotionMagnitude * 100)}%",
        style = MaterialTheme.typography.labelSmall,
        color = accentColor,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      )
    }
  }
}

@Composable
private fun GestureMappingCard(
  gesture: AirGestureType,
  mappedAction: PilotAction,
  onClick: () -> Unit,
) {
  Surface(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .minimumInteractiveComponentSize()
        .clickable(onClick = onClick)
        .testTag("mapping_card_${gesture.name.lowercase()}"),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.size(42.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector =
              if (gesture.sensorSource.contains("Camera")) Icons.Default.Swipe
              else Icons.Default.PanTool,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(20.dp),
          )
        }
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = gesture.title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "${gesture.sensorSource} • ${gesture.howToPerform}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
      ) {
        Text(
          text = mappedAction.label,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    }
  }
}
