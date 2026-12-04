package com.kinetism.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Kinetism colours, shared with the desktop app (`theme.rs`) and the original dashboard. */
object Kin {
    val Bg = Color(0xFF101B22)
    val Surface = Color(0xFF192A33)
    val SurfaceHi = Color(0xFF223A46)
    val Deep = Color(0xFF0B141A)
    val Accent = Color(0xFF57DBC4)
    val AccentDark = Color(0xFF0E2E2A)
    val Text = Color(0xFFF0F6F8)
    val Muted = Color(0xFFB7C9D1)
    val Faint = Color(0xFF8FA3AD)
    val Warn = Color(0xFFFFC15E)
    val Error = Color(0xFFFFB4AB)
    val Good = Color(0xFF8BE08F)
    val NoData = Color(0xFF3A4B55)
    val Body = Color(0xFF3D5562)
    val Silhouette = Color(0xFF2B3E49)
    val Unaffected = Color(0xFF334752)
    val AxisX = Color(0xFFFF6B6B)
    val AxisY = Color(0xFF5BE38E)
    val AxisZ = Color(0xFF5FA8FF)
    val Magnitude = Color(0xFFFFD54F)

    private val gradeColors =
        listOf(
            Color(0xFFE53935),
            Color(0xFFF46A1E),
            Color(0xFFFBA02C),
            Color(0xFFF2D63A),
            Color(0xFF9CD565),
            Color(0xFF43B05C),
        )

    /** MMT grade colours 0 (red) .. 5 (green); anything above 5 is shown as 5. */
    fun gradeColor(grade: Int): Color = gradeColors[grade.coerceIn(0, 5)]
}

private val scheme =
    darkColorScheme(
        primary = Kin.Accent,
        onPrimary = Kin.Deep,
        primaryContainer = Kin.AccentDark,
        onPrimaryContainer = Kin.Accent,
        secondary = Kin.Muted,
        onSecondary = Kin.Deep,
        tertiary = Kin.Warn,
        background = Kin.Bg,
        onBackground = Kin.Text,
        surface = Kin.Bg,
        onSurface = Kin.Text,
        surfaceVariant = Kin.Surface,
        onSurfaceVariant = Kin.Muted,
        surfaceContainerLowest = Kin.Deep,
        surfaceContainerLow = Kin.Surface,
        surfaceContainer = Kin.Surface,
        surfaceContainerHigh = Kin.SurfaceHi,
        surfaceContainerHighest = Kin.SurfaceHi,
        outline = Kin.Faint,
        outlineVariant = Kin.SurfaceHi,
        error = Kin.Error,
        onError = Kin.Deep,
        errorContainer = Color(0xFF5C1F1A),
        onErrorContainer = Kin.Error,
    )

private val typography =
    Typography(
        displaySmall = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Bold, lineHeight = 42.sp),
        headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp),
        headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp),
        titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
        titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 23.sp),
        titleSmall = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 25.sp),
        bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
        bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
        labelMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp, letterSpacing = 1.sp),
        labelSmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    )

private val shapes =
    Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(20.dp),
    )

/** The app is always dark (as the desktop app and dashboards): readable on a stand at arm's length. */
@Composable
fun KinetismTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
