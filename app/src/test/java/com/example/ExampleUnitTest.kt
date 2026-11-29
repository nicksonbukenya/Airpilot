package com.example

import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.data.ShortcutActionType
import com.example.data.VoiceShortcut
import com.example.engine.ParsedVoiceIntent
import com.example.engine.VoiceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun `parses navigation and media voice commands`() {
    val back = VoiceCommandParser.parse("go back", isDictationMode = false, autoPunctuation = true)
    assertEquals(ParsedVoiceIntent.ExecuteAction(PilotAction.GO_BACK, "Going back"), back)

    val scroll = VoiceCommandParser.parse("scroll down", isDictationMode = false, autoPunctuation = true)
    assertEquals(ParsedVoiceIntent.ExecuteAction(PilotAction.SCROLL_DOWN, "Scrolling down"), scroll)

    val next = VoiceCommandParser.parse("next track", isDictationMode = false, autoPunctuation = true)
    assertEquals(ParsedVoiceIntent.ExecuteAction(PilotAction.MEDIA_NEXT, "Next track"), next)
  }

  @Test
  fun `parses inline dictation and dictation mode`() {
    val inline =
      VoiceCommandParser.parse(
        "type hello I am driving and send",
        isDictationMode = false,
        autoPunctuation = true,
      )
    assertTrue(inline is ParsedVoiceIntent.TypeText)
    val typed = inline as ParsedVoiceIntent.TypeText
    assertEquals("Hello I am driving", typed.text)
    assertTrue(typed.submitAfter)

    val continuous =
      VoiceCommandParser.parse(
        "stir the sauce comma then lower heat",
        isDictationMode = true,
        autoPunctuation = true,
      )
    assertEquals(
      ParsedVoiceIntent.TypeText("Stir the sauce, then lower heat", submitAfter = false),
      continuous,
    )

    val exitDictation =
      VoiceCommandParser.parse("stop typing", isDictationMode = true, autoPunctuation = true)
    assertEquals(ParsedVoiceIntent.SetDictationMode(false), exitDictation)
  }

  @Test
  fun `parses cooking timer, tap target, mode switch, and custom shortcuts`() {
    val timer =
      VoiceCommandParser.parse("set timer for 7 minutes", isDictationMode = false, autoPunctuation = true)
    assertEquals(ParsedVoiceIntent.SetTimer(420, "AirPilot Kitchen Timer"), timer)

    val tap =
      VoiceCommandParser.parse("tap skip ad", isDictationMode = false, autoPunctuation = true)
    assertEquals(ParsedVoiceIntent.TapElementByText("skip ad"), tap)

    val mode =
      VoiceCommandParser.parse("cooking mode", isDictationMode = false, autoPunctuation = true)
    assertEquals(ParsedVoiceIntent.SwitchPilotMode(PilotMode.COOKING), mode)

    val shortcuts =
      listOf(
        VoiceShortcut("1", "on my way", ShortcutActionType.TYPE_TEXT, "Be there in 5 minutes.")
      )
    val matched =
      VoiceCommandParser.parse(
        "on my way",
        isDictationMode = false,
        autoPunctuation = true,
        customShortcuts = shortcuts,
      )
    assertTrue(matched is ParsedVoiceIntent.TypeText)
    assertEquals("Be there in 5 minutes.", (matched as ParsedVoiceIntent.TypeText).text)
  }
}
