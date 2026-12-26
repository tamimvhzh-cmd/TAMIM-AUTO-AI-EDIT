package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val TamimDarkColorScheme = darkColorScheme(
    primary = GoldPrimary,
    onPrimary = OnGoldDark,
    primaryContainer = GoldContainer,
    onPrimaryContainer = GoldBright,
    secondary = EmeraldBright,
    onSecondary = OnEmeraldLight,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = Color(0xFF9DF0CD),
    tertiary = CrimsonBright,
    onTertiary = OnCrimsonLight,
    tertiaryContainer = CrimsonContainer,
    onTertiaryContainer = Color(0xFFFFB5BF),
    background = RoyalBgAbyss,
    onBackground = IvoryText,
    surface = RoyalSurface,
    onSurface = IvoryText,
    surfaceVariant = RoyalSurfaceElevated,
    onSurfaceVariant = MutedGoldText,
    outline = RoyalSurfaceBorder,
    outlineVariant = Color(0xFF282419),
    error = CrimsonBright,
    onError = OnCrimsonLight,
    errorContainer = CrimsonContainer,
    onErrorContainer = Color(0xFFFFC1C9),
)

val TamimShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TamimAutoEditTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = TamimDarkColorScheme,
        typography = Typography,
        shapes = TamimShapes,
        content = content,
    )
}

fun Modifier.royalCinemaBackground(): Modifier = this.background(
    brush = Brush.verticalGradient(
        colors = listOf(
            RoyalBgCrimson,
            RoyalBgAbyss,
            RoyalBgEmerald,
            RoyalBgAbyss,
        ),
    ),
)

val GoldGradientBrush = Brush.horizontalGradient(
    colors = listOf(GoldDeep, GoldBright, GoldPrimary),
)

val EmeraldGoldGradientBrush = Brush.horizontalGradient(
    colors = listOf(EmeraldDeep, EmeraldPrimary, Color(0xFF2D7A4E)),
)

val CrimsonGoldGradientBrush = Brush.horizontalGradient(
    colors = listOf(CrimsonDeep, CrimsonPrimary, Color(0xFF9C2D1B)),
)
