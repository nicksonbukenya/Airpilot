package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface AirPilotRoute {
  @Serializable data object Cockpit : AirPilotRoute

  @Serializable data object Gestures : AirPilotRoute

  @Serializable data object VoiceLab : AirPilotRoute

  @Serializable data object Settings : AirPilotRoute
}
