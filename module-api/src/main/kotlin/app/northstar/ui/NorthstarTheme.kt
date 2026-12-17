package app.northstar.ui

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.northstar.module.R

/**
 * "Northstar Night": dark petrol surfaces, one bright ice accent, thin light lines instead of shadows.
 * The menu, the menu bar, dialogs and the cards on the map all use it – calm on the map, readable at night.
 */
object NorthstarColors {
    /** Menu, panel and menu bar background. */
    val Night = Color(0xFF09161D)
    /** Tiles and cards (dark, so the texts on them keep a high contrast in sunlight). */
    val Tile = Color(0xFF0C1C23)
    /** Raised elements on tiles (buttons, fields). */
    val Raised = Color(0xFF163039)
    /** Thin outline of tiles (white at 7 %). */
    val Line = Color(0x12FFFFFF)
    val Text = Color(0xFFF7FBFC)
    /** Secondary text: light, at least 9:1 on [Tile] (WCAG AAA). */
    val Muted = Color(0xFFC4D3D8)
    val Danger = Color(0xFFFF7A6B)
    val Warn = Color(0xFFFFB547)
    /** "follow paused" highlight on the menu bar. */
    val Attention = Color(0xFFFFD54F)
    val Petrol = Color(0xFF255B69)

    /** Cards on the map: [Night] slightly see-through. */
    val MapCard = Color(0xEB09161D)
    val MapCardLine = Color(0x1FFFFFFF)

    // Surface classes (track coloring, surface tile)
    val Paved = Color(0xFFA9B7BE)
    val Gravel = Color(0xFFE7B65C)
    val Unpaved = Color(0xFFB97F4B)
    val Trail = Color(0xFF79D98A)
}

/** The one bright accent – chosen in Map style. [SYSTEM] takes Android's wallpaper colors (Android 12+), else ice blue. */
enum class NorthstarAccent(val label: String, val colors: AccentColors) {
    ICE("Ice blue", AccentColors(Color(0xFF8EE6F5), Color(0xFF052730), Color(0xFF1F5666), Color(0xFF0F2C38))),
    LIME("Trail lime", AccentColors(Color(0xFFC9F26A), Color(0xFF1C2A00), Color(0xFF24453A), Color(0xFF10251F))),
    SYSTEM("System", ICE.colors);

    companion object {
        /** The choices on this device: "System" needs Android 12 (wallpaper colors). */
        val available: List<NorthstarAccent> get() = if (Build.VERSION.SDK_INT >= 31) entries else entries - SYSTEM
    }
}

/**
 * Colors of an accent on this device. [NorthstarAccent.SYSTEM]: the wallpaper palette of Android 12+ (its dark-theme
 * primary, a light tone), made readable on Northstar's dark cards by [readableAccent]; older Android: ice blue.
 */
@Composable
fun resolveAccent(accent: NorthstarAccent): AccentColors {
    if (accent != NorthstarAccent.SYSTEM || Build.VERSION.SDK_INT < 31) return accent.colors
    val context = LocalContext.current
    val config = LocalConfiguration.current // the palette changes with the wallpaper (Android recreates the screen)
    return remember(context, config) {
        val s = dynamicDarkColorScheme(context)
        readableAccent(s.primary, s.onPrimary, s.primaryContainer, s.primaryContainer.blendWith(NorthstarColors.Night, 0.6f))
    }
}

/**
 * Accent colors that stay readable in sunlight: the accent at least 7:1 against Northstar's night background (lightened
 * towards white if needed), text on it at least 4.5:1 (else Northstar's night color).
 */
fun readableAccent(accent: Color, onAccent: Color, heroTop: Color, heroBottom: Color): AccentColors {
    var a = accent
    var step = 0
    while (contrast(a, NorthstarColors.Night) < 7.0 && step++ < 20) a = a.blendWith(Color.White, 0.1f)
    val on = if (contrast(onAccent, a) >= 4.5) onAccent else NorthstarColors.Night
    return AccentColors(a, on, heroTop, heroBottom)
}

/** WCAG contrast ratio of two opaque colors (1..21). */
fun contrast(a: Color, b: Color): Double {
    val la = a.luminance() + 0.05; val lb = b.luminance() + 0.05
    return (maxOf(la, lb) / minOf(la, lb)).toDouble()
}

private fun Color.blendWith(other: Color, f: Float) =
    Color(red + (other.red - red) * f, green + (other.green - green) * f, blue + (other.blue - blue) * f, 1f)

/**
 * Colors of an accent: [accent] itself, [onAccent] for text and icons on it, [soft] (tinted background of
 * switched-on tiles and icon squares) and the gradient of the followed-track card ([heroTop] → [heroBottom]).
 */
class AccentColors(val accent: Color, val onAccent: Color, val heroTop: Color, val heroBottom: Color) {
    val soft: Color = accent.copy(alpha = 0.14f)
}

private val LocalNorthstarAccent = staticCompositionLocalOf { NorthstarAccent.ICE }
private val LocalAccentColors = staticCompositionLocalOf { NorthstarAccent.ICE.colors }

/** Colors of the current accent (set by [NorthstarDarkTheme]). */
val accentColors: AccentColors
    @Composable @ReadOnlyComposable get() = LocalAccentColors.current

private val darkScheme = darkColorScheme(
    primary = NorthstarAccent.ICE.colors.accent, onPrimary = NorthstarAccent.ICE.colors.onAccent,
    primaryContainer = Color(0xFF1A4A58), onPrimaryContainer = Color.White,
    inversePrimary = NorthstarColors.Petrol,
    secondary = Color(0xFFA9CBD6), onSecondary = NorthstarAccent.ICE.colors.onAccent,
    secondaryContainer = NorthstarColors.Raised, onSecondaryContainer = NorthstarColors.Text,
    tertiary = Color(0xFFA8C8B9), onTertiary = Color(0xFF13201B),
    tertiaryContainer = Color(0xFF3F5A51), onTertiaryContainer = Color.White,
    background = NorthstarColors.Night, onBackground = NorthstarColors.Text,
    surface = NorthstarColors.Night, onSurface = NorthstarColors.Text,
    surfaceVariant = NorthstarColors.Raised, onSurfaceVariant = NorthstarColors.Muted,
    surfaceContainerLowest = Color(0xFF060F14),
    surfaceContainerLow = Color(0xFF0C1C24),
    surfaceContainer = Color(0xFF0E2029),
    surfaceContainerHigh = NorthstarColors.Tile,
    surfaceContainerHighest = NorthstarColors.Raised,
    surfaceBright = Color(0xFF1D3A45),
    outline = Color(0xFF55707A), outlineVariant = Color(0xFF1B3039),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
)

/** High contrast (option "High contrast", bright sunlight): secondary texts and lines much brighter. */
private val darkHighContrast = darkScheme.copy(
    onSurfaceVariant = Color(0xFFE3EDF0),
    outline = Color(0xFF9DB7C1), outlineVariant = Color(0xFF55798A),
)

/** Inter (SIL Open Font License, module-api/licenses), one variable font file for all weights. */
private fun inter(display: Boolean) = FontFamily(
    listOf(400, 500, 600, 700, 800).map { w ->
        Font(
            R.font.inter, FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", if (display) 32f else 14f)),
        )
    },
)

/** Body text. */
val InterText = inter(display = false)
/** Large titles and numbers: Inter's display cut, tighter. */
val InterDisplay = inter(display = true)

private val typography = Typography().let { t ->
    fun TextStyle.text() = copy(fontFamily = InterText)
    fun TextStyle.display(weight: FontWeight, spacing: Float = -0.5f) =
        copy(fontFamily = InterDisplay, fontWeight = weight, letterSpacing = spacing.sp)
    Typography(
        displayLarge = t.displayLarge.display(FontWeight.ExtraBold, -1.5f),
        displayMedium = t.displayMedium.display(FontWeight.ExtraBold, -1.5f),
        displaySmall = t.displaySmall.display(FontWeight.ExtraBold, -1f),
        headlineLarge = t.headlineLarge.display(FontWeight.Bold),
        headlineMedium = t.headlineMedium.display(FontWeight.ExtraBold),
        headlineSmall = t.headlineSmall.display(FontWeight.Bold, -0.3f),
        titleLarge = t.titleLarge.display(FontWeight.Bold, -0.3f),
        titleMedium = t.titleMedium.text().copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleSmall = t.titleSmall.text().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.text().copy(letterSpacing = 0.sp),
        bodyMedium = t.bodyMedium.text().copy(letterSpacing = 0.sp),
        bodySmall = t.bodySmall.text().copy(letterSpacing = 0.sp),
        labelLarge = t.labelLarge.text().copy(fontWeight = FontWeight.SemiBold),
        labelMedium = t.labelMedium.text().copy(fontWeight = FontWeight.SemiBold),
        labelSmall = t.labelSmall.text().copy(fontWeight = FontWeight.SemiBold),
    )
}

/**
 * The whole app: dark "Northstar Night" with [accent] (null: the accent of the theme around it), surfaces in [style]
 * (null: the one around it), [highContrast] brightens secondary texts and lines.
 */
@Composable
fun NorthstarDarkTheme(highContrast: Boolean = false, accent: NorthstarAccent? = null, style: UiStyle? = null, content: @Composable () -> Unit) {
    val a = accent ?: LocalNorthstarAccent.current
    val colors = resolveAccent(a)
    val base = if (highContrast) darkHighContrast else darkScheme
    val scheme = base.copy(primary = colors.accent, onPrimary = colors.onAccent, onSecondary = colors.onAccent)
    CompositionLocalProvider(LocalNorthstarAccent provides a, LocalAccentColors provides colors, LocalUiStyle provides (style ?: LocalUiStyle.current)) {
        MaterialTheme(colorScheme = scheme, typography = typography) {
            // Focus frame for remote controls (keyboard focus), ripple on touch as before
            val indication = remember(colors) { FocusFrameIndication(Color(0xFFFFC94D)) }
            CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides indication, content = content)
        }
    }
}
