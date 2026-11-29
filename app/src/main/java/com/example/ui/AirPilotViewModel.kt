package com.example.ui

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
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
import com.example.data.CustomAirGesture
import com.example.data.CustomGestureTriggerKind
import com.example.data.GestureDefaults
import com.example.data.GestureEvent
import com.example.data.MotionSample
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.data.PreferencesRepository
import com.example.data.ProximityPulseToken
import com.example.data.SensorTelemetryState
import com.example.data.ShortcutActionType
import com.example.data.ThemeMode
import com.example.data.VoiceShortcut
import com.example.data.local.AirPilotDatabase
import com.example.data.local.GestureMappingRepository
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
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
  val builtInMappings: Map<AirGestureType, PilotAction> = GestureDefaults.defaultMappings(),
  val customGestures: List<CustomAirGesture> = emptyList(),
  val readiness: SystemReadinessState = SystemReadinessState(),
  val isNetworkOnline: Boolean = true,
  val isServiceRunning: Boolean = false,
  val isVoiceListening: Boolean = false,
  val isDictationMode: Boolean = false,
  val isRecordingCustomGesture: Boolean = false,
  val recordedMotionSamples: List<MotionSample> = emptyList(),
  val recordedProximityTokens: List<ProximityPulseToken> = emptyList(),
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

@OptIn(ExperimentalCoroutinesApi::class)
class AirPilotViewModel(application: Application) : AndroidViewModel(application) {

  private val appContext = application.applicationContext
  private val prefsRepo = PreferencesRepository(appContext)
  private val gestureRepo =
    GestureMappingRepository(AirPilotDatabase.getInstance(appContext).gestureMappingDao())
  private val readinessFlow = MutableStateFlow(SystemReadinessState())
  private val scratchpadFlow = MutableStateFlow("")

  private val localDispatcher = ActionDispatcher(appContext)
  val inAppGestureEngine: AirGestureEngine
  private var connectivityCallback: ConnectivityManager.NetworkCallback? = null

  val uiState: StateFlow<AirPilotUiState>

  init {
    viewModelScope.launch { gestureRepo.ensureSeeded() }
    registerNetworkObserver()

    inAppGestureEngine =
      AirGestureEngine(
        context = appContext,
        onGestureDetected = { gesture ->
          val current = uiState.value
          if (AirPilotBus.isServiceRunning.value) {
            if (!current.prefs.backgroundCameraEnabled) {
              AirPilotBus.emitControlCommand(ServiceControlCommand.TriggerGesture(gesture))
            }
          } else {
            localDispatcher.executeGesture(gesture, current.builtInMappings)
          }
        },
        onCustomGestureDetected = { custom ->
          val current = uiState.value
          if (AirPilotBus.isServiceRunning.value) {
            if (!current.prefs.backgroundCameraEnabled) {
              AirPilotBus.emitControlCommand(ServiceControlCommand.TriggerCustomGesture(custom))
            }
          } else {
            localDispatcher.executeCustomGesture(custom)
            viewModelScope.launch { gestureRepo.incrementTriggerCount(custom.id) }
          }
        },
      )

    localDispatcher.onLocalTypingFallback = { edit -> applyScratchpadEdit(edit) }
    localDispatcher.onModeChanged = { mode -> setPilotMode(mode, applyPreset = false) }

    val builtInRoomFlow =
      prefsRepo.preferencesFlow
        .map { it.activeMode }
        .flatMapLatest { mode -> gestureRepo.observeBuiltInMappings(mode) }

    val coreFlow =
      combine(
        prefsRepo.preferencesFlow,
        builtInRoomFlow,
        gestureRepo.customGesturesFlow,
        readinessFlow,
        AirPilotBus.isNetworkOnline,
      ) { prefs, builtInMap, customList, readiness, online ->
        PartialCore(prefs, builtInMap, customList, readiness, online)
      }

    val runtimeFlow =
      combine(
        AirPilotBus.isServiceRunning,
        AirPilotBus.isVoiceListening,
        AirPilotBus.isDictationMode,
        AirPilotBus.isRecordingCustomGesture,
        AirPilotBus.recordedMotionSamples,
      ) { running, listening, dictating, recording, recordedSamples ->
        PartialRuntime(running, listening, dictating, recording, recordedSamples)
      }

    val voiceFlow =
      combine(
        AirPilotBus.partialTranscript,
        AirPilotBus.lastRecognizedText,
        AirPilotBus.micRmsDb,
        AirPilotBus.lastActionFeedback,
        AirPilotBus.commandHistory,
      ) { partial, finalTxt, rms, feedback, history ->
        PartialVoice(partial, finalTxt, rms, feedback, history)
      }

    val sensorsFlow =
      combine(
        AirPilotBus.focusedFieldPackage,
        AirPilotBus.focusedFieldHint,
        AirPilotBus.hasFocusedEditable,
        AirPilotBus.lastDetectedGesture,
        AirPilotBus.sensorTelemetry,
      ) { pkg, hint, editable, gesture, telemetry ->
        PartialSensors(pkg, hint, editable, gesture, telemetry)
      }

    uiState =
      combine(
          coreFlow,
          runtimeFlow,
          voiceFlow,
          sensorsFlow,
          combine(scratchpadFlow, AirPilotBus.recordedProximityTokens) { scratch, proxTokens ->
            scratch to proxTokens
          },
        ) { core, runtime, voice, sensors, (scratchpad, proxTokens) ->
          inAppGestureEngine.activeMode = core.prefs.activeMode
          inAppGestureEngine.customGestures = core.customList
          inAppGestureEngine.sensitivity = core.prefs.gestureSensitivity
          inAppGestureEngine.cooldownMs = core.prefs.gestureCooldownMs
          inAppGestureEngine.proximityEnabled = core.prefs.proximityGestureEnabled
          localDispatcher.hapticEnabled = core.prefs.hapticFeedbackEnabled
          localDispatcher.voiceFeedbackEnabled = core.prefs.voiceFeedbackEnabled

          AirPilotUiState(
            prefs = core.prefs.copy(gestureMappings = core.builtInMap),
            builtInMappings = core.builtInMap,
            customGestures = core.customList,
            readiness = core.readiness,
            isNetworkOnline = core.online,
            isServiceRunning = runtime.running,
            isVoiceListening = runtime.listening,
            isDictationMode = runtime.dictating,
            isRecordingCustomGesture = runtime.recording,
            recordedMotionSamples = runtime.recordedSamples,
            recordedProximityTokens = proxTokens,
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

  override fun onCleared() {
    super.onCleared()
    connectivityCallback?.let { cb ->
      val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
      runCatching { cm.unregisterNetworkCallback(cb) }
    }
  }

  private fun registerNetworkObserver() {
    val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val active = cm.activeNetwork
    val caps = active?.let { cm.getNetworkCapabilities(it) }
    AirPilotBus.setNetworkOnline(
      caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    )

    val callback =
      object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          AirPilotBus.setNetworkOnline(true)
        }

        override fun onLost(network: Network) {
          val remaining = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
          AirPilotBus.setNetworkOnline(
            remaining?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
          )
        }
      }
    connectivityCallback = callback
    runCatching { cm.registerDefaultNetworkCallback(callback) }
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
      localDispatcher.executeGesture(gesture, uiState.value.builtInMappings)
    }
  }

  fun testCustomGesture(custom: CustomAirGesture) {
    if (AirPilotBus.isServiceRunning.value) {
      AirPilotBus.emitControlCommand(ServiceControlCommand.TriggerCustomGesture(custom))
    } else {
      localDispatcher.executeCustomGesture(custom)
      viewModelScope.launch { gestureRepo.incrementTriggerCount(custom.id) }
    }
  }

  fun startCustomGestureRecording() {
    AirPilotBus.startCustomGestureRecording()
  }

  fun stopCustomGestureRecording() {
    AirPilotBus.stopCustomGestureRecording()
  }

  fun saveCustomGesture(
    name: String,
    modeScope: String,
    triggerKind: CustomGestureTriggerKind,
    patternSignature: String,
    motionTokens: String,
    action: PilotAction,
    actionPayload: String,
    sensitivityOverride: Float,
  ) {
    if (name.isBlank() || patternSignature.isBlank()) return
    val item =
      CustomAirGesture(
        id = UUID.randomUUID().toString(),
        name = name.trim(),
        modeScope = modeScope,
        triggerKind = triggerKind,
        patternSignature = patternSignature,
        motionTokens = motionTokens,
        action = action,
        actionPayload = actionPayload.trim(),
        sensitivityOverride = sensitivityOverride.coerceIn(0.2f, 1.0f),
        isEnabled = true,
        triggerCount = 0,
        createdAt = System.currentTimeMillis(),
      )
    viewModelScope.launch {
      gestureRepo.saveCustomGesture(item)
      AirPilotBus.setActionFeedback("Saved custom gesture: ${item.name}")
    }
  }

  fun toggleCustomGestureEnabled(id: String, enabled: Boolean) {
    viewModelScope.launch { gestureRepo.setCustomGestureEnabled(id, enabled) }
  }

  fun deleteCustomGesture(id: String) {
    viewModelScope.launch { gestureRepo.deleteCustomGesture(id) }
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

  fun setPilotMode(mode: PilotMode, applyPreset: Boolean = false) {
    viewModelScope.launch {
      prefsRepo.setPilotMode(mode, applyModePreset = false)
      if (applyPreset) {
        gestureRepo.ensureSeeded()
      }
    }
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
    val activeMode = uiState.value.prefs.activeMode
    viewModelScope.launch { gestureRepo.updateBuiltInMapping(activeMode, gesture, action) }
  }

  fun resetGestureMappings() {
    val activeMode = uiState.value.prefs.activeMode
    viewModelScope.launch { gestureRepo.resetBuiltInMappingsForMode(activeMode) }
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
    val builtInMap: Map<AirGestureType, PilotAction>,
    val customList: List<CustomAirGesture>,
    val readiness: SystemReadinessState,
    val online: Boolean,
  )

  private data class PartialRuntime(
    val running: Boolean,
    val listening: Boolean,
    val dictating: Boolean,
    val recording: Boolean,
    val recordedSamples: List<MotionSample>,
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
