package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.MainActivity
import com.example.R
import com.example.data.AirGestureType
import com.example.data.AirPilotPreferences
import com.example.data.GestureDefaults
import com.example.data.PilotAction
import com.example.data.PilotMode
import com.example.data.PreferencesRepository
import com.example.data.local.AirPilotDatabase
import com.example.data.local.GestureMappingRepository
import com.example.engine.ActionDispatcher
import com.example.engine.AirGestureEngine
import com.example.engine.AirPilotBus
import com.example.engine.ServiceControlCommand
import com.example.engine.VoiceCommandParser
import com.example.engine.VoiceRecognitionManager
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class AirPilotForegroundService : Service(), LifecycleOwner {

  private val lifecycleRegistry = LifecycleRegistry(this)
  override val lifecycle: Lifecycle
    get() = lifecycleRegistry

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private lateinit var prefsRepo: PreferencesRepository
  private lateinit var gestureRepo: GestureMappingRepository
  private lateinit var dispatcher: ActionDispatcher
  private lateinit var voiceManager: VoiceRecognitionManager
  private lateinit var gestureEngine: AirGestureEngine

  private var currentPrefs = AirPilotPreferences()
  private var activeBuiltInMappings: Map<AirGestureType, PilotAction> =
    GestureDefaults.defaultMappings()
  private var cameraExecutor: ExecutorService? = null
  private var boundCameraProvider: ProcessCameraProvider? = null
  private var isBackgroundCameraBound = false

  override fun onCreate() {
    super.onCreate()
    lifecycleRegistry.currentState = Lifecycle.State.CREATED
    lifecycleRegistry.currentState = Lifecycle.State.STARTED
    lifecycleRegistry.currentState = Lifecycle.State.RESUMED

    prefsRepo = PreferencesRepository(this)
    gestureRepo =
      GestureMappingRepository(AirPilotDatabase.getInstance(this).gestureMappingDao())
    dispatcher = ActionDispatcher(this)
    voiceManager =
      VoiceRecognitionManager(this) { transcript ->
        handleTranscript(transcript)
      }
    gestureEngine =
      AirGestureEngine(
        context = this,
        onGestureDetected = { gesture ->
          dispatcher.executeGesture(gesture, activeBuiltInMappings)
        },
        onCustomGestureDetected = { custom ->
          dispatcher.executeCustomGesture(custom)
          serviceScope.launch { gestureRepo.incrementTriggerCount(custom.id) }
        },
      )

    dispatcher.onSpeak = { msg -> voiceManager.speak(msg) }
    dispatcher.onStopPilot = { stopPilotService() }
    dispatcher.onToggleListening = {
      if (AirPilotBus.isVoiceListening.value) {
        voiceManager.stopListening()
      } else {
        voiceManager.startListening()
      }
    }
    dispatcher.onModeChanged = { newMode ->
      serviceScope.launch { prefsRepo.setPilotMode(newMode, applyModePreset = false) }
    }

    serviceScope.launch { gestureRepo.ensureSeeded() }
    createNotificationChannel()
    observePreferences()
    observeRoomGestureMappings()
    observeControlCommands()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopPilotService()
        return START_NOT_STICKY
      }
      ACTION_TOGGLE_MIC -> {
        if (AirPilotBus.isVoiceListening.value) {
          voiceManager.stopListening()
        } else {
          voiceManager.startListening()
        }
        updateNotification()
        return START_STICKY
      }
    }

    startForegroundWithDynamicTypes()
    AirPilotBus.setServiceRunning(true)
    gestureEngine.startProximity()
    if (voiceManager.hasMicPermission()) {
      voiceManager.startListening()
    }
    syncBackgroundCamera(currentPrefs)
    return START_STICKY
  }

  override fun onDestroy() {
    super.onDestroy()
    lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    AirPilotBus.setServiceRunning(false)
    gestureEngine.stopProximity()
    unbindBackgroundCamera()
    voiceManager.release()
    cameraExecutor?.shutdown()
    serviceScope.cancel()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun observePreferences() {
    serviceScope.launch {
      prefsRepo.preferencesFlow.collect { prefs ->
        currentPrefs = prefs
        dispatcher.hapticEnabled = prefs.hapticFeedbackEnabled
        dispatcher.voiceFeedbackEnabled = prefs.voiceFeedbackEnabled
        voiceManager.autoPunctuation = prefs.autoPunctuation
        voiceManager.customShortcuts = prefs.customShortcuts

        gestureEngine.activeMode = prefs.activeMode
        gestureEngine.proximityEnabled = prefs.proximityGestureEnabled
        gestureEngine.sensitivity = prefs.gestureSensitivity
        gestureEngine.cooldownMs = prefs.gestureCooldownMs
        if (prefs.proximityGestureEnabled) {
          gestureEngine.startProximity()
        } else {
          gestureEngine.stopProximity()
        }

        if (AirPilotBus.isServiceRunning.value) {
          syncBackgroundCamera(prefs)
        }
      }
    }
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  private fun observeRoomGestureMappings() {
    serviceScope.launch {
      prefsRepo.preferencesFlow
        .map { it.activeMode }
        .flatMapLatest { mode -> gestureRepo.observeBuiltInMappings(mode) }
        .collect { mappings ->
          activeBuiltInMappings = mappings
        }
    }
    serviceScope.launch {
      gestureRepo.customGesturesFlow.collect { customList ->
        gestureEngine.customGestures = customList
      }
    }
  }

  private fun observeControlCommands() {
    serviceScope.launch {
      AirPilotBus.controlCommands.collect { cmd ->
        when (cmd) {
          ServiceControlCommand.ToggleListening -> {
            if (AirPilotBus.isVoiceListening.value) {
              voiceManager.stopListening()
            } else {
              voiceManager.startListening()
            }
            updateNotification()
          }
          is ServiceControlCommand.SpeakFeedback -> voiceManager.speak(cmd.text)
          is ServiceControlCommand.SimulateTranscript -> handleTranscript(cmd.transcript)
          is ServiceControlCommand.TriggerGesture ->
            dispatcher.executeGesture(cmd.gesture, activeBuiltInMappings)
          is ServiceControlCommand.TriggerCustomGesture -> {
            dispatcher.executeCustomGesture(cmd.customGesture)
            serviceScope.launch { gestureRepo.incrementTriggerCount(cmd.customGesture.id) }
          }
          ServiceControlCommand.StopPilot -> stopPilotService()
          ServiceControlCommand.StartPilot -> {
            if (!AirPilotBus.isVoiceListening.value && voiceManager.hasMicPermission()) {
              voiceManager.startListening()
            }
          }
        }
      }
    }
  }

  private fun handleTranscript(transcript: String) {
    val parsed =
      VoiceCommandParser.parse(
        rawTranscript = transcript,
        isDictationMode = AirPilotBus.isDictationMode.value,
        autoPunctuation = currentPrefs.autoPunctuation,
        customShortcuts = currentPrefs.customShortcuts,
      )
    dispatcher.dispatchVoiceIntent(parsed, transcript)
    updateNotification()
  }

  private fun syncBackgroundCamera(prefs: AirPilotPreferences) {
    val hasCameraPerm =
      ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    if (prefs.cameraGestureEnabled && prefs.backgroundCameraEnabled && hasCameraPerm) {
      bindBackgroundCamera()
    } else {
      unbindBackgroundCamera()
    }
  }

  private fun bindBackgroundCamera() {
    if (isBackgroundCameraBound) return
    val executor = cameraExecutor ?: Executors.newSingleThreadExecutor().also { cameraExecutor = it }
    val providerFuture = ProcessCameraProvider.getInstance(this)
    providerFuture.addListener(
      {
        runCatching {
          val provider = providerFuture.get()
          boundCameraProvider = provider
          val analysis =
            ImageAnalysis.Builder()
              .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
              .build()
              .also { it.setAnalyzer(executor, gestureEngine.createCameraMotionAnalyzer()) }
          provider.unbindAll()
          provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
          isBackgroundCameraBound = true
          AirPilotBus.updateSensorTelemetry { it.copy(cameraActive = true) }
        }
      },
      ContextCompat.getMainExecutor(this),
    )
  }

  private fun unbindBackgroundCamera() {
    if (!isBackgroundCameraBound) return
    runCatching { boundCameraProvider?.unbindAll() }
    isBackgroundCameraBound = false
    AirPilotBus.updateSensorTelemetry {
      it.copy(cameraActive = false, cameraMotionDx = 0f, cameraMotionDy = 0f, cameraMotionMagnitude = 0f)
    }
  }

  private fun startForegroundWithDynamicTypes() {
    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val hasMic =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
      val hasCam =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
          PackageManager.PERMISSION_GRANTED
      var fgsType = 0
      if (hasMic) fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
      if (hasCam && currentPrefs.backgroundCameraEnabled) {
        fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
      }
      if (fgsType == 0) {
        fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
      }
      startForeground(NOTIFICATION_ID, notification, fgsType)
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun stopPilotService() {
    AirPilotBus.setServiceRunning(false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION") stopForeground(true)
    }
    stopSelf()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.fgs_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.fgs_channel_description)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun updateNotification() {
    if (!AirPilotBus.isServiceRunning.value) return
    val manager = getSystemService(NotificationManager::class.java)
    manager.notify(NOTIFICATION_ID, buildNotification())
  }

  private fun buildNotification(): Notification {
    val openAppIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, AirPilotForegroundService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val toggleMicIntent =
      PendingIntent.getService(
        this,
        2,
        Intent(this, AirPilotForegroundService::class.java).apply { action = ACTION_TOGGLE_MIC },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val statusText =
      if (AirPilotBus.isVoiceListening.value) {
        getString(R.string.fgs_notification_text_listening)
      } else {
        getString(R.string.fgs_notification_text_gestures)
      }

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_airpilot)
      .setContentTitle("${getString(R.string.fgs_notification_title)} • ${currentPrefs.activeMode.label}")
      .setContentText(statusText)
      .setContentIntent(openAppIntent)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .addAction(
        0,
        if (AirPilotBus.isVoiceListening.value) "Mute Mic" else "Listen",
        toggleMicIntent,
      )
      .addAction(0, "Stop", stopIntent)
      .build()
  }

  companion object {
    const val CHANNEL_ID = "airpilot_handsfree_channel"
    const val NOTIFICATION_ID = 4201
    const val ACTION_STOP = "com.example.action.STOP_PILOT"
    const val ACTION_TOGGLE_MIC = "com.example.action.TOGGLE_MIC"

    fun start(context: Context) {
      val intent = Intent(context, AirPilotForegroundService::class.java)
      ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, AirPilotForegroundService::class.java))
    }
  }
}
