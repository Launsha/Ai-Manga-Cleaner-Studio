package com.example.ui.editor

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.TextLayer
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val STEP_OPTIONS_PX = listOf(1, 3, 10)

@Composable
fun PrecisionMovePanel(
    selectedLayer: TextLayer,
    imageWidthPx: Int,
    imageHeightPx: Int,
    renderedWidthPx: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    onBeginHold: () -> Unit,
    onEndHold: () -> Unit,
    onNudge: (dxRel: Float, dyRel: Float) -> Unit,
    onResizeStep: (dWidthRel: Float, dHeightRel: Float) -> Unit,
    onCenterInTarget: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val effImageW = imageWidthPx.takeIf { it > 0 }?.toFloat() ?: 1000f
    val effImageH = imageHeightPx.takeIf { it > 0 }?.toFloat() ?: 1000f
    val effRenderedW = renderedWidthPx.coerceAtLeast(100f)

    var collapsed by remember { mutableStateOf(false) }
    var stepPx by remember { mutableIntStateOf(3) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var panelW by remember { mutableIntStateOf(0) }
    var panelH by remember { mutableIntStateOf(0) }

    val xPx = (selectedLayer.x * effImageW).roundToInt()
    val yPx = (selectedLayer.y * effImageH).roundToInt()

    val triggerHaptic = {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        Unit
    }

    val currentContainerW by rememberUpdatedState(containerWidthPx)
    val currentContainerH by rememberUpdatedState(containerHeightPx)

    Surface(
        color = MangaSurface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = modifier
            .onSizeChanged {
                panelW = it.width
                panelH = it.height
            }
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .width(if (collapsed) 196.dp else 284.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .testTag("precision_move_panel")
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Draggable Header + Live Coordinates + Collapse Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MangaSurfaceVariant.copy(alpha = 0.65f))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val minX = -(currentContainerW - panelW - 24f).coerceAtLeast(0f)
                            val minY = -(currentContainerH - panelH - 24f).coerceAtLeast(0f)
                            offsetX = (offsetX + dragAmount.x).coerceIn(minX, 0f)
                            offsetY = (offsetY + dragAmount.y).coerceIn(minY, 0f)
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DragIndicator,
                        contentDescription = "Seret panel presisi",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "X:$xPx Y:$yPx",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        ),
                        color = MangaPrimary,
                        modifier = Modifier.testTag("precision_coords_label")
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            triggerHaptic()
                            collapsed = !collapsed
                        }
                        .testTag("precision_collapse_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (collapsed) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (collapsed) "Buka kontrol presisi" else "Tutup kontrol presisi",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = !collapsed,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Step selector (1px, 3px, 10px) + Center ("Pusat") button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        STEP_OPTIONS_PX.forEach { optionPx ->
                            val selected = stepPx == optionPx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) MangaPrimaryContainer else MangaSurfaceVariant)
                                    .border(
                                        width = if (selected) 1.dp else 0.5.dp,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        triggerHaptic()
                                        stepPx = optionPx
                                    }
                                    .testTag("precision_step_${optionPx}px"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${optionPx}px",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MangaPrimaryContainer)
                                .border(1.dp, MangaPrimary.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .clickable {
                                    triggerHaptic()
                                    onCenterInTarget()
                                }
                                .padding(horizontal = 10.dp)
                                .testTag("precision_center_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CenterFocusStrong,
                                    contentDescription = "Pusat ke balon atau OCR",
                                    tint = MangaPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Pusat",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MangaPrimary
                                )
                            }
                        }
                    }

                    // Middle section: D-Pad + 120dp Touchpad side by side
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            RepeatHoldButton(
                                icon = Icons.Filled.KeyboardArrowUp,
                                contentDescription = "Geser atas",
                                onStartHold = onBeginHold,
                                onEndHold = onEndHold,
                                onStep = { accel ->
                                    triggerHaptic()
                                    onNudge(0f, -(stepPx * accel) / effImageH)
                                },
                                testTag = "precision_up"
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(0.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RepeatHoldButton(
                                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Geser kiri",
                                    onStartHold = onBeginHold,
                                    onEndHold = onEndHold,
                                    onStep = { accel ->
                                        triggerHaptic()
                                        onNudge(-(stepPx * accel) / effImageW, 0f)
                                    },
                                    testTag = "precision_left"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MangaSurfaceVariant.copy(alpha = 0.5f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$stepPx",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                RepeatHoldButton(
                                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Geser kanan",
                                    onStartHold = onBeginHold,
                                    onEndHold = onEndHold,
                                    onStep = { accel ->
                                        triggerHaptic()
                                        onNudge((stepPx * accel) / effImageW, 0f)
                                    },
                                    testTag = "precision_right"
                                )
                            }
                            RepeatHoldButton(
                                icon = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Geser bawah",
                                onStartHold = onBeginHold,
                                onEndHold = onEndHold,
                                onStep = { accel ->
                                    triggerHaptic()
                                    onNudge(0f, (stepPx * accel) / effImageH)
                                },
                                testTag = "precision_down"
                            )
                        }

                        // Touchpad (120dp square, 0.25x speed)
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF101116))
                                .border(1.dp, MangaPrimary.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .pointerInput(effRenderedW, effImageW, effImageH) {
                                    detectDragGestures(
                                        onDragStart = {
                                            triggerHaptic()
                                            onBeginHold()
                                        },
                                        onDragEnd = { onEndHold() },
                                        onDragCancel = { onEndHold() },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val dxRel = (dragAmount.x * 0.25f) / effRenderedW
                                            val dyRel = (dragAmount.y * 0.25f) / (effRenderedW * (effImageH / effImageW))
                                            onNudge(dxRel, dyRel)
                                        }
                                    )
                                }
                                .testTag("precision_touchpad"),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val lineColor = Color.White.copy(alpha = 0.08f)
                                drawLine(
                                    color = lineColor,
                                    start = Offset(size.width / 2f, 8f),
                                    end = Offset(size.width / 2f, size.height - 8f),
                                    strokeWidth = 1f
                                )
                                drawLine(
                                    color = lineColor,
                                    start = Offset(8f, size.height / 2f),
                                    end = Offset(size.width - 8f, size.height / 2f),
                                    strokeWidth = 1f
                                )
                            }
                            Text(
                                text = "Touchpad\n0.25x",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }

                    // Width -/+ and Height -/+ using selected step
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Width -/+
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MangaSurfaceVariant.copy(alpha = 0.6f))
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            RepeatHoldButton(
                                icon = Icons.Filled.Remove,
                                contentDescription = "Kurangi lebar",
                                onStartHold = onBeginHold,
                                onEndHold = onEndHold,
                                onStep = { accel ->
                                    triggerHaptic()
                                    onResizeStep(-(stepPx * accel) / effImageW, 0f)
                                },
                                testTag = "precision_width_minus"
                            )
                            Text(
                                text = "L",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            RepeatHoldButton(
                                icon = Icons.Filled.Add,
                                contentDescription = "Tambah lebar",
                                onStartHold = onBeginHold,
                                onEndHold = onEndHold,
                                onStep = { accel ->
                                    triggerHaptic()
                                    onResizeStep((stepPx * accel) / effImageW, 0f)
                                },
                                testTag = "precision_width_plus"
                            )
                        }

                        // Height -/+
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MangaSurfaceVariant.copy(alpha = 0.6f))
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            RepeatHoldButton(
                                icon = Icons.Filled.Remove,
                                contentDescription = "Kurangi tinggi",
                                onStartHold = onBeginHold,
                                onEndHold = onEndHold,
                                onStep = { accel ->
                                    triggerHaptic()
                                    onResizeStep(0f, -(stepPx * accel) / effImageH)
                                },
                                testTag = "precision_height_minus"
                            )
                            Text(
                                text = "T",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            RepeatHoldButton(
                                icon = Icons.Filled.Add,
                                contentDescription = "Tambah tinggi",
                                onStartHold = onBeginHold,
                                onEndHold = onEndHold,
                                onStep = { accel ->
                                    triggerHaptic()
                                    onResizeStep(0f, (stepPx * accel) / effImageH)
                                },
                                testTag = "precision_height_plus"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RepeatHoldButton(
    icon: ImageVector,
    contentDescription: String,
    onStartHold: () -> Unit,
    onEndHold: () -> Unit,
    onStep: (acceleration: Float) -> Unit,
    testTag: String
) {
    val scope = rememberCoroutineScope()
    val currentOnStep by rememberUpdatedState(onStep)
    val currentOnStartHold by rememberUpdatedState(onStartHold)
    val currentOnEndHold by rememberUpdatedState(onEndHold)

    Box(
        modifier = Modifier
            .size(48.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    currentOnStartHold()
                    currentOnStep(1f)

                    val repeatJob = scope.launch {
                        delay(260L)
                        var elapsedMs = 260L
                        while (true) {
                            val accel = when {
                                elapsedMs >= 1400L -> 4f
                                elapsedMs >= 650L -> 2f
                                else -> 1f
                            }
                            currentOnStep(accel)
                            val intervalMs = when {
                                elapsedMs >= 1400L -> 40L
                                elapsedMs >= 650L -> 55L
                                else -> 80L
                            }
                            delay(intervalMs)
                            elapsedMs += intervalMs
                        }
                    }

                    try {
                        waitForUpOrCancellation()
                    } finally {
                        repeatJob.cancel()
                        currentOnEndHold()
                    }
                }
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MangaSurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
