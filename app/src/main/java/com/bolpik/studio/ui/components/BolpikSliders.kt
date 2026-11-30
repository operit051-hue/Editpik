package com.bolpik.studio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

@Composable
fun BolpikThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
    thumbColor: Color = Color.White,
    trackGradient: Brush? = null,
    trackHeight: Dp = 3.dp
) {
    val start = valueRange.start
    val end = valueRange.endInclusive
    val span = (end - start).coerceAtLeast(1e-5f)
    val clamped = value.coerceIn(start, end)
    val fraction = ((clamped - start) / span).coerceIn(0f, 1f)
    val isBipolar = start < 0f && end > 0f
    val zeroFraction = if (isBipolar) ((-start) / span).coerceIn(0f, 1f) else 0f

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentStart by rememberUpdatedState(start)
    val currentSpan by rememberUpdatedState(span)
    val currentEnd by rememberUpdatedState(end)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .semantics {
                setProgress { targetValue ->
                    val newVal = targetValue.coerceIn(currentStart, currentEnd)
                    currentOnValueChange(newVal)
                    currentOnFinished?.invoke()
                    true
                }
            }
            .pointerInput(start, end) {
                detectTapGestures { offset ->
                    val padPx = 7.dp.toPx()
                    val usableW = (size.width - padPx * 2).coerceAtLeast(1f)
                    val f = ((offset.x - padPx) / usableW).coerceIn(0f, 1f)
                    currentOnValueChange(currentStart + f * currentSpan)
                    currentOnFinished?.invoke()
                }
            }
            .pointerInput(start, end) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val padPx = 7.dp.toPx()
                        val usableW = (size.width - padPx * 2).coerceAtLeast(1f)
                        val f = ((offset.x - padPx) / usableW).coerceIn(0f, 1f)
                        currentOnValueChange(currentStart + f * currentSpan)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val padPx = 7.dp.toPx()
                        val usableW = (size.width - padPx * 2).coerceAtLeast(1f)
                        val f = ((change.position.x - padPx) / usableW).coerceIn(0f, 1f)
                        currentOnValueChange(currentStart + f * currentSpan)
                    },
                    onDragEnd = { currentOnFinished?.invoke() },
                    onDragCancel = { currentOnFinished?.invoke() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(38.dp)) {
            val padPx = 7.dp.toPx()
            val usableW = (size.width - padPx * 2).coerceAtLeast(1f)
            val cy = size.height / 2f
            val trackH = trackHeight.toPx()
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            if (trackGradient != null) {
                drawRoundRect(
                    brush = trackGradient,
                    topLeft = Offset(padPx, cy - trackH / 2f),
                    size = Size(usableW, trackH),
                    cornerRadius = corner
                )
            } else {
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(padPx, cy - trackH / 2f),
                    size = Size(usableW, trackH),
                    cornerRadius = corner
                )
                val fillLeft = padPx + minOf(zeroFraction, fraction) * usableW
                val fillW = (kotlin.math.abs(fraction - zeroFraction) * usableW).coerceAtLeast(0f)
                if (fillW > 0.5f) {
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(fillLeft, cy - trackH / 2f),
                        size = Size(fillW, trackH),
                        cornerRadius = corner
                    )
                }
            }

            if (isBipolar) {
                val zeroX = padPx + zeroFraction * usableW
                drawLine(
                    color = Color.White.copy(alpha = 0.45f),
                    start = Offset(zeroX, cy - trackH * 1.3f),
                    end = Offset(zeroX, cy + trackH * 1.3f),
                    strokeWidth = 1.2.dp.toPx()
                )
            }

            val thumbX = padPx + fraction * usableW
            val thumbR = 6.5.dp.toPx()
            drawCircle(
                color = activeColor.copy(alpha = 0.22f),
                radius = thumbR + 3.dp.toPx(),
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = thumbColor,
                radius = thumbR,
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = activeColor,
                radius = thumbR,
                center = Offset(thumbX, cy),
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

@Composable
fun CheckerboardPattern(
    modifier: Modifier = Modifier,
    cellSizeDp: Dp = 10.dp,
    lightColor: Color = Color(0xFF2B332F),
    darkColor: Color = Color(0xFF1A201D)
) {
    Canvas(modifier = modifier) {
        val cell = cellSizeDp.toPx().coerceAtLeast(4f)
        val cols = ceil(size.width / cell).toInt()
        val rows = ceil(size.height / cell).toInt()
        drawRect(darkColor)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if ((r + c) % 2 == 0) {
                    drawRect(
                        color = lightColor,
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(
                            minOf(cell, size.width - c * cell),
                            minOf(cell, size.height - r * cell)
                        )
                    )
                }
            }
        }
    }
}
