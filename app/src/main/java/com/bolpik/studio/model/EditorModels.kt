package com.bolpik.studio.model

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import java.util.UUID

enum class EditorToolTab(val label: String) {
    ADJUST("Ajustes"),
    FILTERS("Filtros"),
    CROP("Recorte"),
    DRAW("Pincel"),
    TEXT("Texto"),
    STICKERS("Stickers"),
    FRAME("Marcos"),
    EFFECTS("Efectos"),
    RETOUCH("Retoque"),
    CURVES("Curvas"),
    HSL("HSL"),
    MASKS("Máscaras"),
    REMOVE_BG("Quitar fondo")
}

data class SamplePhoto(
    val id: String,
    val title: String,
    val category: String,
    @DrawableRes val drawableRes: Int,
    val dimensionsLabel: String
)

data class AdjustmentsState(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val exposure: Float = 0f,
    val fade: Float = 0f,
    val vignette: Float = 0f
) {
    val hasChanges: Boolean
        get() = brightness != 0f || contrast != 0f || saturation != 0f ||
            warmth != 0f || tint != 0f || exposure != 0f || fade != 0f || vignette != 0f

    fun modifiedCount(): Int = listOf(
        brightness, contrast, saturation, warmth, tint, exposure, fade, vignette
    ).count { it != 0f }
}

enum class AdjustmentParam(val label: String, val min: Float, val max: Float) {
    EXPOSURE("Exposición", -100f, 100f),
    BRIGHTNESS("Brillo", -100f, 100f),
    CONTRAST("Contraste", -100f, 100f),
    SATURATION("Saturación", -100f, 100f),
    TEMPERATURE("Temperatura", -100f, 100f),
    TINT("Matiz", -100f, 100f),
    FADE("Desvanecido", 0f, 100f),
    VIGNETTE("Viñeta", 0f, 100f)
}

data class WhiteBalanceState(
    val temperature: Float = 0f, // -100..100
    val tint: Float = 0f,        // -100..100
    val neutralPoint: NormPoint? = null
) {
    val hasChanges: Boolean
        get() = temperature != 0f || tint != 0f
}

enum class CurveChannel(val label: String) {
    RGB("RGB"),
    RED("Rojo"),
    GREEN("Verde"),
    BLUE("Azul")
}

data class CurvePoint(
    val x: Float,
    val y: Float
)

fun defaultCurvePoints(): List<CurvePoint> = listOf(
    CurvePoint(0f, 0f),
    CurvePoint(1f, 1f)
)

private fun isDefaultPoints(points: List<CurvePoint>): Boolean =
    points.size == 2 &&
        kotlin.math.abs(points[0].x) < 0.005f &&
        kotlin.math.abs(points[0].y) < 0.005f &&
        kotlin.math.abs(points[1].x - 1f) < 0.005f &&
        kotlin.math.abs(points[1].y - 1f) < 0.005f

data class CurvesState(
    val rgbPoints: List<CurvePoint> = defaultCurvePoints(),
    val redPoints: List<CurvePoint> = defaultCurvePoints(),
    val greenPoints: List<CurvePoint> = defaultCurvePoints(),
    val bluePoints: List<CurvePoint> = defaultCurvePoints(),
    val shadows: Float = 0f,
    val midtones: Float = 0f,
    val highlights: Float = 0f
) {
    val hasChanges: Boolean
        get() = !isDefaultPoints(rgbPoints) ||
            !isDefaultPoints(redPoints) ||
            !isDefaultPoints(greenPoints) ||
            !isDefaultPoints(bluePoints) ||
            shadows != 0f ||
            midtones != 0f ||
            highlights != 0f

    fun pointsFor(channel: CurveChannel): List<CurvePoint> = when (channel) {
        CurveChannel.RGB -> rgbPoints
        CurveChannel.RED -> redPoints
        CurveChannel.GREEN -> greenPoints
        CurveChannel.BLUE -> bluePoints
    }

    fun withPoints(channel: CurveChannel, points: List<CurvePoint>): CurvesState = when (channel) {
        CurveChannel.RGB -> copy(rgbPoints = points)
        CurveChannel.RED -> copy(redPoints = points)
        CurveChannel.GREEN -> copy(greenPoints = points)
        CurveChannel.BLUE -> copy(bluePoints = points)
    }
}

enum class HslChannel(
    val labelEs: String,
    val labelEn: String,
    val centerHueDeg: Float,
    val swatchHex: Long
) {
    RED("Rojo", "Red", 0f, 0xFFFF3B30L),
    ORANGE("Naranja", "Orange", 30f, 0xFFFF8A00L),
    YELLOW("Amarillo", "Yellow", 60f, 0xFFFFD60AL),
    GREEN("Verde", "Green", 120f, 0xFF10E88AL),
    CYAN("Cian", "Cyan", 180f, 0xFF2DD4BFL),
    BLUE("Azul", "Blue", 240f, 0xFF3B82F6L),
    PURPLE("Morado", "Purple", 275f, 0xFF9333EAL),
    MAGENTA("Magenta", "Magenta", 315f, 0xFFEC4899L)
}

data class HslAdjustment(
    val hue: Float = 0f,        // -100..100
    val saturation: Float = 0f, // -100..100
    val luminance: Float = 0f   // -100..100
) {
    val hasChanges: Boolean
        get() = hue != 0f || saturation != 0f || luminance != 0f
}

data class HslState(
    val channels: Map<HslChannel, HslAdjustment> = emptyMap()
) {
    val hasChanges: Boolean
        get() = channels.values.any { it.hasChanges }

    fun get(channel: HslChannel): HslAdjustment = channels[channel] ?: HslAdjustment()

    fun withChannel(channel: HslChannel, adj: HslAdjustment): HslState {
        val next = channels.toMutableMap()
        if (adj.hasChanges) {
            next[channel] = adj
        } else {
            next.remove(channel)
        }
        return copy(channels = next)
    }
}

enum class LightLeakStyle(val labelEs: String, val labelEn: String, val accentHex: Long) {
    NONE("Ninguna", "None", 0xFF4B5563L),
    EMERALD("Esmeralda", "Emerald", 0xFF10E88AL),
    AMBER_SUN("Sol Ámbar", "Amber Sun", 0xFFFFA94DL),
    NEON_PRISM("Prisma Neón", "Neon Prism", 0xFFC855FFL),
    SOFT_STUDIO("Luz Estudio", "Studio Glow", 0xFFE2FFF3L)
}

data class EffectsState(
    val blur: Float = 0f,               // 0..100
    val vignette: Float = 0f,           // 0..100
    val grain: Float = 0f,              // 0..100
    val sharpness: Float = 0f,          // 0..100
    val lightLeakStyle: LightLeakStyle = LightLeakStyle.NONE,
    val lightLeakIntensity: Float = 55f // 0..100
) {
    val hasChanges: Boolean
        get() = blur > 0f || vignette > 0f || grain > 0f || sharpness > 0f ||
            (lightLeakStyle != LightLeakStyle.NONE && lightLeakIntensity > 0f)
}

data class RetouchState(
    val skinSmooth: Float = 0f,       // 0..100
    val clarity: Float = 0f,          // 0..100
    val shadowLift: Float = 0f,       // 0..100
    val highlightRecover: Float = 0f  // 0..100
) {
    val hasChanges: Boolean
        get() = skinSmooth > 0f || clarity > 0f || shadowLift > 0f || highlightRecover > 0f
}

enum class MaskType(val labelEs: String, val labelEn: String) {
    RADIAL("Circular", "Radial"),
    LINEAR("Lineal", "Linear"),
    BRUSH("Pincel", "Brush")
}

data class MaskBrushStroke(
    val id: String = UUID.randomUUID().toString(),
    val points: List<NormPoint>,
    val sizeNorm: Float = 0.07f,
    val isEraser: Boolean = false
)

data class SelectiveMaskLayer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: MaskType,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val radiusX: Float = 0.30f,
    val radiusY: Float = 0.30f,
    val endX: Float = 0.5f,
    val endY: Float = 0.85f,
    val brushStrokes: List<MaskBrushStroke> = emptyList(),
    val brushSizeNorm: Float = 0.07f,
    val inverted: Boolean = false,
    val intensity: Float = 100f,  // 0..100
    val feather: Float = 45f,     // 0..100
    val exposure: Float = 25f,    // -100..100
    val contrast: Float = 0f,     // -100..100
    val saturation: Float = 0f,   // -100..100
    val temperature: Float = 0f,  // -100..100
    val sharpness: Float = 0f,    // 0..100
    val enabled: Boolean = true
) {
    val hasLocalAdjustments: Boolean
        get() = enabled && intensity > 0f &&
            (exposure != 0f || contrast != 0f || saturation != 0f || temperature != 0f || sharpness > 0f)
}

data class BackgroundRemovalState(
    val enabled: Boolean = false,
    val threshold: Float = 0.5f, // 0.15..0.85
    val feather: Float = 18f     // 0..100
)

data class ObjectMaskStroke(
    val id: String = UUID.randomUUID().toString(),
    val points: List<NormPoint>,
    val sizeNorm: Float = 0.055f,
    val isEraser: Boolean = false
)

data class ObjectRemovalOperation(
    val id: String = UUID.randomUUID().toString(),
    val strokes: List<ObjectMaskStroke>,
    val feather: Float = 30f,
    val cropStepIndex: Int = 0
)

enum class FilterCategory(val label: String) {
    ALL("Todos"),
    CINE("Cine"),
    RETRO("Retro"),
    PORTRAIT("Retrato"),
    BW("B&N"),
    CUSTOM("Mis Presets")
}

data class FilterPreset(
    val id: String,
    val name: String,
    val category: FilterCategory,
    val matrix: FloatArray,
    val accentColorHex: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FilterPreset) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

data class PresetRecipe(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val subtitle: String,
    val category: FilterCategory,
    val filterId: String,
    val filterIntensity: Float,
    val adjustments: AdjustmentsState,
    val isCustom: Boolean = false
)

enum class CropAspectRatio(val label: String, val ratio: Float?) {
    FREE("Libre", null),
    SQUARE_1_1("1:1", 1f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    LANDSCAPE_16_9("16:9", 16f / 9f),
    STORY_9_16("9:16", 9f / 16f),
    CLASSIC_3_2("3:2", 3f / 2f)
}

data class CropRectNorm(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val width: Float get() = (right - left).coerceAtLeast(0.05f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.05f)
    val isFull: Boolean get() = left <= 0.005f && top <= 0.005f && right >= 0.995f && bottom >= 0.995f
}

data class TransformState(
    val rotationQuarterTurns: Int = 0,
    val straightenDegrees: Float = 0f,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false
)

data class AppliedCropStep(
    val cropRect: CropRectNorm,
    val transform: TransformState
)

data class NormPoint(val x: Float, val y: Float)

enum class BrushType(val label: String) {
    NORMAL("Pincel"),
    NEON("Neón"),
    HIGHLIGHTER("Marcador")
}

data class DrawStroke(
    val id: String = UUID.randomUUID().toString(),
    val points: List<NormPoint>,
    val colorArgb: Long,
    val strokeWidthNorm: Float,
    val opacity: Float,
    val brushType: BrushType
)

enum class TextFontStyle(val label: String) {
    GROTESK("Grotesk"),
    SANS("Moderna"),
    MONO("Mono"),
    SERIF("Editorial")
}

data class TextLayer(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val xNorm: Float = 0.5f,
    val yNorm: Float = 0.5f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val colorArgb: Long = 0xFFFFFFFF,
    val backgroundArgb: Long? = null,
    val fontStyle: TextFontStyle = TextFontStyle.GROTESK,
    val hasShadow: Boolean = true
)

enum class StickerKind(val label: String) {
    BOLPIK_TAG("BOLPIK"),
    RAW_BADGE("RAW"),
    FILM_35MM("35MM"),
    SPARKLE("Destello"),
    HEART("Corazón"),
    STAR("Estrella"),
    CROSSHAIR("Enfoque"),
    REC_DOT("REC")
}

data class StickerLayer(
    val id: String = UUID.randomUUID().toString(),
    val kind: StickerKind,
    val xNorm: Float = 0.5f,
    val yNorm: Float = 0.5f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val colorArgb: Long = 0xFF10E88A
)

enum class FrameStyle(val label: String) {
    NONE("Sin marco"),
    MINIMAL("Galería"),
    POLAROID("Polaroid"),
    FILM_STRIP("Película"),
    ROUNDED("Tarjeta")
}

data class FrameConfig(
    val style: FrameStyle = FrameStyle.NONE,
    val thicknessNorm: Float = 0.05f,
    val colorArgb: Long = 0xFFF2F7F4
)

data class EditorDocumentSnapshot(
    val workingBitmap: Bitmap?,
    val appliedCrops: List<AppliedCropStep> = emptyList(),
    val adjustments: AdjustmentsState = AdjustmentsState(),
    val whiteBalance: WhiteBalanceState = WhiteBalanceState(),
    val curves: CurvesState = CurvesState(),
    val hsl: HslState = HslState(),
    val effects: EffectsState = EffectsState(),
    val retouch: RetouchState = RetouchState(),
    val selectiveMasks: List<SelectiveMaskLayer> = emptyList(),
    val bgRemoval: BackgroundRemovalState = BackgroundRemovalState(),
    val objectRemovals: List<ObjectRemovalOperation> = emptyList(),
    val pendingObjectMaskStrokes: List<ObjectMaskStroke> = emptyList(),
    val filterId: String = "original",
    val filterIntensity: Float = 1f,
    val strokes: List<DrawStroke> = emptyList(),
    val textLayers: List<TextLayer> = emptyList(),
    val stickerLayers: List<StickerLayer> = emptyList(),
    val frameConfig: FrameConfig = FrameConfig()
)

data class EditorHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val labelEs: String,
    val labelEn: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val snapshot: EditorDocumentSnapshot
)

enum class ProjectStatus {
    IMPORTED,
    EDITING,
    EXPORTED
}

data class ProjectEditState(
    val appliedCrops: List<AppliedCropStep> = emptyList(),
    val adjustments: AdjustmentsState = AdjustmentsState(),
    val whiteBalance: WhiteBalanceState = WhiteBalanceState(),
    val curves: CurvesState = CurvesState(),
    val hsl: HslState = HslState(),
    val effects: EffectsState = EffectsState(),
    val retouch: RetouchState = RetouchState(),
    val selectiveMasks: List<SelectiveMaskLayer> = emptyList(),
    val bgRemoval: BackgroundRemovalState = BackgroundRemovalState(),
    val objectRemovals: List<ObjectRemovalOperation> = emptyList(),
    val filterId: String = "original",
    val filterIntensity: Float = 1f,
    val strokes: List<DrawStroke> = emptyList(),
    val textLayers: List<TextLayer> = emptyList(),
    val stickerLayers: List<StickerLayer> = emptyList(),
    val frameConfig: FrameConfig = FrameConfig()
) {
    val hasEdits: Boolean
        get() = appliedCrops.isNotEmpty() ||
            adjustments.hasChanges ||
            whiteBalance.hasChanges ||
            curves.hasChanges ||
            hsl.hasChanges ||
            effects.hasChanges ||
            retouch.hasChanges ||
            selectiveMasks.any { it.hasLocalAdjustments } ||
            bgRemoval.enabled ||
            objectRemovals.isNotEmpty() ||
            filterId != "original" ||
            strokes.isNotEmpty() ||
            textLayers.isNotEmpty() ||
            stickerLayers.isNotEmpty() ||
            frameConfig.style != FrameStyle.NONE
}

data class BolpikProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val sourceHash: String,
    val originalPath: String,
    val previewPath: String,
    val width: Int,
    val height: Int,
    val status: ProjectStatus = ProjectStatus.IMPORTED,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val editCount: Int = 0
)

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    JPEG("JPEG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png"),
    WEBP("WEBP", "webp", "image/webp")
}

data class SavedExportItem(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val displayName: String,
    val width: Int,
    val height: Int,
    val format: ExportFormat,
    val sizeBytes: Long,
    val timestampMillis: Long
)

enum class CollageTemplate(val label: String, val slotCount: Int) {
    TWO_VERTICAL("2 Vertical", 2),
    TWO_HORIZONTAL("2 Horizontal", 2),
    THREE_FEATURE("3 Asimétrico", 3),
    FOUR_GRID("4 Clásico", 4),
    FOUR_BENTO("4 Bento", 4),
    SIX_MOSAIC("6 Mosaico", 6)
}

data class CollageSlotItem(
    val index: Int,
    val bitmap: Bitmap? = null,
    val label: String = "Foto ${index + 1}",
    val panX: Float = 0f,
    val panY: Float = 0f
)
