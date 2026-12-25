package com.dot.gallery.ui.theme

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.core.view.drawToBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

@Stable
class InkTransitionController(
    private val view: View,
    private val scope: CoroutineScope,
    private val isEnabled: () -> Boolean,
    private val durationMs: () -> Int,
) {
    var snapshot by mutableStateOf<ImageBitmap?>(null)
        private set
    var origin by mutableStateOf(Offset.Zero)
        private set
    val progress = Animatable(0f)
    var phase1 by mutableFloatStateOf(0.4f)
        private set
    var phase2 by mutableFloatStateOf(1.9f)
        private set
    var phase3 by mutableFloatStateOf(3.7f)
        private set
    var phase4 by mutableFloatStateOf(5.1f)
        private set

    fun trigger(tapOriginInRoot: Offset, applyThemeChange: () -> Unit) {
        if (!isEnabled() || view.width <= 0 || view.height <= 0) {
            applyThemeChange()
            return
        }

        val captured = runCatching { view.drawToBitmap().asImageBitmap() }.getOrNull()
        if (captured == null) {
            applyThemeChange()
            return
        }

        origin = tapOriginInRoot
        phase1 = Random.nextFloat() * 6.28f
        phase2 = Random.nextFloat() * 6.28f
        phase3 = Random.nextFloat() * 6.28f
        phase4 = Random.nextFloat() * 6.28f
        snapshot = captured

        scope.launch {
            progress.snapTo(0f)
            applyThemeChange()
            val dur = durationMs().coerceIn(100, 5000)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = dur,
                    easing = CubicBezierEasing(0.22f, 0.85f, 0.25f, 1.0f)
                )
            )
            snapshot = null
        }
    }
}

val LocalInkTransitionController = compositionLocalOf<InkTransitionController?> { null }

@Composable
fun InkTransitionHost(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val prefs = LocalThemePreferences.current
    val controller = remember(view, scope) {
        InkTransitionController(
            view = view,
            scope = scope,
            isEnabled = { prefs.inkTransitionEnabled },
            durationMs = { prefs.inkTransitionDurationMs },
        )
    }

    CompositionLocalProvider(LocalInkTransitionController provides controller) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()

            val snap = controller.snapshot
            if (snap != null) {
                val p = controller.progress.value
                val org = controller.origin
                val ph1 = controller.phase1
                val ph2 = controller.phase2
                val ph3 = controller.phase3
                val ph4 = controller.phase4

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                ) {
                    drawImage(snap)

                    val maxDist = listOf(
                        hypot(org.x, org.y),
                        hypot(size.width - org.x, org.y),
                        hypot(org.x, size.height - org.y),
                        hypot(size.width - org.x, size.height - org.y),
                    ).maxOrNull() ?: max(size.width, size.height)

                    val baseRadius = maxDist * 1.42f * p
                    if (baseRadius > 0.5f) {
                        // Organic tendril modulation peaks mid-spread and settles at full coverage
                        val envelope = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                        val steps = 96
                        val path = Path()
                        val pts = Array(steps) { i ->
                            val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                            val noise =
                                0.16f * sin(3f * theta + ph1 + p * 2.1f) +
                                0.11f * sin(5f * theta + ph2 - p * 2.8f) +
                                0.07f * sin(7f * theta + ph3 + p * 3.4f) +
                                0.04f * sin(11f * theta + ph4)
                            val r = baseRadius * (1f + noise * (0.35f + 0.65f * envelope))
                            Offset(
                                x = org.x + r * cos(theta),
                                y = org.y + r * sin(theta),
                            )
                        }
                        path.moveTo(pts[0].x, pts[0].y)
                        for (i in 0 until steps) {
                            val curr = pts[i]
                            val next = pts[(i + 1) % steps]
                            val mid = Offset((curr.x + next.x) * 0.5f, (curr.y + next.y) * 0.5f)
                            path.quadraticTo(curr.x, curr.y, mid.x, mid.y)
                        }
                        path.close()

                        drawPath(
                            path = path,
                            color = androidx.compose.ui.graphics.Color.Transparent,
                            blendMode = BlendMode.DstOut,
                        )
                    }
                }
            }
        }
    }
}
