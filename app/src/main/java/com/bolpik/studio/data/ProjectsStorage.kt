package com.bolpik.studio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.bolpik.studio.engine.ImageProcessor
import com.bolpik.studio.engine.SubjectConfidenceMask
import com.bolpik.studio.model.AdjustmentsState
import com.bolpik.studio.model.AppliedCropStep
import com.bolpik.studio.model.BackgroundRemovalState
import com.bolpik.studio.model.BolpikProject
import com.bolpik.studio.model.BrushType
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

class ProjectsStorage(private val context: Context) {

    private val rootDir: File
        get() = File(context.filesDir, "bolpik_projects").apply { mkdirs() }

    private val indexFile: File
        get() = File(rootDir, "projects_index.json")

    fun loadProjects(): List<BolpikProject> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    val origFile = File(projectDir(id), "original.jpg")
                    if (!origFile.exists()) continue
                    val pngPreview = File(projectDir(id), "preview.png")
                    val jpgPreview = File(projectDir(id), "preview.jpg")
                    val resolvedPreview = if (pngPreview.exists()) pngPreview else jpgPreview
                    val statusName = obj.optString("status", ProjectStatus.IMPORTED.name)
                    val status = ProjectStatus.entries.firstOrNull { it.name == statusName }
                        ?: ProjectStatus.IMPORTED
                    add(
                        BolpikProject(
                            id = id,
                            name = obj.optString("name", "Proyecto"),
                            sourceHash = obj.optString("sourceHash", id),
                            originalPath = origFile.absolutePath,
                            previewPath = resolvedPreview.absolutePath,
                            width = obj.optInt("width", 0),
                            height = obj.optInt("height", 0),
                            status = status,
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis()),
                            editCount = obj.optInt("editCount", 0)
                        )
                    )
                }
            }.sortedByDescending { it.updatedAtMillis }
        }.getOrDefault(emptyList())
    }

    fun findBySourceHash(sourceHash: String): BolpikProject? =
        loadProjects().firstOrNull { it.sourceHash == sourceHash }

    fun computeBitmapSignature(bitmap: Bitmap): String {
        val thumb = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
        val pixels = IntArray(32 * 32)
        thumb.getPixels(pixels, 0, 32, 0, 0, 32, 32)
        if (thumb !== bitmap) thumb.recycle()
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = java.nio.ByteBuffer.allocate(pixels.size * 4)
        buffer.asIntBuffer().put(pixels)
        md.update(buffer.array())
        val digest = md.digest()
        return "${bitmap.width}x${bitmap.height}_" + digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun createProject(
        name: String,
        sourceHash: String,
        originalBitmap: Bitmap
    ): BolpikProject {
        val id = java.util.UUID.randomUUID().toString()
        val dir = projectDir(id).apply { mkdirs() }
        val origFile = File(dir, "original.jpg")
        val previewFile = File(dir, "preview.jpg")

        FileOutputStream(origFile).use { out ->
            originalBitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
        }
        val previewBmp = ImageProcessor.scaleDownIfNeeded(originalBitmap, 480)
        FileOutputStream(previewFile).use { out ->
            previewBmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
        }
        if (previewBmp !== originalBitmap) {
            previewBmp.recycle()
        }

        val now = System.currentTimeMillis()
        val project = BolpikProject(
            id = id,
            name = name,
            sourceHash = sourceHash,
            originalPath = origFile.absolutePath,
            previewPath = previewFile.absolutePath,
            width = originalBitmap.width,
            height = originalBitmap.height,
            status = ProjectStatus.IMPORTED,
            createdAtMillis = now,
            updatedAtMillis = now,
            editCount = 0
        )

        saveEditState(id, ProjectEditState())
        val updated = listOf(project) + loadProjects().filterNot { it.id == id }
        writeProjectsIndex(updated)
        return project
    }

    fun saveProjectStateAndPreview(
        projectId: String,
        editState: ProjectEditState,
        renderedPreviewBitmap: Bitmap,
        markExported: Boolean = false
    ): List<BolpikProject> {
        val dir = projectDir(projectId)
        if (!dir.exists()) dir.mkdirs()

        saveEditState(projectId, editState)

        val usePng = editState.bgRemoval.enabled
        val previewFile = File(dir, if (usePng) "preview.png" else "preview.jpg")
        val stalePreview = File(dir, if (usePng) "preview.jpg" else "preview.png")
        val thumb = ImageProcessor.scaleDownIfNeeded(renderedPreviewBitmap, 480)
        val tmpPreview = File(dir, if (usePng) "preview.tmp.png" else "preview.tmp.jpg")
        FileOutputStream(tmpPreview).use { out ->
            thumb.compress(
                if (usePng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                if (usePng) 100 else 85,
                out
            )
        }
        if (thumb !== renderedPreviewBitmap) {
            thumb.recycle()
        }
        tmpPreview.renameTo(previewFile)
        if (stalePreview.exists()) stalePreview.delete()

        val editCount = countEdits(editState)
        val current = loadProjects()
        val updated = current.map { p ->
            if (p.id == projectId) {
                val nextStatus = when {
                    markExported -> ProjectStatus.EXPORTED
                    p.status == ProjectStatus.EXPORTED && !editState.hasEdits -> ProjectStatus.IMPORTED
                    editState.hasEdits -> ProjectStatus.EDITING
                    else -> ProjectStatus.IMPORTED
                }
                p.copy(
                    status = nextStatus,
                    updatedAtMillis = System.currentTimeMillis(),
                    editCount = editCount,
                    previewPath = previewFile.absolutePath
                )
            } else p
        }.sortedByDescending { it.updatedAtMillis }

        writeProjectsIndex(updated)
        return updated
    }

    fun markProjectExported(projectId: String): List<BolpikProject> {
        val current = loadProjects()
        val updated = current.map { p ->
            if (p.id == projectId) {
                p.copy(
                    status = ProjectStatus.EXPORTED,
                    updatedAtMillis = System.currentTimeMillis()
                )
            } else p
        }.sortedByDescending { it.updatedAtMillis }
        writeProjectsIndex(updated)
        return updated
    }

    fun renameProject(projectId: String, newName: String): List<BolpikProject> {
        val clean = newName.trim()
        if (clean.isEmpty()) return loadProjects()
        val updated = loadProjects().map { p ->
            if (p.id == projectId) p.copy(name = clean, updatedAtMillis = System.currentTimeMillis())
            else p
        }.sortedByDescending { it.updatedAtMillis }
        writeProjectsIndex(updated)
        return updated
    }

    fun deleteProject(projectId: String): List<BolpikProject> {
        val updated = loadProjects().filterNot { it.id == projectId }
        writeProjectsIndex(updated)
        projectDir(projectId).deleteRecursively()
        return updated
    }

    fun loadOriginalBitmap(project: BolpikProject): Bitmap? {
        val file = File(project.originalPath)
        if (!file.exists()) return null
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        )
    }

    fun loadEditState(projectId: String): ProjectEditState {
        val file = File(projectDir(projectId), "edit_state.json")
        if (!file.exists()) return ProjectEditState()
        return runCatching {
            val root = JSONObject(file.readText())
            decodeEditState(root)
        }.getOrDefault(ProjectEditState())
    }

    private fun saveEditState(projectId: String, state: ProjectEditState) {
        val dir = projectDir(projectId).apply { mkdirs() }
        val target = File(dir, "edit_state.json")
        val tmp = File(dir, "edit_state.tmp.json")
        tmp.writeText(encodeEditState(state).toString())
        tmp.renameTo(target)
    }

    private fun writeProjectsIndex(projects: List<BolpikProject>) {
        val arr = JSONArray()
        projects.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("sourceHash", p.sourceHash)
                    put("width", p.width)
                    put("height", p.height)
                    put("status", p.status.name)
                    put("createdAtMillis", p.createdAtMillis)
                    put("updatedAtMillis", p.updatedAtMillis)
                    put("editCount", p.editCount)
                }
            )
        }
        val tmp = File(rootDir, "projects_index.tmp.json")
        tmp.writeText(arr.toString())
        tmp.renameTo(indexFile)
    }

    private fun projectDir(projectId: String): File = File(rootDir, projectId)

    fun saveBgMask(projectId: String, mask: SubjectConfidenceMask) {
        val dir = projectDir(projectId).apply { mkdirs() }
        val target = File(dir, "bg_mask.bin")
        val tmp = File(dir, "bg_mask.tmp.bin")
        DataOutputStream(FileOutputStream(tmp).buffered()).use { dos ->
            dos.writeInt(mask.width)
            dos.writeInt(mask.height)
            dos.writeInt(mask.confidenceBytes.size)
            dos.write(mask.confidenceBytes)
        }
        tmp.renameTo(target)
    }

    fun loadBgMask(projectId: String): SubjectConfidenceMask? {
        val file = File(projectDir(projectId), "bg_mask.bin")
        if (!file.exists()) return null
        return runCatching {
            DataInputStream(FileInputStream(file).buffered()).use { dis ->
                val w = dis.readInt()
                val h = dis.readInt()
                val size = dis.readInt()
                if (w <= 0 || h <= 0 || size != w * h) return null
                val bytes = ByteArray(size)
                dis.readFully(bytes)
                SubjectConfidenceMask(width = w, height = h, confidenceBytes = bytes)
            }
        }.getOrNull()
    }

    fun deleteBgMask(projectId: String) {
        val file = File(projectDir(projectId), "bg_mask.bin")
        if (file.exists()) file.delete()
    }

    private fun countEdits(state: ProjectEditState): Int {
        var count = state.adjustments.modifiedCount()
        if (state.whiteBalance.hasChanges) count++
        if (state.curves.hasChanges) count++
        count += state.hsl.channels.count { it.value.hasChanges }
        if (state.effects.hasChanges) count++
        if (state.retouch.hasChanges) count++
        count += state.selectiveMasks.count { it.hasLocalAdjustments }
        if (state.bgRemoval.enabled) count++
        count += state.objectRemovals.size
        if (state.filterId != "original") count++
        count += state.appliedCrops.size
        count += state.strokes.size
        count += state.textLayers.size
        count += state.stickerLayers.size
        if (state.frameConfig.style != FrameStyle.NONE) count++
        return count
    }

    private fun encodeEditState(state: ProjectEditState): JSONObject {
        val adjObj = JSONObject().apply {
            put("brightness", state.adjustments.brightness.toDouble())
            put("contrast", state.adjustments.contrast.toDouble())
            put("saturation", state.adjustments.saturation.toDouble())
            put("warmth", state.adjustments.warmth.toDouble())
            put("tint", state.adjustments.tint.toDouble())
            put("exposure", state.adjustments.exposure.toDouble())
            put("fade", state.adjustments.fade.toDouble())
            put("vignette", state.adjustments.vignette.toDouble())
        }

        val cropsArr = JSONArray()
        state.appliedCrops.forEach { step ->
            cropsArr.put(
                JSONObject().apply {
                    put("left", step.cropRect.left.toDouble())
                    put("top", step.cropRect.top.toDouble())
                    put("right", step.cropRect.right.toDouble())
                    put("bottom", step.cropRect.bottom.toDouble())
                    put("rotationQuarterTurns", step.transform.rotationQuarterTurns)
                    put("straightenDegrees", step.transform.straightenDegrees.toDouble())
                    put("flipHorizontal", step.transform.flipHorizontal)
                    put("flipVertical", step.transform.flipVertical)
                }
            )
        }

        val strokesArr = JSONArray()
        state.strokes.forEach { s ->
            val ptsArr = JSONArray()
            s.points.forEach { pt ->
                ptsArr.put(
                    JSONObject().apply {
                        put("x", pt.x.toDouble())
                        put("y", pt.y.toDouble())
                    }
                )
            }
            strokesArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("colorArgb", s.colorArgb)
                    put("strokeWidthNorm", s.strokeWidthNorm.toDouble())
                    put("opacity", s.opacity.toDouble())
                    put("brushType", s.brushType.name)
                    put("points", ptsArr)
                }
            )
        }

        val textsArr = JSONArray()
        state.textLayers.forEach { t ->
            textsArr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("text", t.text)
                    put("xNorm", t.xNorm.toDouble())
                    put("yNorm", t.yNorm.toDouble())
                    put("scale", t.scale.toDouble())
                    put("rotationDeg", t.rotationDeg.toDouble())
                    put("colorArgb", t.colorArgb)
                    if (t.backgroundArgb != null) put("backgroundArgb", t.backgroundArgb)
                    put("fontStyle", t.fontStyle.name)
                    put("hasShadow", t.hasShadow)
                }
            )
        }

        val stickersArr = JSONArray()
        state.stickerLayers.forEach { st ->
            stickersArr.put(
                JSONObject().apply {
                    put("id", st.id)
                    put("kind", st.kind.name)
                    put("xNorm", st.xNorm.toDouble())
                    put("yNorm", st.yNorm.toDouble())
                    put("scale", st.scale.toDouble())
                    put("rotationDeg", st.rotationDeg.toDouble())
                    put("colorArgb", st.colorArgb)
                }
            )
        }

        val frameObj = JSONObject().apply {
            put("style", state.frameConfig.style.name)
            put("thicknessNorm", state.frameConfig.thicknessNorm.toDouble())
            put("colorArgb", state.frameConfig.colorArgb)
        }

        val wbObj = JSONObject().apply {
            put("temperature", state.whiteBalance.temperature.toDouble())
            put("tint", state.whiteBalance.tint.toDouble())
            state.whiteBalance.neutralPoint?.let { np ->
                put("neutralX", np.x.toDouble())
                put("neutralY", np.y.toDouble())
            }
        }

        val curvesObj = JSONObject().apply {
            put("rgb", encodeCurvePoints(state.curves.rgbPoints))
            put("red", encodeCurvePoints(state.curves.redPoints))
            put("green", encodeCurvePoints(state.curves.greenPoints))
            put("blue", encodeCurvePoints(state.curves.bluePoints))
            put("shadows", state.curves.shadows.toDouble())
            put("midtones", state.curves.midtones.toDouble())
            put("highlights", state.curves.highlights.toDouble())
        }

        val hslObj = JSONObject().apply {
            state.hsl.channels.forEach { (ch, adj) ->
                if (adj.hasChanges) {
                    put(
                        ch.name,
                        JSONObject().apply {
                            put("hue", adj.hue.toDouble())
                            put("saturation", adj.saturation.toDouble())
                            put("luminance", adj.luminance.toDouble())
                        }
                    )
                }
            }
        }

        val effectsObj = JSONObject().apply {
            put("blur", state.effects.blur.toDouble())
            put("vignette", state.effects.vignette.toDouble())
            put("grain", state.effects.grain.toDouble())
            put("sharpness", state.effects.sharpness.toDouble())
            put("lightLeakStyle", state.effects.lightLeakStyle.name)
            put("lightLeakIntensity", state.effects.lightLeakIntensity.toDouble())
        }

        val retouchObj = JSONObject().apply {
            put("skinSmooth", state.retouch.skinSmooth.toDouble())
            put("clarity", state.retouch.clarity.toDouble())
            put("shadowLift", state.retouch.shadowLift.toDouble())
            put("highlightRecover", state.retouch.highlightRecover.toDouble())
        }

        val masksArr = JSONArray()
        state.selectiveMasks.forEach { m ->
            val bsArr = JSONArray()
            m.brushStrokes.forEach { bs ->
                val ptsArr = JSONArray()
                bs.points.forEach { pt ->
                    ptsArr.put(JSONObject().apply {
                        put("x", pt.x.toDouble())
                        put("y", pt.y.toDouble())
                    })
                }
                bsArr.put(JSONObject().apply {
                    put("id", bs.id)
                    put("sizeNorm", bs.sizeNorm.toDouble())
                    put("isEraser", bs.isEraser)
                    put("points", ptsArr)
                })
            }
            masksArr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("name", m.name)
                    put("type", m.type.name)
                    put("centerX", m.centerX.toDouble())
                    put("centerY", m.centerY.toDouble())
                    put("radiusX", m.radiusX.toDouble())
                    put("radiusY", m.radiusY.toDouble())
                    put("endX", m.endX.toDouble())
                    put("endY", m.endY.toDouble())
                    put("brushStrokes", bsArr)
                    put("brushSizeNorm", m.brushSizeNorm.toDouble())
                    put("inverted", m.inverted)
                    put("intensity", m.intensity.toDouble())
                    put("feather", m.feather.toDouble())
                    put("exposure", m.exposure.toDouble())
                    put("contrast", m.contrast.toDouble())
                    put("saturation", m.saturation.toDouble())
                    put("temperature", m.temperature.toDouble())
                    put("sharpness", m.sharpness.toDouble())
                    put("enabled", m.enabled)
                }
            )
        }

        val bgObj = JSONObject().apply {
            put("enabled", state.bgRemoval.enabled)
            put("threshold", state.bgRemoval.threshold.toDouble())
            put("feather", state.bgRemoval.feather.toDouble())
        }

        val objRemovalsArr = JSONArray()
        state.objectRemovals.forEach { op ->
            val stArr = JSONArray()
            op.strokes.forEach { st ->
                val ptsArr = JSONArray()
                st.points.forEach { pt ->
                    ptsArr.put(JSONObject().apply {
                        put("x", pt.x.toDouble())
                        put("y", pt.y.toDouble())
                    })
                }
                stArr.put(JSONObject().apply {
                    put("id", st.id)
                    put("sizeNorm", st.sizeNorm.toDouble())
                    put("isEraser", st.isEraser)
                    put("points", ptsArr)
                })
            }
            objRemovalsArr.put(
                JSONObject().apply {
                    put("id", op.id)
                    put("feather", op.feather.toDouble())
                    put("cropStepIndex", op.cropStepIndex)
                    put("strokes", stArr)
                }
            )
        }

        return JSONObject().apply {
            put("adjustments", adjObj)
            put("whiteBalance", wbObj)
            put("curves", curvesObj)
            put("hsl", hslObj)
            put("effects", effectsObj)
            put("retouch", retouchObj)
            put("selectiveMasks", masksArr)
            put("bgRemoval", bgObj)
            put("objectRemovals", objRemovalsArr)
            put("appliedCrops", cropsArr)
            put("filterId", state.filterId)
            put("filterIntensity", state.filterIntensity.toDouble())
            put("strokes", strokesArr)
            put("textLayers", textsArr)
            put("stickerLayers", stickersArr)
            put("frameConfig", frameObj)
        }
    }

    private fun encodeCurvePoints(points: List<CurvePoint>): JSONArray = JSONArray().apply {
        points.forEach { pt ->
            put(JSONObject().apply {
                put("x", pt.x.toDouble())
                put("y", pt.y.toDouble())
            })
        }
    }

    private fun decodeCurvePoints(arr: JSONArray?): List<CurvePoint> {
        if (arr == null || arr.length() < 2) {
            return listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(CurvePoint(obj.optDouble("x", 0.0).toFloat(), obj.optDouble("y", 0.0).toFloat()))
            }
        }
    }

    private fun decodeEditState(root: JSONObject): ProjectEditState {
        val adjObj = root.optJSONObject("adjustments")
        val adjustments = if (adjObj != null) {
            AdjustmentsState(
                brightness = adjObj.optDouble("brightness", 0.0).toFloat(),
                contrast = adjObj.optDouble("contrast", 0.0).toFloat(),
                saturation = adjObj.optDouble("saturation", 0.0).toFloat(),
                warmth = adjObj.optDouble("warmth", 0.0).toFloat(),
                tint = adjObj.optDouble("tint", 0.0).toFloat(),
                exposure = adjObj.optDouble("exposure", 0.0).toFloat(),
                fade = adjObj.optDouble("fade", 0.0).toFloat(),
                vignette = adjObj.optDouble("vignette", 0.0).toFloat()
            )
        } else AdjustmentsState()

        val cropsArr = root.optJSONArray("appliedCrops") ?: JSONArray()
        val appliedCrops = buildList {
            for (i in 0 until cropsArr.length()) {
                val c = cropsArr.getJSONObject(i)
                add(
                    AppliedCropStep(
                        cropRect = CropRectNorm(
                            left = c.optDouble("left", 0.0).toFloat(),
                            top = c.optDouble("top", 0.0).toFloat(),
                            right = c.optDouble("right", 1.0).toFloat(),
                            bottom = c.optDouble("bottom", 1.0).toFloat()
                        ),
                        transform = TransformState(
                            rotationQuarterTurns = c.optInt("rotationQuarterTurns", 0),
                            straightenDegrees = c.optDouble("straightenDegrees", 0.0).toFloat(),
                            flipHorizontal = c.optBoolean("flipHorizontal", false),
                            flipVertical = c.optBoolean("flipVertical", false)
                        )
                    )
                )
            }
        }

        val strokesArr = root.optJSONArray("strokes") ?: JSONArray()
        val strokes = buildList {
            for (i in 0 until strokesArr.length()) {
                val s = strokesArr.getJSONObject(i)
                val ptsArr = s.optJSONArray("points") ?: JSONArray()
                val pts = buildList {
                    for (j in 0 until ptsArr.length()) {
                        val pt = ptsArr.getJSONObject(j)
                        add(NormPoint(pt.optDouble("x", 0.0).toFloat(), pt.optDouble("y", 0.0).toFloat()))
                    }
                }
                val brushName = s.optString("brushType", BrushType.NORMAL.name)
                val brush = BrushType.entries.firstOrNull { it.name == brushName } ?: BrushType.NORMAL
                add(
                    DrawStroke(
                        id = s.optString("id", java.util.UUID.randomUUID().toString()),
                        points = pts,
                        colorArgb = s.optLong("colorArgb", 0xFF10E88A),
                        strokeWidthNorm = s.optDouble("strokeWidthNorm", 0.018).toFloat(),
                        opacity = s.optDouble("opacity", 1.0).toFloat(),
                        brushType = brush
                    )
                )
            }
        }

        val textsArr = root.optJSONArray("textLayers") ?: JSONArray()
        val textLayers = buildList {
            for (i in 0 until textsArr.length()) {
                val t = textsArr.getJSONObject(i)
                val fontName = t.optString("fontStyle", TextFontStyle.GROTESK.name)
                val font = TextFontStyle.entries.firstOrNull { it.name == fontName } ?: TextFontStyle.GROTESK
                add(
                    TextLayer(
                        id = t.optString("id", java.util.UUID.randomUUID().toString()),
                        text = t.optString("text", ""),
                        xNorm = t.optDouble("xNorm", 0.5).toFloat(),
                        yNorm = t.optDouble("yNorm", 0.5).toFloat(),
                        scale = t.optDouble("scale", 1.0).toFloat(),
                        rotationDeg = t.optDouble("rotationDeg", 0.0).toFloat(),
                        colorArgb = t.optLong("colorArgb", 0xFFFFFFFF),
                        backgroundArgb = if (t.has("backgroundArgb")) t.getLong("backgroundArgb") else null,
                        fontStyle = font,
                        hasShadow = t.optBoolean("hasShadow", true)
                    )
                )
            }
        }

        val stickersArr = root.optJSONArray("stickerLayers") ?: JSONArray()
        val stickerLayers = buildList {
            for (i in 0 until stickersArr.length()) {
                val st = stickersArr.getJSONObject(i)
                val kindName = st.optString("kind", StickerKind.BOLPIK_TAG.name)
                val kind = StickerKind.entries.firstOrNull { it.name == kindName } ?: StickerKind.BOLPIK_TAG
                add(
                    StickerLayer(
                        id = st.optString("id", java.util.UUID.randomUUID().toString()),
                        kind = kind,
                        xNorm = st.optDouble("xNorm", 0.5).toFloat(),
                        yNorm = st.optDouble("yNorm", 0.5).toFloat(),
                        scale = st.optDouble("scale", 1.0).toFloat(),
                        rotationDeg = st.optDouble("rotationDeg", 0.0).toFloat(),
                        colorArgb = st.optLong("colorArgb", 0xFF10E88A)
                    )
                )
            }
        }

        val frameObj = root.optJSONObject("frameConfig")
        val frameConfig = if (frameObj != null) {
            val styleName = frameObj.optString("style", FrameStyle.NONE.name)
            val style = FrameStyle.entries.firstOrNull { it.name == styleName } ?: FrameStyle.NONE
            FrameConfig(
                style = style,
                thicknessNorm = frameObj.optDouble("thicknessNorm", 0.05).toFloat(),
                colorArgb = frameObj.optLong("colorArgb", 0xFFF2F7F4)
            )
        } else FrameConfig()

        val wbObj = root.optJSONObject("whiteBalance")
        val whiteBalance = if (wbObj != null) {
            val np = if (wbObj.has("neutralX") && wbObj.has("neutralY")) {
                NormPoint(wbObj.getDouble("neutralX").toFloat(), wbObj.getDouble("neutralY").toFloat())
            } else null
            WhiteBalanceState(
                temperature = wbObj.optDouble("temperature", 0.0).toFloat(),
                tint = wbObj.optDouble("tint", 0.0).toFloat(),
                neutralPoint = np
            )
        } else WhiteBalanceState()

        val curvesObj = root.optJSONObject("curves")
        val curves = if (curvesObj != null) {
            CurvesState(
                rgbPoints = decodeCurvePoints(curvesObj.optJSONArray("rgb")),
                redPoints = decodeCurvePoints(curvesObj.optJSONArray("red")),
                greenPoints = decodeCurvePoints(curvesObj.optJSONArray("green")),
                bluePoints = decodeCurvePoints(curvesObj.optJSONArray("blue")),
                shadows = curvesObj.optDouble("shadows", 0.0).toFloat(),
                midtones = curvesObj.optDouble("midtones", 0.0).toFloat(),
                highlights = curvesObj.optDouble("highlights", 0.0).toFloat()
            )
        } else CurvesState()

        val hslObj = root.optJSONObject("hsl")
        val hsl = if (hslObj != null) {
            val map = buildMap {
                HslChannel.entries.forEach { ch ->
                    hslObj.optJSONObject(ch.name)?.let { chObj ->
                        put(
                            ch,
                            HslAdjustment(
                                hue = chObj.optDouble("hue", 0.0).toFloat(),
                                saturation = chObj.optDouble("saturation", 0.0).toFloat(),
                                luminance = chObj.optDouble("luminance", 0.0).toFloat()
                            )
                        )
                    }
                }
            }
            HslState(channels = map)
        } else HslState()

        val effectsObj = root.optJSONObject("effects")
        val effects = if (effectsObj != null) {
            val leakName = effectsObj.optString("lightLeakStyle", LightLeakStyle.NONE.name)
            val leakStyle = LightLeakStyle.entries.firstOrNull { it.name == leakName } ?: LightLeakStyle.NONE
            EffectsState(
                blur = effectsObj.optDouble("blur", 0.0).toFloat(),
                vignette = effectsObj.optDouble("vignette", 0.0).toFloat(),
                grain = effectsObj.optDouble("grain", 0.0).toFloat(),
                sharpness = effectsObj.optDouble("sharpness", 0.0).toFloat(),
                lightLeakStyle = leakStyle,
                lightLeakIntensity = effectsObj.optDouble("lightLeakIntensity", 55.0).toFloat()
            )
        } else EffectsState()

        val retouchObj = root.optJSONObject("retouch")
        val retouch = if (retouchObj != null) {
            RetouchState(
                skinSmooth = retouchObj.optDouble("skinSmooth", 0.0).toFloat(),
                clarity = retouchObj.optDouble("clarity", 0.0).toFloat(),
                shadowLift = retouchObj.optDouble("shadowLift", 0.0).toFloat(),
                highlightRecover = retouchObj.optDouble("highlightRecover", 0.0).toFloat()
            )
        } else RetouchState()

        val masksArr = root.optJSONArray("selectiveMasks") ?: JSONArray()
        val selectiveMasks = buildList {
            for (i in 0 until masksArr.length()) {
                val m = masksArr.getJSONObject(i)
                val typeName = m.optString("type", MaskType.RADIAL.name)
                val type = MaskType.entries.firstOrNull { it.name == typeName } ?: MaskType.RADIAL
                val bsArr = m.optJSONArray("brushStrokes") ?: JSONArray()
                val bsList = buildList {
                    for (j in 0 until bsArr.length()) {
                        val bs = bsArr.getJSONObject(j)
                        val ptsArr = bs.optJSONArray("points") ?: JSONArray()
                        val pts = buildList {
                            for (k in 0 until ptsArr.length()) {
                                val pt = ptsArr.getJSONObject(k)
                                add(NormPoint(pt.optDouble("x", 0.0).toFloat(), pt.optDouble("y", 0.0).toFloat()))
                            }
                        }
                        add(
                            MaskBrushStroke(
                                id = bs.optString("id", java.util.UUID.randomUUID().toString()),
                                points = pts,
                                sizeNorm = bs.optDouble("sizeNorm", 0.07).toFloat(),
                                isEraser = bs.optBoolean("isEraser", false)
                            )
                        )
                    }
                }
                add(
                    SelectiveMaskLayer(
                        id = m.optString("id", java.util.UUID.randomUUID().toString()),
                        name = m.optString("name", "Máscara ${i + 1}"),
                        type = type,
                        centerX = m.optDouble("centerX", 0.5).toFloat(),
                        centerY = m.optDouble("centerY", 0.5).toFloat(),
                        radiusX = m.optDouble("radiusX", 0.3).toFloat(),
                        radiusY = m.optDouble("radiusY", 0.3).toFloat(),
                        endX = m.optDouble("endX", 0.5).toFloat(),
                        endY = m.optDouble("endY", 0.85).toFloat(),
                        brushStrokes = bsList,
                        brushSizeNorm = m.optDouble("brushSizeNorm", 0.07).toFloat(),
                        inverted = m.optBoolean("inverted", false),
                        intensity = m.optDouble("intensity", 100.0).toFloat(),
                        feather = m.optDouble("feather", 45.0).toFloat(),
                        exposure = m.optDouble("exposure", 25.0).toFloat(),
                        contrast = m.optDouble("contrast", 0.0).toFloat(),
                        saturation = m.optDouble("saturation", 0.0).toFloat(),
                        temperature = m.optDouble("temperature", 0.0).toFloat(),
                        sharpness = m.optDouble("sharpness", 0.0).toFloat(),
                        enabled = m.optBoolean("enabled", true)
                    )
                )
            }
        }

        val bgObj = root.optJSONObject("bgRemoval")
        val bgRemoval = if (bgObj != null) {
            BackgroundRemovalState(
                enabled = bgObj.optBoolean("enabled", false),
                threshold = bgObj.optDouble("threshold", 0.5).toFloat(),
                feather = bgObj.optDouble("feather", 18.0).toFloat()
            )
        } else BackgroundRemovalState()

        val objRemovalsArr = root.optJSONArray("objectRemovals") ?: JSONArray()
        val objectRemovals = buildList {
            for (i in 0 until objRemovalsArr.length()) {
                val opObj = objRemovalsArr.getJSONObject(i)
                val stArr = opObj.optJSONArray("strokes") ?: JSONArray()
                val strokesList = buildList {
                    for (j in 0 until stArr.length()) {
                        val stObj = stArr.getJSONObject(j)
                        val ptsArr = stObj.optJSONArray("points") ?: JSONArray()
                        val pts = buildList {
                            for (k in 0 until ptsArr.length()) {
                                val pt = ptsArr.getJSONObject(k)
                                add(NormPoint(pt.optDouble("x", 0.0).toFloat(), pt.optDouble("y", 0.0).toFloat()))
                            }
                        }
                        add(
                            ObjectMaskStroke(
                                id = stObj.optString("id", java.util.UUID.randomUUID().toString()),
                                points = pts,
                                sizeNorm = stObj.optDouble("sizeNorm", 0.055).toFloat(),
                                isEraser = stObj.optBoolean("isEraser", false)
                            )
                        )
                    }
                }
                add(
                    ObjectRemovalOperation(
                        id = opObj.optString("id", java.util.UUID.randomUUID().toString()),
                        strokes = strokesList,
                        feather = opObj.optDouble("feather", 30.0).toFloat(),
                        cropStepIndex = opObj.optInt("cropStepIndex", 0)
                    )
                )
            }
        }

        return ProjectEditState(
            appliedCrops = appliedCrops,
            adjustments = adjustments,
            whiteBalance = whiteBalance,
            curves = curves,
            hsl = hsl,
            effects = effects,
            retouch = retouch,
            selectiveMasks = selectiveMasks,
            bgRemoval = bgRemoval,
            objectRemovals = objectRemovals,
            filterId = root.optString("filterId", "original"),
            filterIntensity = root.optDouble("filterIntensity", 1.0).toFloat(),
            strokes = strokes,
            textLayers = textLayers,
            stickerLayers = stickerLayers,
            frameConfig = frameConfig
        )
    }
}
