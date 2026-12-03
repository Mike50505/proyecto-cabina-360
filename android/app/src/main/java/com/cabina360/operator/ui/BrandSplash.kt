package com.cabina360.operator.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.cabina360.operator.R

internal const val BRAND_INTRO_DURATION_MS = 4000

/** Versión nativa de logos/bingla360-splash.html. */
@Composable
internal fun BrandSplash(introFinished: Boolean, onIntroFinished: () -> Unit) {
    val elapsed = remember { Animatable(if (introFinished) BRAND_INTRO_DURATION_MS.toFloat() else 0f) }
    LaunchedEffect(Unit) {
        if (!introFinished) {
            elapsed.animateTo(BRAND_INTRO_DURATION_MS.toFloat(), tween(BRAND_INTRO_DURATION_MS, easing = LinearEasing))
            onIntroFinished()
        }
    }

    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val lightStatusBar = controller?.isAppearanceLightStatusBars
        val lightNavigationBar = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (controller != null && lightStatusBar != null && lightNavigationBar != null) {
                controller.isAppearanceLightStatusBars = lightStatusBar
                controller.isAppearanceLightNavigationBars = lightNavigationBar
            }
        }
    }

    val background = colorResource(R.color.splash_background)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0xFF14162B), background),
                    center = Offset(size.width / 2f, size.height * 0.42f),
                    radius = size.maxDimension * 0.7f,
                ),
            )
            val halo = introPhase(elapsed.value, 0, 2200)
            val haloRadius = size.minDimension * (0.3f + 0.55f * halo)
            drawCircle(
                Brush.radialGradient(
                    0f to BrandTeal.copy(alpha = 0.22f),
                    0.4f to BrandBlue.copy(alpha = 0.10f),
                    0.7f to Color.Transparent,
                    center = center,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                alpha = halo,
            )
        }
        BrandLogo(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(0.78f),
            textColor = Color.White,
            introTimeMs = if (introFinished) null else ({ elapsed.value }),
        )
    }
}
