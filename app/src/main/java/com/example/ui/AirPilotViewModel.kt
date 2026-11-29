package com.example.ui

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AirGestureType
import com.example.data.AirPilotPreferences
import com.example.data.CommandLogEntry
import com.example.data.GestureEvent
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.data.PreferencesRepository
import com.example.data.SensorTelemetryState
import com.example.data.ShortcutActionType
import com.example.data.ThemeMode
import com.example.data.VoiceShortcut
import com.example.engine.ActionDispatcher
import com.example.engine.AirGestureEngine
import com.example.engine.AirPilotBus
import com.example.engine.LocalTypingEdit
import com.example.engine.ServiceControlCommand
import com.example.engine.VoiceCommandParser
import com.example.service.AirPilotAccessibilityService
import com.example.service.AirPilotForegroundService
import com.example.service.AirPilotVoiceImeService
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SystemReadinessState(
  val micGranted: Boolean = false,
  val cameraGranted: Boolean = false,
  val notificationGranted: Boolean = true,
  val accessibilityEnabled: Boolean = false,
  val voiceKeyboardEnabled: Boolean = false,
  val voiceKeyboardSelected: Boolean = false,
) {
  val isCoreReady: Boolean
    get() = micGranted && accessibilityEnabled
}

data class AirPilotUiState(
  val prefs: AirPilotPreferences = AirPilotPreferences(),
  val readiness: SystemReadinessState = SystemReadinessState(),
  val isServiceRunning: Boolean = false,
  val isVoiceListening: Boolean = false,
  val isDictationMode: Boolean = false,
  val partialTranscript: String = "",
  val lastRecognizedText: String = "",
  val micRmsDb: Float = 0f,
  val focusedFieldPackage: String? = null,
  val focusedFieldHint: String? = null,
  val hasFocusedEditable: Boolean = false,
  val lastDetectedGesture: GestureEvent? = null,
  val sensorTelemetry: SensorTelemetryState = SensorTelemetryState(),
  val lastActionFeedback: String = "Ready for hands-free control",
  val commandHistory: List<CommandLogEntry> = emptyList(),
  val scratchpadText: String = "",
)

class AirPilotViewModel(application: Application) : AndroidViewModel(application) {

  private val appContext = application.applicationContext
  private val prefsRepo = PreferencesRepository(appContext)
  private val readinessFlow = MutableStateFlow(SystemReadinessState())
  private val scratchpadFlow = MutableStateFlow("")

  private val localDispatcher = ActionDispatcher(appContext)
  val inAppGestureEngine: AirGestureEngine

  val uiState: StateFlow<AirPilotUiState>

  init {
    inAppGestureEngine =
      AirGestureEngine(appContext) { gesture ->
        val prefs = uiState.value.prefs
        if (AirPilotBus.isServiceRunning.value) {
          // Avoid duplicate trigger if background service camera is already bound
          if (!prefs.backgroundCameraEnabled) {
            AirPilotBus.emitControlCommand(ServiceControlCommand.TriggerGesture(gesture))
          }
        } else {
          localDispatcher.executeGesture(gesture, prefs.gestureMappings)
        }
      }

    localDispatcher.onLocalTypingFallback = { edit -> applyScratchpadEdit(edit) }
    localDispatcher.onModeChanged = { mode -> setPilotMode(mode, applyPreset = true) }

    uiState =
      combine(
          prefsRepo.preferencesFlow,
          readinessFlow,
          AirPilotBus.isServiceRunning,
          AirPilotBus.isVoiceListening,
          AirPilotBus.isDictationMode,
        ) { prefs, readiness, running, listening, dictating ->
          PartialCore(prefs, readiness, running, listening, dictating)
        }
        .combine(
          combine(
            AirPilotBus.partialTranscript,
            AirPilotBus.lastRecognizedText,
            AirPilotBus.micRmsDb,
            AirPilotBus.lastActionFeedback,
            AirPilotBus.commandHistory,
          ) { partial, finalTxt, rms, feedback, history ->
            PartialVoice(partial, finalTxt, rms, feedback, history)
          }
        ) { core, voice ->
          core to voice
        }
        .combine(
          combine(
            AirPilotBus.focusedFieldPackage,
            AirPilotBus.focusedFieldHint,
            AirPilotBus.hasFocusedEditable,
            AirPilotBus.lastDetectedGesture,
            AirPilotBus.sensorTelemetry,
          ) { pkg, hint, editable, gesture, telemetry ->
            PartialSensors(pkg, hint, editable, gesture, telemetry)
          }
        ) { (core, voice), sensors ->
          Triple(core, voice, sensors)
        }
        .combine(scratchpadFlow) { (core, voice, sensors), scratchpad ->
          inAppGestureEngine.sensitivity = core.prefs.gestureSensitivity
          inAppGestureEngine.cooldownMs = core.prefs.gestureCooldownMs
          inAppGestureEngine.proximityEnabled = core.prefs.proximityGestureEnabled
          localDispatcher.hapticEnabled = core.prefs.hapticFeedbackEnabled
          localDispatcher.voiceFeedbackEnabled = core.prefs.voiceFeedbackEnabled

          AirPilotUiState(
            prefs = core.prefs,
            readiness = core.readiness,
            isServiceRunning = core.running,
            isVoiceListening = core.listening,
            isDictationMode = core.dictating,
            partialTranscript = voice.partial,
            lastRecognizedText = voice.finalTxt,
            micRmsDb = voice.rms,
            focusedFieldPackage = sensors.pkg,
            focusedFieldHint = sensors.hint,
            hasFocusedEditable = sensors.editable,
            lastDetectedGesture = sensors.gesture,
            sensorTelemetry = sensors.telemetry,
            lastActionFeedback = voice.feedback,
            commandHistory = voice.history,
            scratchpadText = scratchpad,
          )
        }
        .stateIn(
          scope = viewModelScope,
          started = SharingStarted.WhileSubscribed(5000L),
          initialValue = AirPilotUiState(),
        )

    refreshSystemReadiness()
  }

  fun refreshSystemReadiness() {
    val micGranted =
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    val cameraGranted =
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    val notificationGranted =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }

    val am = appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val enabledA11y = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
    val a11yPackageMatches =
      enabledA11y.any {
        it.resolveInfo?.serviceInfo?.packageName == appContext.packageName &&
          it.resolveInfo?.serviceInfo?.name == AirPilotAccessibilityService::class.java.name
      } || AirPilotAccessibilityService.instance != null
    AirPilotBus.setAccessibilityConnected(a11yPackageMatches)

    val imm = appContext.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    val imeComponent = ComponentName(appContext, AirPilotVoiceImeService::class.java)
    val imeId = imeComponent.flattenToShortString()
    val imeEnabled = imm.enabledInputMethodList.any { it.id == imeId || it.packageName == appContext.packageName }
    val defaultIme =
      Settings.Secure.getString(appContext.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        .orEmpty()
    val imeSelected = defaultIme == imeId || AirPilotBus.isImeActive.value

    readinessFlow.value =
      SystemReadinessState(
        micGranted = micGranted,
        cameraGranted = cameraGranted,
        notificationGranted = notificationGranted,
        accessibilityEnabled = a11yPackageMatches,
        voiceKeyboardEnabled = imeEnabled,
        voiceKeyboardSelected = imeSelected,
      )
  }

  fun togglePilotService() {
    if (AirPilotBus.isServiceRunning.value) {
      AirPilotForegroundService.stop(appContext)
    } else {
      AirPilotForegroundService.start(appContext)
    }
  }

  fun toggleDictationMode() {
    val next = !AirPilotBus.isDictationMode.value
    AirPilotBus.setDictationMode(next)
    AirPilotBus.setActionFeedback(if (next) "Dictation mode on" else "Command mode on")
  }

  fun runVoiceTranscript(transcript: String) {
    if (AirPilotBus.isServiceRunning.value) {
      AirPilotBus.emitControlCommand(ServiceControlCommand.SimulateTranscript(transcript))
    } else {
      val prefs = uiState.value.prefs
      val parsed =
        VoiceCommandParser.parse(
          rawTranscript = transcript,
          isDictationMode = AirPilotBus.isDictationMode.value,
          autoPunctuation = prefs.autoPunctuation,
          customShortcuts = prefs.customShortcuts,
        )
      localDispatcher.dispatchVoiceIntent(parsed, transcript)
    }
  }

  fun testGesture(gesture: AirGestureType) {
    if (AirPilotBus.isServiceRunning.value) {
      AirPilotBus.emitControlCommand(ServiceControlCommand.TriggerGesture(gesture))
    } else {
      localDispatcher.executeGesture(gesture, uiState.value.prefs.gestureMappings)
    }
  }

  fun executeQuickAction(action: PilotAction) {
    val ok = localDispatcher.executeAction(action)
    val msg =
      if (ok) "${action.label} executed"
      else "Enable Accessibility Service to run ${action.label} across apps"
    AirPilotBus.setActionFeedback(msg)
  }

  fun updateScratchpadText(text: String) {
    scratchpadFlow.value = text
  }

  private fun applyScratchpadEdit(edit: LocalTypingEdit) {
    scratchpadFlow.update { current ->
      when (edit) {
        is LocalTypingEdit.Append -> {
          when {
            current.isEmpty() -> edit.text
            current.endsWith(" ") || current.endsWith("\n") || edit.text.startsWith("\n") ->
              current + edit.text
            edit.text in listOf(",", ".", "!", "?") -> current + edit.text
            else -> "$current ${edit.text}"
          }
        }
        LocalTypingEdit.BackspaceWord -> {
          val trimmed = current.trimEnd()
          val lastSpace = trimmed.lastIndexOfAny(charArrayOf(' ', '\n'))
          if (lastSpace >= 0) trimmed.substring(0, lastSpace + 1) else ""
        }
        LocalTypingEdit.ClearAll -> ""
        LocalTypingEdit.NewLine -> "$current\n"
        LocalTypingEdit.Submit -> {
          AirPilotBus.setActionFeedback("Submitted: \"$current\"")
          current
        }
      }
    }
  }

  fun setPilotMode(mode: PilotMode, applyPreset: Boolean = true) {
    viewModelScope.launch { prefsRepo.setPilotMode(mode, applyModePreset = applyPreset) }
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { prefsRepo.setThemeMode(mode) }
  }

  fun setVoiceFeedback(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setVoiceFeedback(enabled) }
  }

  fun setHapticFeedback(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setHapticFeedback(enabled) }
  }

  fun setKeepScreenOn(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setKeepScreenOn(enabled) }
  }

  fun setAutoPunctuation(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setAutoPunctuation(enabled) }
  }

  fun setProximityGestureEnabled(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setProximityGestureEnabled(enabled) }
  }

  fun setCameraGestureEnabled(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setCameraGestureEnabled(enabled) }
  }

  fun setBackgroundCameraEnabled(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setBackgroundCameraEnabled(enabled) }
  }

  fun setGestureSensitivity(value: Float) {
    viewModelScope.launch { prefsRepo.setGestureSensitivity(value) }
  }

  fun setGestureCooldown(ms: Long) {
    viewModelScope.launch { prefsRepo.setGestureCooldown(ms) }
  }

  fun updateGestureMapping(gesture: AirGestureType, action: PilotAction) {
    viewModelScope.launch { prefsRepo.updateGestureMapping(gesture, action) }
  }

  fun resetGestureMappings() {
    viewModelScope.launch { prefsRepo.resetGestureMappings(uiState.value.prefs.activeMode) }
  }

  fun addCustomShortcut(phrase: String, actionType: ShortcutActionType, payload: String) {
    val cleanPhrase = phrase.trim()
    val cleanPayload = payload.trim()
    if (cleanPhrase.isEmpty() || cleanPayload.isEmpty()) return
    val newItem =
      VoiceShortcut(
        id = UUID.randomUUID().toString(),
        phrase = cleanPhrase,
        actionType = actionType,
        payload = cleanPayload,
      )
    val updated = uiState.value.prefs.customShortcuts + newItem
    viewModelScope.launch { prefsRepo.saveCustomShortcuts(updated) }
  }

  fun removeCustomShortcut(id: String) {
    val updated = uiState.value.prefs.customShortcuts.filterNot { it.id == id }
    viewModelScope.launch { prefsRepo.saveCustomShortcuts(updated) }
  }

  fun clearHistory() {
    AirPilotBus.clearHistory()
  }

  fun openAccessibilitySettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(intent)
  }

  fun openInputMethodSettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(intent)
  }

  fun showInputMethodPicker(context: Context) {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    imm.showInputMethodPicker()
  }

  private data class PartialCore(
    val prefs: AirPilotPreferences,
    val readiness: SystemReadinessState,
    val running: Boolean,
    val listening: Boolean,
    val dictating: Boolean,
  )

  private data class PartialVoice(
    val partial: String,
    val finalTxt: String,
    val rms: Float,
    val feedback: String,
    val history: List<CommandLogEntry>,
  )

  private data class PartialSensors(
    val pkg: String?,
    val hint: String?,
    val editable: Boolean,
    val gesture: GestureEvent?,
    val telemetry: SensorTelemetryState,
  )
}
