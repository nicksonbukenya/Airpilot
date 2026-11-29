package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AirGestureType
import com.example.data.CustomAirGesture
import com.example.data.CustomGestureTriggerKind
import com.example.data.MotionDirectionToken
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.data.local.AirPilotDatabase
import com.example.data.local.GestureMappingRepository
import com.example.engine.CustomGestureMatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  private lateinit var db: AirPilotDatabase
  private lateinit var repo: GestureMappingRepository

  @Before
  fun setup() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AirPilotDatabase::class.java).allowMainThreadQueries().build()
    repo = GestureMappingRepository(db.gestureMappingDao())
  }

  @After
  fun teardown() {
    db.close()
  }

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("AirPilot", appName)
  }

  @Test
  fun `seeds and persists custom and built-in local gesture mappings in Room`() = runBlocking {
    repo.ensureSeeded()

    val seededCustom = repo.customGesturesFlow.first()
    assertTrue(seededCustom.isNotEmpty())

    // Update a built-in mapping for DRIVING mode locally
    repo.updateBuiltInMapping(PilotMode.DRIVING, AirGestureType.WAVE_SINGLE, PilotAction.OPEN_QUICK_SETTINGS)
    val drivingMap = repo.observeBuiltInMappings(PilotMode.DRIVING).first()
    assertEquals(PilotAction.OPEN_QUICK_SETTINGS, drivingMap[AirGestureType.WAVE_SINGLE])

    // Save a brand-new user-defined custom air-gesture
    val custom =
      CustomAirGesture(
        id = "user_custom_1",
        name = "Emergency Mute",
        modeScope = "ALL",
        triggerKind = CustomGestureTriggerKind.CAMERA_TRAJECTORY,
        patternSignature =
          CustomGestureMatcher.encodeDirectionTokens(
            listOf(MotionDirectionToken.UP, MotionDirectionToken.LEFT)
          ),
        motionTokens = "↑ Up • ← Left",
        action = PilotAction.TOGGLE_MUTE,
        actionPayload = "",
        sensitivityOverride = 0.75f,
        isEnabled = true,
        triggerCount = 0,
        createdAt = 1000L,
      )
    repo.saveCustomGesture(custom)
    repo.incrementTriggerCount("user_custom_1")
    repo.setCustomGestureEnabled("user_custom_1", false)

    val updatedList = repo.customGesturesFlow.first()
    val saved = updatedList.first { it.id == "user_custom_1" }
    assertEquals("Emergency Mute", saved.name)
    assertEquals(PilotAction.TOGGLE_MUTE, saved.action)
    assertEquals(1, saved.triggerCount)
    assertFalse(saved.isEnabled)

    repo.deleteCustomGesture("user_custom_1")
    assertTrue(repo.customGesturesFlow.first().none { it.id == "user_custom_1" })
  }
}
