package com.zenlauncher.zenmode.ui.theme

import android.app.Activity
import android.os.Build
import com.zenlauncher.zenmode.ThemeMode
import com.zenlauncher.zenmode.ThemePreferences
import com.zenlauncher.zenmode.ui.components.ZenMotion
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Whether ink should render, live: recomposes the moment the Appearance setting changes so an
 * open screen can crossfade instead of waiting for AppCompat to recreate it.
 */
@Composable
fun rememberDarkTheme(): Boolean {
    val context = LocalContext.current
    val mode by remember(context) { ThemePreferences.modeState(context) }.collectAsState()
    return when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        // The activity's own configuration still says whatever AppCompat forced; ask the system.
        ThemeMode.SYSTEM -> remember(mode, LocalConfiguration.current) { ThemePreferences.isSystemDark() }
    }
}

@Composable
fun ZenTheme(
    darkTheme: Boolean = rememberDarkTheme(),
    dynamicColor: Boolean = false, // Dynamic color is disabled by default for ZenLauncher styling
    content: @Composable () -> Unit
) {
    // Paper ↔ ink is a 420ms crossfade of every token rather than a cut. First composition
    // lands directly on the right theme; only a change while on screen animates.
    val inkAmount by animateFloatAsState(
        targetValue = if (darkTheme) 1f else 0f,
        animationSpec = tween(ZenMotion.SLOW, easing = FastOutSlowInEasing),
        label = "themeCrossfade"
    )
    val zenColors = when (inkAmount) {
        0f -> LightZenColors
        1f -> DarkZenColors
        else -> lerp(LightZenColors, DarkZenColors, inkAmount)
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> zenColorScheme(zenColors, darkTheme)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            // Safe cast: view.context is always a real Activity in the running app, but
            // screenshot-test rendering (Paparazzi) provides a LayoutLib BridgeContext
            // instead, which would otherwise crash this cast.
            (view.context as? Activity)?.let { activity ->
                val window = activity.window
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // Wrap Material theme with our custom CompositionLocal
    CompositionLocalProvider(
        LocalZenColors provides zenColors
    ) {
        ProvideScreenScale {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = Typography,
                content = content
            )
        }
    }
}

/**
 * Every Material 3 role mapped from the Zen tokens. Left unset, a role falls back to Material's
 * baseline purple and lavender, which is what stock dialogs, sheets and text fields then wear.
 */
private fun zenColorScheme(c: ZenColors, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.textBrand,
        onPrimary = c.textOnBrand,
        primaryContainer = c.surfaceTint,
        onPrimaryContainer = c.textOnTint,
        inversePrimary = c.textBrand,
        secondary = c.textBrand,
        onSecondary = c.textOnBrand,
        secondaryContainer = c.surfaceTint,
        onSecondaryContainer = c.textOnTint,
        tertiary = c.accentReward,
        onTertiary = c.bgPrimary,
        tertiaryContainer = c.rewardSurface,
        onTertiaryContainer = c.accentReward,
        background = c.bgPrimary,
        onBackground = c.textPrimary,
        surface = c.bgSecondary,
        onSurface = c.textPrimary,
        surfaceVariant = c.surfaceSunk,
        onSurfaceVariant = c.textSecondary,
        surfaceTint = c.bgSecondary,
        inverseSurface = c.textPrimary,
        inverseOnSurface = c.bgPrimary,
        error = c.accentDeduct,
        onError = c.textOnDeduct,
        errorContainer = c.bgMoodAnnoyed,
        onErrorContainer = c.accentDeduct,
        outline = c.borderOutline,
        outlineVariant = c.borderSubtle,
        scrim = Color.Black,
        surfaceBright = c.surfaceElevated,
        surfaceDim = c.bgPrimary,
        surfaceContainerLowest = c.surfaceElevated,
        surfaceContainerLow = c.bgSecondary,
        surfaceContainer = c.bgSecondary,
        surfaceContainerHigh = c.surfaceElevated,
        surfaceContainerHighest = c.borderSubtle
    )
}

// Accessor for the custom design tokens
object ZenTheme {
    val colors: ZenColors
        @Composable
        get() = LocalZenColors.current
    
    val typography: ZenTypography
        get() = ZenTypography
}
