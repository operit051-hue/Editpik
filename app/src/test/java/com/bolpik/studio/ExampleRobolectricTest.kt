package com.bolpik.studio

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.profileinstaller.ProfileInstallReceiver
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import com.bolpik.studio.data.ProjectsStorage
import com.bolpik.studio.viewmodel.BolpikViewModel
import com.bolpik.studio.engine.BackgroundRemover
import com.bolpik.studio.engine.CropDragHandle
import com.bolpik.studio.engine.ImageProcessor
import com.bolpik.studio.engine.ObjectInpainter
import com.bolpik.studio.engine.PixelEffectsEngine
import com.bolpik.studio.engine.SubjectConfidenceMask
import com.bolpik.studio.model.AdjustmentParam
import com.bolpik.studio.model.AdjustmentsState
import com.bolpik.studio.model.AppliedCropStep
import com.bolpik.studio.model.BackgroundRemovalState
import com.bolpik.studio.model.BrushType
import com.bolpik.studio.model.CollageSlotItem
import com.bolpik.studio.model.CollageTemplate
import com.bolpik.studio.model.CropRectNorm
import com.bolpik.studio.model.CurvePoint
import com.bolpik.studio.model.CurvesState
import com.bolpik.studio.model.DrawStroke
import com.bolpik.studio.model.EffectsState
import com.bolpik.studio.model.FrameConfig
import com.bolpik.studio.model.FrameStyle
import com.bolpik.studio.model.HslAdjustment
import com.bolpik.studio.model.HslChannel
import com.bolpik.studio.model.HslState
import com.bolpik.studio.model.LightLeakStyle
import com.bolpik.studio.model.MaskBrushStroke
import com.bolpik.studio.model.MaskType
import com.bolpik.studio.model.NormPoint
import com.bolpik.studio.model.ObjectMaskStroke
import com.bolpik.studio.model.ObjectRemovalOperation
import com.bolpik.studio.model.ProjectEditState
import com.bolpik.studio.model.ProjectStatus
import com.bolpik.studio.model.RetouchState
import com.bolpik.studio.model.SelectiveMaskLayer
import com.bolpik.studio.model.StickerKind
import com.bolpik.studio.model.StickerLayer
import com.bolpik.studio.model.TextFontStyle
import com.bolpik.studio.model.TextLayer
import com.bolpik.studio.model.TransformState
import com.bolpik.studio.model.WhiteBalanceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private fun createSolidBitmap(w: Int, h: Int, color: Int): Bitmap {
        val pixels = IntArray(w * h) { color }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Bolpik", appName)
    }

    @Test
    fun `combined color matrix preserves identity when unchanged`() {
        val matrix = ImageProcessor.buildCombinedColorMatrixArray(
            adjustments = AdjustmentsState(),
            filterId = "original",
            filterIntensity = 1f
        )
        assertEquals(20, matrix.size)
        assertEquals(1f, matrix[0], 0.001f)
        assertEquals(1f, matrix[6], 0.001f)
        assertEquals(1f, matrix[12], 0.001f)
        assertEquals(0f, matrix[4], 0.001f)
    }

    @Test
    fun `apply crop and rotate swaps dimensions properly`() {
        val src = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val rotated = ImageProcessor.applyCropAndTransform(
            source = src,
            cropRect = CropRectNorm(),
            transform = TransformState(rotationQuarterTurns = 90)
        )
        assertEquals(100, rotated.width)
        assertEquals(200, rotated.height)

        val cropped = ImageProcessor.applyCropAndTransform(
            source = src,
            cropRect = CropRectNorm(left = 0.25f, top = 0f, right = 0.75f, bottom = 1f),
            transform = TransformState()
        )
        assertEquals(100, cropped.width)
        assertEquals(100, cropped.height)
    }

    @Test
    fun `collage layout computes expected slot count`() {
        val rects = ImageProcessor.computeCollageRects(
            template = CollageTemplate.FOUR_BENTO,
            w = 1000f,
            h = 1000f,
            spacingNorm = 0.02f
        )
        assertEquals(4, rects.size)
        assertTrue(rects.all { it.width() > 0f && it.height() > 0f })

        val slots = List(4) { CollageSlotItem(index = it) }
        val bmp = ImageProcessor.renderCollageBitmap(
            slots = slots,
            template = CollageTemplate.FOUR_BENTO,
            spacingNorm = 0.02f,
            cornerRadiusNorm = 0.02f,
            bgColorArgb = 0xFF16171E,
            aspectRatio = 1f,
            targetWidth = 400
        )
        assertEquals(400, bmp.width)
        assertEquals(400, bmp.height)
    }

    @Test
    fun `projects storage creates persists deduplicates and orders newest first`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = ProjectsStorage(context)

        val bmp1 = createSolidBitmap(120, 90, Color.GREEN)
        val hash1 = storage.computeBitmapSignature(bmp1)
        val p1 = storage.createProject("Esmeralda 1", hash1, bmp1)
        assertTrue(File(p1.originalPath).exists())
        assertTrue(File(p1.previewPath).exists())

        Thread.sleep(5)
        val bmp2 = createSolidBitmap(140, 105, Color.BLUE)
        val hash2 = storage.computeBitmapSignature(bmp2)
        val p2 = storage.createProject("Esmeralda 2", hash2, bmp2)

        val loaded = storage.loadProjects()
        assertEquals(2, loaded.size)
        assertEquals(p2.id, loaded.first().id)

        // Duplicate detection returns existing project for matching signature
        val duplicate = storage.findBySourceHash(hash1)
        assertNotNull(duplicate)
        assertEquals(p1.id, duplicate?.id)
    }

    @Test
    fun `projects storage saves and restores non-destructive edit state and handles rename and delete`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = ProjectsStorage(context)

        val bmp = createSolidBitmap(160, 120, Color.CYAN)
        val project = storage.createProject("Original", storage.computeBitmapSignature(bmp), bmp)

        val editState = ProjectEditState(
            appliedCrops = listOf(
                AppliedCropStep(
                    cropRect = CropRectNorm(0.1f, 0.1f, 0.9f, 0.9f),
                    transform = TransformState(rotationQuarterTurns = 90, flipHorizontal = true)
                )
            ),
            adjustments = AdjustmentsState(exposure = 24f, contrast = -12f, warmth = 18f),
            filterId = "jade_cine",
            filterIntensity = 0.75f,
            strokes = listOf(
                DrawStroke(
                    points = listOf(NormPoint(0.2f, 0.2f), NormPoint(0.8f, 0.8f)),
                    colorArgb = 0xFF10E88A,
                    strokeWidthNorm = 0.02f,
                    opacity = 0.9f,
                    brushType = BrushType.NEON
                )
            ),
            textLayers = listOf(
                TextLayer(
                    text = "Bolpik Pro",
                    xNorm = 0.4f,
                    yNorm = 0.6f,
                    fontStyle = TextFontStyle.MONO
                )
            ),
            stickerLayers = listOf(
                StickerLayer(kind = StickerKind.RAW_BADGE, xNorm = 0.7f, yNorm = 0.3f)
            ),
            frameConfig = FrameConfig(style = FrameStyle.POLAROID, thicknessNorm = 0.07f)
        )

        val afterSave = storage.saveProjectStateAndPreview(project.id, editState, bmp)
        val updated = afterSave.first { it.id == project.id }
        assertEquals(ProjectStatus.EDITING, updated.status)

        val restored = storage.loadEditState(project.id)
        assertEquals(1, restored.appliedCrops.size)
        assertEquals(90, restored.appliedCrops.first().transform.rotationQuarterTurns)
        assertTrue(restored.appliedCrops.first().transform.flipHorizontal)
        assertEquals(24f, restored.adjustments.exposure, 0.01f)
        assertEquals("jade_cine", restored.filterId)
        assertEquals(0.75f, restored.filterIntensity, 0.01f)
        assertEquals(1, restored.strokes.size)
        assertEquals(BrushType.NEON, restored.strokes.first().brushType)
        assertEquals("Bolpik Pro", restored.textLayers.first().text)
        assertEquals(StickerKind.RAW_BADGE, restored.stickerLayers.first().kind)
        assertEquals(FrameStyle.POLAROID, restored.frameConfig.style)

        val renamedList = storage.renameProject(project.id, "Retrato Verde")
        assertEquals("Retrato Verde", renamedList.first { it.id == project.id }.name)

        // Exporting updates status without clobbering edit_state.json
        val exportedList = storage.markProjectExported(project.id)
        assertEquals(ProjectStatus.EXPORTED, exportedList.first { it.id == project.id }.status)
        val restoredAfterExport = storage.loadEditState(project.id)
        assertEquals("jade_cine", restoredAfterExport.filterId)
        assertEquals(1, restoredAfterExport.textLayers.size)
        assertEquals(1, restoredAfterExport.stickerLayers.size)

        val afterDelete = storage.deleteProject(project.id)
        assertNull(afterDelete.firstOrNull { it.id == project.id })
        assertFalse(File(project.originalPath).exists())
    }

    @Test
    fun `computeUpdatedCropRect preserves locked aspect ratios on non-square images`() {
        val landscapeAspect = 4f / 3f
        val startSquare = CropRectNorm(0.125f, 0f, 0.875f, 1f) // physical 1:1 on 4:3
        val dragged = ImageProcessor.computeUpdatedCropRect(
            current = startSquare,
            handle = CropDragHandle.BOTTOM_RIGHT,
            dxNorm = -0.15f,
            dyNorm = -0.15f,
            lockedAspect = 1f,
            imgAspect = landscapeAspect
        )
        val physicalAspect = (dragged.width * landscapeAspect) / dragged.height
        assertEquals(1f, physicalAspect, 0.02f)

        val portraitAspect = 3f / 4f
        val startWide = CropRectNorm(0f, 0.25f, 1f, 0.671875f) // physical 16:9 on 3:4
        val draggedWide = ImageProcessor.computeUpdatedCropRect(
            current = startWide,
            handle = CropDragHandle.TOP_LEFT,
            dxNorm = 0.2f,
            dyNorm = 0.1f,
            lockedAspect = 16f / 9f,
            imgAspect = portraitAspect
        )
        val widePhysicalAspect = (draggedWide.width * portraitAspect) / draggedWide.height
        assertEquals(16f / 9f, widePhysicalAspect, 0.03f)
    }

    @Test
    fun `profile installer receiver is registered for baseline profile installation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(ProfileInstallReceiver.ACTION_INSTALL_PROFILE).setPackage(context.packageName)
        val receivers = context.packageManager.queryBroadcastReceivers(intent, 0)
        assertTrue(receivers.any { it.activityInfo.name == ProfileInstallReceiver::class.java.name })
    }

    @Test
    fun `viewModel skips heavy sample bitmaps on cold startup and loads lazily on demand`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = BolpikViewModel(app)

        // Cold startup should not pre-decode Presets or Collage bitmaps eagerly
        assertNull(vm.presetsState.value.previewBitmap)
        assertTrue(vm.collageState.value.slots.all { it.bitmap == null })

        // Wait briefly for IO startup project load to complete and signal TTFD readiness
        val deadline = System.currentTimeMillis() + 3000L
        while (!vm.isStartupReady.value && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(vm.isStartupReady.value)
    }

    @Test
    fun `curves LUT and HSL pixel pipeline modify pixels non-destructively`() {
        val identityLut = PixelEffectsEngine.buildCurveLut(listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f)))
        assertEquals(0, identityLut[0])
        assertEquals(128, identityLut[128])
        assertEquals(255, identityLut[255])

        val boostedLut = PixelEffectsEngine.buildCurveLut(
            listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.78f), CurvePoint(1f, 1f))
        )
        assertTrue(boostedLut[128] > 175)

        val redSample = createSolidBitmap(24, 24, Color.rgb(210, 40, 40))
        val out = PixelEffectsEngine.processPixelPipeline(
            source = redSample,
            curves = CurvesState(
                rgbPoints = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.65f), CurvePoint(1f, 1f))
            ),
            hsl = HslState(
                channels = mapOf(HslChannel.RED to HslAdjustment(hue = 60f, saturation = 20f, luminance = 15f))
            ),
            effects = EffectsState(),
            retouch = RetouchState(),
            selectiveMasks = emptyList(),
            bgMask = null,
            bgRemoval = BackgroundRemovalState()
        )
        // Original stays untouched while output is noticeably altered
        assertEquals(Color.rgb(210, 40, 40), redSample.getPixel(12, 12))
        val outPixel = out.getPixel(12, 12)
        assertNotEquals(Color.rgb(210, 40, 40), outPixel)
        assertTrue(Color.green(outPixel) > 80)
    }

    @Test
    fun `neutral white balance sampling and color matrix respond to color cast`() {
        val warmCastBitmap = createSolidBitmap(30, 30, Color.rgb(200, 175, 130))
        val (temp, tint) = PixelEffectsEngine.sampleNeutralWhiteBalance(warmCastBitmap, NormPoint(0.5f, 0.5f))
        // Warm amber sample should suggest cooling compensation (negative temp)
        assertTrue(temp < 0f)

        val wbMatrix = ImageProcessor.buildCombinedColorMatrixArray(
            adjustments = AdjustmentsState(),
            filterId = "original",
            filterIntensity = 1f,
            whiteBalance = WhiteBalanceState(temperature = temp, tint = tint)
        )
        assertTrue(wbMatrix[14] > wbMatrix[4]) // Blue channel lifted vs Red channel lowered to neutralize amber
    }

    @Test
    fun `selective mask alpha supports radial linear and invert modes`() {
        val radialMask = SelectiveMaskLayer(
            name = "Radial",
            type = MaskType.RADIAL,
            centerX = 0.5f,
            centerY = 0.5f,
            radiusX = 0.25f,
            radiusY = 0.25f,
            feather = 20f,
            intensity = 100f,
            exposure = 60f
        )
        val alpha = PixelEffectsEngine.buildSelectiveMaskAlpha(40, 40, radialMask)
        assertTrue(alpha[20 * 40 + 20] > 0.9f) // Center inside mask
        assertTrue(alpha[0] < 0.05f)          // Corner outside mask

        val invertedAlpha = PixelEffectsEngine.buildSelectiveMaskAlpha(40, 40, radialMask.copy(inverted = true))
        assertTrue(invertedAlpha[20 * 40 + 20] < 0.1f)
        assertTrue(invertedAlpha[0] > 0.9f)

        val base = createSolidBitmap(40, 40, Color.rgb(100, 100, 100))
        val maskedResult = PixelEffectsEngine.processPixelPipeline(
            source = base,
            curves = CurvesState(),
            hsl = HslState(),
            effects = EffectsState(),
            retouch = RetouchState(),
            selectiveMasks = listOf(radialMask),
            bgMask = null,
            bgRemoval = BackgroundRemovalState()
        )
        assertTrue(Color.red(maskedResult.getPixel(20, 20)) > Color.red(maskedResult.getPixel(0, 0)) + 20)
    }

    @Test
    fun `background removal mask applies alpha transparency and preserves it in final PNG composite`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = createSolidBitmap(20, 20, Color.rgb(40, 200, 120))
        val confBytes = ByteArray(20 * 20) { idx ->
            val x = idx % 20
            val y = idx / 20
            if (x in 6..13 && y in 6..13) 250.toByte() else 10.toByte()
        }
        val mask = SubjectConfidenceMask(width = 20, height = 20, confidenceBytes = confBytes)

        val cutout = BackgroundRemover.applyMaskToBitmap(
            source = source,
            mask = mask,
            threshold = 0.5f,
            feather = 0f
        )
        assertEquals(0, Color.alpha(cutout.getPixel(0, 0)))
        assertEquals(255, Color.alpha(cutout.getPixel(10, 10)))

        val composite = ImageProcessor.renderFinalComposite(
            context = context,
            source = source,
            adjustments = AdjustmentsState(),
            filterId = "original",
            filterIntensity = 1f,
            strokes = emptyList(),
            textLayers = emptyList(),
            stickerLayers = emptyList(),
            frameConfig = FrameConfig(),
            addWatermark = false,
            bgMask = mask,
            bgRemoval = BackgroundRemovalState(enabled = true, threshold = 0.5f, feather = 0f)
        )
        assertTrue(composite.hasAlpha())
        assertEquals(0, Color.alpha(composite.getPixel(1, 1)))
        assertEquals(255, Color.alpha(composite.getPixel(10, 10)))
    }

    @Test
    fun `projects storage persists advanced editing states and binary bg mask`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = ProjectsStorage(context)
        val bmp = createSolidBitmap(64, 64, Color.MAGENTA)
        val project = storage.createProject("Avanzado", storage.computeBitmapSignature(bmp), bmp)

        val mask = SubjectConfidenceMask(4, 4, ByteArray(16) { if (it in 5..10) 230.toByte() else 25.toByte() })
        storage.saveBgMask(project.id, mask)

        val state = ProjectEditState(
            whiteBalance = WhiteBalanceState(temperature = -25f, tint = 14f, neutralPoint = NormPoint(0.3f, 0.7f)),
            curves = CurvesState(
                rgbPoints = listOf(CurvePoint(0f, 0f), CurvePoint(0.4f, 0.55f), CurvePoint(1f, 1f)),
                shadows = 18f,
                highlights = -12f
            ),
            hsl = HslState(channels = mapOf(HslChannel.BLUE to HslAdjustment(hue = -15f, saturation = 30f, luminance = -8f))),
            effects = EffectsState(blur = 12f, grain = 22f, sharpness = 35f, lightLeakStyle = LightLeakStyle.EMERALD),
            retouch = RetouchState(skinSmooth = 40f, clarity = 25f),
            selectiveMasks = listOf(
                SelectiveMaskLayer(
                    name = "Pincel 1",
                    type = MaskType.BRUSH,
                    inverted = true,
                    brushStrokes = listOf(MaskBrushStroke(points = listOf(NormPoint(0.2f, 0.2f), NormPoint(0.6f, 0.6f))))
                )
            ),
            bgRemoval = BackgroundRemovalState(enabled = true, threshold = 0.6f, feather = 18f)
        )

        storage.saveProjectStateAndPreview(project.id, state, bmp)
        val restored = storage.loadEditState(project.id)
        val loadedMask = storage.loadBgMask(project.id)

        assertEquals(-25f, restored.whiteBalance.temperature, 0.01f)
        assertEquals(3, restored.curves.rgbPoints.size)
        assertEquals(30f, restored.hsl.get(HslChannel.BLUE).saturation, 0.01f)
        assertEquals(LightLeakStyle.EMERALD, restored.effects.lightLeakStyle)
        assertEquals(40f, restored.retouch.skinSmooth, 0.01f)
        assertEquals(1, restored.selectiveMasks.size)
        assertTrue(restored.selectiveMasks.first().inverted)
        assertTrue(restored.bgRemoval.enabled)
        assertNotNull(loadedMask)
        assertEquals(4, loadedMask?.width)
        assertEquals(230, loadedMask!!.confidenceBytes[5].toInt() and 0xFF)
    }

    @Test
    fun `object inpainter reconstructs background non-destructively and honors eraser strokes`() {
        // 120x120 teal background with a bright red square object in the center
        val w = 120
        val h = 120
        val bgColor = Color.rgb(40, 175, 130)
        val objColor = Color.rgb(240, 30, 30)
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 46..74 && y in 46..74) objColor else bgColor
        }
        val source = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)

        val removeCenterOp = ObjectRemovalOperation(
            strokes = listOf(
                ObjectMaskStroke(
                    points = listOf(NormPoint(0.42f, 0.50f), NormPoint(0.58f, 0.50f)),
                    sizeNorm = 0.28f,
                    isEraser = false
                )
            )
        )

        val inpainted = ObjectInpainter.inpaintBitmap(source, listOf(removeCenterOp))
        assertEquals(w, inpainted.width)
        assertEquals(h, inpainted.height)
        // Original bitmap must remain completely untouched (non-destructive)
        assertEquals(objColor, source.getPixel(60, 60))

        // Center pixel should now match the teal background rather than the red object
        val filledCenter = inpainted.getPixel(60, 60)
        assertTrue(Color.green(filledCenter) > 130)
        assertTrue(Color.red(filledCenter) < 90)

        // When an eraser stroke covers the center, that region must not be inpainted
        val erasedCenterOp = ObjectRemovalOperation(
            strokes = listOf(
                ObjectMaskStroke(
                    points = listOf(NormPoint(0.42f, 0.50f), NormPoint(0.58f, 0.50f)),
                    sizeNorm = 0.28f,
                    isEraser = false
                ),
                ObjectMaskStroke(
                    points = listOf(NormPoint(0.40f, 0.50f), NormPoint(0.60f, 0.50f)),
                    sizeNorm = 0.34f,
                    isEraser = true
                )
            )
        )
        val erasedResult = ObjectInpainter.inpaintBitmap(source, listOf(erasedCenterOp))
        assertEquals(objColor, erasedResult.getPixel(60, 60))
    }

    @Test
    fun `projects storage persists object removals and pipeline integrates them`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = ProjectsStorage(context)
        val bmp = createSolidBitmap(80, 80, Color.rgb(30, 120, 200))
        val project = storage.createProject("InpaintTest", storage.computeBitmapSignature(bmp), bmp)

        val op = ObjectRemovalOperation(
            strokes = listOf(
                ObjectMaskStroke(
                    points = listOf(NormPoint(0.3f, 0.4f), NormPoint(0.7f, 0.6f)),
                    sizeNorm = 0.08f,
                    isEraser = false
                )
            ),
            feather = 30f,
            cropStepIndex = 0
        )
        val editState = ProjectEditState(objectRemovals = listOf(op))
        assertTrue(editState.hasEdits)

        storage.saveProjectStateAndPreview(project.id, editState, bmp)
        val restored = storage.loadEditState(project.id)
        assertEquals(1, restored.objectRemovals.size)
        assertEquals(0.08f, restored.objectRemovals.first().strokes.first().sizeNorm, 0.001f)
        assertEquals(2, restored.objectRemovals.first().strokes.first().points.size)
    }

    @Test
    fun `viewModel supports object mask brush size, eraser, undo and redo`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = BolpikViewModel(app)

        vm.setObjectRemovalMode(true)
        assertTrue(vm.editorState.value.isObjectRemovalMode)

        vm.setObjectBrushSizeNorm(0.09f)
        assertEquals(0.09f, vm.editorState.value.objectBrushSizeNorm, 0.001f)

        vm.addObjectMaskStroke(listOf(NormPoint(0.3f, 0.3f), NormPoint(0.5f, 0.5f)))
        assertEquals(1, vm.editorState.value.pendingObjectMaskStrokes.size)
        assertFalse(vm.editorState.value.pendingObjectMaskStrokes.first().isEraser)

        vm.setObjectBrushErasing(true)
        vm.addObjectMaskStroke(listOf(NormPoint(0.4f, 0.4f), NormPoint(0.45f, 0.45f)))
        assertEquals(2, vm.editorState.value.pendingObjectMaskStrokes.size)
        assertTrue(vm.editorState.value.pendingObjectMaskStrokes.last().isEraser)

        // Undo removes the eraser stroke; Redo brings it back
        vm.undo()
        assertEquals(1, vm.editorState.value.pendingObjectMaskStrokes.size)
        vm.redo()
        assertEquals(2, vm.editorState.value.pendingObjectMaskStrokes.size)
    }

    @Test
    fun `neutral eyedropper assigns and overwrites temperature and tint sliders and reset zeros active param`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val storage = ProjectsStorage(app)
        val warmBmp = createSolidBitmap(40, 40, Color.rgb(210, 175, 130))
        val project = storage.createProject("WarmTest", storage.computeBitmapSignature(warmBmp), warmBmp)

        val vm = BolpikViewModel(app)
        vm.openProjectInEditor(project)
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.editorState.value.workingBitmap == null && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Toggling neutral picker flips sampling flag
        vm.toggleNeutralPicker()
        assertTrue(vm.editorState.value.isSamplingNeutral)

        // Picking neutral computes temp/tint directly into whiteBalance and switches chip to TEMPERATURE
        vm.pickNeutralAt(NormPoint(0.5f, 0.5f))
        val pickDeadline = System.currentTimeMillis() + 3000L
        while (vm.editorState.value.isSamplingNeutral && System.currentTimeMillis() < pickDeadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val afterFirstPick = vm.editorState.value
        assertFalse(afterFirstPick.isSamplingNeutral)
        assertEquals(AdjustmentParam.TEMPERATURE, afterFirstPick.selectedAdjParam)
        assertTrue(afterFirstPick.whiteBalance.temperature < 0f)

        // Manual slider adjustment refines the exact same state
        vm.updateAdjustmentValue(AdjustmentParam.TEMPERATURE, -35f)
        vm.updateAdjustmentValue(AdjustmentParam.TINT, 18f)
        assertEquals(-35f, vm.editorState.value.whiteBalance.temperature, 0.01f)
        assertEquals(18f, vm.editorState.value.whiteBalance.tint, 0.01f)

        // Resetting active param (TEMPERATURE) sets ONLY temperature to 0 while keeping tint
        vm.selectAdjustmentParam(AdjustmentParam.TEMPERATURE)
        vm.resetCurrentAdjustmentParam()
        assertEquals(0f, vm.editorState.value.whiteBalance.temperature, 0.01f)
        assertEquals(18f, vm.editorState.value.whiteBalance.tint, 0.01f)

        // Picking neutral again overwrites both values cleanly
        vm.toggleNeutralPicker()
        vm.pickNeutralAt(NormPoint(0.25f, 0.25f))
        val secondDeadline = System.currentTimeMillis() + 3000L
        while (vm.editorState.value.isSamplingNeutral && System.currentTimeMillis() < secondDeadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(vm.editorState.value.whiteBalance.temperature < 0f)

        // Resetting all adjustments clears exposure, contrast, temperature, tint, and neutralPoint together
        vm.updateAdjustmentValue(AdjustmentParam.EXPOSURE, 42f)
        vm.updateAdjustmentValue(AdjustmentParam.CONTRAST, -25f)
        vm.resetAllAdjustments()
        val afterResetAll = vm.editorState.value
        assertFalse(afterResetAll.adjustments.hasChanges)
        assertFalse(afterResetAll.whiteBalance.hasChanges)
        assertFalse(afterResetAll.isSamplingNeutral)
        assertEquals(0f, afterResetAll.adjustments.exposure, 0.01f)
        assertEquals(0f, afterResetAll.adjustments.contrast, 0.01f)
        assertEquals(0f, afterResetAll.whiteBalance.temperature, 0.01f)
        assertEquals(0f, afterResetAll.whiteBalance.tint, 0.01f)
        assertNull(afterResetAll.whiteBalance.neutralPoint)
    }

    @Test
    fun `editor session restores active project after ViewModel recreation and clears on exit`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val storage = ProjectsStorage(app)
        val bmp = createSolidBitmap(60, 45, Color.rgb(30, 180, 120))
        val project = storage.createProject("ResumeTest", storage.computeBitmapSignature(bmp), bmp)

        val vm1 = BolpikViewModel(app)
        assertTrue(vm1.darkroomMode.value)
        vm1.openProjectInEditor(project)
        val openDeadline = System.currentTimeMillis() + 3000L
        while (vm1.editorState.value.workingBitmap == null && System.currentTimeMillis() < openDeadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(vm1.editorState.value.workingBitmap)

        vm1.selectAdjustmentParam(AdjustmentParam.CONTRAST)
        vm1.updateAdjustmentValue(AdjustmentParam.CONTRAST, 30f)
        vm1.flushAutoSaveNow()
        Thread.sleep(150)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Simulate Activity/process recreation with a brand-new BolpikViewModel instance
        val vm2 = BolpikViewModel(app)
        assertNull(vm2.editorState.value.workingBitmap)
        vm2.restoreActiveEditorIfNeeded()
        val restoreDeadline = System.currentTimeMillis() + 3000L
        while (vm2.editorState.value.workingBitmap == null && System.currentTimeMillis() < restoreDeadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertNotNull(vm2.editorState.value.workingBitmap)
        assertFalse(vm2.editorState.value.workingBitmap!!.isRecycled)
        assertEquals(project.id, vm2.editorState.value.activeProjectId)
        assertEquals(30f, vm2.editorState.value.adjustments.contrast, 0.01f)

        // Exiting the editor clears the saved session so a future ViewModel won't auto-reopen it
        vm2.exitEditor()
        val vm3 = BolpikViewModel(app)
        var failedCalled = false
        vm3.restoreActiveEditorIfNeeded(onRestoreFailed = { failedCalled = true })
        assertTrue(failedCalled)
        assertNull(vm3.editorState.value.workingBitmap)
    }
}


