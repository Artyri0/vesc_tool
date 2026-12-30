package com.openmi.ride.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmi.ride.data.ThemeMode

enum class AccentPreset(val label: String, val darkPrimary: Color, val lightPrimary: Color, val darkTertiary: Color, val lightTertiary: Color) {
    COBALT("Cobalt", Color(0xFF9ECAFF), Color(0xFF0061A4), Color(0xFFD6BEE4), Color(0xFF6B5778)),
    EMERALD("Emerald", Color(0xFF7BDA9B), Color(0xFF006D3B), Color(0xFFA5CCDF), Color(0xFF3E6373)),
    AMBER("Amber", Color(0xFFFFC168), Color(0xFF8A5000), Color(0xFFC5CC92), Color(0xFF5C6333)),
    CRIMSON("Crimson", Color(0xFFFFB3B0), Color(0xFFB3261E), Color(0xFFE5C18D), Color(0xFF755A2F)),
    VIOLET("Violet", Color(0xFFD0BCFF), Color(0xFF6750A4), Color(0xFFEFB8C8), Color(0xFF7D5260))
}

val ExpressiveTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum"
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 36.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OpenMiTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    preset: AccentPreset,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val context = LocalContext.current
    val targetScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkColorScheme(
            primary = preset.darkPrimary,
            onPrimary = Color(0xFF003258),
            primaryContainer = preset.darkPrimary.copy(alpha = 0.22f),
            onPrimaryContainer = preset.darkPrimary,
            secondary = Color(0xFFBBC7DB),
            onSecondary = Color(0xFF253140),
            secondaryContainer = Color(0xFF3B4858),
            onSecondaryContainer = Color(0xFFD7E3F7),
            tertiary = preset.darkTertiary,
            tertiaryContainer = preset.darkTertiary.copy(alpha = 0.20f),
            onTertiaryContainer = preset.darkTertiary,
            background = Color(0xFF0E1117),
            surface = Color(0xFF10131A),
            surfaceContainerLowest = Color(0xFF0A0D12),
            surfaceContainerLow = Color(0xFF151922),
            surfaceContainer = Color(0xFF1A1F29),
            surfaceContainerHigh = Color(0xFF242A36),
            surfaceContainerHighest = Color(0xFF2E3544),
            onBackground = Color(0xFFE3E7EE),
            onSurface = Color(0xFFE3E7EE),
            onSurfaceVariant = Color(0xFFC2C7D0),
            outline = Color(0xFF8C9199),
            outlineVariant = Color(0xFF42474E),
            error = Color(0xFFFFB4AB),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6)
        )
        else -> lightColorScheme(
            primary = preset.lightPrimary,
            onPrimary = Color.White,
            primaryContainer = preset.lightPrimary.copy(alpha = 0.14f),
            onPrimaryContainer = preset.lightPrimary,
            secondary = Color(0xFF535F70),
            secondaryContainer = Color(0xFFD7E3F7),
            onSecondaryContainer = Color(0xFF101C2B),
            tertiary = preset.lightTertiary,
            tertiaryContainer = preset.lightTertiary.copy(alpha = 0.16f),
            onTertiaryContainer = preset.lightTertiary,
            background = Color(0xFFF8F9FC),
            surface = Color(0xFFF8F9FC),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF2F4F9),
            surfaceContainer = Color(0xFFECEFF6),
            surfaceContainerHigh = Color(0xFFE6EAF2),
            surfaceContainerHighest = Color(0xFFDFE4EE),
            onBackground = Color(0xFF191C20),
            onSurface = Color(0xFF191C20),
            onSurfaceVariant = Color(0xFF43474E),
            outline = Color(0xFF73777F),
            outlineVariant = Color(0xFFC3C6CF),
            error = Color(0xFFBA1A1A),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
    }

    val motion = MotionScheme.expressive()
    val effectsSpec = motion.defaultEffectsSpec<Color>()

    val animPrimary by animateColorAsState(targetScheme.primary, effectsSpec, label = "primary")
    val animPrimaryContainer by animateColorAsState(targetScheme.primaryContainer, effectsSpec, label = "primaryContainer")
    val animSurface by animateColorAsState(targetScheme.surface, effectsSpec, label = "surface")
    val animSurfaceLow by animateColorAsState(targetScheme.surfaceContainerLow, effectsSpec, label = "surfaceLow")
    val animSurfaceMid by animateColorAsState(targetScheme.surfaceContainer, effectsSpec, label = "surfaceMid")
    val animSurfaceHigh by animateColorAsState(targetScheme.surfaceContainerHigh, effectsSpec, label = "surfaceHigh")

    val animatedScheme = targetScheme.copy(
        primary = animPrimary,
        primaryContainer = animPrimaryContainer,
        surface = animSurface,
        background = animSurface,
        surfaceContainerLow = animSurfaceLow,
        surfaceContainer = animSurfaceMid,
        surfaceContainerHigh = animSurfaceHigh
    )

    MaterialExpressiveTheme(
        colorScheme = animatedScheme,
        motionScheme = motion,
        typography = ExpressiveTypography,
        content = content
    )
}

/**
 * Tactile M3 Expressive micro-interaction: spring scale-down in draw phase via graphicsLayer
 * (zero recomposition!) + shape-morphing corner radius helper.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun Modifier.tactilePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberMorphingShape(
    selected: Boolean,
    pressed: Boolean = false,
    restRadius: Dp = 24.dp,
    activeRadius: Dp = 12.dp
): Shape {
    val target = when {
        pressed -> 10.dp
        selected -> activeRadius
        else -> restRadius
    }
    val radius by animateDpAsState(
        targetValue = target,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "morphRadius"
    )
    return RoundedCornerShape(radius)
}
