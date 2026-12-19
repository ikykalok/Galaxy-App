package com.dot.gallery.app.presentation.settings.subsettings

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private const val MAX_LABEL_LENGTH = 24

@Composable
fun CustomIconEditorDialog(
    source: Bitmap,
    defaultLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (zoom: Float, panX: Float, panY: Float, label: String) -> Unit,
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var label by remember { mutableStateOf(defaultLabel) }
    val preview = remember(source) { source.asImageBitmap() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom icon") },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(zoom, panX, panY, label.trim().ifEmpty { defaultLabel }) }
            ) {
                Text("Add to home screen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(56.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .pointerInput(source) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val frame = size.width.toFloat()
                                val next = computeIconTransform(
                                    srcWidth = source.width,
                                    srcHeight = source.height,
                                    frameSize = frame,
                                    zoom = zoom * gestureZoom,
                                    panX = panX + pan.x / frame,
                                    panY = panY + pan.y / frame,
                                )
                                zoom = next.zoom
                                panX = next.panX
                                panY = next.panY
                            }
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val placement = computeIconTransform(
                            srcWidth = source.width,
                            srcHeight = source.height,
                            frameSize = size.width,
                            zoom = zoom,
                            panX = panX,
                            panY = panY,
                        )
                        withTransform({
                            translate(left = placement.centerX, top = placement.centerY)
                            scale(scaleX = placement.scale, scaleY = placement.scale, pivot = Offset.Zero)
                            translate(left = -source.width / 2f, top = -source.height / 2f)
                        }) {
                            drawImage(image = preview, filterQuality = FilterQuality.Medium)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Pinch to zoom, drag to position",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(MAX_LABEL_LENGTH) },
                    label = { Text("Shortcut name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}
