package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardVoice
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.KeyboardVoice
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.AirPilotViewModel
import com.example.ui.navigation.AirPilotRoute
import com.example.ui.screens.CockpitScreen
import com.example.ui.screens.GesturesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceTypingScreen
import com.example.ui.theme.AirPilotTheme

private data class NavDestinationItem(
  val route: AirPilotRoute,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

class MainActivity : ComponentActivity() {
  @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val windowSizeClass = calculateWindowSizeClass(this)
      val vm: AirPilotViewModel = viewModel()
      val uiState by vm.uiState.collectAsStateWithLifecycle()

      LaunchedEffect(uiState.prefs.keepScreenOn) {
        if (uiState.prefs.keepScreenOn) {
          window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
      }

      AirPilotTheme(themeMode = uiState.prefs.themeMode) {
        AirPilotAppShell(
          viewModel = vm,
          useNavRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AirPilotAppShell(
  viewModel: AirPilotViewModel,
  useNavRail: Boolean,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val navController = rememberNavController()
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = navBackStackEntry?.destination

  val micPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      viewModel.refreshSystemReadiness()
      if (granted && !uiState.isServiceRunning) {
        viewModel.togglePilotService()
      }
    }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      viewModel.refreshSystemReadiness()
      if (granted) {
        viewModel.setCameraGestureEnabled(true)
      }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      viewModel.refreshSystemReadiness()
    }

  // Refresh permissions/accessibility/IME readiness every time user returns from system settings
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSystemReadiness()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Run in-app proximity detection when foreground service is not already running it
  DisposableEffect(uiState.isServiceRunning, uiState.prefs.proximityGestureEnabled) {
    if (!uiState.isServiceRunning && uiState.prefs.proximityGestureEnabled) {
      viewModel.inAppGestureEngine.startProximity()
    } else if (uiState.isServiceRunning) {
      viewModel.inAppGestureEngine.stopProximity()
    }
    onDispose {
      if (!uiState.isServiceRunning) {
        viewModel.inAppGestureEngine.stopProximity()
      }
    }
  }

  val navItems =
    listOf(
      NavDestinationItem(
        route = AirPilotRoute.Cockpit,
        labelRes = R.string.nav_cockpit,
        selectedIcon = Icons.Filled.Radar,
        unselectedIcon = Icons.Outlined.Radar,
        testTag = "nav_cockpit",
      ),
      NavDestinationItem(
        route = AirPilotRoute.Gestures,
        labelRes = R.string.nav_gestures,
        selectedIcon = Icons.Filled.PanTool,
        unselectedIcon = Icons.Outlined.PanTool,
        testTag = "nav_gestures",
      ),
      NavDestinationItem(
        route = AirPilotRoute.VoiceLab,
        labelRes = R.string.nav_voice_lab,
        selectedIcon = Icons.Filled.KeyboardVoice,
        unselectedIcon = Icons.Outlined.KeyboardVoice,
        testTag = "nav_voice_lab",
      ),
      NavDestinationItem(
        route = AirPilotRoute.Settings,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings",
      ),
    )

  val requestPilotStart: () -> Unit = {
    if (!uiState.isServiceRunning) {
      if (!uiState.readiness.micGranted) {
        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
      } else {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !uiState.readiness.notificationGranted) {
          notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.togglePilotService()
      }
    } else {
      viewModel.togglePilotService()
    }
  }

  val navigateToRoute: (AirPilotRoute) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
          )
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
          ),
      )
    },
    bottomBar = {
      if (!useNavRail) {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
          navItems.forEach { item ->
            val selected = currentDestination?.hasRoute(item.route::class) == true
            val label = stringResource(item.labelRes)
            NavigationBarItem(
              selected = selected,
              onClick = { navigateToRoute(item.route) },
              icon = {
                Icon(
                  imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                  contentDescription = label,
                )
              },
              label = { Text(label, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag(item.testTag),
            )
          }
        }
      }
    },
  ) { innerPadding ->
    Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      if (useNavRail) {
        NavigationRail(
          containerColor = MaterialTheme.colorScheme.surface,
          modifier = Modifier.fillMaxHeight(),
        ) {
          navItems.forEach { item ->
            val selected = currentDestination?.hasRoute(item.route::class) == true
            val label = stringResource(item.labelRes)
            NavigationRailItem(
              selected = selected,
              onClick = { navigateToRoute(item.route) },
              icon = {
                Icon(
                  imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                  contentDescription = label,
                )
              },
              label = { Text(label, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag(item.testTag),
            )
          }
        }
      }

      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
      ) {
        NavHost(
          navController = navController,
          startDestination = AirPilotRoute.Cockpit,
          modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
        ) {
          composable<AirPilotRoute.Cockpit> {
            CockpitScreen(
              uiState = uiState,
              onTogglePilot = requestPilotStart,
              onToggleDictation = { viewModel.toggleDictationMode() },
              onSelectMode = { mode -> viewModel.setPilotMode(mode, applyPreset = true) },
              onQuickAction = { action -> viewModel.executeQuickAction(action) },
              onClearHistory = { viewModel.clearHistory() },
              onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
              onRequestCamera = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
              onOpenAccessibility = { viewModel.openAccessibilitySettings(context) },
              onOpenImeSettings = { viewModel.openInputMethodSettings(context) },
            )
          }

          composable<AirPilotRoute.Gestures> {
            GesturesScreen(
              uiState = uiState,
              gestureEngine = viewModel.inAppGestureEngine,
              onToggleProximity = { viewModel.setProximityGestureEnabled(it) },
              onToggleCameraGestures = { viewModel.setCameraGestureEnabled(it) },
              onSensitivityChange = { viewModel.setGestureSensitivity(it) },
              onCooldownChange = { viewModel.setGestureCooldown(it) },
              onUpdateMapping = { g, a -> viewModel.updateGestureMapping(g, a) },
              onTestGesture = { g -> viewModel.testGesture(g) },
              onTestCustomGesture = { custom -> viewModel.testCustomGesture(custom) },
              onToggleCustomGestureEnabled = { id, enabled ->
                viewModel.toggleCustomGestureEnabled(id, enabled)
              },
              onDeleteCustomGesture = { id -> viewModel.deleteCustomGesture(id) },
              onStartCustomRecording = { viewModel.startCustomGestureRecording() },
              onStopCustomRecording = { viewModel.stopCustomGestureRecording() },
              onSaveCustomGesture = { name, scope, kind, sig, tokens, action, payload, sens ->
                viewModel.saveCustomGesture(name, scope, kind, sig, tokens, action, payload, sens)
              },
              onRequestCameraPermission = {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
              },
            )
          }

          composable<AirPilotRoute.VoiceLab> {
            VoiceTypingScreen(
              uiState = uiState,
              onRunTranscript = { viewModel.runVoiceTranscript(it) },
              onScratchpadChange = { viewModel.updateScratchpadText(it) },
              onToggleDictation = { viewModel.toggleDictationMode() },
              onOpenAccessibility = { viewModel.openAccessibilitySettings(context) },
              onOpenImeSettings = { viewModel.openInputMethodSettings(context) },
              onShowImePicker = { viewModel.showInputMethodPicker(context) },
              onAddShortcut = { p, t, pay -> viewModel.addCustomShortcut(p, t, pay) },
              onRemoveShortcut = { id -> viewModel.removeCustomShortcut(id) },
            )
          }

          composable<AirPilotRoute.Settings> {
            SettingsScreen(
              uiState = uiState,
              onVoiceFeedbackChange = { viewModel.setVoiceFeedback(it) },
              onHapticFeedbackChange = { viewModel.setHapticFeedback(it) },
              onKeepScreenOnChange = { viewModel.setKeepScreenOn(it) },
              onAutoPunctuationChange = { viewModel.setAutoPunctuation(it) },
              onBackgroundCameraChange = { viewModel.setBackgroundCameraEnabled(it) },
              onThemeModeChange = { viewModel.setThemeMode(it) },
              onResetGestureMappings = { viewModel.resetGestureMappings() },
            )
          }
        }
      }
    }
  }
}
