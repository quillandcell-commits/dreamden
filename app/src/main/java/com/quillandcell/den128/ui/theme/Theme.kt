package com.quillandcell.den128.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColors = darkColorScheme(
    primary = Color(0xFF84D3DB), onPrimary = Color(0xFF00363C), secondary = Color(0xFFB1CBCE), tertiary = Color(0xFFF2B33D),
    background = Color(0xFF0E1415), surface = Color(0xFF0E1415),
)
private val LightColors = lightColorScheme(
    primary = Color(0xFF1F6A73), secondary = Color(0xFF4A6366), tertiary = Color(0xFF7D5700),
)

@Composable
fun Den128Theme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
