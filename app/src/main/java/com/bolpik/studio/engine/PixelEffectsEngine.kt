package com.bolpik.studio.engine

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.bolpik.studio.model.BackgroundRemovalState
import com.bolpik.studio.model.CurvePoint
import com.bolpik.studio.model.CurvesState
import com.bolpik.studio.model.EffectsState
import com.bolpik.studio.model.HslChannel
import com.bolpik.studio.model.HslState
import com.bolpik.studio.model.LightLeakStyle
import com.bolpik.studio.model.MaskType
import com.bolpik.studio.model.NormPoint
import com.bolpik.studio.model.ObjectRemovalOperation
import com.bolpik.studio.model.RetouchState
import com.bolpik.studio.model.SelectiveMaskLayer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object PixelEffectsEngine {

    /**
     * Evaluates a smooth monotone cubic Hermite spline (Fritsch-Carlson) for [points]
     * plus optional tonal region offsets (shadows, midtones, highlights) into a 256-entry LUT.
     */
    fun buildCurveLut(
        points: List<CurvePoint>,
        shadows: Float = 0f,
        midtones: Float = 0f,
        highlights: Float = 0f
    ): IntArray {
        val sorted = points
            .map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
            .sortedBy { it.x }
            .let { list ->
                if (list.isEmpty()) listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
                else {
                    val out = mutableListOf<CurvePoint>()
                    for (pt in list) {
                        if (out.isEmpty() || abs(pt.x - out.last().x) > 0.01f) {
                            out.add(pt)
                        }
                    }
                    if (out.first().x > 0.005f) out.add(0, CurvePoint(0f, out.first().y))
                    if (out.last().x < 0.995f) out.add(CurvePoint(1f, out.last().y))
                    out
                }
            }

        val n = sorted.size
        val xs = FloatArray(n) { sorted[it].x }
        val ys = FloatArray(n) { sorted[it].y }
        val slopes = FloatArray(n)

        if (n >= 2) {
            val secants = FloatArray(n - 1)
            for (i in 0 until n - 1) {
                val dx = (xs[i + 1] - xs[i]).coerceAtLeast(1e-4f)
                secants[i] = (ys[i + 1] - ys[i]) / dx
            }
            slopes[0] = secants[0]
            slopes[n - 1] = secants[n - 2]
            for (i in 1 until n - 1) {
                if (secants[i - 1] * secants[i] <= 0f) {
                    slopes[i] = 0f
                } else {
                    slopes[i] = (secants[i - 1] + secants[i]) * 0.5f
                }
            }
            for (i in 0 until n - 1) {
                if (abs(secants[i]) < 1e-5f) {
                    slopes[i] = 0f
                    slopes[i + 1] = 0f
                } else {
                    val a = slopes[i] / secants[i]
                    val b = slopes[i + 1] / secants[i]
                    val h = sqrt(a * a + b * b)
                    if (h > 3f) {
                        val t = 3f / h
                        slopes[i] = t * a * secants[i]
                        slopes[i + 1] = t * b * secants[i]
                    }
                }
            }
        }

        val sOffset = (shadows / 100f) * 0.28f
        val mOffset = (midtones / 100f) * 0.25f
        val hOffset = (highlights / 100f) * 0.28f

        return IntArray(256) { idx ->
            val x = idx / 255f
            var y = evalSpline(x, xs, ys, slopes)
            if (sOffset != 0f || mOffset != 0f || hOffset != 0f) {
                val wShadow = (1f - x).pow(2.2f) * (x * 4f).coerceIn(0f, 1f)
                val wMid = 4f * x * (1f - x)
                val wHigh = x.pow(2.2f) * ((1f - x) * 4f).coerceIn(0f, 1f)
                y += sOffset * wShadow + mOffset * wMid + hOffset * wHigh
            }
            (y.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        }
    }

    private fun evalSpline(x: Float, xs: FloatArray, ys: FloatArray, slopes: FloatArray): Float {
        val n = xs.size
        if (n == 1) return ys[0]
        if (x <= xs[0]) return ys[0]
        if (x >= xs[n - 1]) return ys[n - 1]

        var i = 0
        while (i < n - 2 && x > xs[i + 1]) i++
        val h = (xs[i + 1] - xs[i]).coerceAtLeast(1e-4f)
        val t = ((x - xs[i]) / h).coerceIn(0f, 1f)
        val t2 = t * t
        val t3 = t2 * t
        val h00 = 2f * t3 - 3f * t2 + 1f
        val h10 = t3 - 2f * t2 + t
        val h01 = -2f * t3 + 3f * t2
        val h11 = t3 - t2
        return h00 * ys[i] + h10 * h * slopes[i] + h01 * ys[i + 1] + h11 * h * slopes[i + 1]
    }

    /**
     * Samples a 5x5 neighborhood around [normPoint] and returns (temperature, tint) in [-100..100]
     * to neutralize that point to a balanced neutral gray.
     */
    fun sampleNeutralWhiteBalance(bitmap: Bitmap, normPoint: NormPoint): Pair<Float, Float> {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val cx = (normPoint.x.coerceIn(0f, 1f) * (w - 1)).roundToInt()
        val cy = (normPoint.y.coerceIn(0f, 1f) * (h - 1)).roundToInt()

        var sumR = 0f
        var sumG = 0f
        var sumB = 0f
        var count = 0

        for (dy in -2..2) {
            val py = (cy + dy).coerceIn(0, h - 1)
            for (dx in -2..2) {
                val px = (cx + dx).coerceIn(0, w - 1)
                val c = bitmap.getPixel(px, py)
                if (Color.alpha(c) > 20) {
                    sumR += Color.red(c)
                    sumG += Color.green(c)
                    sumB += Color.blue(c)
                    count++
                }
            }
        }
        if (count == 0) return 0f to 0f
        val avgR = sumR / count
        val avgG = sumG / count
        val avgB = sumB / count

        // Temperature pushes +R / -B; Tint pushes -G / +R+B (magenta)
        val temp = (((avgB - avgR) / 255f) * 265f).coerceIn(-100f, 100f)
        val tint = (((avgG - (avgR + avgB) * 0.5f) / 255f) * 265f).coerceIn(-100f, 100f)
        return temp to tint
    }

    fun hasPixelWork(
        curves: CurvesState,
        hsl: HslState,
        effects: EffectsState,
        retouch: RetouchState,
        selectiveMasks: List<SelectiveMaskLayer>,
        bgMask: SubjectConfidenceMask?,
        bgRemoval: BackgroundRemovalState,
        objectRemovals: List<ObjectRemovalOperation> = emptyList()
    ): Boolean {
        return curves.hasChanges ||
            hsl.hasChanges ||
            effects.blur > 0f ||
            effects.grain > 0f ||
            effects.sharpness > 0f ||
            (effects.lightLeakStyle != LightLeakStyle.NONE && effects.lightLeakIntensity > 0f) ||
            retouch.hasChanges ||
            selectiveMasks.any { it.hasLocalAdjustments } ||
            (bgRemoval.enabled && bgMask != null) ||
            objectRemovals.any { ObjectInpainter.hasPositiveStrokes(it.strokes) }
    }

    /**
     * Unified non-destructive pixel pipeline used by both live preview (downscaled)
     * and high-resolution export. Preserves alpha transparency everywhere.
     */
    fun processPixelPipeline(
        source: Bitmap,
        curves: CurvesState,
        hsl: HslState,
        effects: EffectsState,
        retouch: RetouchState,
        selectiveMasks: List<SelectiveMaskLayer>,
        bgMask: SubjectConfidenceMask?,
        bgRemoval: BackgroundRemovalState,
        objectRemovals: List<ObjectRemovalOperation> = emptyList()
    ): Bitmap {
        if (!hasPixelWork(curves, hsl, effects, retouch, selectiveMasks, bgMask, bgRemoval, objectRemovals)) {
            return source
        }

        val w = source.width
        val h = source.height
        val total = w * h
        val pixels = if (objectRemovals.any { ObjectInpainter.hasPositiveStrokes(it.strokes) }) {
            ObjectInpainter.inpaintToPixels(source, objectRemovals)
        } else {
            IntArray(total).also { source.getPixels(it, 0, w, 0, 0, w, h) }
        }

        if (bgRemoval.enabled && bgMask != null) {
            BackgroundRemover.applyMaskToPixels(pixels, w, h, bgMask, bgRemoval.threshold, bgRemoval.feather)
        }

        // 1. Retouch: Edge-preserving skin smooth + shadow lift + highlight recover + clarity
        if (retouch.hasChanges) {
            applyRetouch(pixels, w, h, retouch)
        }

        // 2. Curves (RGB + R, G, B + Shadows/Midtones/Highlights)
        if (curves.hasChanges) {
            applyCurves(pixels, curves)
        }

        // 3. HSL (8 color bands)
        if (hsl.hasChanges) {
            applyHsl(pixels, hsl)
        }

        // 4. Selective Masks (Circular, Linear, Brush)
        selectiveMasks.filter { it.hasLocalAdjustments }.forEach { mask ->
            applySelectiveMask(pixels, w, h, mask)
        }

        // 5. Effects: Blur, Sharpness, Grain, Light Leaks
        if (effects.blur > 0f) {
            val radius = ((effects.blur / 100f) * min(w, h) * 0.025f).roundToInt().coerceIn(1, 24)
            applyBoxBlur(pixels, w, h, radius)
        }
        if (effects.sharpness > 0f) {
            applySharpen(pixels, w, h, (effects.sharpness / 100f) * 1.4f)
        }
        if (effects.grain > 0f) {
            applyFilmGrain(pixels, w, h, effects.grain / 100f)
        }
        if (effects.lightLeakStyle != LightLeakStyle.NONE && effects.lightLeakIntensity > 0f) {
            applyLightLeak(pixels, w, h, effects.lightLeakStyle, effects.lightLeakIntensity / 100f)
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setHasAlpha(source.hasAlpha() || (bgRemoval.enabled && bgMask != null))
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyCurves(pixels: IntArray, curves: CurvesState) {
        val master = buildCurveLut(curves.rgbPoints, curves.shadows, curves.midtones, curves.highlights)
        val rLut = buildCurveLut(curves.redPoints)
        val gLut = buildCurveLut(curves.greenPoints)
        val bLut = buildCurveLut(curves.bluePoints)

        val finalR = IntArray(256) { master[rLut[it]] }
        val finalG = IntArray(256) { master[gLut[it]] }
        val finalB = IntArray(256) { master[bLut[it]] }

        for (i in pixels.indices) {
            val p = pixels[i]
            val a = (p ushr 24) and 0xFF
            if (a == 0) continue
            val r = finalR[(p ushr 16) and 0xFF]
            val g = finalG[(p ushr 8) and 0xFF]
            val b = finalB[p and 0xFF]
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun applyHsl(pixels: IntArray, hsl: HslState) {
        val channels = HslChannel.entries
        val adjList = channels.map { it to hsl.get(it) }.filter { it.second.hasChanges }
        if (adjList.isEmpty()) return

        for (i in pixels.indices) {
            val p = pixels[i]
            val a = (p ushr 24) and 0xFF
            if (a == 0) continue

            val rf = ((p ushr 16) and 0xFF) / 255f
            val gf = ((p ushr 8) and 0xFF) / 255f
            val bf = (p and 0xFF) / 255f

            val maxC = max(rf, max(gf, bf))
            val minC = min(rf, min(gf, bf))
            val delta = maxC - minC
            val l = (maxC + minC) * 0.5f

            if (delta < 0.004f) continue

            val s = if (l > 0.5f) delta / (2f - maxC - minC).coerceAtLeast(1e-4f)
            else delta / (maxC + minC).coerceAtLeast(1e-4f)

            var hDeg = when (maxC) {
                rf -> 60f * (((gf - bf) / delta) % 6f)
                gf -> 60f * (((bf - rf) / delta) + 2f)
                else -> 60f * (((rf - gf) / delta) + 4f)
            }
            if (hDeg < 0f) hDeg += 360f

            var dHue = 0f
            var dSat = 0f
            var dLum = 0f
            var weightSum = 0f

            for (idx in adjList.indices) {
                val (ch, adj) = adjList[idx]
                var dist = abs(hDeg - ch.centerHueDeg)
                if (dist > 180f) dist = 360f - dist
                if (dist < 48f) {
                    val w = cos((dist / 48f) * (PI.toFloat() * 0.5f)).pow(1.4f)
                    dHue += adj.hue * w
                    dSat += adj.saturation * w
                    dLum += adj.luminance * w
                    weightSum += w
                }
            }
            if (weightSum <= 0.001f) continue

            val normH = (hDeg + dHue * 0.36f + 360f) % 360f
            val normS = (s * (1f + (dSat / 100f))).coerceIn(0f, 1f)
            val chromaFactor = 1f - abs(2f * l - 1f)
            val normL = (l + (dLum / 100f) * 0.38f * chromaFactor.coerceAtLeast(0.15f)).coerceIn(0f, 1f)

            val (nr, ng, nb) = hslToRgb(normH, normS, normL)
            pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
    }

    private fun hslToRgb(hDeg: Float, s: Float, l: Float): Triple<Int, Int, Int> {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((hDeg / 60f) % 2f - 1f))
        val m = l - c * 0.5f
        val (r1, g1, b1) = when {
            hDeg < 60f -> Triple(c, x, 0f)
            hDeg < 120f -> Triple(x, c, 0f)
            hDeg < 180f -> Triple(0f, c, x)
            hDeg < 240f -> Triple(0f, x, c)
            hDeg < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Triple(
            ((r1 + m) * 255f).roundToInt().coerceIn(0, 255),
            ((g1 + m) * 255f).roundToInt().coerceIn(0, 255),
            ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        )
    }

    private fun applyRetouch(pixels: IntArray, w: Int, h: Int, retouch: RetouchState) {
        if (retouch.skinSmooth > 0f) {
            val strength = (retouch.skinSmooth / 100f).coerceIn(0f, 1f)
            val copy = pixels.copyOf()
            val edgeThreshold = 26f + strength * 16f
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val idx = row + x
                    val center = copy[idx]
                    val a = (center ushr 24) and 0xFF
                    if (a == 0) continue
                    val cr = (center ushr 16) and 0xFF
                    val cg = (center ushr 8) and 0xFF
                    val cb = center and 0xFF

                    var sumR = cr.toFloat()
                    var sumG = cg.toFloat()
                    var sumB = cb.toFloat()
                    var wSum = 1f

                    for (dy in -1..1) {
                        val nRow = (y + dy) * w
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val np = copy[nRow + x + dx]
                            if (((np ushr 24) and 0xFF) == 0) continue
                            val nr = (np ushr 16) and 0xFF
                            val ng = (np ushr 8) and 0xFF
                            val nb = np and 0xFF
                            val diff = (abs(nr - cr) + abs(ng - cg) + abs(nb - cb)) / 3f
                            if (diff < edgeThreshold) {
                                val wt = 1f - diff / edgeThreshold
                                sumR += nr * wt
                                sumG += ng * wt
                                sumB += nb * wt
                                wSum += wt
                            }
                        }
                    }
                    val smR = sumR / wSum
                    val smG = sumG / wSum
                    val smB = sumB / wSum
                    val outR = (cr + (smR - cr) * strength).roundToInt().coerceIn(0, 255)
                    val outG = (cg + (smG - cg) * strength).roundToInt().coerceIn(0, 255)
                    val outB = (cb + (smB - cb) * strength).roundToInt().coerceIn(0, 255)
                    pixels[idx] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
        }

        if (retouch.shadowLift > 0f || retouch.highlightRecover > 0f) {
            val lift = (retouch.shadowLift / 100f) * 0.42f
            val rec = (retouch.highlightRecover / 100f) * 0.36f
            for (i in pixels.indices) {
                val p = pixels[i]
                val a = (p ushr 24) and 0xFF
                if (a == 0) continue
                var r = ((p ushr 16) and 0xFF) / 255f
                var g = ((p ushr 8) and 0xFF) / 255f
                var b = (p and 0xFF) / 255f
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                var delta = 0f
                if (lift > 0f && lum < 0.55f) {
                    val wShadow = ((0.55f - lum) / 0.55f).pow(1.4f)
                    delta += lift * wShadow * 0.45f
                }
                if (rec > 0f && lum > 0.55f) {
                    val wHigh = ((lum - 0.55f) / 0.45f).pow(1.3f)
                    delta -= rec * wHigh * 0.45f
                }
                if (delta != 0f) {
                    r = (r + delta).coerceIn(0f, 1f)
                    g = (g + delta).coerceIn(0f, 1f)
                    b = (b + delta).coerceIn(0f, 1f)
                    pixels[i] = (a shl 24) or
                        ((r * 255f).roundToInt() shl 16) or
                        ((g * 255f).roundToInt() shl 8) or
                        (b * 255f).roundToInt()
                }
            }
        }

        if (retouch.clarity > 0f) {
            applySharpen(pixels, w, h, (retouch.clarity / 100f) * 0.85f)
        }
    }

    fun buildSelectiveMaskAlpha(
        w: Int,
        h: Int,
        mask: SelectiveMaskLayer
    ): FloatArray {
        val out = FloatArray(w * h)
        val featherNorm = (mask.feather / 100f).coerceIn(0.02f, 1f)
        val intensity = (mask.intensity / 100f).coerceIn(0f, 1f)

        when (mask.type) {
            MaskType.RADIAL -> {
                val cx = mask.centerX * w
                val cy = mask.centerY * h
                val rx = (mask.radiusX * w).coerceAtLeast(4f)
                val ry = (mask.radiusY * h).coerceAtLeast(4f)
                val innerEdge = (1f - featherNorm * 0.9f).coerceIn(0f, 0.95f)
                val invSpan = 1f / (1f - innerEdge).coerceAtLeast(0.02f)

                for (y in 0 until h) {
                    val dy = (y - cy) / ry
                    val dy2 = dy * dy
                    val row = y * w
                    for (x in 0 until w) {
                        val dx = (x - cx) / rx
                        val d = sqrt(dx * dx + dy2)
                        val t = (1f - ((d - innerEdge) * invSpan).coerceIn(0f, 1f))
                        val smooth = t * t * (3f - 2f * t)
                        val v = if (mask.inverted) 1f - smooth else smooth
                        out[row + x] = v * intensity
                    }
                }
            }
            MaskType.LINEAR -> {
                val x0 = mask.centerX * w
                val y0 = mask.centerY * h
                val x1 = mask.endX * w
                val y1 = mask.endY * h
                val vx = x1 - x0
                val vy = y1 - y0
                val lenSq = (vx * vx + vy * vy).coerceAtLeast(16f)
                val halfFeather = featherNorm * 0.48f

                for (y in 0 until h) {
                    val py = y - y0
                    val row = y * w
                    for (x in 0 until w) {
                        val px = x - x0
                        val proj = ((px * vx + py * vy) / lenSq)
                        val raw = ((0.5f + halfFeather - proj) / (halfFeather * 2f).coerceAtLeast(0.04f))
                            .coerceIn(0f, 1f)
                        val smooth = raw * raw * (3f - 2f * raw)
                        val v = if (mask.inverted) 1f - smooth else smooth
                        out[row + x] = v * intensity
                    }
                }
            }
            MaskType.BRUSH -> {
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val baseMin = min(w, h).toFloat()
                mask.brushStrokes.forEach { stroke ->
                    if (stroke.points.isEmpty()) return@forEach
                    val path = Path()
                    val first = stroke.points.first()
                    path.moveTo(first.x * w, first.y * h)
                    for (i in 1 until stroke.points.size) {
                        val prev = stroke.points[i - 1]
                        val curr = stroke.points[i]
                        path.quadTo(
                            prev.x * w,
                            prev.y * h,
                            ((prev.x + curr.x) * 0.5f) * w,
                            ((prev.y + curr.y) * 0.5f) * h
                        )
                    }
                    val last = stroke.points.last()
                    path.lineTo(last.x * w, last.y * h)

                    val strokePx = (baseMin * stroke.sizeNorm).coerceAtLeast(4f)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        strokeWidth = strokePx
                        if (stroke.isEraser) {
                            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
                        } else {
                            color = Color.WHITE
                        }
                        if (featherNorm > 0.05f) {
                            maskFilter = BlurMaskFilter(strokePx * featherNorm * 0.55f, BlurMaskFilter.Blur.NORMAL)
                        }
                    }
                    canvas.drawPath(path, paint)
                }
                val maskPixels = IntArray(w * h)
                bmp.getPixels(maskPixels, 0, w, 0, 0, w, h)
                bmp.recycle()
                for (i in maskPixels.indices) {
                    val alpha = ((maskPixels[i] ushr 24) and 0xFF) / 255f
                    val v = if (mask.inverted) 1f - alpha else alpha
                    out[i] = v * intensity
                }
            }
        }
        return out
    }

    private fun applySelectiveMask(pixels: IntArray, w: Int, h: Int, mask: SelectiveMaskLayer) {
        val alphaMap = buildSelectiveMaskAlpha(w, h, mask)
        val expScale = if (mask.exposure >= 0f) 1f + (mask.exposure / 100f) * 0.75f
        else 1f + (mask.exposure / 100f) * 0.55f
        val contrastScale = if (mask.contrast >= 0f) 1f + (mask.contrast / 100f) * 0.75f
        else 1f + (mask.contrast / 100f) * 0.55f
        val satScale = (1f + mask.saturation / 100f).coerceIn(0f, 2.2f)
        val tempShift = (mask.temperature / 100f) * 36f
        val sharpAmount = (mask.sharpness / 100f) * 1.1f

        val srcCopy = if (sharpAmount > 0.01f) pixels.copyOf() else null

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                val m = alphaMap[i]
                if (m <= 0.002f) continue

                val p = pixels[i]
                val a = (p ushr 24) and 0xFF
                if (a == 0) continue

                var r = ((p ushr 16) and 0xFF).toFloat()
                var g = ((p ushr 8) and 0xFF).toFloat()
                var b = (p and 0xFF).toFloat()

                val origR = r
                val origG = g
                val origB = b

                if (sharpAmount > 0.01f && srcCopy != null && x in 1 until (w - 1) && y in 1 until (h - 1)) {
                    val top = srcCopy[(y - 1) * w + x]
                    val bot = srcCopy[(y + 1) * w + x]
                    val left = srcCopy[y * w + (x - 1)]
                    val right = srcCopy[y * w + (x + 1)]
                    val avgR = (((top ushr 16) and 0xFF) + ((bot ushr 16) and 0xFF) + ((left ushr 16) and 0xFF) + ((right ushr 16) and 0xFF)) * 0.25f
                    val avgG = (((top ushr 8) and 0xFF) + ((bot ushr 8) and 0xFF) + ((left ushr 8) and 0xFF) + ((right ushr 8) and 0xFF)) * 0.25f
                    val avgB = ((top and 0xFF) + (bot and 0xFF) + (left and 0xFF) + (right and 0xFF)) * 0.25f
                    r += (r - avgR) * sharpAmount
                    g += (g - avgG) * sharpAmount
                    b += (b - avgB) * sharpAmount
                }

                // Exposure
                r *= expScale
                g *= expScale
                b *= expScale

                // Contrast
                if (mask.contrast != 0f) {
                    r = (r - 128f) * contrastScale + 128f
                    g = (g - 128f) * contrastScale + 128f
                    b = (b - 128f) * contrastScale + 128f
                }

                // Saturation
                if (mask.saturation != 0f) {
                    val luma = 0.299f * r + 0.587f * g + 0.114f * b
                    r = luma + (r - luma) * satScale
                    g = luma + (g - luma) * satScale
                    b = luma + (b - luma) * satScale
                }

                // Temperature
                if (tempShift != 0f) {
                    r += tempShift
                    g += tempShift * 0.2f
                    b -= tempShift
                }

                val outR = (origR + (r.coerceIn(0f, 255f) - origR) * m).roundToInt().coerceIn(0, 255)
                val outG = (origG + (g.coerceIn(0f, 255f) - origG) * m).roundToInt().coerceIn(0, 255)
                val outB = (origB + (b.coerceIn(0f, 255f) - origB) * m).roundToInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private fun applyBoxBlur(pixels: IntArray, w: Int, h: Int, radius: Int) {
        if (radius <= 0 || w < 3 || h < 3) return
        val temp = IntArray(pixels.size)
        val div = radius * 2 + 1

        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var sumR = 0
            var sumG = 0
            var sumB = 0
            var sumA = 0
            for (i in -radius..radius) {
                val p = pixels[row + i.coerceIn(0, w - 1)]
                sumA += (p ushr 24) and 0xFF
                sumR += (p ushr 16) and 0xFF
                sumG += (p ushr 8) and 0xFF
                sumB += p and 0xFF
            }
            for (x in 0 until w) {
                val origA = (pixels[row + x] ushr 24) and 0xFF
                val aOut = if (origA == 0) 0 else (sumA / div).coerceIn(0, 255)
                temp[row + x] = (aOut shl 24) or
                    ((sumR / div).coerceIn(0, 255) shl 16) or
                    ((sumG / div).coerceIn(0, 255) shl 8) or
                    (sumB / div).coerceIn(0, 255)

                val pOut = pixels[row + (x - radius).coerceIn(0, w - 1)]
                val pIn = pixels[row + (x + radius + 1).coerceIn(0, w - 1)]
                sumA += ((pIn ushr 24) and 0xFF) - ((pOut ushr 24) and 0xFF)
                sumR += ((pIn ushr 16) and 0xFF) - ((pOut ushr 16) and 0xFF)
                sumG += ((pIn ushr 8) and 0xFF) - ((pOut ushr 8) and 0xFF)
                sumB += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }

        // Vertical pass
        for (x in 0 until w) {
            var sumR = 0
            var sumG = 0
            var sumB = 0
            var sumA = 0
            for (i in -radius..radius) {
                val p = temp[i.coerceIn(0, h - 1) * w + x]
                sumA += (p ushr 24) and 0xFF
                sumR += (p ushr 16) and 0xFF
                sumG += (p ushr 8) and 0xFF
                sumB += p and 0xFF
            }
            for (y in 0 until h) {
                val idx = y * w + x
                val origA = (pixels[idx] ushr 24) and 0xFF
                val aOut = if (origA == 0) 0 else origA
                pixels[idx] = (aOut shl 24) or
                    ((sumR / div).coerceIn(0, 255) shl 16) or
                    ((sumG / div).coerceIn(0, 255) shl 8) or
                    (sumB / div).coerceIn(0, 255)

                val pOut = temp[(y - radius).coerceIn(0, h - 1) * w + x]
                val pIn = temp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                sumA += ((pIn ushr 24) and 0xFF) - ((pOut ushr 24) and 0xFF)
                sumR += ((pIn ushr 16) and 0xFF) - ((pOut ushr 16) and 0xFF)
                sumG += ((pIn ushr 8) and 0xFF) - ((pOut ushr 8) and 0xFF)
                sumB += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }

    private fun applySharpen(pixels: IntArray, w: Int, h: Int, amount: Float) {
        if (amount <= 0.01f || w < 3 || h < 3) return
        val copy = pixels.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val p = copy[idx]
                val a = (p ushr 24) and 0xFF
                if (a == 0) continue

                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF

                val top = copy[(y - 1) * w + x]
                val bot = copy[(y + 1) * w + x]
                val left = copy[row + x - 1]
                val right = copy[row + x + 1]

                val avgR = (((top ushr 16) and 0xFF) + ((bot ushr 16) and 0xFF) + ((left ushr 16) and 0xFF) + ((right ushr 16) and 0xFF)) * 0.25f
                val avgG = (((top ushr 8) and 0xFF) + ((bot ushr 8) and 0xFF) + ((left ushr 8) and 0xFF) + ((right ushr 8) and 0xFF)) * 0.25f
                val avgB = ((top and 0xFF) + (bot and 0xFF) + (left and 0xFF) + (right and 0xFF)) * 0.25f

                val outR = (r + (r - avgR) * amount).roundToInt().coerceIn(0, 255)
                val outG = (g + (g - avgG) * amount).roundToInt().coerceIn(0, 255)
                val outB = (b + (b - avgB) * amount).roundToInt().coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private fun applyFilmGrain(pixels: IntArray, w: Int, h: Int, strength: Float) {
        val amp = strength * 42f
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val p = pixels[idx]
                val a = (p ushr 24) and 0xFF
                if (a == 0) continue

                // Deterministic fast spatial hash for consistent preview vs export
                var hash = (x * 374761393) xor (y * 668265263)
                hash = (hash xor (hash ushr 13)) * 1274126177
                val noise = (((hash and 0xFFFF) / 32767.5f) - 1f) * amp

                val r = (((p ushr 16) and 0xFF) + noise).roundToInt().coerceIn(0, 255)
                val g = (((p ushr 8) and 0xFF) + noise).roundToInt().coerceIn(0, 255)
                val b = ((p and 0xFF) + noise).roundToInt().coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun applyLightLeak(
        pixels: IntArray,
        w: Int,
        h: Int,
        style: LightLeakStyle,
        intensity: Float
    ) {
        val (cxNorm, cyNorm, lr, lg, lb) = when (style) {
            LightLeakStyle.NONE -> return
            LightLeakStyle.EMERALD -> LightLeakParams(0.88f, 0.14f, 16f, 232f, 138f)
            LightLeakStyle.AMBER_SUN -> LightLeakParams(0.14f, 0.12f, 255f, 165f, 70f)
            LightLeakStyle.NEON_PRISM -> LightLeakParams(0.84f, 0.84f, 200f, 85f, 255f)
            LightLeakStyle.SOFT_STUDIO -> LightLeakParams(0.50f, 0.08f, 225f, 255f, 240f)
        }
        val cx = cxNorm * w
        val cy = cyNorm * h
        val maxDist = max(w, h) * 0.82f

        for (y in 0 until h) {
            val dy = y - cy
            val dy2 = dy * dy
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val p = pixels[idx]
                val a = (p ushr 24) and 0xFF
                if (a == 0) continue

                val dx = x - cx
                val d = sqrt(dx * dx + dy2)
                val falloff = (1f - (d / maxDist)).coerceIn(0f, 1f).pow(2f) * intensity * 0.72f
                if (falloff <= 0.002f) continue

                val r = ((p ushr 16) and 0xFF).toFloat()
                val g = ((p ushr 8) and 0xFF).toFloat()
                val b = (p and 0xFF).toFloat()

                // Screen-like additive glow
                val outR = (r + (255f - r) * (lr / 255f) * falloff).roundToInt().coerceIn(0, 255)
                val outG = (g + (255f - g) * (lg / 255f) * falloff).roundToInt().coerceIn(0, 255)
                val outB = (b + (255f - b) * (lb / 255f) * falloff).roundToInt().coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private data class LightLeakParams(
        val cxNorm: Float,
        val cyNorm: Float,
        val r: Float,
        val g: Float,
        val b: Float
    )
}
