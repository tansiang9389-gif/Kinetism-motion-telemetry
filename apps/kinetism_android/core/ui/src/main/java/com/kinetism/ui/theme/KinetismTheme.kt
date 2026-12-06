package com.kinetism.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kinetism.ui.R

/**
 * One full set of Calm Instrument colours (DESIGN.md). Every colour has one meaning:
 * [primary] is the one action colour and range of motion, [plan] means done, [ink] is a grade
 * the physiotherapist confirmed, [pencil] is what the app only estimates, [attention] means
 * somebody needs to act and [danger] means stop. Contrast and colour-blind separation are
 * checked by `PaletteTest`.
 */
@Immutable
data class KinPalette(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val raised: Color,
    val track: Color,
    val hairline: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val primary: Color,
    val onPrimary: Color,
    val plan: Color,
    val ink: Color,
    val onInk: Color,
    val pencil: Color,
    val attention: Color,
    val danger: Color,
    val onDanger: Color,
    val star: Color,
    /** Opacity of a status colour over the surface behind chips and banners. */
    val tint: Float,
    val body: Color,
    val silhouette: Color,
    val unaffected: Color,
    val noData: Color,
    val axisX: Color,
    val axisY: Color,
    val axisZ: Color,
    val magnitude: Color,
    /** Line colours for several muscles on one chart, in order. */
    val series: List<Color>,
) {
    /** [color] at the chip tint over the surface (the background of chips and banners). */
    fun tinted(color: Color): Color = color.copy(alpha = tint).compositeOver(surface)

    /** Grid and guide lines on a raised well: visible, but quieter than any data line. */
    val guide: Color get() = faint.copy(alpha = GUIDE_ALPHA)

    /**
     * MMT grade 0..5 as an ink ramp: the higher the grade, the deeper the ink. Never red. A fill
     * and edge colour only, never a text colour: low grades sit close to the surface.
     */
    fun gradeColor(grade: Int): Color = lerp(surface, ink, 0.25f + 0.75f * grade.coerceIn(0, 5) / 5f)
}

private const val GUIDE_ALPHA = 0.35f

object Palettes {
    val Dark =
        KinPalette(
            isDark = true,
            canvas = Color(0xFF000000),
            surface = Color(0xFF121716),
            raised = Color(0xFF1B2221),
            track = Color(0xFF283130),
            hairline = Color(0xFF2C3534),
            text = Color(0xFFF3F6F5),
            muted = Color(0xFFA7B3B0),
            faint = Color(0xFF7F8B88),
            primary = Color(0xFF57DBC4),
            onPrimary = Color(0xFF002B24),
            plan = Color(0xFFBDF284),
            ink = Color(0xFFB69CFF),
            onInk = Color(0xFF000000),
            pencil = Color(0xFF8A9592),
            attention = Color(0xFFF78A10),
            danger = Color(0xFFE35F6B),
            onDanger = Color(0xFF000000),
            star = Color(0xFFFFD166),
            tint = 0.12f,
            body = Color(0xFF616D6A),
            silhouette = Color(0xFF232B2A),
            unaffected = Color(0xFF2C3534),
            noData = Color(0xFF3A4442),
            axisX = Color(0xFFFF6B6B),
            axisY = Color(0xFF5BE38E),
            axisZ = Color(0xFF5FA8FF),
            magnitude = Color(0xFFFFD54F),
            series =
            listOf(
                Color(0xFFFF6B6B),
                Color(0xFF6BD36B),
                Color(0xFFFFD54F),
                Color(0xFF5FA8FF),
                Color(0xFFC792EA),
                Color(0xFFFF9E64),
                Color(0xFF57DBC4),
                Color(0xFFF78FB3),
            ),
        )

    val Light =
        KinPalette(
            isDark = false,
            canvas = Color(0xFFF3F5F4),
            surface = Color(0xFFFFFFFF),
            raised = Color(0xFFEEF2F1),
            track = Color(0xFFDCE3E1),
            hairline = Color(0xFFDCE2E0),
            text = Color(0xFF0F1514),
            muted = Color(0xFF4D5A57),
            faint = Color(0xFF5E6A67),
            primary = Color(0xFF00796B),
            onPrimary = Color(0xFFFFFFFF),
            plan = Color(0xFF26541C),
            ink = Color(0xFF6A4FD1),
            onInk = Color(0xFFFFFFFF),
            pencil = Color(0xFF3B4643),
            attention = Color(0xFF9F5C0C),
            danger = Color(0xFFBA293B),
            onDanger = Color(0xFFFFFFFF),
            star = Color(0xFFB07A00),
            tint = 0.10f,
            body = Color(0xFF7C8784),
            silhouette = Color(0xFFDCE3E1),
            unaffected = Color(0xFFCBD4D1),
            noData = Color(0xFFC3CCC9),
            axisX = Color(0xFFC62828),
            axisY = Color(0xFF2E7D32),
            axisZ = Color(0xFF1565C0),
            magnitude = Color(0xFF8D6E00),
            series =
            listOf(
                Color(0xFFC62828),
                Color(0xFF2E7D32),
                Color(0xFF8D6E00),
                Color(0xFF1565C0),
                Color(0xFF7B1FA2),
                Color(0xFFC25100),
                Color(0xFF00796B),
                Color(0xFFAD1457),
            ),
        )
}

/** The palette in use; outside [KinetismTheme] (previews, plain tests) it is the dark one. */
val LocalKinPalette = staticCompositionLocalOf { Palettes.Dark }

/** How the app looks: follow the phone, or always Black (dark) or White (light). */
enum class Appearance(
    val key: String,
    val label: String,
) {
    SYSTEM("system", "Match phone"),
    BLACK("black", "Black"),
    WHITE("white", "White"),
    ;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        BLACK -> true
        WHITE -> false
    }

    companion object {
        /** Unknown, empty or missing values (an older or damaged setting) follow the phone. */
        fun fromKey(key: String?): Appearance = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/**
 * The current palette's colours under their long-standing names. `Warn` is now the attention
 * colour, `Error` the stop colour, `Good` the plan (done) colour and `Deep` the inner well
 * behind drawings; read [LocalKinPalette] directly where a plain (non-composable) value is needed.
 */
object Kin {
    val palette: KinPalette
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current
    val Bg: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.canvas
    val Surface: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.surface
    val SurfaceHi: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.raised
    val Deep: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.raised
    val Track: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.track
    val Hairline: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.hairline
    val Accent: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.primary
    val OnPrimary: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.onPrimary
    val AccentDark: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.run { tinted(primary) }
    val Text: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.text
    val Muted: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.muted
    val Faint: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.faint
    val Warn: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.attention
    val Error: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.danger
    val Good: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.plan
    val Ink: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.ink
    val OnInk: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.onInk
    val Pencil: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.pencil
    val Star: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.star
    val NoData: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.noData
    val Body: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.body
    val Silhouette: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.silhouette
    val Unaffected: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.unaffected
    val AxisX: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.axisX
    val AxisY: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.axisY
    val AxisZ: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.axisZ
    val Magnitude: Color
        @Composable @ReadOnlyComposable
        get() = LocalKinPalette.current.magnitude

    /** MMT grade colours 0..5 as an ink ramp (see [KinPalette.gradeColor]). */
    @Composable
    @ReadOnlyComposable
    fun gradeColor(grade: Int): Color = LocalKinPalette.current.gradeColor(grade)
}

/** Atkinson Hyperlegible Next (Braille Institute, OFL): every word. */
val AtkinsonNext =
    FontFamily(
        Font(R.font.atkinson_next_regular, FontWeight.Normal),
        Font(R.font.atkinson_next_bold, FontWeight.Bold),
    )

/** Barlow Semi Condensed (OFL): numbers and data labels, readable at a distance. */
val BarlowSemiCondensed =
    FontFamily(
        Font(R.font.barlow_semi_condensed_semibold, FontWeight.SemiBold),
        Font(R.font.barlow_semi_condensed_bold, FontWeight.Bold),
    )

/** Atkinson Hyperlegible Mono (OFL): codes, dates, initials and the live angle. */
val AtkinsonMono =
    FontFamily(
        Font(R.font.atkinson_mono_medium, FontWeight.Medium),
        Font(R.font.atkinson_mono_bold, FontWeight.Bold),
    )

/** Number and code styles outside the Material type scale. Live numbers use tabular digits. */
object KinType {
    /** The count in the middle of the plan arc (Today). */
    val hero = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 62.sp, lineHeight = 58.sp, fontFeatureSettings = "tnum")
    val metricHero = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 64.sp, lineHeight = 64.sp, fontFeatureSettings = "tnum")

    /** A tile's value (Shoulder 96°, Strength 3−). */
    val tile = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 52.sp, lineHeight = 52.sp, fontFeatureSettings = "tnum")
    val metric = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 48.sp, fontFeatureSettings = "tnum")

    /** The unit beside a tile value (°) and the "/4" of a count. */
    val unit = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 30.sp, fontFeatureSettings = "tnum")
    val metricSmall = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp, fontFeatureSettings = "tnum")

    /** Small counts on a tile ("8×", "88%") and the grade fan's numerals. */
    val count = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum")
    val label = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.06.em)
    val mono = TextStyle(fontFamily = AtkinsonMono, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, fontFeatureSettings = "zero")
}

private val typography =
    Typography(
        displaySmall = TextStyle(fontFamily = BarlowSemiCondensed, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp, fontFeatureSettings = "tnum"),
        headlineLarge = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
        headlineMedium = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
        headlineSmall = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
        titleSmall = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp),
        bodyLarge = TextStyle(fontFamily = AtkinsonNext, fontSize = 18.sp, lineHeight = 26.sp),
        bodyMedium = TextStyle(fontFamily = AtkinsonNext, fontSize = 16.sp, lineHeight = 24.sp),
        bodySmall = TextStyle(fontFamily = AtkinsonNext, fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp),
        labelMedium = KinType.label,
        labelSmall = TextStyle(fontFamily = AtkinsonNext, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp),
    )

private val shapes =
    Shapes(
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

private fun KinPalette.colorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = tinted(primary),
        onPrimaryContainer = primary,
        inversePrimary = if (isDark) Palettes.Light.primary else Palettes.Dark.primary,
        secondary = muted,
        onSecondary = canvas,
        secondaryContainer = raised,
        onSecondaryContainer = text,
        tertiary = attention,
        onTertiary = canvas,
        background = canvas,
        onBackground = text,
        surface = canvas,
        onSurface = text,
        surfaceVariant = raised,
        onSurfaceVariant = muted,
        surfaceTint = primary,
        inverseSurface = text,
        inverseOnSurface = canvas,
        error = danger,
        onError = onDanger,
        errorContainer = tinted(danger),
        onErrorContainer = danger,
        outline = faint,
        outlineVariant = hairline,
        scrim = Color.Black,
        surfaceBright = raised,
        surfaceDim = canvas,
        surfaceContainerLowest = canvas,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        // Dialogs sit like tiles, so the raised wells and buttons inside them stay visible.
        surfaceContainerHigh = surface,
        surfaceContainerHighest = raised,
    )
}

/**
 * Calm Instrument (DESIGN.md) in Black ([dark]) or White. The 3D game always renders inside
 * `KinetismTheme(dark = true)`, whatever the app's appearance.
 */
@Composable
fun KinetismTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (dark) Palettes.Dark else Palettes.Light
    CompositionLocalProvider(LocalKinPalette provides palette) {
        MaterialTheme(colorScheme = palette.colorScheme(), typography = typography, shapes = shapes, content = content)
    }
}
