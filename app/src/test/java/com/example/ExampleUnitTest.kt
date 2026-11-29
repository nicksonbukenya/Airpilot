package com.example

import com.example.data.CustomAirGesture
import com.example.data.CustomGestureTriggerKind
import com.example.data.MotionDirectionToken
import com.example.data.MotionSample
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.data.ProximityPulseToken
import com.example.data.ShortcutActionType
import com.example.data.VoiceShortcut
import com.example.engine.CustomGestureMatcher
import com.example.engine.ParsedVoiceIntent
import com.example.engine.VoiceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

  @Test
  fun `matches custom camera trajectory offline and respects mode scope`() {
    val downRightSig =
      CustomGestureMatcher.encodeDirectionTokens(
        listOf(MotionDirectionToken.DOWN, MotionDirectionToken.RIGHT)
      )
    val customRule =
      CustomAirGesture(
        id = "c1",
        name = "Cook Timer Hook",
        modeScope = PilotMode.COOKING.name,
        triggerKind = CustomGestureTriggerKind.CAMERA_TRAJECTORY,
        patternSignature = downRightSig,
        motionTokens = "↓ Down • → Right",
        action = PilotAction.SET_FIVE_MIN_TIMER,
        actionPayload = "5",
        sensitivityOverride = 0.7f,
        isEnabled = true,
        triggerCount = 0,
        createdAt = 1L,
      )

    val liveMotion =
      listOf(
        MotionSample(0.02f, 0.25f),
        MotionSample(0.01f, 0.30f),
        MotionSample(0.03f, 0.28f),
        MotionSample(0.24f, 0.02f),
        MotionSample(0.28f, -0.01f),
        MotionSample(0.26f, 0.01f),
      )

    val matchedCooking =
      CustomGestureMatcher.matchCameraTrajectory(liveMotion, listOf(customRule), PilotMode.COOKING)
    assertEquals("c1", matchedCooking?.id)

    val ignoredInDriving =
      CustomGestureMatcher.matchCameraTrajectory(liveMotion, listOf(customRule), PilotMode.DRIVING)
    assertNull(ignoredInDriving)
  }

  @Test
  fun `matches custom proximity rhythm patterns offline`() {
    val tripleWave =
      CustomAirGesture(
        id = "p1",
        name = "Triple Wave Home",
        modeScope = "ALL",
        triggerKind = CustomGestureTriggerKind.PROXIMITY_RHYTHM,
        patternSignature = "W-W-W",
        motionTokens = "Wave • Wave • Wave",
        action = PilotAction.GO_HOME,
        actionPayload = "",
        sensitivityOverride = 0.7f,
        isEnabled = true,
        triggerCount = 0,
        createdAt = 1L,
      )

    val matched =
      CustomGestureMatcher.matchProximityRhythm(
        listOf(ProximityPulseToken.WAVE, ProximityPulseToken.WAVE, ProximityPulseToken.WAVE),
        listOf(tripleWave),
        PilotMode.UNIVERSAL,
      )
    assertEquals("p1", matched?.id)

    val nonMatch =
      CustomGestureMatcher.matchProximityRhythm(
        listOf(ProximityPulseToken.WAVE, ProximityPulseToken.HOLD),
        listOf(tripleWave),
        PilotMode.UNIVERSAL,
      )
    assertNull(nonMatch)
  }
}
