package com.cabina360.operator.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cabina360.operator.R

// Sistema visual "Claro" inspirado en la línea de Apple (design-system/cabina-360/MASTER.md):
// fondos agrupados gris claro, tarjetas blancas, un solo color de acento y tipografía Inter.
// Contrastes medidos (WCAG 2.2 AA): acento #0071E3 4.7:1 sobre blanco y con texto blanco;
// secundario #6C6C70 5.2:1 sobre blanco y 4.7:1 sobre el fondo; en oscuro el texto de acento
// #0A84FF da 4.7:1 sobre #1C1C1E y los botones rellenos usan #0071E3 (4.7:1 con texto blanco).

private val LightColors = lightColorScheme(
    primary = Color(0xFF0071E3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EFFD),
    onPrimaryContainer = Color(0xFF00468C),
    inversePrimary = Color(0xFF0A84FF),
    secondary = Color(0xFF1D1D1F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9E9EB),
    onSecondaryContainer = Color(0xFF1D1D1F),
    tertiary = Color(0xFF1F7A35),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE1F5E5),
    onTertiaryContainer = Color(0xFF145226),
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF1D1D1F),
    surface = Color.White,
    onSurface = Color(0xFF1D1D1F),
    surfaceVariant = Color(0xFFEEEEF0),
    onSurfaceVariant = Color(0xFF6C6C70),
    surfaceTint = Color.Transparent,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE5E5EA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F9),
    surfaceContainer = Color(0xFFF2F2F7),
    surfaceContainerHigh = Color(0xFFEEEEF0),
    surfaceContainerHighest = Color(0xFFE5E5EA),
    inverseSurface = Color(0xFF1D1D1F),
    inverseOnSurface = Color(0xFFF5F5F7),
    outline = Color(0xFF8E8E93),
    outlineVariant = Color(0xFFD8D8DC),
    error = Color(0xFFD70015),
    onError = Color.White,
    errorContainer = Color(0xFFFDE7E9),
    onErrorContainer = Color(0xFF8A000E),
    scrim = Color.Black,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0B2E52),
    onPrimaryContainer = Color(0xFFCFE5FF),
    inversePrimary = Color(0xFF0071E3),
    secondary = Color(0xFFF5F5F7),
    onSecondary = Color(0xFF1D1D1F),
    secondaryContainer = Color(0xFF2C2C2E),
    onSecondaryContainer = Color(0xFFF5F5F7),
    tertiary = Color(0xFF30D158),
    onTertiary = Color(0xFF00330F),
    tertiaryContainer = Color(0xFF113D1E),
    onTertiaryContainer = Color(0xFFC9F5D3),
    background = Color.Black,
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFF98989F),
    surfaceTint = Color.Transparent,
    surfaceBright = Color(0xFF3A3A3C),
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF151517),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF3A3A3C),
    inverseSurface = Color(0xFFF5F5F7),
    inverseOnSurface = Color(0xFF1D1D1F),
    outline = Color(0xFF8E8E93),
    outlineVariant = Color(0xFF38383A),
    error = Color(0xFFFF6961),
    onError = Color(0xFF410002),
    errorContainer = Color(0xFF4A1014),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color.Black,
)

/** Colores de sistema que Material 3 no tiene: avisos, interruptores y rellenos de controles. */
@Immutable
data class CabinaExtraColors(
    val warning: Color,
    val onWarningContainer: Color,
    val warningContainer: Color,
    val switchOn: Color,
    val switchOff: Color,
    val fill: Color,
    val separator: Color,
    val segmentSelected: Color,
    /** Relleno de los botones principales (en oscuro, más profundo que el acento para el texto blanco). */
    val accentFill: Color,
)

private val LightExtras = CabinaExtraColors(
    warning = Color(0xFFB25000),
    onWarningContainer = Color(0xFF7A3700),
    warningContainer = Color(0xFFFFF1E0),
    switchOn = Color(0xFF34C759),
    switchOff = Color(0xFFE3E3E8),
    fill = Color(0x1F767680),
    separator = Color(0xFFD8D8DC),
    segmentSelected = Color.White,
    accentFill = Color(0xFF0071E3),
)

private val DarkExtras = CabinaExtraColors(
    warning = Color(0xFFFF9F0A),
    onWarningContainer = Color(0xFFFFD8A8),
    warningContainer = Color(0xFF3D2600),
    switchOn = Color(0xFF30D158),
    switchOff = Color(0xFF3A3A3D),
    fill = Color(0x3D767680),
    separator = Color(0xFF38383A),
    segmentSelected = Color(0xFF636366),
    accentFill = Color(0xFF0071E3),
)

val LocalCabinaExtraColors = staticCompositionLocalOf { LightExtras }

/** Inter (OFL, ver assets/licenses/inter-OFL.txt): la alternativa libre más cercana a SF Pro. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

// Escala tipográfica de iOS (Large Title 34 · Title 28/22/20 · Headline 17 · Body 17 ·
// Subheadline 15 · Footnote 13 · Caption 12), con el tracking negativo de los tamaños grandes.
private val CabinaTypography = Typography(
    displayLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 54.sp, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = (-1).sp),
    displaySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 41.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.15).sp),
    titleSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = (-0.2).sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.1).sp),
    bodySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp),
    labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
)

// Radios: 10 controles · 14 tarjetas y secciones · 22 hojas · 28 diálogos grandes.
private val CabinaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun CabinaTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalCabinaExtraColors provides if (dark) DarkExtras else LightExtras) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = CabinaTypography,
            shapes = CabinaShapes,
            content = content,
        )
    }
}
