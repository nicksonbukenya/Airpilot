package com.example.data

import kotlinx.serialization.Serializable

enum class PilotMode(val label: String, val subtitle: String) {
  DRIVING("Driving", "Media, navigation, and eyes-free dictation"),
  COOKING("Cooking", "Recipe scrolling, timers, and wave control"),
  UNIVERSAL("Universal", "Full voice navigation, gestures, and typing"),
}

enum class ThemeMode(val label: String) {
  COCKPIT_DARK("Cockpit Dark"),
  DAYLIGHT_LIGHT("Daylight Contrast"),
  SYSTEM("Follow System"),
}

enum class AirGestureType(
  val title: String,
  val sensorSource: String,
  val howToPerform: String,
) {
  WAVE_SINGLE(
    title = "Single Air Wave",
    sensorSource = "Proximity",
    howToPerform = "Pass hand once near top sensor",
  ),
  WAVE_DOUBLE(
    title = "Double Air Wave",
    sensorSource = "Proximity",
    howToPerform = "Pass hand twice within 1 second",
  ),
  PALM_HOLD(
    title = "Palm Hover Hold",
    sensorSource = "Proximity / Camera",
    howToPerform = "Hold open palm over sensor for 0.8s",
  ),
  AIR_SWIPE_LEFT(
    title = "Air Swipe Left",
    sensorSource = "Front Camera",
    howToPerform = "Sweep hand right-to-left in front of camera",
  ),
  AIR_SWIPE_RIGHT(
    title = "Air Swipe Right",
    sensorSource = "Front Camera",
    howToPerform = "Sweep hand left-to-right in front of camera",
  ),
  AIR_SWIPE_UP(
    title = "Air Swipe Up",
    sensorSource = "Front Camera",
    howToPerform = "Lift hand upward in front of camera",
  ),
  AIR_SWIPE_DOWN(
    title = "Air Swipe Down",
    sensorSource = "Front Camera",
    howToPerform = "Sweep hand downward in front of camera",
  ),
}

enum class PilotAction(val label: String, val category: String, val supportsPayload: Boolean = false) {
  SCROLL_DOWN("Scroll Down", "Navigation"),
  SCROLL_UP("Scroll Up", "Navigation"),
  SWIPE_LEFT("Swipe Left", "Navigation"),
  SWIPE_RIGHT("Swipe Right", "Navigation"),
  GO_BACK("Go Back", "System"),
  GO_HOME("Go Home", "System"),
  OPEN_RECENTS("Switch Apps (Recents)", "System"),
  OPEN_NOTIFICATIONS("Open Notifications", "System"),
  OPEN_QUICK_SETTINGS("Quick Settings", "System"),
  TAKE_SCREENSHOT("Take Screenshot", "System"),
  MEDIA_PLAY_PAUSE("Play / Pause Media", "Media"),
  MEDIA_NEXT("Next Track", "Media"),
  MEDIA_PREVIOUS("Previous Track", "Media"),
  VOLUME_UP("Volume Up", "Media"),
  VOLUME_DOWN("Volume Down", "Media"),
  TOGGLE_MUTE("Mute / Unmute Audio", "Media"),
  TOGGLE_VOICE_LISTENING("Toggle Voice Mic", "Voice"),
  TOGGLE_DICTATION_MODE("Toggle Dictation Mode", "Typing"),
  TAP_CENTER("Tap Screen Center", "Navigation"),
  SUBMIT_ENTER("Send / Enter", "Typing"),
  SET_FIVE_MIN_TIMER("Start Kitchen Timer", "Cooking", supportsPayload = true),
  LAUNCH_MAPS("Open Maps", "Driving"),
  TYPE_QUICK_PHRASE("Type Preset Phrase", "Typing", supportsPayload = true),
}

enum class CustomGestureTriggerKind(val label: String, val description: String) {
  CAMERA_TRAJECTORY(
    label = "Camera Motion Path",
    description = "Multi-direction hand movement in front of camera",
  ),
  PROXIMITY_RHYTHM(
    label = "Proximity Pulse Pattern",
    description = "Custom sequence of waves and holds near top sensor",
  ),
}

enum class MotionDirectionToken(val symbol: String, val label: String) {
  LEFT("←", "Left"),
  RIGHT("→", "Right"),
  UP("↑", "Up"),
  DOWN("↓", "Down"),
}

enum class ProximityPulseToken(val code: String, val label: String) {
  WAVE("W", "Wave"),
  HOLD("H", "Hold"),
}

data class MotionSample(val dx: Float, val dy: Float)

data class CustomAirGesture(
  val id: String,
  val name: String,
  val modeScope: String,
  val triggerKind: CustomGestureTriggerKind,
  val patternSignature: String,
  val motionTokens: String,
  val action: PilotAction,
  val actionPayload: String,
  val sensitivityOverride: Float,
  val isEnabled: Boolean,
  val triggerCount: Int,
  val createdAt: Long,
)

@Serializable
data class VoiceShortcut(
  val id: String,
  val phrase: String,
  val actionType: ShortcutActionType,
  val payload: String,
)

@Serializable
enum class ShortcutActionType {
  PERFORM_ACTION,
  TYPE_TEXT,
}

enum class CommandSource {
  VOICE,
  GESTURE,
  DICTATION,
  SYSTEM,
}

data class CommandLogEntry(
  val id: Long,
  val timestampMs: Long,
  val source: CommandSource,
  val trigger: String,
  val outcome: String,
  val succeeded: Boolean,
)

data class GestureEvent(
  val gesture: AirGestureType,
  val action: PilotAction,
  val confidence: Float,
  val timestampMs: Long,
)

data class SensorTelemetryState(
  val proximityNear: Boolean = false,
  val proximityDistanceCm: Float = -1f,
  val proximityMaxRangeCm: Float = 5f,
  val cameraMotionDx: Float = 0f,
  val cameraMotionDy: Float = 0f,
  val cameraMotionMagnitude: Float = 0f,
  val cameraActive: Boolean = false,
  val proximityAvailable: Boolean = false,
)

object GestureDefaults {
  fun defaultMappings(): Map<AirGestureType, PilotAction> =
    mapOf(
      AirGestureType.WAVE_SINGLE to PilotAction.SCROLL_DOWN,
      AirGestureType.WAVE_DOUBLE to PilotAction.MEDIA_NEXT,
      AirGestureType.PALM_HOLD to PilotAction.TOGGLE_VOICE_LISTENING,
      AirGestureType.AIR_SWIPE_LEFT to PilotAction.MEDIA_NEXT,
      AirGestureType.AIR_SWIPE_RIGHT to PilotAction.MEDIA_PREVIOUS,
      AirGestureType.AIR_SWIPE_UP to PilotAction.SCROLL_DOWN,
      AirGestureType.AIR_SWIPE_DOWN to PilotAction.SCROLL_UP,
    )

  fun modePresetMappings(mode: PilotMode): Map<AirGestureType, PilotAction> =
    when (mode) {
      PilotMode.DRIVING ->
        mapOf(
          AirGestureType.WAVE_SINGLE to PilotAction.MEDIA_PLAY_PAUSE,
          AirGestureType.WAVE_DOUBLE to PilotAction.MEDIA_NEXT,
          AirGestureType.PALM_HOLD to PilotAction.TOGGLE_VOICE_LISTENING,
          AirGestureType.AIR_SWIPE_LEFT to PilotAction.MEDIA_NEXT,
          AirGestureType.AIR_SWIPE_RIGHT to PilotAction.MEDIA_PREVIOUS,
          AirGestureType.AIR_SWIPE_UP to PilotAction.VOLUME_UP,
          AirGestureType.AIR_SWIPE_DOWN to PilotAction.VOLUME_DOWN,
        )
      PilotMode.COOKING ->
        mapOf(
          AirGestureType.WAVE_SINGLE to PilotAction.SCROLL_DOWN,
          AirGestureType.WAVE_DOUBLE to PilotAction.SCROLL_UP,
          AirGestureType.PALM_HOLD to PilotAction.TOGGLE_VOICE_LISTENING,
          AirGestureType.AIR_SWIPE_LEFT to PilotAction.SWIPE_LEFT,
          AirGestureType.AIR_SWIPE_RIGHT to PilotAction.SWIPE_RIGHT,
          AirGestureType.AIR_SWIPE_UP to PilotAction.SCROLL_DOWN,
          AirGestureType.AIR_SWIPE_DOWN to PilotAction.SCROLL_UP,
        )
      PilotMode.UNIVERSAL -> defaultMappings()
    }
}
