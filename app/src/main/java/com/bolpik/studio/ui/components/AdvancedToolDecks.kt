package com.bolpik.studio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolpik.studio.R
import com.bolpik.studio.engine.ObjectInpainter
import com.bolpik.studio.engine.PixelEffectsEngine
import com.bolpik.studio.i18n.LocalBolpikStrings
import com.bolpik.studio.model.CurveChannel
import com.bolpik.studio.model.CurvePoint
import com.bolpik.studio.model.HslChannel
import com.bolpik.studio.model.LightLeakStyle
import com.bolpik.studio.model.MaskType
import com.bolpik.studio.model.SelectiveMaskLayer
import com.bolpik.studio.ui.theme.BolpikCoral
import com.bolpik.studio.ui.theme.BolpikGreen
import com.bolpik.studio.ui.theme.BolpikLime
import com.bolpik.studio.ui.theme.BolpikTeal
import com.bolpik.studio.viewmodel.EditorUiState
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun ThinLabeledSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    trackGradient: Brush? = null,
    valueFormatter: (Float) -> String = { v ->
        if (valueRange.start < 0f && v > 0.5f) "+${v.roundToInt()}" else "${v.roundToInt()}"
    }
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueFormatter(value),
                style = MaterialTheme.typography.labelMedium,
                color = if (abs(value) > 0.01f && (valueRange.start < 0f || value > valueRange.start + 0.01f)) {
                    accentColor
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        BolpikThinSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            activeColor = accentColor,
            trackGradient = trackGradient
        )
    }
}

// ------------------------------------------------------------
// WHITE BALANCE PANEL (inside Adjust Deck)
// ------------------------------------------------------------
@Composable
fun WhiteBalancePanel(
    state: EditorUiState,
    onUpdate: (Float, Float) -> Unit,
    onCommit: () -> Unit,
    onToggleNeutralPicker: () -> Unit,
    onReset: () -> Unit
) {
    val isEn = LocalBolpikStrings.current.navHome == "Home"
    val wb = state.whiteBalance
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onToggleNeutralPicker,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (state.isSamplingNeutral) BolpikGreen else MaterialTheme.colorScheme.outline
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (state.isSamplingNeutral) BolpikGreen.copy(alpha = 0.16f) else Color.Transparent
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .testTag("wb_neutral_picker_button")
            ) {
                Icon(
                    Icons.Filled.Colorize,
                    contentDescription = null,
                    tint = if (state.isSamplingNeutral) BolpikGreen else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (state.isSamplingNeutral) {
                        if (isEn) "Tap gray area on photo..." else "Toca zona neutra en foto..."
                    } else {
                        if (isEn) "Neutral picker" else "Selector neutro"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (wb.hasChanges) {
                IconButton(onClick = onReset, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.Refresh, contentDescription = if (isEn) "Reset" else "Restablecer", modifier = Modifier.size(18.dp))
                }
            }
        }

        ThinLabeledSlider(
            label = if (isEn) "Temperature" else "Temperatura",
            value = wb.temperature,
            valueRange = -100f..100f,
            onValueChange = { onUpdate(it, wb.tint) },
            onValueChangeFinished = onCommit,
            accentColor = Color(0xFFFFB84D),
            trackGradient = Brush.horizontalGradient(
                listOf(Color(0xFF4CC9F0), Color(0xFF8C9690), Color(0xFFFFA94D))
            )
        )
        ThinLabeledSlider(
            label = if (isEn) "Tint" else "Matiz",
            value = wb.tint,
            valueRange = -100f..100f,
            onValueChange = { onUpdate(wb.temperature, it) },
            onValueChangeFinished = onCommit,
            accentColor = Color(0xFFC855FF),
            trackGradient = Brush.horizontalGradient(
                listOf(Color(0xFF10E88A), Color(0xFF8C9690), Color(0xFFEC4899))
            )
        )
    }
}

// ------------------------------------------------------------
// CURVES DECK (RGB + R/G/B + Shadows/Midtones/Highlights)
// ------------------------------------------------------------
@Composable
fun CurvesDeck(
    state: EditorUiState,
    onSelectChannel: (CurveChannel) -> Unit,
    onUpdatePoints: (CurveChannel, List<CurvePoint>) -> Unit,
    onUpdateTonal: (Float, Float, Float) -> Unit,
    onResetChannel: (CurveChannel) -> Unit,
    onCommit: () -> Unit
) {
    val isEn = LocalBolpikStrings.current.navHome == "Home"
    val channel = state.selectedCurveChannel
    val points = state.curves.pointsFor(channel)
    val curveColor = when (channel) {
        CurveChannel.RGB -> Color.White
        CurveChannel.RED -> Color(0xFFFF5252)
        CurveChannel.GREEN -> BolpikGreen
        CurveChannel.BLUE -> Color(0xFF4CC9F0)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                items(CurveChannel.entries) { ch ->
                    val label = if (!isEn) ch.label else when (ch) {
                        CurveChannel.RGB -> "RGB"
                        CurveChannel.RED -> "Red"
                        CurveChannel.GREEN -> "Green"
                        CurveChannel.BLUE -> "Blue"
                    }
                    FilterChip(
                        selected = channel == ch,
                        onClick = { onSelectChannel(ch) },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("curve_channel_${ch.name.lowercase()}")
                    )
                }
            }
            IconButton(
                onClick = { onResetChannel(channel) },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = if (isEn) "Reset curve" else "Restablecer curva", modifier = Modifier.size(18.dp))
            }
        }

        CurvesGraphCanvas(
            points = points,
            curveColor = curveColor,
            onPointsChange = { onUpdatePoints(channel, it) },
            onCommit = onCommit
        )

        Text(
            text = if (isEn) "Tap curve to add point • Double-tap point to remove" else "Toca para añadir punto • Doble toque para quitar",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        ThinLabeledSlider(
            label = if (isEn) "Shadows" else "Sombras",
            value = state.curves.shadows,
            valueRange = -100f..100f,
            onValueChange = { onUpdateTonal(it, state.curves.midtones, state.curves.highlights) },
            onValueChangeFinished = onCommit,
            accentColor = BolpikTeal
        )
        ThinLabeledSlider(
            label = if (isEn) "Midtones" else "Medios tonos",
            value = state.curves.midtones,
            valueRange = -100f..100f,
            onValueChange = { onUpdateTonal(state.curves.shadows, it, state.curves.highlights) },
            onValueChangeFinished = onCommit,
            accentColor = BolpikGreen
        )
        ThinLabeledSlider(
            label = if (isEn) "Highlights" else "Luces",
            value = state.curves.highlights,
            valueRange = -100f..100f,
            onValueChange = { onUpdateTonal(state.curves.shadows, state.curves.midtones, it) },
            onValueChangeFinished = onCommit,
            accentColor = BolpikLime
        )
    }
}

@Composable
private fun CurvesGraphCanvas(
    points: List<CurvePoint>,
    curveColor: Color,
    onPointsChange: (List<CurvePoint>) -> Unit,
    onCommit: () -> Unit
) {
    val lut = remember(points) { PixelEffectsEngine.buildCurveLut(points) }
    var activeIdx by remember { mutableIntStateOf(-1) }
    val currentPoints by rememberUpdatedState(points)
    val currentOnPointsChange by rememberUpdatedState(onPointsChange)
    val currentOnCommit by rememberUpdatedState(onCommit)

    Surface(
        color = Color(0xFF0A110E),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(152.dp)
            .testTag("curves_graph_canvas")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { tap ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val nx = (tap.x / w).coerceIn(0.02f, 0.98f)
                            val ny = (1f - tap.y / h).coerceIn(0f, 1f)
                            val existing = currentPoints.indexOfFirst {
                                abs(it.x - nx) < 0.06f && abs(it.y - ny) < 0.12f
                            }
                            if (existing == -1 && currentPoints.size < 8) {
                                val updated = (currentPoints + CurvePoint(nx, ny)).sortedBy { it.x }
                                currentOnPointsChange(updated)
                                currentOnCommit()
                            }
                        },
                        onDoubleTap = { tap ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val nx = tap.x / w
                            val ny = 1f - tap.y / h
                            if (currentPoints.size > 2) {
                                val hit = currentPoints.indexOfFirst {
                                    abs(it.x - nx) < 0.08f && abs(it.y - ny) < 0.16f
                                }
                                if (hit in 1 until currentPoints.lastIndex) {
                                    val updated = currentPoints.toMutableList().apply { removeAt(hit) }
                                    currentOnPointsChange(updated)
                                    currentOnCommit()
                                }
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val nx = start.x / w
                            val ny = 1f - start.y / h
                            var bestIdx = -1
                            var bestDist = 0.14f
                            currentPoints.forEachIndexed { idx, pt ->
                                val d = kotlin.math.hypot(pt.x - nx, pt.y - ny)
                                if (d < bestDist) {
                                    bestDist = d
                                    bestIdx = idx
                                }
                            }
                            if (bestIdx == -1 && currentPoints.size < 8) {
                                val clampedX = nx.coerceIn(0.02f, 0.98f)
                                val clampedY = ny.coerceIn(0f, 1f)
                                val inserted = (currentPoints + CurvePoint(clampedX, clampedY)).sortedBy { it.x }
                                bestIdx = inserted.indexOfFirst { abs(it.x - clampedX) < 0.001f }
                                currentOnPointsChange(inserted)
                            }
                            activeIdx = bestIdx
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val idx = activeIdx
                            if (idx !in currentPoints.indices) return@detectDragGestures
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val ny = (1f - change.position.y / h).coerceIn(0f, 1f)
                            val minX = if (idx == 0) 0f else (currentPoints[idx - 1].x + 0.02f)
                            val maxX = if (idx == currentPoints.lastIndex) 1f else (currentPoints[idx + 1].x - 0.02f)
                            val nx = when (idx) {
                                0 -> 0f
                                currentPoints.lastIndex -> 1f
                                else -> (change.position.x / w).coerceIn(minX, maxX.coerceAtLeast(minX))
                            }
                            val updated = currentPoints.toMutableList().apply {
                                this[idx] = CurvePoint(nx, ny)
                            }
                            currentOnPointsChange(updated)
                        },
                        onDragEnd = {
                            activeIdx = -1
                            currentOnCommit()
                        },
                        onDragCancel = {
                            activeIdx = -1
                            currentOnCommit()
                        }
                    )
                }
        ) {
            val w = size.width
            val h = size.height
            val gridColor = Color.White.copy(alpha = 0.10f)
            for (i in 1..3) {
                val gx = w * (i / 4f)
                val gy = h * (i / 4f)
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1.dp.toPx())
                drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1.dp.toPx())
            }
            // Reference diagonal
            drawLine(
                color = Color.White.copy(alpha = 0.22f),
                start = Offset(0f, h),
                end = Offset(w, 0f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )

            // Smooth curve path from 256-LUT
            val path = Path()
            for (xIdx in 0..255 step 3) {
                val px = (xIdx / 255f) * w
                val py = (1f - (lut[xIdx] / 255f)) * h
                if (xIdx == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.lineTo(w, (1f - (lut[255] / 255f)) * h)
            drawPath(
                path = path,
                color = curveColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )

            // Control points
            points.forEach { pt ->
                val cx = pt.x * w
                val cy = (1f - pt.y) * h
                drawCircle(color = Color(0xFF0A110E), radius = 6.dp.toPx(), center = Offset(cx, cy))
                drawCircle(color = curveColor, radius = 6.dp.toPx(), center = Offset(cx, cy), style = Stroke(2.2.dp.toPx()))
            }
        }
    }
}

// ------------------------------------------------------------
// HSL DECK (8 Color Bands: Red..Magenta)
// ------------------------------------------------------------
@Composable
fun HslDeck(
    state: EditorUiState,
    onSelectChannel: (HslChannel) -> Unit,
    onUpdateChannel: (HslChannel, Float?, Float?, Float?) -> Unit,
    onResetChannel: (HslChannel) -> Unit,
    onCommit: () -> Unit
) {
    val isEn = LocalBolpikStrings.current.navHome == "Home"
    val ch = state.selectedHslChannel
    val adj = state.hsl.get(ch)
    val chColor = Color(ch.swatchHex)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isEn) ch.labelEn else ch.labelEs,
                style = MaterialTheme.typography.titleSmall,
                color = chColor
            )
            if (adj.hasChanges) {
                IconButton(onClick = { onResetChannel(ch) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Refresh, contentDescription = if (isEn) "Reset" else "Restablecer", modifier = Modifier.size(18.dp))
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(HslChannel.entries) { item ->
                val selected = item == ch
                val modified = state.hsl.get(item).hasChanges
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectChannel(item) }
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                        .testTag("hsl_channel_${item.name.lowercase()}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(item.swatchHex))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (modified) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                    Text(
                        text = if (isEn) item.labelEn else item.labelEs,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        ThinLabeledSlider(
            label = if (isEn) "Hue" else "Tono",
            value = adj.hue,
            valueRange = -100f..100f,
            onValueChange = { onUpdateChannel(ch, it, null, null) },
            onValueChangeFinished = onCommit,
            accentColor = chColor
        )
        ThinLabeledSlider(
            label = if (isEn) "Saturation" else "Saturación",
            value = adj.saturation,
            valueRange = -100f..100f,
            onValueChange = { onUpdateChannel(ch, null, it, null) },
            onValueChangeFinished = onCommit,
            accentColor = chColor
        )
        ThinLabeledSlider(
            label = if (isEn) "Luminance" else "Luminancia",
            value = adj.luminance,
            valueRange = -100f..100f,
            onValueChange = { onUpdateChannel(ch, null, null, it) },
            onValueChangeFinished = onCommit,
            accentColor = chColor
        )
    }
}

// ------------------------------------------------------------
// EFFECTS DECK (Blur, Vignette, Grain, Sharpness, Light Leaks)
// ------------------------------------------------------------
@Composable
fun EffectsDeck(
    state: EditorUiState,
    onUpdateEffects: (
        blur: Float,
        vignette: Float,
        grain: Float,
        sharpness: Float,
        lightLeakStyle: LightLeakStyle,
        lightLeakIntensity: Float,
        discreteCommit: Boolean
    ) -> Unit,
    onCommit: () -> Unit
) {
    val isEn = LocalBolpikStrings.current.navHome == "Home"
    val fx = state.effects
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = if (isEn) "Lighting effects" else "Efectos de iluminación",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LightLeakStyle.entries) { style ->
                val selected = fx.lightLeakStyle == style
                FilterChip(
                    selected = selected,
                    onClick = {
                        onUpdateEffects(
                            fx.blur, fx.vignette, fx.grain, fx.sharpness,
                            style, fx.lightLeakIntensity, true
                        )
                    },
                    label = {
                        Text(if (isEn) style.labelEn else style.labelEs, style = MaterialTheme.typography.labelMedium)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
            }
        }
        if (fx.lightLeakStyle != LightLeakStyle.NONE) {
            ThinLabeledSlider(
                label = if (isEn) "Light intensity" else "Intensidad de luz",
                value = fx.lightLeakIntensity,
                valueRange = 0f..100f,
                onValueChange = {
                    onUpdateEffects(fx.blur, fx.vignette, fx.grain, fx.sharpness, fx.lightLeakStyle, it, false)
                },
                onValueChangeFinished = onCommit,
                accentColor = Color(fx.lightLeakStyle.accentHex)
            )
        }

        ThinLabeledSlider(
            label = if (isEn) "Blur" else "Desenfoque",
            value = fx.blur,
            valueRange = 0f..100f,
            onValueChange = {
                onUpdateEffects(it, fx.vignette, fx.grain, fx.sharpness, fx.lightLeakStyle, fx.lightLeakIntensity, false)
            },
            onValueChangeFinished = onCommit,
            accentColor = BolpikTeal
        )
        ThinLabeledSlider(
            label = if (isEn) "Sharpness" else "Nitidez",
            value = fx.sharpness,
            valueRange = 0f..100f,
            onValueChange = {
                onUpdateEffects(fx.blur, fx.vignette, fx.grain, it, fx.lightLeakStyle, fx.lightLeakIntensity, false)
            },
            onValueChangeFinished = onCommit,
            accentColor = BolpikGreen
        )
        ThinLabeledSlider(
            label = if (isEn) "Film grain" else "Grano fotográfico",
            value = fx.grain,
            valueRange = 0f..100f,
            onValueChange = {
                onUpdateEffects(fx.blur, fx.vignette, it, fx.sharpness, fx.lightLeakStyle, fx.lightLeakIntensity, false)
            },
            onValueChangeFinished = onCommit,
            accentColor = BolpikLime
        )
        ThinLabeledSlider(
            label = if (isEn) "Vignette" else "Viñeta",
            value = fx.vignette,
            valueRange = 0f..100f,
            onValueChange = {
                onUpdateEffects(fx.blur, it, fx.grain, fx.sharpness, fx.lightLeakStyle, fx.lightLeakIntensity, false)
            },
            onValueChangeFinished = onCommit,
            accentColor = Color(0xFFFFB84D)
        )
    }
}

// ------------------------------------------------------------
// RETOUCH DECK (Skin Smooth, Clarity, Shadow Lift, Highlight Recover)
// ------------------------------------------------------------
@Composable
fun RetouchDeck(
    state: EditorUiState,
    onUpdateRetouch: (Float, Float, Float, Float) -> Unit,
    onReset: () -> Unit,
    onCommit: () -> Unit
) {
    val isEn = LocalBolpikStrings.current.navHome == "Home"
    val r = state.retouch
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (r.hasChanges) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onReset, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isEn) "Reset retouch" else "Restablecer retoque")
                }
            }
        }
        ThinLabeledSlider(
            label = if (isEn) "Skin smoothing" else "Suavizado de piel",
            value = r.skinSmooth,
            valueRange = 0f..100f,
            onValueChange = { onUpdateRetouch(it, r.clarity, r.shadowLift, r.highlightRecover) },
            onValueChangeFinished = onCommit,
            accentColor = BolpikGreen
        )
        ThinLabeledSlider(
            label = if (isEn) "Micro-clarity" else "Claridad de detalle",
            value = r.clarity,
            valueRange = 0f..100f,
            onValueChange = { onUpdateRetouch(r.skinSmooth, it, r.shadowLift, r.highlightRecover) },
            onValueChangeFinished = onCommit,
            accentColor = BolpikTeal
        )
        ThinLabeledSlider(
            label = if (isEn) "Shadow lift" else "Recuperar sombras",
            value = r.shadowLift,
            valueRange = 0f..100f,
            onValueChange = { onUpdateRetouch(r.skinSmooth, r.clarity, it, r.highlightRecover) },
            onValueChangeFinished = onCommit,
            accentColor = BolpikLime
        )
        ThinLabeledSlider(
            label = if (isEn) "Highlight recovery" else "Recuperar altas luces",
            value = r.highlightRecover,
            valueRange = 0f..100f,
            onValueChange = { onUpdateRetouch(r.skinSmooth, r.clarity, r.shadowLift, it) },
            onValueChangeFinished = onCommit,
            accentColor = Color(0xFFFFB84D)
        )
    }
}

// ------------------------------------------------------------
// SELECTIVE MASKS DECK (Radial, Linear, Brush, Invert, Feather, Intensity)
// ------------------------------------------------------------
@Composable
fun MasksDeck(
    state: EditorUiState,
    onAddMask: (MaskType) -> Unit,
    onSelectMask: (String?) -> Unit,
    onUpdateSelectedMask: (Boolean, (SelectiveMaskLayer) -> SelectiveMaskLayer) -> Unit,
    onToggleBrushEraser: () -> Unit,
    onToggleOverlay: () -> Unit,
    onDeleteMask: () -> Unit,
    onCommit: () -> Unit
) {
    val isEn = LocalBolpikStrings.current.navHome == "Home"
    val selected = state.selectiveMasks.firstOrNull { it.id == state.selectedMaskId }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Add Mask Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MaskType.entries.forEach { type ->
                val icon = when (type) {
                    MaskType.RADIAL -> Icons.Filled.RadioButtonChecked
                    MaskType.LINEAR -> Icons.Filled.Gradient
                    MaskType.BRUSH -> Icons.Filled.Brush
                }
                OutlinedButton(
                    onClick = { onAddMask(type) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .testTag("add_mask_${type.name.lowercase()}")
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isEn) type.labelEn else type.labelEs,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (state.selectiveMasks.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(state.selectiveMasks, key = { it.id }) { m ->
                        FilterChip(
                            selected = m.id == state.selectedMaskId,
                            onClick = { onSelectMask(m.id) },
                            label = { Text(m.name, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
                IconButton(onClick = onToggleOverlay, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (state.showMaskOverlay) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (isEn) "Toggle mask overlay" else "Mostrar guía de máscara",
                        tint = if (state.showMaskOverlay) BolpikGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (selected != null) {
                    IconButton(onClick = onDeleteMask, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = if (isEn) "Delete mask" else "Eliminar máscara",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        } else {
            Text(
                text = if (isEn) {
                    "Create a radial, linear, or brush mask to edit specific areas of your photo."
                } else {
                    "Crea una máscara circular, lineal o pincel para aplicar ajustes en zonas específicas."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (selected != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Switch(
                        checked = selected.inverted,
                        onCheckedChange = { inv ->
                            onUpdateSelectedMask(true) { it.copy(inverted = inv) }
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = if (isEn) "Invert selection" else "Invertir selección",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                if (selected.type == MaskType.BRUSH) {
                    FilterChip(
                        selected = state.isMaskBrushErasing,
                        onClick = onToggleBrushEraser,
                        label = {
                            Text(if (isEn) "Eraser" else "Borrador", style = MaterialTheme.typography.labelSmall)
                        }
                    )
                }
            }

            if (selected.type == MaskType.BRUSH) {
                ThinLabeledSlider(
                    label = if (isEn) "Brush size" else "Tamaño de pincel",
                    value = selected.brushSizeNorm,
                    valueRange = 0.02f..0.18f,
                    onValueChange = { sz -> onUpdateSelectedMask(false) { it.copy(brushSizeNorm = sz) } },
                    onValueChangeFinished = onCommit,
                    accentColor = BolpikTeal,
                    valueFormatter = { "${(it * 100f).roundToInt()}%" }
                )
            }

            ThinLabeledSlider(
                label = if (isEn) "Mask intensity" else "Intensidad de máscara",
                value = selected.intensity,
                valueRange = 0f..100f,
                onValueChange = { v -> onUpdateSelectedMask(false) { it.copy(intensity = v) } },
                onValueChangeFinished = onCommit,
                accentColor = BolpikGreen
            )
            ThinLabeledSlider(
                label = if (isEn) "Feather" else "Difuminado",
                value = selected.feather,
                valueRange = 0f..100f,
                onValueChange = { v -> onUpdateSelectedMask(false) { it.copy(feather = v) } },
                onValueChangeFinished = onCommit,
                accentColor = BolpikLime
            )
            ThinLabeledSlider(
                label = if (isEn) "Zone Exposure" else "Exposición local",
                value = selected.exposure,
                valueRange = -100f..100f,
                onValueChange = { v -> onUpdateSelectedMask(false) { it.copy(exposure = v) } },
                onValueChangeFinished = onCommit
            )
            ThinLabeledSlider(
                label = if (isEn) "Zone Contrast" else "Contraste local",
                value = selected.contrast,
                valueRange = -100f..100f,
                onValueChange = { v -> onUpdateSelectedMask(false) { it.copy(contrast = v) } },
                onValueChangeFinished = onCommit
            )
            ThinLabeledSlider(
                label = if (isEn) "Zone Saturation" else "Saturación local",
                value = selected.saturation,
                valueRange = -100f..100f,
                onValueChange = { v -> onUpdateSelectedMask(false) { it.copy(saturation = v) } },
                onValueChangeFinished = onCommit
            )
            ThinLabeledSlider(
                label = if (isEn) "Zone Temperature" else "Temperatura local",
                value = selected.temperature,
                valueRange = -100f..100f,
                onValueChange = { v -> onUpdateSelectedMask(false) { it.copy(temperature = v) } },
                onValueChangeFinished = onCommit,
                accentColor = Color(0xFFFFB84D)
            )
            ThinLabeledSlider(
                label = if (isEn) "Zone Sharpness" else "Nitidez local",
                value = selected.sharpness,
                valueRange = 0f..100f,
                onValueChange = { v -> onUpdateSelectedMask(false) { it.copy(sharpness = v) } },
                onValueChangeFinished = onCommit,
                accentColor = BolpikTeal
            )
        }
    }
}

// ------------------------------------------------------------
// REMOVE BACKGROUND + OBJECT REMOVAL DECK (ML Kit + Local Inpainting)
// ------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoveBgDeck(
    state: EditorUiState,
    onRemoveBackground: () -> Unit,
    onRestoreBackground: () -> Unit,
    onResegment: () -> Unit,
    onUpdateParams: (Float, Float) -> Unit,
    onCommit: () -> Unit,
    onExportTransparentPng: () -> Unit,
    onSetObjectRemovalMode: (Boolean) -> Unit = {},
    onObjectBrushSizeChange: (Float) -> Unit = {},
    onObjectBrushErasingChange: (Boolean) -> Unit = {},
    onClearPendingObjectMask: () -> Unit = {},
    onApplyObjectRemoval: () -> Unit = {},
    onRestoreLastObjectRemoval: () -> Unit = {},
    onToggleCompare: () -> Unit = {}
) {
    val strings = LocalBolpikStrings.current
    val isEn = strings.navHome == "Home"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
        ) {
            SegmentedButton(
                selected = !state.isObjectRemovalMode,
                onClick = { onSetObjectRemovalMode(false) },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = {
                    Icon(
                        imageVector = Icons.Filled.LayersClear,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                },
                label = {
                    Text(
                        text = strings.toolRemoveBg,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.testTag("removebg_submode_cutout")
            )
            SegmentedButton(
                selected = state.isObjectRemovalMode,
                onClick = { onSetObjectRemovalMode(true) },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_object_eraser),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                },
                label = {
                    Text(
                        text = strings.toolObjectRemoval,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.testTag("removebg_submode_object_removal")
            )
        }

        if (state.isObjectRemovalMode) {
            ObjectRemovalPanel(
                state = state,
                isEn = isEn,
                onBrushSizeChange = onObjectBrushSizeChange,
                onBrushErasingChange = onObjectBrushErasingChange,
                onClearMask = onClearPendingObjectMask,
                onApplyRemoval = onApplyObjectRemoval,
                onRestoreLast = onRestoreLastObjectRemoval,
                onToggleCompare = onToggleCompare
            )
        } else if (state.isRemovingBackground) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = BolpikGreen,
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.5.dp
                )
                Text(
                    text = if (isEn) "Detecting main subject with ML Kit..." else "Detectando sujeto principal con ML Kit...",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else if (!state.bgRemoval.enabled) {
            Button(
                onClick = onRemoveBackground,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .testTag("remove_bg_action_button")
            ) {
                Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isEn) "Remove background automatically" else "Quitar fondo automáticamente",
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
            Text(
                text = if (isEn) {
                    "Uses on-device Google ML Kit Subject Segmentation to isolate the subject cleanly with transparency."
                } else {
                    "Detecta el sujeto automáticamente en el dispositivo y genera fondo transparente listo para guardar como PNG."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRestoreBackground,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isEn) "Restore BG" else "Restaurar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onResegment,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Icon(Icons.Filled.LayersClear, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isEn) "Re-detect" else "Redetectar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            ThinLabeledSlider(
                label = if (isEn) "Subject threshold" else "Umbral del sujeto",
                value = state.bgRemoval.threshold,
                valueRange = 0.15f..0.85f,
                onValueChange = { t -> onUpdateParams(t, state.bgRemoval.feather) },
                onValueChangeFinished = onCommit,
                accentColor = BolpikGreen,
                valueFormatter = { "${(it * 100f).roundToInt()}%" }
            )
            ThinLabeledSlider(
                label = if (isEn) "Edge feather" else "Suavizado de borde",
                value = state.bgRemoval.feather,
                valueRange = 0f..100f,
                onValueChange = { f -> onUpdateParams(state.bgRemoval.threshold, f) },
                onValueChangeFinished = onCommit,
                accentColor = BolpikTeal
            )

            Button(
                onClick = onExportTransparentPng,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Filled.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isEn) "Export transparent PNG" else "Exportar PNG transparente",
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun ObjectRemovalPanel(
    state: EditorUiState,
    isEn: Boolean,
    onBrushSizeChange: (Float) -> Unit,
    onBrushErasingChange: (Boolean) -> Unit,
    onClearMask: () -> Unit,
    onApplyRemoval: () -> Unit,
    onRestoreLast: () -> Unit,
    onToggleCompare: () -> Unit
) {
    val hasPositiveSelection = ObjectInpainter.hasPositiveStrokes(state.pendingObjectMaskStrokes)
    val hasAnyMaskStrokes = state.pendingObjectMaskStrokes.isNotEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Brush vs Eraser toggle + Clear / Compare / Restore actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = !state.isObjectBrushErasing,
                onClick = { onBrushErasingChange(false) },
                leadingIcon = {
                    Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(15.dp))
                },
                label = {
                    Text(
                        text = if (isEn) "Select" else "Seleccionar",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFFFF4D5E).copy(alpha = 0.22f),
                    selectedLabelColor = Color(0xFFFF6B7A),
                    selectedLeadingIconColor = Color(0xFFFF6B7A)
                ),
                modifier = Modifier.testTag("object_removal_brush_chip")
            )
            FilterChip(
                selected = state.isObjectBrushErasing,
                onClick = { onBrushErasingChange(true) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_object_eraser),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                },
                label = {
                    Text(
                        text = if (isEn) "Erase" else "Borrador",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("object_removal_eraser_chip")
            )

            Spacer(Modifier.weight(1f))

            if (hasAnyMaskStrokes) {
                IconButton(
                    onClick = onClearMask,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("object_removal_clear_mask_button")
                ) {
                    Icon(
                        Icons.Filled.Clear,
                        contentDescription = if (isEn) "Clear selection" else "Limpiar selección",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (state.objectRemovals.isNotEmpty()) {
                IconButton(
                    onClick = onToggleCompare,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("object_removal_compare_button")
                ) {
                    Icon(
                        Icons.Filled.Compare,
                        contentDescription = if (isEn) "Compare before and after" else "Comparar antes y después",
                        tint = if (state.isComparing) BolpikTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onRestoreLast,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("object_removal_restore_button")
                ) {
                    Icon(
                        Icons.Filled.Restore,
                        contentDescription = if (isEn) "Restore last" else "Restaurar último",
                        tint = BolpikLime,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Adjustable Brush Size
        ThinLabeledSlider(
            label = if (isEn) "Brush size" else "Tamaño de pincel",
            value = state.objectBrushSizeNorm,
            valueRange = 0.015f..0.14f,
            onValueChange = onBrushSizeChange,
            onValueChangeFinished = {},
            accentColor = if (state.isObjectBrushErasing) BolpikTeal else Color(0xFFFF5A6A),
            valueFormatter = { "${(it * 100f).roundToInt()}%" }
        )

        if (state.isRemovingObject) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = BolpikGreen,
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.5.dp
                )
                Text(
                    text = if (isEn) "Reconstructing background locally..." else "Reconstruyendo fondo inteligentemente...",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            Button(
                onClick = onApplyRemoval,
                enabled = hasPositiveSelection,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("object_removal_apply_button")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_object_eraser),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isEn) "Remove object" else "Eliminar objeto",
                    color = if (hasPositiveSelection) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val infoText = when {
            state.objectRemovals.isNotEmpty() && !hasAnyMaskStrokes -> {
                val count = state.objectRemovals.size
                if (isEn) {
                    "$count local removal(s) active • Paint more objects, Compare, or Restore."
                } else {
                    "$count eliminación(es) aplicada(s) • Pinta otro objeto, compara o restaura."
                }
            }
            hasPositiveSelection -> {
                if (isEn) {
                    "Use Eraser to refine your selection, then tap Remove object."
                } else {
                    "Usa el Borrador para ajustar la máscara o toca Eliminar objeto para reconstruir."
                }
            }
            else -> {
                if (isEn) {
                    "Paint over unwanted objects on the photo. Processed 100% locally on your device."
                } else {
                    "Pinta sobre los objetos que deseas quitar. Procesamiento 100% local en tu dispositivo."
                }
            }
        }
        Text(
            text = infoText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ------------------------------------------------------------
// EDIT HISTORY TIMELINE DIALOG
// ------------------------------------------------------------
@Composable
fun EditHistoryDialog(
    state: EditorUiState,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onJumpToStep: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalBolpikStrings.current
    val isEn = strings.navHome == "Home"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(strings.historyTitle)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onUndo,
                        enabled = state.canUndo,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isEn) "Undo" else "Deshacer", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onRedo,
                        enabled = state.canRedo,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isEn) "Redo" else "Rehacer", maxLines = 1)
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(state.historyEntries) { idx, entry ->
                        val isCurrent = idx == state.historyIndex
                        val isFuture = idx > state.historyIndex
                        Surface(
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isFuture) 0.45f else 0.9f)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = if (isCurrent) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onJumpToStep(idx) }
                                .testTag("history_step_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = "${idx + 1}.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = if (isEn) entry.labelEn else entry.labelEs,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isFuture) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isCurrent) {
                                    Text(
                                        text = if (isEn) "Active" else "Actual",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.close) }
        }
    )
}
