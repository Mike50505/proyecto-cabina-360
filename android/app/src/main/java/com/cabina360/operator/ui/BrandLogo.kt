package com.cabina360.operator.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.cos
import kotlin.math.sin

// Geometría de los SVG de logos/. Nombre en trazos de Poppins Bold (OFL).

internal val BrandTeal = Color(0xFF00C2A8)
internal val BrandBlue = Color(0xFF0066FF)
private val BrandInk = Color(0xFF1A1A2E)

private fun brandGradient(left: Float, top: Float, right: Float, bottom: Float) =
    Brush.linearGradient(listOf(BrandTeal, BrandBlue), start = Offset(left, top), end = Offset(right, bottom))

internal fun introPhase(timeMs: Float, startMs: Int, durationMs: Int): Float =
    FastOutSlowInEasing.transform(((timeMs - startMs) / durationMs).coerceIn(0f, 1f))

/** Dibuja el símbolo en coordenadas del SVG original (centro 80,80). */
private fun DrawScope.drawBrandMark(introTimeMs: Float?) {
    val ellipse = Rect(20f, 58f, 140f, 102f)
    val center = Offset(80f, 80f)
    val backOrbit = introTimeMs?.let { introPhase(it, 200, 1200) } ?: 1f
    val frontOrbit = introTimeMs?.let { introPhase(it, 600, 1200) } ?: 1f
    val core = introTimeMs?.let { introPhase(it, 100, 900) } ?: 1f
    val satellite = introTimeMs?.let { introPhase(it, 1300, 500) } ?: 1f
    val orbitStroke = Stroke(4f, cap = StrokeCap.Round)

    rotate(-15f, pivot = Offset(80f, 80f)) {
        drawArc(
            brandGradient(20f, 58f, 140f, 80f), 180f, 180f * backOrbit, false,
            ellipse.topLeft, ellipse.size, alpha = 0.35f, style = orbitStroke,
        )
    }
    if (introTimeMs != null && introTimeMs in 900f..2200f) {
        val ripple = introPhase(introTimeMs, 900, 1300)
        drawCircle(
            brandGradient(54f, 54f, 106f, 106f), radius = 26f * (1f + 1.6f * ripple),
            center = center, alpha = 0.8f * (1f - ripple), style = Stroke(2f),
        )
    }
    withTransform({ scale(core, core, center) }) {
        drawCircle(brandGradient(54f, 54f, 106f, 106f), radius = 26f, center = center)
        val play = Path().apply {
            moveTo(73f, 68f)
            lineTo(73f, 92f)
            lineTo(93f, 80f)
            close()
        }
        drawPath(play, Color.White)
        drawPath(play, Color.White, style = Stroke(3f, join = StrokeJoin.Round))
    }
    rotate(-15f, pivot = Offset(80f, 80f)) {
        drawArc(
            brandGradient(20f, 80f, 140f, 102f), 0f, 180f * frontOrbit, false,
            ellipse.topLeft, ellipse.size, style = orbitStroke,
        )
        val dot = if (introTimeMs == null) {
            drawCircle(BrandBlue.copy(alpha = 0.2f), 2.5f, Offset(86.3f, 101.9f))
            drawCircle(BrandBlue.copy(alpha = 0.35f), 3.5f, Offset(102.5f, 100.4f))
            drawCircle(BrandBlue.copy(alpha = 0.6f), 5f, Offset(118.6f, 96.9f))
            Offset(132f, 91f)
        } else {
            val angle = (introTimeMs / BRAND_INTRO_DURATION_MS + 1f / 12f) * 2.0 * Math.PI
            center + Offset(60f * cos(angle).toFloat(), 22f * sin(angle).toFloat())
        }
        if (satellite > 0f) {
            val radius = 6.5f * satellite
            drawCircle(Color.White, 8f * satellite, dot)
            drawCircle(brandGradient(dot.x - radius, dot.y - radius, dot.x + radius, dot.y + radius), radius, dot)
        }
    }
}

/** Solo el símbolo (icono de la app). */
@Composable
fun BrandMark(modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(1f).semantics { contentDescription = "bingla360" }) {
        // Recorte del SVG: viewBox 12 14 136 136.
        val scale = size.minDimension / 136f
        withTransform({ scale(scale, scale, Offset.Zero); translate(-12f, -14f) }) { drawBrandMark(null) }
    }
}

/** Símbolo + nombre "bingla360" (bingla360-logo-v2.svg). */
@Composable
internal fun BrandLogo(
    modifier: Modifier = Modifier,
    textColor: Color = BrandInk,
    introTimeMs: (() -> Float)? = null,
) {
    val word = remember { PathParser().parsePathString(WORD_PATH).toPath() }
    val number = remember { PathParser().parsePathString(NUMBER_PATH).toPath() }
    Canvas(modifier.aspectRatio(LOGO_WIDTH / LOGO_HEIGHT).semantics { contentDescription = "bingla360" }) {
        val timeMs = introTimeMs?.invoke()
        val wordAlpha = timeMs?.let { introPhase(it, 1600, 1000) } ?: 1f
        val scale = size.width / LOGO_WIDTH
        val centerOffset = (LOGO_LEFT + LOGO_WIDTH / 2f - 80f) * (1f - wordAlpha)
        withTransform({
            scale(scale, scale, Offset.Zero)
            translate(centerOffset - LOGO_LEFT, -LOGO_TOP)
        }) {
            drawBrandMark(timeMs)
            clipRect(left = 165f, right = 165f + (LOGO_LEFT + LOGO_WIDTH - 165f) * wordAlpha, bottom = LOGO_TOP + LOGO_HEIGHT) {
                drawPath(word, textColor, alpha = wordAlpha)
                drawPath(number, brandGradient(352.9f, 55.7f, 455.7f, 99.3f), alpha = wordAlpha)
                if (timeMs != null && timeMs in 2800f..3900f) {
                    val shineX = 318f + 165f * introPhase(timeMs, 2800, 1100)
                    drawPath(
                        number,
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent),
                            start = Offset(shineX - 13f, 71f),
                            end = Offset(shineX + 13f, 81f),
                        ),
                    )
                }
            }
        }
    }
}

// Recorte del logo (mismo que backend/static/img/bingla360-logo.svg): viewBox 10 32 452 96.
private const val LOGO_LEFT = 10f
private const val LOGO_TOP = 32f
private const val LOGO_WIDTH = 452f
private const val LOGO_HEIGHT = 96f

private const val WORD_PATH = "M188.49 66.17Q192.49 66.17 195.74 68.2Q198.99 70.23 200.87 74Q202.76 77.77 202.76 82.76Q202.76 87.75 200.87 91.55Q198.99 95.35 195.74 97.41Q192.49 99.46 188.49 99.46Q185.07 99.46 182.52 98.1Q179.96 96.74 178.51 94.48V99H168.6V56.08H178.51V71.22Q179.91 68.96 182.52 67.56Q185.13 66.17 188.49 66.17ZM185.53 74.81Q182.57 74.81 180.51 76.96Q178.46 79.11 178.46 82.82Q178.46 86.53 180.51 88.68Q182.57 90.82 185.53 90.82Q188.49 90.82 190.58 88.65Q192.67 86.47 192.67 82.76Q192.67 79.05 190.61 76.93Q188.55 74.81 185.53 74.81ZM206.05 57.94Q206.05 55.62 207.7 54.08Q209.36 52.54 211.97 52.54Q214.52 52.54 216.17 54.08Q217.82 55.62 217.82 57.94Q217.82 60.2 216.17 61.73Q214.52 63.27 211.97 63.27Q209.36 63.27 207.7 61.73Q206.05 60.2 206.05 57.94ZM216.9 66.64V99H206.98V66.64ZM255.28 80.09V99H245.42V81.43Q245.42 78.18 243.74 76.38Q242.05 74.58 239.21 74.58Q236.37 74.58 234.69 76.38Q233.01 78.18 233.01 81.43V99H223.09V66.64H233.01V70.93Q234.51 68.78 237.07 67.53Q239.62 66.29 242.81 66.29Q248.49 66.29 251.89 69.97Q255.28 73.65 255.28 80.09ZM283.45 71.22V66.64H293.37V98.94Q293.37 103.41 291.6 107.03Q289.83 110.66 286.21 112.8Q282.58 114.95 277.19 114.95Q270 114.95 265.53 111.56Q261.06 108.16 260.43 102.36H270.23Q270.69 104.22 272.43 105.29Q274.17 106.37 276.72 106.37Q279.8 106.37 281.62 104.6Q283.45 102.83 283.45 98.94V94.36Q282 96.62 279.45 98.04Q276.9 99.46 273.48 99.46Q269.47 99.46 266.23 97.41Q262.98 95.35 261.09 91.55Q259.21 87.75 259.21 82.76Q259.21 77.77 261.09 74Q262.98 70.23 266.23 68.2Q269.47 66.17 273.48 66.17Q276.9 66.17 279.48 67.56Q282.06 68.96 283.45 71.22ZM276.38 74.81Q273.42 74.81 271.36 76.93Q269.3 79.05 269.3 82.76Q269.3 86.47 271.36 88.65Q273.42 90.82 276.38 90.82Q279.33 90.82 281.39 88.68Q283.45 86.53 283.45 82.82Q283.45 79.11 281.39 76.96Q279.33 74.81 276.38 74.81ZM309.48 56.08V99H299.56V56.08ZM327.97 66.17Q331.39 66.17 333.97 67.56Q336.55 68.96 337.94 71.22V66.64H347.86V99H337.94V94.42Q336.49 96.68 333.91 98.07Q331.33 99.46 327.91 99.46Q323.97 99.46 320.72 97.41Q317.47 95.35 315.59 91.55Q313.7 87.75 313.7 82.76Q313.7 77.77 315.59 74Q317.47 70.23 320.72 68.2Q323.97 66.17 327.97 66.17ZM330.87 74.81Q327.91 74.81 325.85 76.93Q323.79 79.05 323.79 82.76Q323.79 86.47 325.85 88.65Q327.91 90.82 330.87 90.82Q333.83 90.82 335.88 88.68Q337.94 86.53 337.94 82.82Q337.94 79.11 335.88 76.96Q333.83 74.81 330.87 74.81Z"
private const val NUMBER_PATH = "M367.86 55.67Q372.21 55.67 375.31 57.18Q378.41 58.69 380.01 61.3Q381.6 63.91 381.6 67.16Q381.6 70.99 379.69 73.39Q377.78 75.8 375.22 76.67V76.9Q378.53 78 380.44 80.56Q382.36 83.11 382.36 87.11Q382.36 90.71 380.71 93.46Q379.05 96.22 375.89 97.78Q372.73 99.35 368.38 99.35Q361.42 99.35 357.27 95.93Q353.13 92.5 352.89 85.6H362.52Q362.58 88.15 363.97 89.63Q365.36 91.11 368.03 91.11Q370.29 91.11 371.54 89.81Q372.79 88.5 372.79 86.36Q372.79 83.57 371.02 82.33Q369.25 81.08 365.36 81.08H363.51V73.02H365.36Q368.32 73.02 370.15 72Q371.98 70.99 371.98 68.38Q371.98 66.29 370.82 65.13Q369.66 63.97 367.63 63.97Q365.42 63.97 364.35 65.3Q363.28 66.64 363.1 68.61H353.42Q353.65 62.4 357.48 59.04Q361.3 55.67 367.86 55.67ZM403.17 63.79Q399.86 63.79 398.41 66.66Q396.96 69.54 396.9 75.74Q398.18 73.71 400.59 72.55Q402.99 71.39 405.89 71.39Q411.58 71.39 415.03 74.99Q418.48 78.58 418.48 85.02Q418.48 89.26 416.77 92.45Q415.06 95.64 411.78 97.43Q408.5 99.23 404.04 99.23Q395.1 99.23 391.62 93.63Q388.14 88.04 388.14 77.54Q388.14 66.52 391.83 61.16Q395.51 55.79 403.63 55.79Q407.98 55.79 410.97 57.5Q413.95 59.21 415.49 62Q417.03 64.78 417.32 68.09H408.1Q407.63 65.94 406.47 64.87Q405.31 63.79 403.17 63.79ZM397.71 84.91Q397.71 87.69 399.25 89.26Q400.79 90.82 403.63 90.82Q406.18 90.82 407.66 89.28Q409.14 87.75 409.14 85.08Q409.14 82.35 407.69 80.79Q406.24 79.22 403.51 79.22Q401.02 79.22 399.37 80.7Q397.71 82.18 397.71 84.91ZM439.4 55.79Q447.99 55.79 451.84 61.53Q455.7 67.27 455.7 77.25Q455.7 87.34 451.84 93.08Q447.99 98.83 439.4 98.83Q430.82 98.83 426.96 93.08Q423.1 87.34 423.1 77.25Q423.1 67.27 426.96 61.53Q430.82 55.79 439.4 55.79ZM439.4 65.07Q435.4 65.07 434.12 68.23Q432.85 71.39 432.85 77.25Q432.85 81.19 433.31 83.78Q433.78 86.36 435.2 87.95Q436.62 89.55 439.4 89.55Q442.19 89.55 443.61 87.95Q445.03 86.36 445.49 83.78Q445.96 81.19 445.96 77.25Q445.96 71.39 444.68 68.23Q443.4 65.07 439.4 65.07Z"
