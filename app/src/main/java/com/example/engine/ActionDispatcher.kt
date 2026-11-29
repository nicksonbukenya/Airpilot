package com.example.engine

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.view.KeyEvent
import com.example.data.AirGestureType
import com.example.data.CommandSource
import com.example.data.CustomAirGesture
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.service.AirPilotAccessibilityService
import com.example.service.AirPilotVoiceImeService

sealed interface LocalTypingEdit {
  data class Append(val text: String) : LocalTypingEdit
  data object BackspaceWord : LocalTypingEdit
  data object ClearAll : LocalTypingEdit
  data object NewLine : LocalTypingEdit
  data object Submit : LocalTypingEdit
}

class ActionDispatcher(private val context: Context) {

  var onModeChanged: ((PilotMode) -> Unit)? = null
  var onStopPilot: (() -> Unit)? = null
  var onToggleListening: (() -> Unit)? = null
  var onSpeak: ((String) -> Unit)? = null
  var onLocalTypingFallback: ((LocalTypingEdit) -> Unit)? = null

  var hapticEnabled: Boolean = true
  var voiceFeedbackEnabled: Boolean = true

  fun executeGesture(gesture: AirGestureType, mappings: Map<AirGestureType, PilotAction>) {
    val action = mappings[gesture] ?: return
    val ok = executeAction(action)
    AirPilotBus.recordGestureEvent(gesture, action, confidence = 0.92f)
    val outcome =
      if (ok) {
        "${action.label} executed"
      } else {
        "${action.label} (enable Accessibility for global control)"
      }
    AirPilotBus.setActionFeedback(outcome)
    AirPilotBus.appendLog(
      source = CommandSource.GESTURE,
      trigger = gesture.title,
      outcome = outcome,
      succeeded = ok,
    )
    if (ok) {
      vibratePulse()
      if (voiceFeedbackEnabled && action != PilotAction.TOGGLE_VOICE_LISTENING) {
        onSpeak?.invoke(action.label)
      }
    }
  }

  fun executeCustomGesture(custom: CustomAirGesture) {
    val ok = executeAction(custom.action, custom.actionPayload)
    val outcome =
      if (ok) "${custom.name} → ${custom.action.label}"
      else "${custom.name}: enable Accessibility for global control"
    AirPilotBus.setActionFeedback(outcome)
    AirPilotBus.appendLog(
      source = CommandSource.GESTURE,
      trigger = "Custom: ${custom.name} (${custom.motionTokens})",
      outcome = outcome,
      succeeded = ok,
    )
    if (ok) {
      vibratePulse()
      if (voiceFeedbackEnabled && custom.action != PilotAction.TOGGLE_VOICE_LISTENING) {
        onSpeak?.invoke(custom.action.label)
      }
    }
  }

  fun dispatchVoiceIntent(intent: ParsedVoiceIntent, rawTranscript: String) {
    when (intent) {
      is ParsedVoiceIntent.ExecuteAction -> {
        val ok = executeAction(intent.action)
        val outcome =
          if (ok) intent.spokenFeedback else "Enable Accessibility for ${intent.action.label}"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, outcome, ok)
        if (ok) {
          vibratePulse()
          if (voiceFeedbackEnabled) onSpeak?.invoke(intent.spokenFeedback)
        }
      }
      is ParsedVoiceIntent.TypeText -> {
        val ok = typeTextInActiveApp(intent.text, intent.submitAfter)
        val outcome =
          if (ok) {
            "Typed: \"${intent.text}\""
          } else {
            "Focus a text field or open Voice & Type pad"
          }
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.DICTATION, rawTranscript, outcome, ok)
        if (ok) {
          vibratePulse()
          if (voiceFeedbackEnabled && intent.submitAfter) onSpeak?.invoke("Sent")
        }
      }
      is ParsedVoiceIntent.BackspaceWord -> {
        val ok = deleteLastWordInActiveApp()
        val outcome = if (ok) "Deleted last word" else "No active text field"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.DICTATION, rawTranscript, outcome, ok)
        if (ok) vibratePulse()
      }
      is ParsedVoiceIntent.ClearTextField -> {
        val ok = clearTextInActiveApp()
        val outcome = if (ok) "Cleared text field" else "No active text field"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.DICTATION, rawTranscript, outcome, ok)
        if (ok) vibratePulse()
      }
      is ParsedVoiceIntent.InsertNewLine -> {
        val ok = typeTextInActiveApp("\n", submitAfter = false)
        val outcome = if (ok) "Inserted new line" else "No active text field"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.DICTATION, rawTranscript, outcome, ok)
      }
      is ParsedVoiceIntent.SetDictationMode -> {
        AirPilotBus.setDictationMode(intent.enabled)
        val msg = if (intent.enabled) "Dictation mode on" else "Command mode on"
        AirPilotBus.setActionFeedback(msg)
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, msg, true)
        vibratePulse()
        if (voiceFeedbackEnabled) onSpeak?.invoke(msg)
      }
      is ParsedVoiceIntent.TapElementByText -> {
        val a11y = AirPilotAccessibilityService.instance
        val ok = a11y?.findAndClickByText(intent.query) == true
        val outcome =
          if (ok) "Tapped \"${intent.query}\""
          else if (a11y == null) "Enable Accessibility to tap UI items"
          else "Could not find \"${intent.query}\" on screen"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, outcome, ok)
        if (ok) {
          vibratePulse()
          if (voiceFeedbackEnabled) onSpeak?.invoke("Tapped ${intent.query}")
        }
      }
      is ParsedVoiceIntent.SetTimer -> {
        val ok = launchTimer(intent.durationSeconds, intent.label)
        val mins = intent.durationSeconds / 60
        val secs = intent.durationSeconds % 60
        val readable =
          if (mins > 0 && secs == 0) "$mins min"
          else if (mins > 0) "${mins}m ${secs}s"
          else "$secs sec"
        val outcome = if (ok) "Set timer for $readable" else "No timer app found"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, outcome, ok)
        if (ok && voiceFeedbackEnabled) onSpeak?.invoke("Timer set for $readable")
      }
      is ParsedVoiceIntent.NavigateTo -> {
        val ok = launchNavigation(intent.destination)
        val outcome =
          if (ok) "Navigating to ${intent.destination}" else "No maps app available"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, outcome, ok)
        if (ok && voiceFeedbackEnabled) onSpeak?.invoke("Navigating to ${intent.destination}")
      }
      is ParsedVoiceIntent.OpenApp -> {
        val ok = openAppByName(intent.appQuery)
        val outcome =
          if (ok) "Opened ${intent.appQuery}" else "App \"${intent.appQuery}\" not found"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, outcome, ok)
        if (ok && voiceFeedbackEnabled) onSpeak?.invoke("Opening ${intent.appQuery}")
      }
      is ParsedVoiceIntent.WebSearch -> {
        val ok = launchWebSearch(intent.query)
        val outcome = if (ok) "Searched \"${intent.query}\"" else "No browser available"
        AirPilotBus.setActionFeedback(outcome)
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, outcome, ok)
      }
      is ParsedVoiceIntent.SwitchPilotMode -> {
        onModeChanged?.invoke(intent.mode)
        val msg = "Switched to ${intent.mode.label} mode"
        AirPilotBus.setActionFeedback(msg)
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, msg, true)
        vibratePulse()
        if (voiceFeedbackEnabled) onSpeak?.invoke(msg)
      }
      is ParsedVoiceIntent.StopPilot -> {
        AirPilotBus.setActionFeedback("AirPilot paused")
        AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, "Paused AirPilot", true)
        onStopPilot?.invoke()
      }
      is ParsedVoiceIntent.Unknown -> {
        if (intent.transcript.isNotBlank()) {
          val msg = "Unrecognized: \"${intent.transcript}\""
          AirPilotBus.setActionFeedback(msg)
          AirPilotBus.appendLog(CommandSource.VOICE, rawTranscript, "No matching command", false)
        }
      }
    }
  }

  fun executeAction(action: PilotAction, payload: String = ""): Boolean {
    val a11y = AirPilotAccessibilityService.instance
    return when (action) {
      PilotAction.SCROLL_DOWN ->
        a11y?.performDirectionalSwipe(AirPilotAccessibilityService.SwipeDirection.SCROLL_DOWN) == true
      PilotAction.SCROLL_UP ->
        a11y?.performDirectionalSwipe(AirPilotAccessibilityService.SwipeDirection.SCROLL_UP) == true
      PilotAction.SWIPE_LEFT ->
        a11y?.performDirectionalSwipe(AirPilotAccessibilityService.SwipeDirection.SWIPE_LEFT) == true
      PilotAction.SWIPE_RIGHT ->
        a11y?.performDirectionalSwipe(AirPilotAccessibilityService.SwipeDirection.SWIPE_RIGHT) == true
      PilotAction.TAP_CENTER -> a11y?.performTapCenter() == true
      PilotAction.GO_BACK ->
        a11y?.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_BACK) == true
      PilotAction.GO_HOME ->
        a11y?.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_HOME) == true
      PilotAction.OPEN_RECENTS ->
        a11y?.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_RECENTS) == true
      PilotAction.OPEN_NOTIFICATIONS ->
        a11y?.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) == true
      PilotAction.OPEN_QUICK_SETTINGS ->
        a11y?.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS) == true
      PilotAction.TAKE_SCREENSHOT ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          a11y?.performGlobalNavigation(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) == true
        } else {
          false
        }
      PilotAction.MEDIA_PLAY_PAUSE -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
      PilotAction.MEDIA_NEXT -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
      PilotAction.MEDIA_PREVIOUS -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
      PilotAction.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE)
      PilotAction.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER)
      PilotAction.TOGGLE_MUTE -> adjustVolume(AudioManager.ADJUST_TOGGLE_MUTE)
      PilotAction.TOGGLE_VOICE_LISTENING -> {
        onToggleListening?.invoke()
        true
      }
      PilotAction.TOGGLE_DICTATION_MODE -> {
        val next = !AirPilotBus.isDictationMode.value
        AirPilotBus.setDictationMode(next)
        true
      }
      PilotAction.SUBMIT_ENTER -> submitActiveInput()
      PilotAction.SET_FIVE_MIN_TIMER -> {
        val mins = payload.trim().toIntOrNull()?.coerceIn(1, 180) ?: 5
        launchTimer(mins * 60, "AirPilot Custom Timer")
      }
      PilotAction.LAUNCH_MAPS -> launchNavigation(payload.ifBlank { "" })
      PilotAction.TYPE_QUICK_PHRASE -> {
        val text = payload.ifBlank { "On my way!" }
        typeTextInActiveApp(text, submitAfter = false)
      }
    }
  }

  private fun typeTextInActiveApp(text: String, submitAfter: Boolean): Boolean {
    val ime = AirPilotVoiceImeService.instance
    if (ime != null && ime.currentInputConnection != null) {
      val committed = ime.commitVoiceText(text)
      if (submitAfter && committed) ime.performEnterOrSend()
      if (committed) return true
    }
    val a11y = AirPilotAccessibilityService.instance
    if (a11y != null && a11y.injectText(text, append = true)) {
      if (submitAfter) a11y.submitFocusedInput()
      return true
    }
    val local = onLocalTypingFallback
    if (local != null) {
      local.invoke(LocalTypingEdit.Append(text))
      if (submitAfter) local.invoke(LocalTypingEdit.Submit)
      return true
    }
    return false
  }

  private fun deleteLastWordInActiveApp(): Boolean {
    val ime = AirPilotVoiceImeService.instance
    if (ime != null && ime.currentInputConnection != null && ime.deleteLastWord()) return true
    val a11y = AirPilotAccessibilityService.instance
    if (a11y != null && a11y.deleteLastWord()) return true
    val local = onLocalTypingFallback ?: return false
    local.invoke(LocalTypingEdit.BackspaceWord)
    return true
  }

  private fun clearTextInActiveApp(): Boolean {
    val ime = AirPilotVoiceImeService.instance
    if (ime != null && ime.currentInputConnection != null && ime.clearAll()) return true
    val a11y = AirPilotAccessibilityService.instance
    if (a11y != null && a11y.clearFocusedText()) return true
    val local = onLocalTypingFallback ?: return false
    local.invoke(LocalTypingEdit.ClearAll)
    return true
  }

  private fun submitActiveInput(): Boolean {
    val ime = AirPilotVoiceImeService.instance
    if (ime != null && ime.currentInputConnection != null && ime.performEnterOrSend()) return true
    val a11y = AirPilotAccessibilityService.instance
    if (a11y != null && a11y.submitFocusedInput()) return true
    val local = onLocalTypingFallback ?: return false
    local.invoke(LocalTypingEdit.Submit)
    return true
  }

  private fun sendMediaKey(keyCode: Int): Boolean {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
    audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    return true
  }

  private fun adjustVolume(direction: Int): Boolean {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    audioManager.adjustStreamVolume(
      AudioManager.STREAM_MUSIC,
      direction,
      AudioManager.FLAG_SHOW_UI,
    )
    return true
  }

  private fun launchTimer(seconds: Int, label: String): Boolean {
    val intent =
      Intent(AlarmClock.ACTION_SET_TIMER).apply {
        putExtra(AlarmClock.EXTRA_LENGTH, seconds)
        putExtra(AlarmClock.EXTRA_MESSAGE, label)
        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    return startSafeIntent(intent)
  }

  private fun launchNavigation(destination: String): Boolean {
    val uri = Uri.parse("google.navigation:q=${Uri.encode(destination)}")
    val mapIntent =
      Intent(Intent.ACTION_VIEW, uri).apply {
        setPackage("com.google.android.apps.maps")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    if (startSafeIntent(mapIntent)) return true

    val geoFallback =
      Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(destination)}")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    return startSafeIntent(geoFallback)
  }

  private fun launchWebSearch(query: String): Boolean {
    val url = "https://www.google.com/search?q=${Uri.encode(query)}"
    val intent =
      Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    return startSafeIntent(intent)
  }

  private fun openAppByName(rawName: String): Boolean {
    val name = rawName.trim().lowercase()
    val knownPackages =
      mapOf(
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "spotify" to "com.spotify.music",
        "youtube" to "com.google.android.youtube",
        "whatsapp" to "com.whatsapp",
        "messages" to "com.google.android.apps.messaging",
        "chrome" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "gmail" to "com.google.android.gm",
        "clock" to "com.google.android.deskclock",
      )

    val pkg = knownPackages[name]
    if (pkg != null) {
      val launch = context.packageManager.getLaunchIntentForPackage(pkg)
      if (launch != null) {
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startSafeIntent(launch)
      }
    }

    val intent =
      when (name) {
        "phone",
        "dialer" -> Intent(Intent.ACTION_DIAL)
        "music" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
        "browser",
        "internet" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
        "maps",
        "navigation" -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))
        else -> null
      }?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    return intent != null && startSafeIntent(intent)
  }

  private fun startSafeIntent(intent: Intent): Boolean {
    return runCatching {
        context.startActivity(intent)
        true
      }
      .getOrDefault(false)
  }

  private fun vibratePulse() {
    if (!hapticEnabled) return
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vm.defaultVibrator.vibrate(
          VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE)
        )
      } else {
        @Suppress("DEPRECATION")
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          vibrator.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
          @Suppress("DEPRECATION") vibrator.vibrate(45L)
        }
      }
    }
  }
}
