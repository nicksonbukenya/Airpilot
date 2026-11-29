package com.example.engine

import com.example.data.AirGestureType
import com.example.data.CommandLogEntry
import com.example.data.CommandSource
import com.example.data.CustomAirGesture
import com.example.data.GestureEvent
import com.example.data.MotionSample
import com.example.data.PilotAction
import com.example.data.ProximityPulseToken
import com.example.data.SensorTelemetryState
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed interface ServiceControlCommand {
  data object StartPilot : ServiceControlCommand
  data object StopPilot : ServiceControlCommand
  data object ToggleListening : ServiceControlCommand
  data class SpeakFeedback(val text: String) : ServiceControlCommand
  data class SimulateTranscript(val transcript: String) : ServiceControlCommand
  data class TriggerGesture(val gesture: AirGestureType) : ServiceControlCommand
  data class TriggerCustomGesture(val customGesture: CustomAirGesture) : ServiceControlCommand
}

object AirPilotBus {
  private val logIdCounter = AtomicLong(1L)

  private val _isAccessibilityConnected = MutableStateFlow(false)
  val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

  private val _isImeActive = MutableStateFlow(false)
  val isImeActive: StateFlow<Boolean> = _isImeActive.asStateFlow()

  private val _isServiceRunning = MutableStateFlow(false)
  val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

  private val _isVoiceListening = MutableStateFlow(false)
  val isVoiceListening: StateFlow<Boolean> = _isVoiceListening.asStateFlow()

  private val _isDictationMode = MutableStateFlow(false)
  val isDictationMode: StateFlow<Boolean> = _isDictationMode.asStateFlow()

  private val _partialTranscript = MutableStateFlow("")
  val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

  private val _lastRecognizedText = MutableStateFlow("")
  val lastRecognizedText: StateFlow<String> = _lastRecognizedText.asStateFlow()

  private val _micRmsDb = MutableStateFlow(0f)
  val micRmsDb: StateFlow<Float> = _micRmsDb.asStateFlow()

  private val _focusedFieldPackage = MutableStateFlow<String?>(null)
  val focusedFieldPackage: StateFlow<String?> = _focusedFieldPackage.asStateFlow()

  private val _focusedFieldHint = MutableStateFlow<String?>(null)
  val focusedFieldHint: StateFlow<String?> = _focusedFieldHint.asStateFlow()

  private val _hasFocusedEditable = MutableStateFlow(false)
  val hasFocusedEditable: StateFlow<Boolean> = _hasFocusedEditable.asStateFlow()

  private val _lastDetectedGesture = MutableStateFlow<GestureEvent?>(null)
  val lastDetectedGesture: StateFlow<GestureEvent?> = _lastDetectedGesture.asStateFlow()

  private val _sensorTelemetry = MutableStateFlow(SensorTelemetryState())
  val sensorTelemetry: StateFlow<SensorTelemetryState> = _sensorTelemetry.asStateFlow()

  private val _lastActionFeedback = MutableStateFlow("Ready for hands-free control")
  val lastActionFeedback: StateFlow<String> = _lastActionFeedback.asStateFlow()

  private val _commandHistory = MutableStateFlow<List<CommandLogEntry>>(emptyList())
  val commandHistory: StateFlow<List<CommandLogEntry>> = _commandHistory.asStateFlow()

  private val _isNetworkOnline = MutableStateFlow(true)
  val isNetworkOnline: StateFlow<Boolean> = _isNetworkOnline.asStateFlow()

  private val _isRecordingCustomGesture = MutableStateFlow(false)
  val isRecordingCustomGesture: StateFlow<Boolean> = _isRecordingCustomGesture.asStateFlow()

  private val _recordedMotionSamples = MutableStateFlow<List<MotionSample>>(emptyList())
  val recordedMotionSamples: StateFlow<List<MotionSample>> = _recordedMotionSamples.asStateFlow()

  private val _recordedProximityTokens = MutableStateFlow<List<ProximityPulseToken>>(emptyList())
  val recordedProximityTokens: StateFlow<List<ProximityPulseToken>> =
    _recordedProximityTokens.asStateFlow()

  private val _controlCommands = MutableSharedFlow<ServiceControlCommand>(extraBufferCapacity = 16)
  val controlCommands: SharedFlow<ServiceControlCommand> = _controlCommands.asSharedFlow()

  fun setAccessibilityConnected(connected: Boolean) {
    _isAccessibilityConnected.value = connected
  }

  fun setImeActive(active: Boolean) {
    _isImeActive.value = active
  }

  fun setServiceRunning(running: Boolean) {
    _isServiceRunning.value = running
    if (!running) {
      _isVoiceListening.value = false
      _micRmsDb.value = 0f
      _partialTranscript.value = ""
    }
  }

  fun setVoiceListening(listening: Boolean) {
    _isVoiceListening.value = listening
    if (!listening) {
      _micRmsDb.value = 0f
    }
  }

  fun setDictationMode(enabled: Boolean) {
    _isDictationMode.value = enabled
  }

  fun updatePartialTranscript(text: String) {
    _partialTranscript.value = text
  }

  fun updateFinalTranscript(text: String) {
    _lastRecognizedText.value = text
    _partialTranscript.value = ""
  }

  fun updateMicRmsDb(db: Float) {
    _micRmsDb.value = db.coerceIn(0f, 12f)
  }

  fun updateFocusedField(packageName: String?, hint: String?, isEditable: Boolean) {
    _focusedFieldPackage.value = packageName
    _focusedFieldHint.value = hint
    _hasFocusedEditable.value = isEditable
  }

  fun recordGestureEvent(gesture: AirGestureType, action: PilotAction, confidence: Float) {
    _lastDetectedGesture.value =
      GestureEvent(
        gesture = gesture,
        action = action,
        confidence = confidence,
        timestampMs = System.currentTimeMillis(),
      )
  }

  fun updateSensorTelemetry(transform: (SensorTelemetryState) -> SensorTelemetryState) {
    _sensorTelemetry.update(transform)
  }

  fun setActionFeedback(message: String) {
    _lastActionFeedback.value = message
  }

  fun appendLog(
    source: CommandSource,
    trigger: String,
    outcome: String,
    succeeded: Boolean = true,
  ) {
    val entry =
      CommandLogEntry(
        id = logIdCounter.getAndIncrement(),
        timestampMs = System.currentTimeMillis(),
        source = source,
        trigger = trigger,
        outcome = outcome,
        succeeded = succeeded,
      )
    _commandHistory.update { list -> (listOf(entry) + list).take(30) }
  }

  fun clearHistory() {
    _commandHistory.value = emptyList()
  }

  fun setNetworkOnline(online: Boolean) {
    _isNetworkOnline.value = online
  }

  fun startCustomGestureRecording() {
    _recordedMotionSamples.value = emptyList()
    _recordedProximityTokens.value = emptyList()
    _isRecordingCustomGesture.value = true
  }

  fun stopCustomGestureRecording() {
    _isRecordingCustomGesture.value = false
  }

  fun appendRecordedMotionSample(sample: MotionSample) {
    if (!_isRecordingCustomGesture.value) return
    _recordedMotionSamples.update { (it + sample).takeLast(48) }
  }

  fun appendRecordedProximityToken(token: ProximityPulseToken) {
    if (!_isRecordingCustomGesture.value) return
    _recordedProximityTokens.update { (it + token).take(4) }
  }

  fun emitControlCommand(command: ServiceControlCommand) {
    _controlCommands.tryEmit(command)
  }
}
