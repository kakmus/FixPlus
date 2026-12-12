package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

// Standardized Radius Scale Tokens
val RadiusNone = RoundedCornerShape(0.dp)
val RadiusSmall = RoundedCornerShape(8.dp)
val RadiusMedium = RoundedCornerShape(12.dp)
val RadiusLarge = RoundedCornerShape(16.dp)
val RadiusXLarge = RoundedCornerShape(24.dp)
val RadiusFull = RoundedCornerShape(50.dp)

object Spacing {
  val xs = 4.dp
  val sm = 8.dp
  val md = 12.dp
  val lg = 16.dp
  val xl = 24.dp
}

@Immutable
data class ExtendedColors(
  val warning: Color,
  val onWarning: Color,
  val warningContainer: Color,
  val onWarningContainer: Color,
  val error: Color,
  val onError: Color,
  val errorContainer: Color,
  val onErrorContainer: Color,
  val success: Color,
  val onSuccess: Color,
  val successContainer: Color,
  val onSuccessContainer: Color,
  val info: Color,
  val onInfo: Color,
  val infoContainer: Color,
  val onInfoContainer: Color,
)

private val LightExtendedColors = ExtendedColors(
  warning = BentoWarning,
  onWarning = BentoOnWarning,
  warningContainer = BentoWarningContainerLight,
  onWarningContainer = BentoOnWarningContainerLight,
  error = BentoError,
  onError = BentoOnError,
  errorContainer = BentoErrorContainerLight,
  onErrorContainer = BentoOnErrorContainerLight,
  success = BentoSuccess,
  onSuccess = BentoOnSuccess,
  successContainer = BentoSuccessContainerLight,
  onSuccessContainer = BentoOnSuccessContainerLight,
  info = BentoInfo,
  onInfo = BentoOnInfo,
  infoContainer = BentoInfoContainerLight,
  onInfoContainer = BentoOnInfoContainerLight,
)

private val DarkExtendedColors = ExtendedColors(
  warning = BentoWarningDark,
  onWarning = BentoOnWarningDark,
  warningContainer = BentoWarningContainerDark,
  onWarningContainer = BentoOnWarningContainerDark,
  error = BentoErrorDark,
  onError = BentoOnErrorDark,
  errorContainer = BentoErrorContainerDark,
  onErrorContainer = BentoOnErrorContainerDark,
  success = BentoSuccessDark,
  onSuccess = BentoOnSuccessDark,
  successContainer = BentoSuccessContainerDark,
  onSuccessContainer = BentoOnSuccessContainerDark,
  info = BentoInfoDark,
  onInfo = BentoOnInfoDark,
  infoContainer = BentoInfoContainerDark,
  onInfoContainer = BentoOnInfoContainerDark,
)

val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

val MaterialTheme.extendedColors: ExtendedColors
  @Composable
  @ReadOnlyComposable
  get() = LocalExtendedColors.current

private val DarkColorScheme =
  darkColorScheme(
    primary = BentoPrimaryDark,
    onPrimary = BentoOnPrimaryDark,
    primaryContainer = BentoPrimaryContainerDark,
    onPrimaryContainer = BentoOnPrimaryContainerDark,
    secondary = BentoSecondaryDark,
    onSecondary = BentoOnSecondaryDark,
    secondaryContainer = BentoSecondaryContainerDark,
    onSecondaryContainer = BentoOnSecondaryContainerDark,
    tertiary = BentoTertiaryDark,
    onTertiary = BentoOnTertiaryDark,
    tertiaryContainer = BentoTertiaryContainerDark,
    onTertiaryContainer = BentoOnTertiaryContainerDark,
    error = BentoErrorDark,
    onError = BentoOnErrorDark,
    errorContainer = BentoErrorContainerDark,
    onErrorContainer = BentoOnErrorContainerDark,
    background = BentoBgDark,
    onBackground = BentoOnBgDark,
    surface = BentoSurfaceDark,
    onSurface = BentoOnSurfaceDark,
    surfaceVariant = BentoSurfaceVariantDark,
    onSurfaceVariant = BentoOnSurfaceVariantDark,
    surfaceDim = BentoSurfaceDimDark,
    surfaceBright = BentoSurfaceBrightDark,
    surfaceContainerLowest = BentoSurfaceContainerLowestDark,
    surfaceContainerLow = BentoSurfaceContainerLowDark,
    surfaceContainer = BentoSurfaceContainerDark,
    surfaceContainerHigh = BentoSurfaceContainerHighDark,
    surfaceContainerHighest = BentoSurfaceContainerHighestDark,
    outline = BentoOutlineDark,
    outlineVariant = BentoBorderDark,
    inverseSurface = BentoInverseSurfaceDark,
    inverseOnSurface = BentoInverseOnSurfaceDark,
    inversePrimary = BentoPrimary,
    scrim = BentoScrim,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = BentoPrimary,
    onPrimary = BentoOnPrimary,
    primaryContainer = BentoPrimaryContainer,
    onPrimaryContainer = BentoOnPrimaryContainer,
    secondary = BentoSecondary,
    onSecondary = BentoOnSecondary,
    secondaryContainer = BentoSecondaryContainer,
    onSecondaryContainer = BentoOnSecondaryContainer,
    tertiary = BentoTertiary,
    onTertiary = BentoOnTertiary,
    tertiaryContainer = BentoTertiaryContainer,
    onTertiaryContainer = BentoOnTertiaryContainer,
    error = BentoError,
    onError = BentoOnError,
    errorContainer = BentoErrorContainerLight,
    onErrorContainer = BentoOnErrorContainerLight,
    background = BentoBgLight,
    onBackground = BentoOnBgLight,
    surface = BentoSurfaceLight,
    onSurface = BentoOnSurfaceLight,
    surfaceVariant = BentoSurfaceVariantLight,
    onSurfaceVariant = BentoOnSurfaceVariantLight,
    surfaceDim = BentoSurfaceDimLight,
    surfaceBright = BentoSurfaceBrightLight,
    surfaceContainerLowest = BentoSurfaceContainerLowestLight,
    surfaceContainerLow = BentoSurfaceContainerLowLight,
    surfaceContainer = BentoSurfaceContainerLight,
    surfaceContainerHigh = BentoSurfaceContainerHighLight,
    surfaceContainerHighest = BentoSurfaceContainerHighestLight,
    outline = BentoOutlineLight,
    outlineVariant = BentoBorderLight,
    inverseSurface = BentoInverseSurfaceLight,
    inverseOnSurface = BentoInverseOnSurfaceLight,
    inversePrimary = BentoPrimaryDark,
    scrim = BentoScrim,
  )

private tailrec fun Context.findActivityWindow(): android.view.Window? = when (this) {
  is Activity -> window
  is ContextWrapper -> baseContext.findActivityWindow()
  else -> null
}

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }

      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      view.context.findActivityWindow()?.let { window ->
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
        window.setBackgroundDrawable(ColorDrawable(colorScheme.background.toArgb()))
      }
    }
  }

  CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
    MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
  }
}
