package com.dot.gallery.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private suspend fun captureViewGpuBitmap(view: View): Bitmap? {
    val width = view.width
    val height = view.height
    if (width <= 0 || height <= 0) return null
    val window = view.context.findActivity()?.window ?: return null
    // Hardware-downscale very dense 1440p+ surfaces to ~900p width via PixelCopy so the GPU
    // ink shader shades ~45% fewer fragments at rock-steady 90Hz/120Hz while staying crisp.
    val scale = if (width > 960) 960f / width.toFloat() else 1f
    val targetWidth = (width * scale).toInt().coerceAtLeast(1)
    val targetHeight = (height * scale).toInt().coerceAtLeast(1)
    val bitmap = runCatching {
        Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    }.getOrNull() ?: return null

    val location = IntArray(2)
    view.getLocationInWindow(location)
    val srcRect = Rect(location[0], location[1], location[0] + width, location[1] + height)

    return suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        try {
            PixelCopy.request(
                window,
                srcRect,
                bitmap,
                { copyResult ->
                    if (!cont.isActive) {
                        if (!bitmap.isRecycled) bitmap.recycle()
                        return@request
                    }
                    if (copyResult == PixelCopy.SUCCESS) {
                        cont.resume(bitmap)
                    } else {
                        if (!bitmap.isRecycled) bitmap.recycle()
                        cont.resume(null)
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (_: Throwable) {
            if (!bitmap.isRecycled) bitmap.recycle()
            if (cont.isActive) cont.resume(null)
        }
    }
}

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

    private var activeJob: Job? = null
    private var activeBitmap: Bitmap? = null

    fun trigger(tapOriginInRoot: Offset, applyThemeChange: () -> Unit) {
        if (!isEnabled() || view.width <= 0 || view.height <= 0) {
            activeJob?.cancel()
            snapshot = null
            activeBitmap?.let { if (!it.isRecycled) it.recycle() }
            activeBitmap = null
            applyThemeChange()
            return
        }

        // Replace any running transition cleanly without blocking UI thread
        activeJob?.cancel()
        snapshot = null
        activeBitmap?.let { if (!it.isRecycled) it.recycle() }
        activeBitmap = null

        activeJob = scope.launch {
            val capturedBitmap = captureViewGpuBitmap(view)
            if (capturedBitmap == null) {
                applyThemeChange()
                return@launch
            }

            activeBitmap = capturedBitmap
            origin = tapOriginInRoot
            phase1 = Random.nextFloat() * 6.2831855f
            phase2 = Random.nextFloat() * 6.2831855f
            phase3 = Random.nextFloat() * 6.2831855f
            phase4 = Random.nextFloat() * 6.2831855f
            progress.snapTo(0f)
            snapshot = capturedBitmap.asImageBitmap()

            // Ensure the old-theme snapshot overlay is committed before switching theme underneath
            withFrameNanos { }
            applyThemeChange()
            // Let one frame pass so the new theme renders underneath before the ink wipe opens
            withFrameNanos { }

            try {
                val dur = durationMs().coerceIn(100, 5000)
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = dur,
                        easing = CubicBezierEasing(0.22f, 0.88f, 0.25f, 1.0f),
                    ),
                )
            } finally {
                snapshot = null
                activeBitmap?.let { if (!it.isRecycled) it.recycle() }
                activeBitmap = null
            }
        }
    }
}

val LocalInkTransitionController = compositionLocalOf<InkTransitionController?> { null }

private const val INK_SHADER_AGSL = """
uniform shader image;
uniform float2 uOrigin;
uniform float uProgress;
uniform float uMaxDist;
uniform float uPhase1;
uniform float uPhase2;
uniform float uPhase3;
uniform float uPhase4;

half4 main(float2 fragCoord) {
    half4 src = image.eval(fragCoord);
    float p = clamp(uProgress, 0.0, 1.0);
    if (p <= 0.0001) return src;
    float2 d = fragCoord - uOrigin;
    float dist = length(d);
    float theta = atan(d.y, d.x);

    float envelope = sin(p * 3.14159265);
    float noise =
        0.18 * sin(3.0 * theta + uPhase1 + p * 2.2) +
        0.12 * sin(5.0 * theta + uPhase2 - p * 3.0) +
        0.08 * sin(7.0 * theta + uPhase3 + p * 3.6) +
        0.04 * sin(11.0 * theta + uPhase4);

    float radius = uMaxDist * 1.48 * p * (1.0 + noise * (0.35 + 0.65 * envelope));
    float feather = max(5.0, radius * 0.014);
    float keepOld = smoothstep(radius - feather, radius + feather, dist);
    return src * keepOld;
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslInkRenderer {
    val shader = RuntimeShader(INK_SHADER_AGSL)
}

@Composable
fun InkTransitionHost(
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val prefs = LocalThemePreferences.current
    val currentEnabled by rememberUpdatedState(prefs.inkTransitionEnabled)
    val currentDurationMs by rememberUpdatedState(prefs.inkTransitionDurationMs)

    val controller = remember(view, scope) {
        InkTransitionController(
            view = view,
            scope = scope,
            isEnabled = { currentEnabled },
            durationMs = { currentDurationMs },
        )
    }

    val agslRenderer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        remember { AgslInkRenderer() }
    } else {
        null
    }
    val fallbackPath = remember { Path() }
    val fallbackPtsX = remember { FloatArray(96) }
    val fallbackPtsY = remember { FloatArray(96) }

    CompositionLocalProvider(LocalInkTransitionController provides controller) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()

            val snap = controller.snapshot
            if (snap != null) {
                InkTransitionOverlay(
                    snap = snap,
                    controller = controller,
                    agslRenderer = agslRenderer,
                    fallbackPath = fallbackPath,
                    fallbackPtsX = fallbackPtsX,
                    fallbackPtsY = fallbackPtsY,
                )
            }
        }
    }
}

@Composable
private fun InkTransitionOverlay(
    snap: ImageBitmap,
    controller: InkTransitionController,
    agslRenderer: Any?,
    fallbackPath: Path,
    fallbackPtsX: FloatArray,
    fallbackPtsY: FloatArray,
) {
    val org = controller.origin
    val ph1 = controller.phase1
    val ph2 = controller.phase2
    val ph3 = controller.phase3
    val ph4 = controller.phase4

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslRenderer is AgslInkRenderer) {
        val w = snap.width.toFloat().coerceAtLeast(1f)
        val h = snap.height.toFloat().coerceAtLeast(1f)

        Image(
            bitmap = snap,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(999f)
                .graphicsLayer {
                    // Read progress ONLY inside graphicsLayer (RenderThread phase) -> 0 Compose recompositions!
                    val p = controller.progress.value
                    val scaleX = if (size.width > 0f) w / size.width else 1f
                    val scaleY = if (size.height > 0f) h / size.height else 1f
                    val ox = org.x * scaleX
                    val oy = org.y * scaleY
                    val maxDist = max(
                        max(hypot(ox, oy), hypot(w - ox, oy)),
                        max(hypot(ox, h - oy), hypot(w - ox, h - oy)),
                    ).coerceAtLeast(1f)

                    agslRenderer.shader.setFloatUniform("uOrigin", ox, oy)
                    agslRenderer.shader.setFloatUniform("uProgress", p)
                    agslRenderer.shader.setFloatUniform("uMaxDist", maxDist)
                    agslRenderer.shader.setFloatUniform("uPhase1", ph1)
                    agslRenderer.shader.setFloatUniform("uPhase2", ph2)
                    agslRenderer.shader.setFloatUniform("uPhase3", ph3)
                    agslRenderer.shader.setFloatUniform("uPhase4", ph4)
                    renderEffect = RenderEffect
                        .createRuntimeShaderEffect(agslRenderer.shader, "image")
                        .asComposeRenderEffect()
                },
        )
    } else {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(999f)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                },
        ) {
            val p = controller.progress.value
            drawImage(
                image = snap,
                dstSize = androidx.compose.ui.unit.IntSize(
                    size.width.toInt().coerceAtLeast(1),
                    size.height.toInt().coerceAtLeast(1),
                ),
            )

            val maxDist = max(
                max(hypot(org.x, org.y), hypot(size.width - org.x, org.y)),
                max(hypot(org.x, size.height - org.y), hypot(size.width - org.x, size.height - org.y)),
            ).coerceAtLeast(1f)

            val baseRadius = maxDist * 1.46f * p
            if (baseRadius > 0.5f) {
                val envelope = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                val steps = 96
                for (i in 0 until steps) {
                    val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                    val noise =
                        0.18f * sin(3f * theta + ph1 + p * 2.2f) +
                            0.12f * sin(5f * theta + ph2 - p * 3.0f) +
                            0.08f * sin(7f * theta + ph3 + p * 3.6f) +
                            0.04f * sin(11f * theta + ph4)
                    val r = baseRadius * (1f + noise * (0.35f + 0.65f * envelope))
                    fallbackPtsX[i] = org.x + r * cos(theta)
                    fallbackPtsY[i] = org.y + r * sin(theta)
                }
                fallbackPath.reset()
                fallbackPath.moveTo(fallbackPtsX[0], fallbackPtsY[0])
                for (i in 0 until steps) {
                    val next = (i + 1) % steps
                    val midX = (fallbackPtsX[i] + fallbackPtsX[next]) * 0.5f
                    val midY = (fallbackPtsY[i] + fallbackPtsY[next]) * 0.5f
                    fallbackPath.quadraticTo(fallbackPtsX[i], fallbackPtsY[i], midX, midY)
                }
                fallbackPath.close()

                drawPath(
                    path = fallbackPath,
                    color = Color.Black,
                    blendMode = BlendMode.DstOut,
                )
            }
        }
    }
}
