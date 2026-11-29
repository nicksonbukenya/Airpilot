package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.airPilotDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "airpilot_settings")

data class AirPilotPreferences(
  val activeMode: PilotMode = PilotMode.UNIVERSAL,
  val themeMode: ThemeMode = ThemeMode.COCKPIT_DARK,
  val voiceFeedbackEnabled: Boolean = true,
  val hapticFeedbackEnabled: Boolean = true,
  val keepScreenOn: Boolean = true,
  val autoPunctuation: Boolean = true,
  val proximityGestureEnabled: Boolean = true,
  val cameraGestureEnabled: Boolean = false,
  val backgroundCameraEnabled: Boolean = false,
  val gestureSensitivity: Float = 0.65f,
  val gestureCooldownMs: Long = 750L,
  val gestureMappings: Map<AirGestureType, PilotAction> = GestureDefaults.defaultMappings(),
  val customShortcuts: List<VoiceShortcut> = defaultShortcuts(),
) {
  companion object {
    fun defaultShortcuts(): List<VoiceShortcut> =
      listOf(
        VoiceShortcut(
          id = "shortcut_omw",
          phrase = "on my way",
          actionType = ShortcutActionType.TYPE_TEXT,
          payload = "On my way now, driving hands-free.",
        ),
        VoiceShortcut(
          id = "shortcut_next_step",
          phrase = "next step",
          actionType = ShortcutActionType.PERFORM_ACTION,
          payload = PilotAction.SCROLL_DOWN.name,
        ),
      )
  }
}

class PreferencesRepository(private val context: Context) {
  private val json = Json { ignoreUnknownKeys = true }

  private object Keys {
    val ACTIVE_MODE = stringPreferencesKey("active_mode")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val VOICE_FEEDBACK = booleanPreferencesKey("voice_feedback")
    val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
    val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    val AUTO_PUNCTUATION = booleanPreferencesKey("auto_punctuation")
    val PROXIMITY_ENABLED = booleanPreferencesKey("proximity_enabled")
    val CAMERA_ENABLED = booleanPreferencesKey("camera_enabled")
    val BG_CAMERA_ENABLED = booleanPreferencesKey("bg_camera_enabled")
    val GESTURE_SENSITIVITY = floatPreferencesKey("gesture_sensitivity")
    val GESTURE_COOLDOWN = longPreferencesKey("gesture_cooldown")
    val GESTURE_MAPPINGS = stringPreferencesKey("gesture_mappings_json")
    val CUSTOM_SHORTCUTS = stringPreferencesKey("custom_shortcuts_json")
  }

  val preferencesFlow: Flow<AirPilotPreferences> =
    context.airPilotDataStore.data.map { prefs ->
      val mode =
        prefs[Keys.ACTIVE_MODE]?.let { runCatching { PilotMode.valueOf(it) }.getOrNull() }
          ?: PilotMode.UNIVERSAL
      val theme =
        prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
          ?: ThemeMode.COCKPIT_DARK

      val mappings =
        prefs[Keys.GESTURE_MAPPINGS]?.let { raw ->
          runCatching {
              json.decodeFromString<Map<String, String>>(raw).mapNotNull { (k, v) ->
                val g = runCatching { AirGestureType.valueOf(k) }.getOrNull()
                val a = runCatching { PilotAction.valueOf(v) }.getOrNull()
                if (g != null && a != null) g to a else null
              }.toMap()
            }
            .getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: GestureDefaults.defaultMappings()

      val shortcuts =
        prefs[Keys.CUSTOM_SHORTCUTS]?.let { raw ->
          runCatching { json.decodeFromString<List<VoiceShortcut>>(raw) }.getOrNull()
        } ?: AirPilotPreferences.defaultShortcuts()

      AirPilotPreferences(
        activeMode = mode,
        themeMode = theme,
        voiceFeedbackEnabled = prefs[Keys.VOICE_FEEDBACK] ?: true,
        hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
        keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
        autoPunctuation = prefs[Keys.AUTO_PUNCTUATION] ?: true,
        proximityGestureEnabled = prefs[Keys.PROXIMITY_ENABLED] ?: true,
        cameraGestureEnabled = prefs[Keys.CAMERA_ENABLED] ?: false,
        backgroundCameraEnabled = prefs[Keys.BG_CAMERA_ENABLED] ?: false,
        gestureSensitivity = prefs[Keys.GESTURE_SENSITIVITY] ?: 0.65f,
        gestureCooldownMs = prefs[Keys.GESTURE_COOLDOWN] ?: 750L,
        gestureMappings = GestureDefaults.defaultMappings() + mappings,
        customShortcuts = shortcuts,
      )
    }

  suspend fun setPilotMode(mode: PilotMode, applyModePreset: Boolean = false) {
    context.airPilotDataStore.edit { prefs ->
      prefs[Keys.ACTIVE_MODE] = mode.name
      if (applyModePreset) {
        val preset = GestureDefaults.modePresetMappings(mode).entries.associate {
          it.key.name to it.value.name
        }
        prefs[Keys.GESTURE_MAPPINGS] = json.encodeToString(preset)
      }
    }
  }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.airPilotDataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setVoiceFeedback(enabled: Boolean) {
    context.airPilotDataStore.edit { it[Keys.VOICE_FEEDBACK] = enabled }
  }

  suspend fun setHapticFeedback(enabled: Boolean) {
    context.airPilotDataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
  }

  suspend fun setKeepScreenOn(enabled: Boolean) {
    context.airPilotDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
  }

  suspend fun setAutoPunctuation(enabled: Boolean) {
    context.airPilotDataStore.edit { it[Keys.AUTO_PUNCTUATION] = enabled }
  }

  suspend fun setProximityGestureEnabled(enabled: Boolean) {
    context.airPilotDataStore.edit { it[Keys.PROXIMITY_ENABLED] = enabled }
  }

  suspend fun setCameraGestureEnabled(enabled: Boolean) {
    context.airPilotDataStore.edit { it[Keys.CAMERA_ENABLED] = enabled }
  }

  suspend fun setBackgroundCameraEnabled(enabled: Boolean) {
    context.airPilotDataStore.edit { it[Keys.BG_CAMERA_ENABLED] = enabled }
  }

  suspend fun setGestureSensitivity(value: Float) {
    context.airPilotDataStore.edit { it[Keys.GESTURE_SENSITIVITY] = value.coerceIn(0.2f, 1.0f) }
  }

  suspend fun setGestureCooldown(ms: Long) {
    context.airPilotDataStore.edit { it[Keys.GESTURE_COOLDOWN] = ms.coerceIn(350L, 1600L) }
  }

  suspend fun updateGestureMapping(gesture: AirGestureType, action: PilotAction) {
    context.airPilotDataStore.edit { prefs ->
      val current =
        prefs[Keys.GESTURE_MAPPINGS]?.let { raw ->
          runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
        } ?: GestureDefaults.defaultMappings().entries.associate { it.key.name to it.value.name }
      val updated = current.toMutableMap().apply { put(gesture.name, action.name) }
      prefs[Keys.GESTURE_MAPPINGS] = json.encodeToString(updated)
    }
  }

  suspend fun resetGestureMappings(mode: PilotMode) {
    context.airPilotDataStore.edit { prefs ->
      val preset = GestureDefaults.modePresetMappings(mode).entries.associate {
        it.key.name to it.value.name
      }
      prefs[Keys.GESTURE_MAPPINGS] = json.encodeToString(preset)
    }
  }

  suspend fun saveCustomShortcuts(shortcuts: List<VoiceShortcut>) {
    context.airPilotDataStore.edit { prefs ->
      prefs[Keys.CUSTOM_SHORTCUTS] = json.encodeToString(shortcuts)
    }
  }
}
