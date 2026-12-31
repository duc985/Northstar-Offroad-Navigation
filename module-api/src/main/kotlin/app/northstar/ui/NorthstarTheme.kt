package app.northstar.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.northstar.module.R

/**
 * "Northstar Night": dark petrol surfaces, one bright accent, thin light lines instead of shadows.
 * The menu, the menu bar, dialogs and the cards on the map all use it – calm on the map, readable at night.
 */
object NorthstarColors {
    /** Menu, panel and menu bar background. */
    val Night = Color(0xFF04141B)
    /** Tiles and cards (dark, so the texts on them keep a high contrast in sunlight). */
    val Tile = Color(0xFF0A2C39)
    /** Raised elements on tiles (buttons, fields). */
    val Raised = Color(0xFF124253)
    /** Fields set into a tile (next curve, what is left of the track): darker than the tile around them. */
    val Inset = Color(0xFF071F29)
    /** Thin outline of tiles (white at 7 %). */
    val Line = Color(0x12FFFFFF)
    val Text = Color(0xFFF7FBFC)
    /** Secondary text: light, at least 9:1 on [Tile] (WCAG AAA). */
    val Muted = Color(0xFFD8E8ED)
    val Danger = Color(0xFFFF7A6B)
    val Warn = Color(0xFFFFB93C)
    /** The field behind the symbol of "SOS": the same in every accent, so it is found at once. White symbol on it. */
    val Sos = Color(0xFFC62828)
    /** Texts and symbols on a field in one of the signal colors ([Trail], [Warn], [Danger]). */
    val OnSignal = Color(0xFF1C1300)
    /** "follow paused" highlight on the menu bar. */
    val Attention = Color(0xFFFFD54F)
    val Petrol = Color(0xFF255B69)

    /** Cards on the map: [Tile] slightly see-through. */
    val MapCard = Color(0xF00A2C39)
    val MapCardLine = Color(0x1FFFFFFF)

    /** "All fine": enough fuel, good GPS, easy curve. */
    val Trail = Color(0xFF6FE68A)
}

/**
 * The one bright accent – chosen in the settings. Red and orange keep their full color at 5:1 and 6:1 on the night
 * background (lighter tones would turn pink and look like [NorthstarColors.Danger]); texts on them are dark.
 */
enum class NorthstarAccent(val label: String, val colors: AccentColors) {
    ICE("Ice blue", AccentColors(Color(0xFF8EE6F5), Color(0xFF052730), Color(0xFF1F5666), Color(0xFF0F2C38))),
    RED("Rally Red", AccentColors(Color(0xFFFF3B30), Color(0xFF09161D), Color(0xFF5E1A18), Color(0xFF2C1214))),
    ORANGE("Enduro Orange", AccentColors(Color(0xFFFF6600), Color(0xFF09161D), Color(0xFF60300F), Color(0xFF2C1B12))),
    GREEN("Trail Green", AccentColors(Color(0xFF4CD137), Color(0xFF062008), Color(0xFF1C4F22), Color(0xFF0F2A18)));

    companion object {
        /** The accent saved under its [name]; before 0.5.4 a number was saved ([old]: 1 = lime, 2 = wallpaper colors). */
        fun saved(name: String?, old: Int): NorthstarAccent =
            entries.firstOrNull { it.name == name } ?: if (name == null && old == 1) GREEN else ICE
    }
}

/** WCAG contrast ratio of two opaque colors (1..21). */
fun contrast(a: Color, b: Color): Double {
    val la = a.luminance() + 0.05; val lb = b.luminance() + 0.05
    return maxOf(la, lb) / minOf(la, lb)
}

/**
 * Colors of an accent: [accent] itself, [onAccent] for text and icons on it, [soft] (tinted background of
 * switched-on tiles and icon squares) and the gradient of the followed-track card ([heroTop] → [heroBottom]).
 */
class AccentColors(val accent: Color, val onAccent: Color, val heroTop: Color, val heroBottom: Color) {
    val soft: Color = accent.copy(alpha = 0.14f)
    /** Fill of the selected one of several buttons, and of the small field behind a button's symbol. */
    val selected: Color = accent.copy(alpha = 0.24f).compositeOver(NorthstarColors.Tile)
    val chip: Color = accent.copy(alpha = 0.17f).compositeOver(NorthstarColors.Inset)
    /** Texts and symbols in the accent color on a dark button: a little lighter where the accent is a deep one. */
    val ink: Color by lazy { // lazy: [contrast] sits beside the color scheme, which needs the accents itself
        (0..10).map { lerp(accent, Color.White, it * 0.05f) }.first { contrast(it, NorthstarColors.Tile) >= 4.5 }
    }
}

private val LocalNorthstarAccent = staticCompositionLocalOf { NorthstarAccent.ICE }
private val LocalAccentColors = staticCompositionLocalOf { NorthstarAccent.ICE.colors }

/** Colors of the current accent (set by [NorthstarDarkTheme]). */
val accentColors: AccentColors
    @Composable @ReadOnlyComposable get() = LocalAccentColors.current

private val darkScheme = darkColorScheme(
    primary = NorthstarAccent.ICE.colors.accent, onPrimary = NorthstarAccent.ICE.colors.onAccent,
    primaryContainer = Color(0xFF1A5466), onPrimaryContainer = Color.White,
    inversePrimary = NorthstarColors.Petrol,
    secondary = Color(0xFFA9CBD6), onSecondary = NorthstarAccent.ICE.colors.onAccent,
    secondaryContainer = NorthstarColors.Raised, onSecondaryContainer = NorthstarColors.Text,
    tertiary = Color(0xFFA8C8B9), onTertiary = Color(0xFF13201B),
    tertiaryContainer = Color(0xFF3F5A51), onTertiaryContainer = Color.White,
    background = NorthstarColors.Night, onBackground = NorthstarColors.Text,
    surface = NorthstarColors.Night, onSurface = NorthstarColors.Text,
    surfaceVariant = NorthstarColors.Raised, onSurfaceVariant = NorthstarColors.Muted,
    surfaceContainerLowest = Color(0xFF030E13),
    surfaceContainerLow = Color(0xFF07212B),
    surfaceContainer = Color(0xFF08242F),
    surfaceContainerHigh = NorthstarColors.Tile,
    surfaceContainerHighest = NorthstarColors.Raised,
    surfaceBright = Color(0xFF1B4F61),
    outline = Color(0xFF5B7F8C), outlineVariant = Color(0xFF1C4554),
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
    val colors = a.colors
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
