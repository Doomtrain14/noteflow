package com.noteflow.app.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.noteflow.app.R

data class AccentPreset(val name: String, val hex: String)

val NOTEFLOW_ACCENT_PRESETS: List<AccentPreset> = listOf(
    AccentPreset("Blue", "#448AFF"),
    AccentPreset("Cyan", "#0891B2"),
    AccentPreset("Teal", "#0D9488"),
    AccentPreset("Emerald", "#10B981"),
    AccentPreset("Amber", "#F59E0B"),
    AccentPreset("Orange", "#F97316"),
    AccentPreset("Coral", "#F43F5E"),
    AccentPreset("Red", "#EA4335"),
    AccentPreset("Violet", "#7C3AED"),
)

object NoteFlowColors {
    val DefaultAccent = Color(0xFF448AFF)
    val DangerRed = Color(0xFFEA4335)
    val VaultViolet = Color(0xFF7C3AED)
    val SuccessGreen = Color(0xFF10B981)

    // Sanka Gallery Daylight (Light)
    val CanvasLight = Color(0xFFF6F7F9)
    val SurfaceLight = Color(0xFFFFFFFF)
    val ElevatedLight = Color(0xFFEEF0F5)
    val BorderLight = Color(0xFF0F131A).copy(alpha = 0.10f)
    val TextPrimaryLight = Color(0xFF0F131A)
    val TextSecondaryLight = Color(0xFF525B6B)

    // Sanka One Dark Pro (Dark)
    val CanvasDark = Color(0xFF282C34)
    val SurfaceDark = Color(0xFF2C313A)
    val ChromeDark = Color(0xFF21252B)
    val ElevatedDark = Color(0xFF323842)
    val BorderDark = Color(0xFFABB2BF).copy(alpha = 0.20f)
    val TextPrimaryDark = Color(0xFFDCDFE4)
    val TextSecondaryDark = Color(0xFFABB2BF)

    fun parseHex(hex: String, fallback: Color = DefaultAccent): Color = try {
        val clean = hex.removePrefix("#")
        val parsed = clean.toLong(16)
        when (clean.length) {
            6 -> Color((0xFF000000L or parsed).toInt())
            8 -> Color(parsed.toInt())
            else -> fallback
        }
    } catch (_: Throwable) {
        fallback
    }

    fun noteTint(color: String, dark: Boolean): Pair<Color, Color> = when (color) {
        "red" -> if (dark) Color(0x527F1D1D) to Color(0x47F87171) else Color(0xFFFEF2F2) to Color(0xFFFECACA)
        "orange" -> if (dark) Color(0x527C2D12) to Color(0x47FB923C) else Color(0xFFFFF7ED) to Color(0xFFFED7AA)
        "yellow" -> if (dark) Color(0x52713F12) to Color(0x47FACC15) else Color(0xFFFEFCE8) to Color(0xFFFEF08A)
        "green" -> if (dark) Color(0x52064E3B) to Color(0x4734D399) else Color(0xFFECFDF5) to Color(0xFFA7F3D0)
        "teal" -> if (dark) Color(0x52134E4A) to Color(0x472DD4BF) else Color(0xFFF0FDFA) to Color(0xFF99F6E4)
        "blue" -> if (dark) Color(0x521E3A8A) to Color(0x4760A5FA) else Color(0xFFEFF6FF) to Color(0xFFBFDBFE)
        "purple" -> if (dark) Color(0x524C1D95) to Color(0x47A78BFA) else Color(0xFFF5F3FF) to Color(0xFFDDD6FE)
        "pink" -> if (dark) Color(0x52831843) to Color(0x47F472B6) else Color(0xFFFDF2F8) to Color(0xFFFBCFE8)
        else -> if (dark) SurfaceDark to BorderDark else SurfaceLight to BorderLight
    }

    val noteColorSwatches: List<Pair<String, Color>> = listOf(
        "default" to Color(0xFF94A3B8),
        "red" to Color(0xFFEF4444),
        "orange" to Color(0xFFF97316),
        "yellow" to Color(0xFFEAB308),
        "green" to Color(0xFF10B981),
        "teal" to Color(0xFF0D9488),
        "blue" to Color(0xFF3B82F6),
        "purple" to Color(0xFF8B5CF6),
        "pink" to Color(0xFFEC4899)
    )
}

@OptIn(ExperimentalTextApi::class)
val OutfitFontFamily = FontFamily(
    Font(resId = R.font.outfit_variable, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(resId = R.font.outfit_variable, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(resId = R.font.outfit_variable, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(resId = R.font.outfit_variable, weight = FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

private fun outfit(size: Float, line: Float, weight: FontWeight, tracking: Float = 0f) = TextStyle(
    fontFamily = OutfitFontFamily,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = tracking.sp
)

private val NoteFlowTypography = Typography(
    displayLarge = outfit(44f, 52f, FontWeight.Bold, -0.8f),
    displayMedium = outfit(36f, 44f, FontWeight.Bold, -0.6f),
    displaySmall = outfit(30f, 38f, FontWeight.Bold, -0.5f),
    headlineLarge = outfit(28f, 34f, FontWeight.Bold, -0.5f),
    headlineMedium = outfit(24f, 30f, FontWeight.Bold, -0.4f),
    headlineSmall = outfit(20f, 26f, FontWeight.Bold, -0.3f),
    titleLarge = outfit(18f, 24f, FontWeight.Bold, -0.25f),
    titleMedium = outfit(15f, 20f, FontWeight.SemiBold),
    titleSmall = outfit(14.5f, 19f, FontWeight.SemiBold),
    bodyLarge = outfit(15f, 22f, FontWeight.Normal),
    bodyMedium = outfit(13.5f, 20f, FontWeight.Normal),
    bodySmall = outfit(12f, 17f, FontWeight.Normal),
    labelLarge = outfit(13.5f, 18f, FontWeight.SemiBold),
    labelMedium = outfit(12.5f, 16f, FontWeight.SemiBold),
    labelSmall = outfit(11f, 14f, FontWeight.Medium)
)

private const val IOS_POINTS_PER_INCH = 156f

internal fun comfortableDensityScale(shortSidePx: Int, density: Float, xdpi: Float, ydpi: Float, densityDpi: Int): Float {
    if (density <= 0f || shortSidePx <= 0) return 1f
    val widthDp = shortSidePx / density
    if (widthDp >= 600f) return 1f
    val panelDpi = (xdpi + ydpi) / 2f
    val panelKnown = panelDpi in 200f..800f && kotlin.math.abs(panelDpi - densityDpi) > 3f
    val targetDp = if (panelKnown) (shortSidePx / panelDpi * IOS_POINTS_PER_INCH).coerceIn(360f, 440f) else 412f
    return (widthDp / targetDp).coerceIn(0.88f, 1f)
}

@Composable
private fun ProvideComfortableDensity(content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val config = LocalConfiguration.current
    val metrics = LocalContext.current.resources.displayMetrics
    val scale = remember(base.density, config.screenWidthDp, config.screenHeightDp, metrics.xdpi, metrics.ydpi) {
        comfortableDensityScale(
            shortSidePx = minOf(metrics.widthPixels, metrics.heightPixels),
            density = metrics.density,
            xdpi = metrics.xdpi,
            ydpi = metrics.ydpi,
            densityDpi = metrics.densityDpi
        )
    }
    if (scale >= 0.999f) {
        content()
    } else {
        CompositionLocalProvider(LocalDensity provides Density(base.density * scale, base.fontScale), content = content)
    }
}

private val NoteFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp)
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Lets full-screen overlays on a black backdrop (the photo viewer) force light system-bar icons. */
object NoteFlowSystemBars {
    var forceLightIcons by mutableStateOf(false)
}

@Composable
private fun animatedColor(target: Color): Color =
    animateColorAsState(target, animationSpec = tween(200), label = "themeColor").value

/** Theme and accent switches cross-fade instead of snapping. */
@Composable
private fun ColorScheme.animated(): ColorScheme = copy(
    primary = animatedColor(primary),
    onPrimary = animatedColor(onPrimary),
    primaryContainer = animatedColor(primaryContainer),
    onPrimaryContainer = animatedColor(onPrimaryContainer),
    background = animatedColor(background),
    onBackground = animatedColor(onBackground),
    surface = animatedColor(surface),
    onSurface = animatedColor(onSurface),
    surfaceVariant = animatedColor(surfaceVariant),
    onSurfaceVariant = animatedColor(onSurfaceVariant),
    outline = animatedColor(outline),
    outlineVariant = animatedColor(outlineVariant),
    secondaryContainer = animatedColor(secondaryContainer),
    onSecondaryContainer = animatedColor(onSecondaryContainer),
    surfaceContainerLowest = animatedColor(surfaceContainerLowest),
    surfaceContainerLow = animatedColor(surfaceContainerLow),
    surfaceContainer = animatedColor(surfaceContainer),
    surfaceContainerHigh = animatedColor(surfaceContainerHigh),
    surfaceContainerHighest = animatedColor(surfaceContainerHighest),
    inverseSurface = animatedColor(inverseSurface),
    inverseOnSurface = animatedColor(inverseOnSurface),
    error = animatedColor(error)
)

@Composable
fun NoteFlowTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    accentColorHex: String = "#448AFF",
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val accent = NoteFlowColors.parseHex(accentColorHex, NoteFlowColors.DefaultAccent)

    val targetScheme = if (useDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = accent.copy(alpha = 0.20f),
            onPrimaryContainer = Color(0xFFBFDBFE),
            background = NoteFlowColors.CanvasDark,
            onBackground = NoteFlowColors.TextPrimaryDark,
            surface = NoteFlowColors.SurfaceDark,
            onSurface = NoteFlowColors.TextPrimaryDark,
            surfaceVariant = NoteFlowColors.ElevatedDark,
            onSurfaceVariant = NoteFlowColors.TextSecondaryDark,
            outline = NoteFlowColors.BorderDark,
            outlineVariant = NoteFlowColors.BorderDark,
            secondaryContainer = accent.copy(alpha = 0.22f),
            onSecondaryContainer = NoteFlowColors.TextPrimaryDark,
            // Material containers (menus, dialogs, switch tracks) built from the One Dark Pro tokens.
            surfaceContainerLowest = NoteFlowColors.ChromeDark,
            surfaceContainerLow = NoteFlowColors.SurfaceDark,
            surfaceContainer = NoteFlowColors.ElevatedDark,
            surfaceContainerHigh = NoteFlowColors.ElevatedDark,
            surfaceContainerHighest = Color(0xFF3A414C),
            inverseSurface = NoteFlowColors.TextPrimaryDark,
            inverseOnSurface = NoteFlowColors.ChromeDark,
            error = Color(0xFFE06C75),
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = accent.copy(alpha = 0.14f),
            onPrimaryContainer = accent,
            background = NoteFlowColors.CanvasLight,
            onBackground = NoteFlowColors.TextPrimaryLight,
            surface = NoteFlowColors.SurfaceLight,
            onSurface = NoteFlowColors.TextPrimaryLight,
            surfaceVariant = NoteFlowColors.ElevatedLight,
            onSurfaceVariant = NoteFlowColors.TextSecondaryLight,
            outline = NoteFlowColors.BorderLight,
            outlineVariant = NoteFlowColors.BorderLight,
            secondaryContainer = accent.copy(alpha = 0.14f),
            onSecondaryContainer = accent,
            // Material containers (menus, dialogs, switch tracks) built from the Gallery Daylight tokens.
            surfaceContainerLowest = NoteFlowColors.SurfaceLight,
            surfaceContainerLow = NoteFlowColors.CanvasLight,
            surfaceContainer = NoteFlowColors.SurfaceLight,
            surfaceContainerHigh = NoteFlowColors.SurfaceLight,
            surfaceContainerHighest = NoteFlowColors.ElevatedLight,
            inverseSurface = NoteFlowColors.SurfaceDark,
            inverseOnSurface = NoteFlowColors.TextPrimaryDark,
            error = Color(0xFFE11D48),
            onError = Color.White
        )
    }

    val scheme = targetScheme.animated()

    val view = LocalView.current
    val lightIcons = !useDark && !NoteFlowSystemBars.forceLightIcons
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightIcons
                isAppearanceLightNavigationBars = lightIcons
            }
        }
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = NoteFlowTypography,
        shapes = NoteFlowShapes
    ) {
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground) {
            ProvideComfortableDensity(content)
        }
    }
}
