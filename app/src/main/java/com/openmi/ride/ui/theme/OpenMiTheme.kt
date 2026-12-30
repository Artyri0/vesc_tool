package com.openmi.ride.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AccentPreset(val label: String, val seedDark: Color, val seedLight: Color) {
    DYNAMIC("Dynamic", Color(0xFF9ECAFF), Color(0xFF0061A4)),
    COBALT("Cobalt", Color(0xFF8AB4F8), Color(0xFF1A73E8)),
    EMERALD("Emerald", Color(0xFF6DD58C), Color(0xFF146C2E)),
    AMBER("Amber", Color(0xFFFFCA62), Color(0xFF9A5B00)),
    CRIMSON("Crimson", Color(0xFFFF8A80), Color(0xFFB3261E))
}

object ExpressiveMotion {
    fun <T> spatialFast() = spring<T>(dampingRatio = 0.72f, stiffness = 800f)
    fun <T> spatialDefault() = spring<T>(dampingRatio = 0.76f, stiffness = 460f)
    fun <T> effectsFast() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1200f)
}

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

val ExpressiveTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 56.sp,
        lineHeight = 60.sp,
        letterSpacing = (-1.5).sp,
        fontFeatureSettings = "tnum"
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun OpenMiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    preset: AccentPreset = AccentPreset.DYNAMIC,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val baseScheme = when {
        preset == AccentPreset.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkColorScheme(
            primary = preset.seedDark,
            onPrimary = Color(0xFF0A1929),
            primaryContainer = preset.seedDark.copy(alpha = 0.18f),
            onPrimaryContainer = preset.seedDark,
            secondary = Color(0xFFB8C4D4),
            background = Color(0xFF0E1116),
            surface = Color(0xFF13171E),
            surfaceVariant = Color(0xFF1D222B),
            surfaceContainerLow = Color(0xFF151921),
            surfaceContainer = Color(0xFF1A1F28),
            surfaceContainerHigh = Color(0xFF222833),
            onBackground = Color(0xFFF1F4F8),
            onSurface = Color(0xFFF1F4F8),
            onSurfaceVariant = Color(0xFF9AA4B2),
            outline = Color(0xFF2F3746),
            outlineVariant = Color(0xFF232934),
            error = Color(0xFFFF6B6B)
        )
        else -> lightColorScheme(
            primary = preset.seedLight,
            onPrimary = Color.White,
            primaryContainer = preset.seedLight.copy(alpha = 0.14f),
            onPrimaryContainer = preset.seedLight,
            background = Color(0xFFF6F7FA),
            surface = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF2F4F8),
            surfaceContainer = Color(0xFFEBEFF5),
            surfaceContainerHigh = Color(0xFFE2E7F0),
            onBackground = Color(0xFF12161D),
            onSurface = Color(0xFF12161D),
            onSurfaceVariant = Color(0xFF5A6577),
            outline = Color(0xFFD0D7E2),
            outlineVariant = Color(0xFFE2E7F0),
            error = Color(0xFFB3261E)
        )
    }

    // Smooth M3 Expressive color transitions when switching palettes or dark/light mode
    val animPrimary by animateColorAsState(baseScheme.primary, ExpressiveMotion.effectsFast(), label = "primary")
    val animPrimaryContainer by animateColorAsState(baseScheme.primaryContainer, ExpressiveMotion.effectsFast(), label = "primaryContainer")
    val animBg by animateColorAsState(baseScheme.background, ExpressiveMotion.effectsFast(), label = "bg")
    val animSurface by animateColorAsState(baseScheme.surface, ExpressiveMotion.effectsFast(), label = "surface")

    val animatedScheme = baseScheme.copy(
        primary = animPrimary,
        primaryContainer = animPrimaryContainer,
        background = animBg,
        surface = animSurface
    )

    MaterialTheme(
        colorScheme = animatedScheme,
        typography = ExpressiveTypography,
        shapes = ExpressiveShapes,
        content = content
    )
}
