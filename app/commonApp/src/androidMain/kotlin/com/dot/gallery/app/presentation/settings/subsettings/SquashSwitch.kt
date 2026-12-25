package com.dot.gallery.app.presentation.settings.subsettings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Custom toggle switch whose thumb stretches horizontally while sliding and springs back round.
 */
@Composable
fun SquashSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fraction by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = 420f
        ),
        label = "squashSwitchFraction",
    )

    var firstComposition by remember { mutableStateOf(true) }
    val stretchAnim = remember { Animatable(0f) }
    LaunchedEffect(checked) {
        if (firstComposition) {
            firstComposition = false
            return@LaunchedEffect
        }
        stretchAnim.snapTo(1f)
        stretchAnim.animateTo(
            targetValue = 0f,
            animationSpec = spring(
                dampingRatio = 0.55f,
                stiffness = 380f
            )
        )
    }

    // Mid-flight squash & stretch: elongates horizontally up to 1.42x and squashes vertically to 0.86x
    val midFlight = 1f - abs(fraction - 0.5f) * 2f
    val stretchFactor = (midFlight * 0.7f + stretchAnim.value * 0.3f).coerceIn(0f, 1f)
    val scaleX = 1f + 0.42f * stretchFactor
    val scaleY = 1f - 0.14f * stretchFactor

    val trackColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        label = "squashTrackColor",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline,
        label = "squashThumbColor",
    )

    val trackWidth = 54.dp
    val trackHeight = 32.dp
    val thumbSize = 24.dp
    val padding = 4.dp

    Box(
        modifier = modifier
            .width(trackWidth)
            .height(trackHeight)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(padding),
        contentAlignment = Alignment.CenterStart,
    ) {
        val travelPx = with(androidx.compose.ui.platform.LocalDensity.current) {
            (trackWidth - padding * 2 - thumbSize).toPx()
        }
        Box(
            modifier = Modifier
                .offset { IntOffset((travelPx * fraction).roundToInt(), 0) }
                .graphicsLayer {
                    this.scaleX = scaleX
                    this.scaleY = scaleY
                }
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}
