package com.example.data.local

import com.example.data.AirGestureType
import com.example.data.CustomAirGesture
import com.example.data.CustomGestureTriggerKind
import com.example.data.GestureDefaults
import com.example.data.MotionDirectionToken
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.engine.CustomGestureMatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class GestureMappingRepository(private val dao: GestureMappingDao) {

  fun observeBuiltInMappings(mode: PilotMode): Flow<Map<AirGestureType, PilotAction>> {
    return dao.observeBuiltInMappingsForMode(mode.name).map { entities ->
      val defaults = GestureDefaults.modePresetMappings(mode)
      if (entities.isEmpty()) {
        defaults
      } else {
        val dbMap =
          entities.mapNotNull { entity ->
            val g = runCatching { AirGestureType.valueOf(entity.gestureName) }.getOrNull()
            val a = runCatching { PilotAction.valueOf(entity.actionName) }.getOrNull()
            if (g != null && a != null && entity.isEnabled) g to a else null
          }.toMap()
        defaults + dbMap
      }
    }
  }

  val customGesturesFlow: Flow<List<CustomAirGesture>> =
    dao.observeAllCustomGestures().map { list -> list.mapNotNull { it.toDomain() } }

  suspend fun ensureSeeded() {
    for (mode in PilotMode.entries) {
      if (dao.countBuiltInForMode(mode.name) == 0) {
        seedModeBuiltIn(mode)
      }
    }
    if (dao.countCustomGestures() == 0) {
      val starterCustom =
        listOf(
          CustomAirGestureEntity(
            id = "preset_triple_wave_home",
            name = "Triple Air Wave Home",
            modeScope = "ALL",
            triggerKind = CustomGestureTriggerKind.PROXIMITY_RHYTHM.name,
            patternSignature = "W-W-W",
            motionTokens = "Wave • Wave • Wave",
            actionName = PilotAction.GO_HOME.name,
            actionPayload = "",
            sensitivityOverride = 0.70f,
            isEnabled = true,
            triggerCount = 0,
          ),
          CustomAirGestureEntity(
            id = "preset_wave_hold_timer",
            name = "Wave & Hold Kitchen Timer",
            modeScope = PilotMode.COOKING.name,
            triggerKind = CustomGestureTriggerKind.PROXIMITY_RHYTHM.name,
            patternSignature = "W-H",
            motionTokens = "Wave • Hold",
            actionName = PilotAction.SET_FIVE_MIN_TIMER.name,
            actionPayload = "5",
            sensitivityOverride = 0.65f,
            isEnabled = true,
            triggerCount = 0,
          ),
          CustomAirGestureEntity(
            id = "preset_l_swipe_dictate",
            name = "Down-Right Dictation Hook",
            modeScope = "ALL",
            triggerKind = CustomGestureTriggerKind.CAMERA_TRAJECTORY.name,
            patternSignature =
              CustomGestureMatcher.encodeDirectionTokens(
                listOf(MotionDirectionToken.DOWN, MotionDirectionToken.RIGHT)
              ),
            motionTokens = "↓ Down • → Right",
            actionName = PilotAction.TOGGLE_DICTATION_MODE.name,
            actionPayload = "",
            sensitivityOverride = 0.65f,
            isEnabled = true,
            triggerCount = 0,
          ),
        )
      dao.upsertCustomGestures(starterCustom)
    }
  }

  suspend fun updateBuiltInMapping(mode: PilotMode, gesture: AirGestureType, action: PilotAction) {
    dao.upsertBuiltInMapping(
      BuiltInGestureMappingEntity(
        compositeKey = "${mode.name}_${gesture.name}",
        modeName = mode.name,
        gestureName = gesture.name,
        actionName = action.name,
        isEnabled = true,
        updatedAt = System.currentTimeMillis(),
      )
    )
  }

  suspend fun resetBuiltInMappingsForMode(mode: PilotMode) {
    seedModeBuiltIn(mode)
  }

  suspend fun saveCustomGesture(gesture: CustomAirGesture) {
    dao.upsertCustomGesture(gesture.toEntity())
  }

  suspend fun setCustomGestureEnabled(id: String, enabled: Boolean) {
    dao.setCustomGestureEnabled(id, enabled)
  }

  suspend fun incrementTriggerCount(id: String) {
    dao.incrementTriggerCount(id)
  }

  suspend fun deleteCustomGesture(id: String) {
    dao.deleteCustomGestureById(id)
  }

  private suspend fun seedModeBuiltIn(mode: PilotMode) {
    val entities =
      GestureDefaults.modePresetMappings(mode).map { (gesture, action) ->
        BuiltInGestureMappingEntity(
          compositeKey = "${mode.name}_${gesture.name}",
          modeName = mode.name,
          gestureName = gesture.name,
          actionName = action.name,
          isEnabled = true,
          updatedAt = System.currentTimeMillis(),
        )
      }
    dao.upsertBuiltInMappings(entities)
  }

  private fun CustomAirGestureEntity.toDomain(): CustomAirGesture? {
    val kind = runCatching { CustomGestureTriggerKind.valueOf(triggerKind) }.getOrNull() ?: return null
    val action = runCatching { PilotAction.valueOf(actionName) }.getOrNull() ?: return null
    return CustomAirGesture(
      id = id,
      name = name,
      modeScope = modeScope,
      triggerKind = kind,
      patternSignature = patternSignature,
      motionTokens = motionTokens,
      action = action,
      actionPayload = actionPayload,
      sensitivityOverride = sensitivityOverride,
      isEnabled = isEnabled,
      triggerCount = triggerCount,
      createdAt = createdAt,
    )
  }

  private fun CustomAirGesture.toEntity(): CustomAirGestureEntity {
    return CustomAirGestureEntity(
      id = id,
      name = name,
      modeScope = modeScope,
      triggerKind = triggerKind.name,
      patternSignature = patternSignature,
      motionTokens = motionTokens,
      actionName = action.name,
      actionPayload = actionPayload,
      sensitivityOverride = sensitivityOverride,
      isEnabled = isEnabled,
      triggerCount = triggerCount,
      createdAt = createdAt,
    )
  }
}
