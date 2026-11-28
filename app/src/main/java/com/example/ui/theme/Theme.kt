package com.example.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme =
  darkColorScheme(
    primary = IndigoPrimaryDark,
    onPrimary = IndigoOnPrimaryDark,
    primaryContainer = IndigoPrimaryContainerDark,
    onPrimaryContainer = IndigoOnPrimaryContainerDark,
    secondary = AmberSecondaryDark,
    onSecondary = AmberOnSecondaryDark,
    secondaryContainer = AmberSecondaryContainerDark,
    onSecondaryContainer = AmberOnSecondaryContainerDark,
    tertiary = SlateTertiaryDark,
    background = SlateBackgroundDark,
    surface = SlateSurfaceDark,
    surfaceVariant = SlateSurfaceVariantDark
  )

private val LightColorScheme =
  lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = IndigoOnPrimary,
    primaryContainer = IndigoPrimaryContainer,
    onPrimaryContainer = IndigoOnPrimaryContainer,
    secondary = AmberSecondary,
    onSecondary = AmberOnSecondary,
    secondaryContainer = AmberSecondaryContainer,
    onSecondaryContainer = AmberOnSecondaryContainer,
    tertiary = SlateTertiary,
    background = SlateBackground,
    surface = SlateSurface,
    surfaceVariant = SlateSurfaceVariant
  )

@Composable
fun isThemeDark(themeMode: AppThemeMode): Boolean {
  return when (themeMode) {
    AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    AppThemeMode.LIGHT -> false
    AppThemeMode.DARK -> true
  }
}

@Composable
fun MyApplicationTheme(
  themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val isDark = isThemeDark(themeMode)

  val targetScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    isDark -> DarkColorScheme
    else -> LightColorScheme
  }

  val animSpec = tween<androidx.compose.ui.graphics.Color>(durationMillis = 300)
  val animatedPrimary by animateColorAsState(targetValue = targetScheme.primary, animationSpec = animSpec, label = "animPrimary")
  val animatedOnPrimary by animateColorAsState(targetValue = targetScheme.onPrimary, animationSpec = animSpec, label = "animOnPrimary")
  val animatedPrimaryContainer by animateColorAsState(targetValue = targetScheme.primaryContainer, animationSpec = animSpec, label = "animPrimaryContainer")
  val animatedOnPrimaryContainer by animateColorAsState(targetValue = targetScheme.onPrimaryContainer, animationSpec = animSpec, label = "animOnPrimaryContainer")
  val animatedSecondary by animateColorAsState(targetValue = targetScheme.secondary, animationSpec = animSpec, label = "animSecondary")
  val animatedOnSecondary by animateColorAsState(targetValue = targetScheme.onSecondary, animationSpec = animSpec, label = "animOnSecondary")
  val animatedSecondaryContainer by animateColorAsState(targetValue = targetScheme.secondaryContainer, animationSpec = animSpec, label = "animSecondaryContainer")
  val animatedOnSecondaryContainer by animateColorAsState(targetValue = targetScheme.onSecondaryContainer, animationSpec = animSpec, label = "animOnSecondaryContainer")
  val animatedBackground by animateColorAsState(targetValue = targetScheme.background, animationSpec = animSpec, label = "animBackground")
  val animatedOnBackground by animateColorAsState(targetValue = targetScheme.onBackground, animationSpec = animSpec, label = "animOnBackground")
  val animatedSurface by animateColorAsState(targetValue = targetScheme.surface, animationSpec = animSpec, label = "animSurface")
  val animatedSurfaceVariant by animateColorAsState(targetValue = targetScheme.surfaceVariant, animationSpec = animSpec, label = "animSurfaceVariant")
  val animatedOnSurface by animateColorAsState(targetValue = targetScheme.onSurface, animationSpec = animSpec, label = "animOnSurface")
  val animatedOnSurfaceVariant by animateColorAsState(targetValue = targetScheme.onSurfaceVariant, animationSpec = animSpec, label = "animOnSurfaceVariant")
  val animatedSurfaceContainer by animateColorAsState(targetValue = targetScheme.surfaceContainer, animationSpec = animSpec, label = "animSurfaceContainer")
  val animatedSurfaceContainerLow by animateColorAsState(targetValue = targetScheme.surfaceContainerLow, animationSpec = animSpec, label = "animSurfaceContainerLow")
  val animatedSurfaceContainerHigh by animateColorAsState(targetValue = targetScheme.surfaceContainerHigh, animationSpec = animSpec, label = "animSurfaceContainerHigh")
  val animatedSurfaceContainerHighest by animateColorAsState(targetValue = targetScheme.surfaceContainerHighest, animationSpec = animSpec, label = "animSurfaceContainerHighest")

  val animatedColorScheme = targetScheme.copy(
    primary = animatedPrimary,
    onPrimary = animatedOnPrimary,
    primaryContainer = animatedPrimaryContainer,
    onPrimaryContainer = animatedOnPrimaryContainer,
    secondary = animatedSecondary,
    onSecondary = animatedOnSecondary,
    secondaryContainer = animatedSecondaryContainer,
    onSecondaryContainer = animatedOnSecondaryContainer,
    background = animatedBackground,
    onBackground = animatedOnBackground,
    surface = animatedSurface,
    surfaceVariant = animatedSurfaceVariant,
    onSurface = animatedOnSurface,
    onSurfaceVariant = animatedOnSurfaceVariant,
    surfaceContainer = animatedSurfaceContainer,
    surfaceContainerLow = animatedSurfaceContainerLow,
    surfaceContainerHigh = animatedSurfaceContainerHigh,
    surfaceContainerHighest = animatedSurfaceContainerHighest
  )

  MaterialTheme(colorScheme = animatedColorScheme, typography = Typography, content = content)
}
