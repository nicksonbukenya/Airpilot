package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GestureMappingDao {
  @Query("SELECT * FROM built_in_gesture_mappings WHERE modeName = :modeName")
  fun observeBuiltInMappingsForMode(modeName: String): Flow<List<BuiltInGestureMappingEntity>>

  @Query("SELECT COUNT(*) FROM built_in_gesture_mappings WHERE modeName = :modeName")
  suspend fun countBuiltInForMode(modeName: String): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBuiltInMappings(mappings: List<BuiltInGestureMappingEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBuiltInMapping(mapping: BuiltInGestureMappingEntity)

  @Query("SELECT * FROM custom_air_gestures ORDER BY createdAt DESC")
  fun observeAllCustomGestures(): Flow<List<CustomAirGestureEntity>>

  @Query("SELECT * FROM custom_air_gestures WHERE isEnabled = 1 ORDER BY createdAt DESC")
  fun observeEnabledCustomGestures(): Flow<List<CustomAirGestureEntity>>

  @Query("SELECT COUNT(*) FROM custom_air_gestures")
  suspend fun countCustomGestures(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCustomGesture(gesture: CustomAirGestureEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCustomGestures(gestures: List<CustomAirGestureEntity>)

  @Query("UPDATE custom_air_gestures SET isEnabled = :enabled WHERE id = :id")
  suspend fun setCustomGestureEnabled(id: String, enabled: Boolean)

  @Query("UPDATE custom_air_gestures SET triggerCount = triggerCount + 1 WHERE id = :id")
  suspend fun incrementTriggerCount(id: String)

  @Query("DELETE FROM custom_air_gestures WHERE id = :id")
  suspend fun deleteCustomGestureById(id: String)
}
