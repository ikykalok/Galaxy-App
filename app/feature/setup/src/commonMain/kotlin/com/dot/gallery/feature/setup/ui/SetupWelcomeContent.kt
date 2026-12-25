/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.feature.setup.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dot.gallery.feature.setup.generated.resources.Res
import com.dot.gallery.feature.setup.generated.resources.app_name
import com.dot.gallery.feature.setup.generated.resources.setup_skip
import com.dot.gallery.ui.theme.CaveatFontFamily
import org.jetbrains.compose.resources.stringResource

private val EditorialInk = Color(0xFF1C1C1B)
private val EditorialMuted = Color(0xFF6E6A63)
private val EditorialSubtle = Color(0xFF8A857E)
private val EditorialPaper = Color(0xFFFFFEFC)

/**
 * Intro page of the setup wizard: editorial warm paper aesthetic with 4 corner sticky notes,
 * soft warm center glow, bold 3-line headline, hand-drawn looped arrow, dark pill CTA, and
 * privacy footer.
 */
@Composable
fun SetupWelcomeContent(
    appIcon: Painter,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onSkip: (() -> Unit)? = null,
) {
    val hand = CaveatFontFamily()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EditorialPaper)
    ) {
        // Soft warm radial glow behind the center headline and arrow
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        0.0f to Color(0xFFFFEED9).copy(alpha = 0.72f),
                        0.42f to Color(0xFFFFF4E6).copy(alpha = 0.45f),
                        0.78f to Color.Transparent,
                        radius = 900f,
                    )
                )
        )

        // Top-left yellow sticky note with red push-pin
        StickyNoteCard(
            bg = Color(0xFFF6E896),
            rotation = -7f,
            width = 132.dp,
            height = 118.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .offset(x = (-14).dp, y = 44.dp),
            decoration = {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-6).dp)
                        .size(20.dp)
                ) {
                    val c = Offset(size.width / 2f, size.height * 0.4f)
                    drawCircle(color = Color(0xFFD93838), radius = 5.dp.toPx(), center = c)
                    drawLine(
                        color = Color(0xFFB71C1C),
                        start = c.copy(y = c.y + 4.dp.toPx()),
                        end = Offset(size.width / 2f, size.height * 0.95f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            },
        ) {
            Text(
                text = "Your photos.\nYour phone.",
                fontFamily = hand,
                fontSize = 18.sp,
                lineHeight = 20.sp,
                color = EditorialInk,
            )
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(EditorialInk.copy(alpha = 0.25f))
            )
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .fillMaxWidth(0.75f)
                    .height(1.dp)
                    .background(EditorialInk.copy(alpha = 0.2f))
            )
        }

        // Top-right cream sticky note with purple paperclip & gold star
        StickyNoteCard(
            bg = Color(0xFFFAF6EE),
            rotation = 5f,
            width = 136.dp,
            height = 124.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .offset(x = 16.dp, y = 96.dp),
            decoration = {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = 22.dp, y = (-10).dp)
                        .size(width = 18.dp, height = 28.dp)
                ) {
                    val stroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    val path = Path().apply {
                        moveTo(size.width * 0.3f, size.height * 0.85f)
                        lineTo(size.width * 0.3f, size.height * 0.25f)
                        cubicTo(
                            size.width * 0.3f, 0f,
                            size.width * 0.85f, 0f,
                            size.width * 0.85f, size.height * 0.28f,
                        )
                        lineTo(size.width * 0.85f, size.height * 0.78f)
                        cubicTo(
                            size.width * 0.85f, size.height * 0.98f,
                            size.width * 0.45f, size.height * 0.98f,
                            size.width * 0.45f, size.height * 0.78f,
                        )
                        lineTo(size.width * 0.45f, size.height * 0.38f)
                    }
                    drawPath(path, color = Color(0xFF6B53A8), style = stroke)
                }
            },
        ) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Zero cloud.\nZero tracking.",
                fontFamily = hand,
                fontSize = 18.sp,
                lineHeight = 20.sp,
                color = EditorialInk,
            )
            Spacer(Modifier.height(6.dp))
            Canvas(modifier = Modifier.size(16.dp)) {
                val star = Path().apply {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val rOut = size.minDimension / 2f
                    val rIn = rOut * 0.42f
                    for (i in 0 until 10) {
                        val angle = -kotlin.math.PI / 2.0 + i * kotlin.math.PI / 5.0
                        val r = if (i % 2 == 0) rOut else rIn
                        val px = cx + (r * kotlin.math.cos(angle)).toFloat()
                        val py = cy + (r * kotlin.math.sin(angle)).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                drawPath(star, color = Color(0xFFE5A93C))
            }
        }

        // Bottom-left lavender sticky note with tape & outlined heart
        StickyNoteCard(
            bg = Color(0xFFE5DCF5),
            rotation = -4f,
            width = 132.dp,
            height = 114.dp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .offset(x = (-12).dp, y = (-168).dp),
            decoration = {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-6).dp)
                        .width(44.dp)
                        .height(14.dp)
                        .background(
                            Color(0xFF9AC0E6).copy(alpha = 0.65f),
                            RoundedCornerShape(2.dp),
                        )
                )
            },
        ) {
            Text(
                text = "Smart search\non device.",
                fontFamily = hand,
                fontSize = 18.sp,
                lineHeight = 20.sp,
                color = EditorialInk,
            )
            Spacer(Modifier.height(6.dp))
            Canvas(modifier = Modifier.size(16.dp)) {
                val heart = Path().apply {
                    val w = size.width
                    val h = size.height
                    moveTo(w * 0.5f, h * 0.85f)
                    cubicTo(w * 0.1f, h * 0.55f, 0f, h * 0.25f, w * 0.28f, h * 0.15f)
                    cubicTo(w * 0.42f, h * 0.1f, w * 0.5f, h * 0.25f, w * 0.5f, h * 0.32f)
                    cubicTo(w * 0.5f, h * 0.25f, w * 0.58f, h * 0.1f, w * 0.72f, h * 0.15f)
                    cubicTo(w, h * 0.25f, w * 0.9f, h * 0.55f, w * 0.5f, h * 0.85f)
                    close()
                }
                drawPath(
                    heart,
                    color = Color(0xFF6B53A8),
                    style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round),
                )
            }
        }

        // Bottom-right blush sticky note with red heart
        StickyNoteCard(
            bg = Color(0xFFF7D6D6),
            rotation = 6f,
            width = 132.dp,
            height = 114.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .offset(x = 14.dp, y = (-152).dp),
        ) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val w = size.width
                val h = size.height
                val heart = Path().apply {
                    moveTo(w * 0.5f, h * 0.88f)
                    cubicTo(w * 0.08f, h * 0.58f, 0f, h * 0.24f, w * 0.28f, h * 0.14f)
                    cubicTo(w * 0.43f, h * 0.08f, w * 0.5f, h * 0.24f, w * 0.5f, h * 0.32f)
                    cubicTo(w * 0.5f, h * 0.24f, w * 0.57f, h * 0.08f, w * 0.72f, h * 0.14f)
                    cubicTo(w, h * 0.24f, w * 0.92f, h * 0.58f, w * 0.5f, h * 0.88f)
                    close()
                }
                drawPath(heart, color = Color(0xFFD93838))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Fast, private,\nall yours.",
                fontFamily = hand,
                fontSize = 18.sp,
                lineHeight = 20.sp,
                color = EditorialInk,
            )
        }

        // Top bar: centered app title + Skip action
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp)
                .align(Alignment.TopCenter)
        ) {
            Text(
                text = stringResource(Res.string.app_name),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = EditorialInk,
                modifier = Modifier.align(Alignment.Center),
            )
            Text(
                text = stringResource(Res.string.setup_skip),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = EditorialMuted,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .clickable(onClick = onSkip ?: onNext)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        // Center bold 3-line headline + hand-drawn looped arrow
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 28.dp)
                .offset(y = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Every memory.\nAll on your phone.\nAll private.",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 36.sp,
                letterSpacing = (-0.5).sp,
                color = EditorialInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(26.dp))
            Canvas(
                modifier = Modifier
                    .width(120.dp)
                    .height(145.dp)
            ) {
                val w = size.width
                val h = size.height
                val stroke = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                val path = Path().apply {
                    moveTo(w * 0.88f, h * 0.04f)
                    cubicTo(
                        w * 0.60f, h * 0.16f,
                        w * 0.25f, h * 0.18f,
                        w * 0.24f, h * 0.06f,
                    )
                    cubicTo(
                        w * 0.23f, h * -0.02f,
                        w * 0.44f, h * 0.02f,
                        w * 0.42f, h * 0.18f,
                    )
                    cubicTo(
                        w * 0.40f, h * 0.42f,
                        w * 0.42f, h * 0.72f,
                        w * 0.42f, h * 0.94f,
                    )
                }
                drawPath(path, color = Color(0xFF42403C), style = stroke)
                val tip = Offset(w * 0.42f, h * 0.95f)
                val head = Path().apply {
                    moveTo(tip.x - 10.dp.toPx(), tip.y - 12.dp.toPx())
                    lineTo(tip.x, tip.y)
                    lineTo(tip.x + 11.dp.toPx(), tip.y - 12.dp.toPx())
                }
                drawPath(head, color = Color(0xFF42403C), style = stroke)
            }
        }

        // Bottom CTA pill + subtle privacy footer
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Button(
                onClick = onNext,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EditorialInk,
                    contentColor = Color.White,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text(
                    text = "Get started",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "No account needed. Everything stays on this phone.",
                fontSize = 12.sp,
                color = EditorialSubtle,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StickyNoteCard(
    bg: Color,
    rotation: Float,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    decoration: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .rotate(rotation)
            .size(width, height)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(6.dp, RoundedCornerShape(6.dp), ambientColor = Color.Black.copy(alpha = 0.08f))
                .background(bg, RoundedCornerShape(6.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Top,
                content = content,
            )
        }
        decoration?.invoke(this)
    }
}
