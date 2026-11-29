package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [BuiltInGestureMappingEntity::class, CustomAirGestureEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class AirPilotDatabase : RoomDatabase() {
  abstract fun gestureMappingDao(): GestureMappingDao

  companion object {
    @Volatile private var INSTANCE: AirPilotDatabase? = null

    fun getInstance(context: Context): AirPilotDatabase {
      return INSTANCE
        ?: synchronized(this) {
          val instance =
            Room.databaseBuilder(
                context.applicationContext,
                AirPilotDatabase::class.java,
                "airpilot_local_gestures.db",
              )
              .build()
          INSTANCE = instance
          instance
        }
    }
  }
}
