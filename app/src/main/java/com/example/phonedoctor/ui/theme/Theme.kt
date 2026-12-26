package com.example.phonedoctor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Design tokens. Dark only, one accent, semantic colours for health states. */
object PdColors {
    val Background = Color(0xFF0B0D10)
    val Surface = Color(0xFF14171C)
    val SurfaceRaised = Color(0xFF1B1F26)
    val SurfaceHigh = Color(0xFF232832)
    val Outline = Color(0xFF262B33)
    val OutlineSoft = Color(0xFF1C2027)
    val TextPrimary = Color(0xFFE8EAED)
    val TextSecondary = Color(0xFF9AA0A6)
    val TextTertiary = Color(0xFF6B7178)
    val Accent = Color(0xFF2DD4BF)
    val AccentDim = Color(0xFF12322E)
    val OnAccent = Color(0xFF00201C)
    val Good = Color(0xFF4ADE80)
    val Warn = Color(0xFFFBBF24)
    val Bad = Color(0xFFF87171)
    val Info = Color(0xFF60A5FA)
    val Heat = Color(0xFFFB923C)
}

object PdSpace {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 28.dp
    val page = 20.dp
}

private val scheme = darkColorScheme(
    primary = PdColors.Accent,
    onPrimary = PdColors.OnAccent,
    primaryContainer = PdColors.AccentDim,
    onPrimaryContainer = PdColors.Accent,
    secondary = PdColors.Info,
    onSecondary = Color(0xFF00182F),
    secondaryContainer = PdColors.SurfaceHigh,
    onSecondaryContainer = PdColors.TextPrimary,
    tertiary = PdColors.Heat,
    background = PdColors.Background,
    onBackground = PdColors.TextPrimary,
    surface = PdColors.Background,
    onSurface = PdColors.TextPrimary,
    surfaceVariant = PdColors.SurfaceRaised,
    onSurfaceVariant = PdColors.TextSecondary,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = PdColors.Background,
    surfaceContainerLow = PdColors.Surface,
    surfaceContainer = PdColors.Surface,
    surfaceContainerHigh = PdColors.SurfaceRaised,
    surfaceContainerHighest = PdColors.SurfaceHigh,
    outline = PdColors.Outline,
    outlineVariant = PdColors.OutlineSoft,
    error = PdColors.Bad,
    onError = Color(0xFF2D0000),
    inverseSurface = PdColors.TextPrimary,
    inverseOnSurface = PdColors.Background,
    scrim = Color.Black,
)

private val base = Typography()

val PdTypography = Typography(
    displaySmall = base.displaySmall.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = base.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.6.sp),
)

/** Tabular figures so live numbers do not jitter as digits change. */
val NumericStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun PhoneDoctorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = PdTypography, content = content)
}
