package com.bolpik.studio.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolpik.studio.i18n.LocalBolpikStrings
import com.bolpik.studio.model.ExportFormat
import com.bolpik.studio.ui.components.BolpikThinSlider
import com.bolpik.studio.ui.components.CheckerboardPattern
import com.bolpik.studio.ui.theme.BolpikGreen
import com.bolpik.studio.ui.theme.BolpikLime
import com.bolpik.studio.ui.theme.BolpikSuccess
import com.bolpik.studio.ui.theme.BolpikTeal
import com.bolpik.studio.viewmodel.BolpikViewModel
import com.bolpik.studio.viewmodel.ExportUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportStudioScreen(
    state: ExportUiState,
    viewModel: BolpikViewModel,
    onBack: () -> Unit,
    onDoneToGallery: () -> Unit
) {
    BackHandler { onBack() }

    val strings = LocalBolpikStrings.current
    val isEn = strings.navHome == "Home"
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isEn) "Back" else "Volver"
                        )
                    }
                    Text(
                        text = strings.exportStudioTitle,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                state.previewBitmap?.let { bmp ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "${bmp.width}×${bmp.height}",
                            style = MaterialTheme.typography.labelMedium,
                            color = BolpikTeal,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val isWideSplit = maxWidth >= 650.dp
            val previewHeight = (maxHeight * 0.34f).coerceIn(170.dp, 290.dp)
            val controlsWidth = (maxWidth * 0.45f).coerceIn(300.dp, 440.dp)

            val previewStage: @Composable (Modifier) -> Unit = { mod ->
                Box(
                    modifier = mod
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF070C09)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = state.previewBitmap
                    if (bmp != null) {
                        if (bmp.hasAlpha()) {
                            CheckerboardPattern(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp)
                            )
                        }
                        Image(
                            bitmap = remember(bmp) { bmp.asImageBitmap() },
                            contentDescription = if (isEn) "Final export preview" else "Vista previa final de exportación",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        )
                        if (bmp.hasAlpha()) {
                            Surface(
                                color = Color(0xCC0D1612),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, BolpikGreen.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(16.dp)
                            ) {
                                Text(
                                    text = if (isEn) "PNG • Transparent" else "PNG • Fondo transparente",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BolpikGreen,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    if (state.isExporting) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(color = BolpikGreen)
                                Text(strings.processingImage, style = MaterialTheme.typography.labelMedium, color = Color.White)
                            }
                        }
                    }
                }
            }

            val controlsColumn: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Success Banner
                    state.savedItem?.let { saved ->
                        Surface(
                            color = BolpikSuccess.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, BolpikSuccess.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = BolpikSuccess
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.savedToGalleryBanner,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = BolpikSuccess
                                    )
                                    Text(
                                        text = "${saved.displayName} • ${formatBytes(saved.sizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilterChip(
                                    selected = true,
                                    onClick = onDoneToGallery,
                                    label = { Text(strings.viewProjects, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }

                    // Export Settings Card with Segmented Buttons
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(strings.outputFormat, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "≈ ${formatBytes(state.estimatedSizeBytes)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BolpikLime
                                )
                            }

                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                ExportFormat.entries.forEachIndexed { idx, fmt ->
                                    SegmentedButton(
                                        selected = state.format == fmt,
                                        onClick = { viewModel.setExportFormat(fmt) },
                                        shape = SegmentedButtonDefaults.itemShape(idx, ExportFormat.entries.size),
                                        label = { Text(fmt.label, maxLines = 1) },
                                        modifier = Modifier.testTag("export_format_${fmt.name.lowercase()}")
                                    )
                                }
                            }

                            if (state.format != ExportFormat.PNG) {
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(strings.compressionQuality, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            text = "${state.quality}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    BolpikThinSlider(
                                        value = state.quality.toFloat(),
                                        onValueChange = { viewModel.setExportQuality(it.toInt()) },
                                        valueRange = 50f..100f,
                                        activeColor = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(strings.watermarkTitle, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = strings.watermarkSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.addWatermark,
                                    onCheckedChange = viewModel::setExportWatermark,
                                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }

                    // Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val uri = viewModel.createShareUriForCurrentExport()
                                    if (uri != null) {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = state.format.mimeType
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(shareIntent, strings.share)
                                        )
                                    }
                                }
                            },
                            enabled = !state.isExporting && state.previewBitmap != null,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("export_share_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.share, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Button(
                            onClick = viewModel::saveExportToGallery,
                            enabled = !state.isExporting && state.previewBitmap != null,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1.3f)
                                .height(52.dp)
                                .testTag("export_save_button")
                        ) {
                            Icon(
                                imageVector = if (state.savedItem != null) Icons.Filled.DownloadDone else Icons.Filled.SaveAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.savedItem != null) strings.savedLabel else strings.saveToGallery,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (isWideSplit) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    previewStage(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    controlsColumn(
                        Modifier
                            .width(controlsWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    previewStage(
                        Modifier
                            .fillMaxWidth()
                            .height(previewHeight)
                    )
                    controlsColumn(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    return if (kb >= 1024.0) {
        String.format(java.util.Locale.US, "%.2f MB", kb / 1024.0)
    } else {
        "${kb.toInt()} KB"
    }
}
