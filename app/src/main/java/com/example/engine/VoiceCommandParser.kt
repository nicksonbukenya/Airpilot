package com.example.engine

import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.data.ShortcutActionType
import com.example.data.VoiceShortcut

sealed interface ParsedVoiceIntent {
  data class ExecuteAction(val action: PilotAction, val spokenFeedback: String) : ParsedVoiceIntent

  data class TypeText(
    val text: String,
    val submitAfter: Boolean = false,
    val spokenFeedback: String = "Typed",
  ) : ParsedVoiceIntent

  data object BackspaceWord : ParsedVoiceIntent

  data object ClearTextField : ParsedVoiceIntent

  data object InsertNewLine : ParsedVoiceIntent

  data class SetDictationMode(val enabled: Boolean) : ParsedVoiceIntent

  data class TapElementByText(val query: String) : ParsedVoiceIntent

  data class OpenApp(val appQuery: String) : ParsedVoiceIntent

  data class NavigateTo(val destination: String) : ParsedVoiceIntent

  data class WebSearch(val query: String) : ParsedVoiceIntent

  data class SetTimer(val durationSeconds: Int, val label: String) : ParsedVoiceIntent

  data class SwitchPilotMode(val mode: PilotMode) : ParsedVoiceIntent

  data object StopPilot : ParsedVoiceIntent

  data class Unknown(val transcript: String) : ParsedVoiceIntent
}

object VoiceCommandParser {

  fun parse(
    rawTranscript: String,
    isDictationMode: Boolean,
    autoPunctuation: Boolean,
    customShortcuts: List<VoiceShortcut> = emptyList(),
  ): ParsedVoiceIntent {
    val trimmed = rawTranscript.trim()
    if (trimmed.isEmpty()) return ParsedVoiceIntent.Unknown("")
    val lower = trimmed.lowercase().replace(Regex("[.,!?]+$"), "").trim()

    // 1. Check custom user shortcuts first (exact or near match)
    customShortcuts.firstOrNull { it.phrase.trim().lowercase() == lower }?.let { shortcut ->
      return when (shortcut.actionType) {
        ShortcutActionType.TYPE_TEXT ->
          ParsedVoiceIntent.TypeText(
            text = formatDictatedText(shortcut.payload, autoPunctuation),
            spokenFeedback = "Inserted shortcut",
          )
        ShortcutActionType.PERFORM_ACTION -> {
          val action = runCatching { PilotAction.valueOf(shortcut.payload) }.getOrNull()
          if (action != null) {
            ParsedVoiceIntent.ExecuteAction(action, action.label)
          } else {
            ParsedVoiceIntent.Unknown(trimmed)
          }
        }
      }
    }

    // 2. Dictation mode exit & inline editing commands always work
    when (lower) {
      "stop typing",
      "exit typing",
      "stop dictation",
      "exit dictation",
      "command mode",
      "navigation mode" -> return ParsedVoiceIntent.SetDictationMode(false)
      "start typing",
      "dictation mode",
      "typing mode",
      "hands free typing" -> return ParsedVoiceIntent.SetDictationMode(true)
      "backspace",
      "delete word",
      "delete last word",
      "undo typing",
      "scratch that" -> return ParsedVoiceIntent.BackspaceWord
      "clear text",
      "clear all",
      "erase all",
      "delete all" -> return ParsedVoiceIntent.ClearTextField
      "new line",
      "next line",
      "line break" -> return ParsedVoiceIntent.InsertNewLine
      "send",
      "send message",
      "press enter",
      "submit",
      "enter" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.SUBMIT_ENTER, "Sent")
    }

    // 3. If Dictation Mode is active, treat everything else as text to type
    if (isDictationMode) {
      return ParsedVoiceIntent.TypeText(
        text = formatDictatedText(trimmed, autoPunctuation),
        spokenFeedback = "Typed",
      )
    }

    // 4. Explicit inline typing prefixes in Command Mode
    val typePrefixes = listOf("type ", "dictate ", "write ", "input ", "reply ")
    for (prefix in typePrefixes) {
      if (lower.startsWith(prefix) && trimmed.length > prefix.length) {
        val body = trimmed.substring(prefix.length).trim()
        val submit = body.lowercase().endsWith(" and send")
        val cleanBody =
          if (submit) body.dropLast(" and send".length).trim() else body
        return ParsedVoiceIntent.TypeText(
          text = formatDictatedText(cleanBody, autoPunctuation),
          submitAfter = submit,
          spokenFeedback = if (submit) "Typed and sent" else "Typed",
        )
      }
    }

    // 5. Mode switching & Pilot lifecycle
    when (lower) {
      "driving mode",
      "switch to driving",
      "drive mode" -> return ParsedVoiceIntent.SwitchPilotMode(PilotMode.DRIVING)
      "cooking mode",
      "switch to cooking",
      "kitchen mode" -> return ParsedVoiceIntent.SwitchPilotMode(PilotMode.COOKING)
      "universal mode",
      "normal mode" -> return ParsedVoiceIntent.SwitchPilotMode(PilotMode.UNIVERSAL)
      "stop airpilot",
      "stop pilot",
      "stop listening",
      "sleep mode" -> return ParsedVoiceIntent.StopPilot
    }

    // 6. System & Global Navigation
    when (lower) {
      "back",
      "go back",
      "navigate back",
      "previous screen" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.GO_BACK, "Going back")
      "home",
      "go home",
      "home screen" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.GO_HOME, "Going home")
      "recents",
      "recent apps",
      "switch app",
      "switch apps",
      "app switcher" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.OPEN_RECENTS, "Recent apps")
      "notifications",
      "open notifications",
      "show notifications" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.OPEN_NOTIFICATIONS, "Notifications")
      "scroll down",
      "page down",
      "move down",
      "down" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.SCROLL_DOWN, "Scrolling down")
      "scroll up",
      "page up",
      "move up",
      "up" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.SCROLL_UP, "Scrolling up")
      "swipe left",
      "next page",
      "page right" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.SWIPE_LEFT, "Swiping left")
      "swipe right",
      "previous page",
      "page left" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.SWIPE_RIGHT, "Swiping right")
      "tap center",
      "click center" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.TAP_CENTER, "Tapped")
    }

    // 7. Media & Volume
    when (lower) {
      "play",
      "pause",
      "play music",
      "pause music",
      "resume",
      "resume music",
      "stop music" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.MEDIA_PLAY_PAUSE, "Toggled playback")
      "next",
      "next song",
      "next track",
      "skip",
      "skip song",
      "skip track" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.MEDIA_NEXT, "Next track")
      "previous",
      "previous song",
      "previous track",
      "last song" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.MEDIA_PREVIOUS, "Previous track")
      "volume up",
      "louder",
      "turn up volume",
      "increase volume" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.VOLUME_UP, "Volume up")
      "volume down",
      "quieter",
      "lower volume",
      "decrease volume" ->
        return ParsedVoiceIntent.ExecuteAction(PilotAction.VOLUME_DOWN, "Volume down")
    }

    // 8. Click / Tap UI element by visible text
    val tapPrefixes = listOf("tap ", "click ", "press ", "select ", "hit ")
    for (prefix in tapPrefixes) {
      if (lower.startsWith(prefix) && lower.length > prefix.length) {
        val target = trimmed.substring(prefix.length).trim()
        return ParsedVoiceIntent.TapElementByText(target)
      }
    }

    // 9. Kitchen Timer: "set timer for 5 minutes" / "timer 30 seconds"
    parseTimerSeconds(lower)?.let { seconds ->
      return ParsedVoiceIntent.SetTimer(seconds, "AirPilot Kitchen Timer")
    }

    // 10. Maps Navigation: "navigate to <place>" / "directions to <place>"
    val navPrefixes = listOf("navigate to ", "directions to ", "drive to ", "take me to ")
    for (prefix in navPrefixes) {
      if (lower.startsWith(prefix) && lower.length > prefix.length) {
        return ParsedVoiceIntent.NavigateTo(trimmed.substring(prefix.length).trim())
      }
    }

    // 11. Open App: "open <app>" / "launch <app>"
    val openPrefixes = listOf("open ", "launch ", "start ")
    for (prefix in openPrefixes) {
      if (lower.startsWith(prefix) && lower.length > prefix.length) {
        return ParsedVoiceIntent.OpenApp(trimmed.substring(prefix.length).trim())
      }
    }

    // 12. Web Search: "search for <query>" / "search <query>"
    val searchPrefixes = listOf("search for ", "search ", "google ")
    for (prefix in searchPrefixes) {
      if (lower.startsWith(prefix) && lower.length > prefix.length) {
        return ParsedVoiceIntent.WebSearch(trimmed.substring(prefix.length).trim())
      }
    }

    return ParsedVoiceIntent.Unknown(trimmed)
  }

  fun formatDictatedText(text: String, autoPunctuation: Boolean): String {
    var result =
      text
        .replace(Regex("\\s+comma\\b", RegexOption.IGNORE_CASE), ",")
        .replace(Regex("\\s+period\\b", RegexOption.IGNORE_CASE), ".")
        .replace(Regex("\\s+question mark\\b", RegexOption.IGNORE_CASE), "?")
        .replace(Regex("\\s+exclamation mark\\b", RegexOption.IGNORE_CASE), "!")
        .trim()

    if (result.isEmpty()) return result
    if (autoPunctuation) {
      result = result.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
    return result
  }

  fun parseTimerSeconds(lower: String): Int? {
    val regex =
      Regex(
        "(?:set\\s+(?:a\\s+)?)?timer\\s+(?:for\\s+)?(\\d+)\\s*(second|seconds|sec|minute|minutes|min|hour|hours|hr)s?"
      )
    val match = regex.find(lower) ?: return null
    val amount = match.groupValues[1].toIntOrNull() ?: return null
    val unit = match.groupValues[2]
    val multiplier =
      when {
        unit.startsWith("sec") -> 1
        unit.startsWith("min") -> 60
        unit.startsWith("hour") || unit.startsWith("hr") -> 3600
        else -> 60
      }
    return (amount * multiplier).coerceIn(1, 86400)
  }
}
