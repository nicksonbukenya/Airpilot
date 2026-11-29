package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.ThemeMode

private val CockpitDarkColorScheme =
  darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ElectricCyanDark,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = ElectricCyanLight,
    secondary = WarmAmber,
    onSecondary = WarmAmberDark,
    secondaryContainer = WarmAmberContainer,
    onSecondaryContainer = WarmAmberLight,
    tertiary = SignalEmerald,
    onTertiary = SignalEmeraldDark,
    tertiaryContainer = SignalEmeraldContainer,
    onTertiaryContainer = SignalEmeraldLight,
    background = CockpitObsidian,
    onBackground = TextPrimaryDark,
    surface = CockpitSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = CockpitSurfaceMid,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = CockpitObsidian,
    surfaceContainerLow = CockpitSurfaceLow,
    surfaceContainer = CockpitSurfaceMid,
    surfaceContainerHigh = CockpitSurfaceHigh,
    outline = CockpitOutline,
    outlineVariant = CockpitOutlineSubtle,
    error = AlertCoral,
    onError = Color.White,
    errorContainer = AlertCoralContainer,
    onErrorContainer = Color(0xFFFFDAD6),
  )

private val DaylightLightColorScheme =
  lightColorScheme(
    primary = DaylightCyan,
    onPrimary = Color.White,
    primaryContainer = DaylightCyanContainer,
    onPrimaryContainer = ElectricCyanDark,
    secondary = DaylightAmber,
    onSecondary = Color.White,
    secondaryContainer = DaylightAmberContainer,
    onSecondaryContainer = WarmAmberDark,
    tertiary = DaylightEmerald,
    onTertiary = Color.White,
    tertiaryContainer = DaylightEmeraldContainer,
    onTertiaryContainer = SignalEmeraldDark,
    background = DaylightBg,
    onBackground = TextPrimaryLight,
    surface = DaylightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLow = Color(0xFFEDF2FA),
    surfaceContainer = DaylightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFDCE5F2),
    outline = DaylightOutline,
    outlineVariant = Color(0xFFD5DFEC),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
  )

val AirPilotShapes =
  Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
  )

@Composable
fun AirPilotTheme(
  themeMode: ThemeMode = ThemeMode.COCKPIT_DARK,
  content: @Composable () -> Unit,
) {
  val useDark =
    when (themeMode) {
      ThemeMode.COCKPIT_DARK -> true
      ThemeMode.DAYLIGHT_LIGHT -> false
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

  MaterialTheme(
    colorScheme = if (useDark) CockpitDarkColorScheme else DaylightLightColorScheme,
    typography = Typography,
    shapes = AirPilotShapes,
    content = content,
  )
}
