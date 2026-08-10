package com.barota.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors =
    lightColorScheme(
        primary = BarotaAmber,
        onPrimary = BarotaNavyDeep,
        secondary = BarotaNavy,
        onSecondary = Color.White,
        background = Color.White,
        onBackground = BarotaTextDark,
        surface = BarotaIce,
        onSurface = BarotaTextDark,
        surfaceVariant = BarotaIce,
        onSurfaceVariant = BarotaMuted,
    )

private val DarkColors =
    darkColorScheme(
        primary = BarotaAmber,
        onPrimary = BarotaNavyDeep,
        secondary = BarotaIce,
        onSecondary = BarotaNavyDeep,
        background = BarotaNavyDeep,
        onBackground = Color.White,
        surface = BarotaNavy,
        onSurface = Color.White,
        surfaceVariant = BarotaNavy,
        onSurfaceVariant = BarotaIce,
    )

@Composable
fun BarotaTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
  MaterialTheme(
      colorScheme = if (darkTheme) DarkColors else LightColors,
      content = content,
  )
}
