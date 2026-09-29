package com.cabina360.operator.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF17171C)
val MutedInk = Color(0xFF696874)
val Canvas = Color(0xFFF7F7FA)
val Violet = Color(0xFF6558E8)
val Mint = Color(0xFF18A98F)
val SoftViolet = Color(0xFFEDEAFF)
val Hairline = Color(0xFFE7E6EC)

private val LightColors = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = SoftViolet,
    onPrimaryContainer = Color(0xFF251B73),
    secondary = Mint,
    onSecondary = Color.White,
    background = Canvas,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF0EFF5),
    onSurfaceVariant = MutedInk,
    outline = Color(0xFFCFCDD7),
    outlineVariant = Hairline,
    error = Color(0xFFD34545),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFC8C0FF),
    onPrimary = Color(0xFF2E237C),
    primaryContainer = Color(0xFF3B318C),
    onPrimaryContainer = Color(0xFFE5E0FF),
    secondary = Color(0xFF65DCC3),
    background = Color(0xFF111116),
    onBackground = Color(0xFFF2F0F6),
    surface = Color(0xFF1A191F),
    onSurface = Color(0xFFF2F0F6),
    surfaceVariant = Color(0xFF25242B),
    onSurfaceVariant = Color(0xFFC9C6D1),
    outline = Color(0xFF77747F),
    outlineVariant = Color(0xFF34323B),
    error = Color(0xFFFFB3B3),
)

private val CabinaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 39.sp,
        letterSpacing = (-0.7).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.25).sp,
    ),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
)

private val CabinaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun CabinaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = CabinaTypography,
        shapes = CabinaShapes,
        content = content,
    )
}
