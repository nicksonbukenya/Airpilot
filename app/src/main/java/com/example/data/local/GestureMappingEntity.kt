package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "built_in_gesture_mappings")
data class BuiltInGestureMappingEntity(
  @PrimaryKey val compositeKey: String,
  val modeName: String,
  val gestureName: String,
  val actionName: String,
  val isEnabled: Boolean = true,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_air_gestures")
data class CustomAirGestureEntity(
  @PrimaryKey val id: String,
  val name: String,
  val modeScope: String,
  val triggerKind: String,
  val patternSignature: String,
  val motionTokens: String,
  val actionName: String,
  val actionPayload: String = "",
  val sensitivityOverride: Float = 0.65f,
  val isEnabled: Boolean = true,
  val triggerCount: Int = 0,
  val createdAt: Long = System.currentTimeMillis(),
)
