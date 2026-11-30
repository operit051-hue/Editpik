package com.bolpik.studio.engine

import android.graphics.Bitmap
import android.util.LruCache
import com.bolpik.studio.model.ObjectMaskStroke
import com.bolpik.studio.model.ObjectRemovalOperation
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * On-device local Object Removal & Background Inpainting engine.
 *
 * Uses a 2-stage hybrid algorithm designed for Android mobile CPUs without any server dependency:
 * 1. Multi-scale Gaussian pyramid harmonic diffusion for globally consistent lighting and gradients.
 * 2. Structure-first priority exemplar patch synthesis (Criminisi et al.) within an adaptive ROI
 *    to reconstruct edges, textures, and natural background detail, followed by feathered blending.
 */
object ObjectInpainter {

    private data class CacheKey(
        val width: Int,
        val height: Int,
        val sourceSignature: Long,
        val opsSignature: String
    )

    private val resultCache = object : LruCache<CacheKey, IntArray>(2) {}

    fun clearCache() {
        resultCache.evictAll()
    }

    fun hasPositiveStrokes(strokes: List<ObjectMaskStroke>): Boolean =
        strokes.any { !it.isEraser && it.points.isNotEmpty() }

    fun inpaintBitmap(
        source: Bitmap,
        operations: List<ObjectRemovalOperation>
    ): Bitmap {
        if (operations.isEmpty()) return source
        val w = source.width
        val h = source.height
        val outPixels = inpaintToPixels(source, operations)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setHasAlpha(source.hasAlpha())
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    fun inpaintToPixels(
        source: Bitmap,
        operations: List<ObjectRemovalOperation>
    ): IntArray {
        val w = source.width
        val h = source.height
        val validOps = operations.filter { hasPositiveStrokes(it.strokes) }
        if (validOps.isEmpty() || w <= 1 || h <= 1) {
            val raw = IntArray(w * h)
            source.getPixels(raw, 0, w, 0, 0, w, h)
            return raw
        }

        val key = CacheKey(
            width = w,
            height = h,
            sourceSignature = computeQuickSignature(source),
            opsSignature = buildOpsSignature(validOps)
        )
        synchronized(resultCache) {
            resultCache.get(key)?.let { cached ->
                if (cached.size == w * h) {
                    return cached.copyOf()
                }
            }
        }

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        for (op in validOps) {
            applySingleOperationInPlace(pixels, w, h, op)
        }

        synchronized(resultCache) {
            resultCache.put(key, pixels.copyOf())
        }
        return pixels
    }

    private fun computeQuickSignature(bmp: Bitmap): Long {
        val w = bmp.width
        val h = bmp.height
        var sig = (w.toLong() shl 32) xor h.toLong()
        val steps = 4
        for (sy in 0 until steps) {
            val y = ((sy + 0.5f) / steps * (h - 1)).roundToInt().coerceIn(0, h - 1)
            for (sx in 0 until steps) {
                val x = ((sx + 0.5f) / steps * (w - 1)).roundToInt().coerceIn(0, w - 1)
                sig = sig * 31L + bmp.getPixel(x, y).toLong()
            }
        }
        return sig
    }

    private fun buildOpsSignature(ops: List<ObjectRemovalOperation>): String = buildString {
        ops.forEach { op ->
            append(op.id).append(':').append(op.feather.roundToInt()).append(':')
            append(op.strokes.size).append(';')
            op.strokes.forEach { st ->
                append(st.id).append(if (st.isEraser) 'E' else 'P')
                    .append((st.sizeNorm * 1000).roundToInt()).append(':')
                    .append(st.points.size).append(',')
            }
        }
    }

    private fun applySingleOperationInPlace(
        pixels: IntArray,
        w: Int,
        h: Int,
        op: ObjectRemovalOperation
    ) {
        var minNx = 1f
        var minNy = 1f
        var maxNx = 0f
        var maxNy = 0f
        var maxBrushNorm = 0.04f

        for (stroke in op.strokes) {
            if (stroke.isEraser || stroke.points.isEmpty()) continue
            if (stroke.sizeNorm > maxBrushNorm) maxBrushNorm = stroke.sizeNorm
            for (pt in stroke.points) {
                if (pt.x < minNx) minNx = pt.x
                if (pt.y < minNy) minNy = pt.y
                if (pt.x > maxNx) maxNx = pt.x
                if (pt.y > maxNy) maxNy = pt.y
            }
        }
        if (maxNx < minNx || maxNy < minNy) return

        val baseMin = min(w, h).toFloat()
        val strokeMarginPx = (baseMin * maxBrushNorm * 1.3f).roundToInt().coerceAtLeast(16)
        val maskX0 = ((minNx * w).roundToInt() - strokeMarginPx).coerceIn(0, w - 1)
        val maskY0 = ((minNy * h).roundToInt() - strokeMarginPx).coerceIn(0, h - 1)
        val maskX1 = ((maxNx * w).roundToInt() + strokeMarginPx).coerceIn(maskX0, w - 1)
        val maskY1 = ((maxNy * h).roundToInt() + strokeMarginPx).coerceIn(maskY0, h - 1)
        val maskW = (maskX1 - maskX0 + 1).coerceAtLeast(1)
        val maskH = (maskY1 - maskY0 + 1).coerceAtLeast(1)

        val rawMask = BooleanArray(maskW * maskH)
        rasterizeStrokesToMask(
            mask = rawMask,
            maskX0 = maskX0,
            maskY0 = maskY0,
            maskW = maskW,
            maskH = maskH,
            imgW = w,
            imgH = h,
            baseMin = baseMin,
            strokes = op.strokes
        )

        var tMinX = maskW
        var tMinY = maskH
        var tMaxX = -1
        var tMaxY = -1
        for (y in 0 until maskH) {
            val row = y * maskW
            for (x in 0 until maskW) {
                if (rawMask[row + x]) {
                    if (x < tMinX) tMinX = x
                    if (x > tMaxX) tMaxX = x
                    if (y < tMinY) tMinY = y
                    if (y > tMaxY) tMaxY = y
                }
            }
        }
        if (tMaxX < tMinX || tMaxY < tMinY) return

        val tightW = tMaxX - tMinX + 1
        val tightH = tMaxY - tMinY + 1
        val contextPad = max(36, (max(tightW, tightH) * 0.85f).roundToInt())

        val roiX0 = (maskX0 + tMinX - contextPad).coerceIn(0, w - 1)
        val roiY0 = (maskY0 + tMinY - contextPad).coerceIn(0, h - 1)
        val roiX1 = (maskX0 + tMaxX + contextPad).coerceIn(roiX0, w - 1)
        val roiY1 = (maskY0 + tMaxY + contextPad).coerceIn(roiY0, h - 1)
        val roiW = roiX1 - roiX0 + 1
        val roiH = roiY1 - roiY0 + 1
        val roiTotal = roiW * roiH

        val baseHole = BooleanArray(roiTotal)
        var anyKnown = false
        for (ry in 0 until roiH) {
            val gy = roiY0 + ry
            val my = gy - maskY0
            val dstRow = ry * roiW
            for (rx in 0 until roiW) {
                val gx = roiX0 + rx
                val mx = gx - maskX0
                val isHole = if (mx in 0 until maskW && my in 0 until maskH) {
                    rawMask[my * maskW + mx]
                } else false
                baseHole[dstRow + rx] = isHole
                if (!isHole) anyKnown = true
            }
        }
        if (!anyKnown) return

        // Dilate the hole slightly (2..4 px) to cover anti-aliased object edge halos
        val dilatePx = (min(w, h) * 0.003f).roundToInt().coerceIn(2, 4)
        val holeDistFromKnown = computeMaskBoundaryDistance(baseHole, roiW, roiH)
        val dilatedHole = dilateHole(baseHole, roiW, roiH, dilatePx)

        // Ensure at least a ring of known background exists
        var knownCount = 0
        for (i in 0 until roiTotal) {
            if (!dilatedHole[i]) knownCount++
        }
        if (knownCount < 16) return

        val roiPixels = IntArray(roiTotal)
        for (ry in 0 until roiH) {
            System.arraycopy(pixels, (roiY0 + ry) * w + roiX0, roiPixels, ry * roiW, roiW)
        }

        // Work at bounded resolution for Criminisi exemplar synthesis
        val maxProcDim = 340
        val scale = if (max(roiW, roiH) > maxProcDim) {
            maxProcDim.toFloat() / max(roiW, roiH).toFloat()
        } else 1f
        val procW = (roiW * scale).roundToInt().coerceIn(16, roiW)
        val procH = (roiH * scale).roundToInt().coerceIn(16, roiH)
        val procTotal = procW * procH

        val procR = FloatArray(procTotal)
        val procG = FloatArray(procTotal)
        val procB = FloatArray(procTotal)
        val procKnown = BooleanArray(procTotal)

        if (procW == roiW && procH == roiH) {
            for (i in 0 until roiTotal) {
                val p = roiPixels[i]
                procR[i] = ((p ushr 16) and 0xFF).toFloat()
                procG[i] = ((p ushr 8) and 0xFF).toFloat()
                procB[i] = (p and 0xFF).toFloat()
                procKnown[i] = !dilatedHole[i]
            }
        } else {
            val invScaleX = roiW.toFloat() / procW.toFloat()
            val invScaleY = roiH.toFloat() / procH.toFloat()
            for (py in 0 until procH) {
                val ry0 = (py * invScaleY).toInt().coerceIn(0, roiH - 1)
                val ry1 = ((py + 1) * invScaleY).roundToInt().coerceIn(ry0 + 1, roiH)
                for (px in 0 until procW) {
                    val rx0 = (px * invScaleX).toInt().coerceIn(0, roiW - 1)
                    val rx1 = ((px + 1) * invScaleX).roundToInt().coerceIn(rx0 + 1, roiW)
                    var sR = 0f
                    var sG = 0f
                    var sB = 0f
                    var kCnt = 0
                    var anyHoleInBin = false
                    for (ry in ry0 until ry1) {
                        val row = ry * roiW
                        for (rx in rx0 until rx1) {
                            val idx = row + rx
                            if (dilatedHole[idx]) {
                                anyHoleInBin = true
                            } else {
                                val p = roiPixels[idx]
                                sR += (p ushr 16) and 0xFF
                                sG += (p ushr 8) and 0xFF
                                sB += p and 0xFF
                                kCnt++
                            }
                        }
                    }
                    val pIdx = py * procW + px
                    if (!anyHoleInBin && kCnt > 0) {
                        procR[pIdx] = sR / kCnt
                        procG[pIdx] = sG / kCnt
                        procB[pIdx] = sB / kCnt
                        procKnown[pIdx] = true
                    } else {
                        procKnown[pIdx] = false
                    }
                }
            }
        }

        // Stage 1: Multi-scale pyramid harmonic initialization
        pyramidHarmonicInit(procR, procG, procB, procKnown, procW, procH)

        // Stage 2: Criminisi priority exemplar patch synthesis
        criminisiExemplarInpaint(procR, procG, procB, procKnown, procW, procH)

        // Estimate subtle natural grain from known ROI pixels to avoid plastic smoothness when upscaled
        val grainAmplitude = if (procW < roiW || procH < roiH) {
            estimateBorderGrain(roiPixels, dilatedHole, roiW, roiH)
        } else 0f

        // Stage 3: Blend synthesized result back into ROI with soft boundary feather
        val rxScale = if (roiW > 1) (procW - 1).toFloat() / (roiW - 1).toFloat() else 0f
        val ryScale = if (roiH > 1) (procH - 1).toFloat() / (roiH - 1).toFloat() else 0f
        val featherDist = max(2f, dilatePx.toFloat())

        for (ry in 0 until roiH) {
            val row = ry * roiW
            val fy = ry * ryScale
            val y0 = fy.toInt().coerceIn(0, procH - 1)
            val y1 = (y0 + 1).coerceAtMost(procH - 1)
            val wy = fy - y0
            val pRow0 = y0 * procW
            val pRow1 = y1 * procW

            for (rx in 0 until roiW) {
                val rIdx = row + rx
                if (!dilatedHole[rIdx]) continue

                val origPx = roiPixels[rIdx]
                val origA = (origPx ushr 24) and 0xFF

                val sr: Float
                val sg: Float
                val sb: Float
                if (procW == roiW && procH == roiH) {
                    sr = procR[rIdx]
                    sg = procG[rIdx]
                    sb = procB[rIdx]
                } else {
                    val fx = rx * rxScale
                    val x0 = fx.toInt().coerceIn(0, procW - 1)
                    val x1 = (x0 + 1).coerceAtMost(procW - 1)
                    val wx = fx - x0

                    val r0 = procR[pRow0 + x0] + (procR[pRow0 + x1] - procR[pRow0 + x0]) * wx
                    val r1 = procR[pRow1 + x0] + (procR[pRow1 + x1] - procR[pRow1 + x0]) * wx
                    val g0 = procG[pRow0 + x0] + (procG[pRow0 + x1] - procG[pRow0 + x0]) * wx
                    val g1 = procG[pRow1 + x0] + (procG[pRow1 + x1] - procG[pRow1 + x0]) * wx
                    val b0 = procB[pRow0 + x0] + (procB[pRow0 + x1] - procB[pRow0 + x0]) * wx
                    val b1 = procB[pRow1 + x0] + (procB[pRow1 + x1] - procB[pRow1 + x0]) * wx

                    val noise = if (grainAmplitude > 0.25f) {
                        pseudoNoise(roiX0 + rx, roiY0 + ry) * grainAmplitude
                    } else 0f
                    sr = r0 + (r1 - r0) * wy + noise
                    sg = g0 + (g1 - g0) * wy + noise
                    sb = b0 + (b1 - b0) * wy + noise
                }

                // Soft blend on the outer dilated edge ring
                val blendU = if (baseHole[rIdx]) {
                    1f
                } else {
                    val u = ((dilatePx - holeDistFromKnown[rIdx] + 1f) / featherDist).coerceIn(0.35f, 1f)
                    u * u * (3f - 2f * u)
                }

                val oR = ((origPx ushr 16) and 0xFF).toFloat()
                val oG = ((origPx ushr 8) and 0xFF).toFloat()
                val oB = (origPx and 0xFF).toFloat()

                val finalR = (oR + (sr - oR) * blendU).roundToInt().coerceIn(0, 255)
                val finalG = (oG + (sg - oG) * blendU).roundToInt().coerceIn(0, 255)
                val finalB = (oB + (sb - oB) * blendU).roundToInt().coerceIn(0, 255)
                roiPixels[rIdx] = (origA shl 24) or (finalR shl 16) or (finalG shl 8) or finalB
            }
        }

        for (ry in 0 until roiH) {
            System.arraycopy(roiPixels, ry * roiW, pixels, (roiY0 + ry) * w + roiX0, roiW)
        }
    }

    private fun rasterizeStrokesToMask(
        mask: BooleanArray,
        maskX0: Int,
        maskY0: Int,
        maskW: Int,
        maskH: Int,
        imgW: Int,
        imgH: Int,
        baseMin: Float,
        strokes: List<ObjectMaskStroke>
    ) {
        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val radius = ((baseMin * stroke.sizeNorm).coerceAtLeast(6f)) * 0.5f
            val r2 = radius * radius
            val fillValue = !stroke.isEraser

            if (stroke.points.size == 1) {
                val pt = stroke.points.first()
                val ax = pt.x * imgW - maskX0
                val ay = pt.y * imgH - maskY0
                paintCapsule(mask, maskW, maskH, ax, ay, ax, ay, radius, r2, fillValue)
            } else {
                for (i in 1 until stroke.points.size) {
                    val p0 = stroke.points[i - 1]
                    val p1 = stroke.points[i]
                    val ax = p0.x * imgW - maskX0
                    val ay = p0.y * imgH - maskY0
                    val bx = p1.x * imgW - maskX0
                    val by = p1.y * imgH - maskY0
                    paintCapsule(mask, maskW, maskH, ax, ay, bx, by, radius, r2, fillValue)
                }
            }
        }
    }

    private fun paintCapsule(
        mask: BooleanArray,
        maskW: Int,
        maskH: Int,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
        radius: Float,
        r2: Float,
        fillValue: Boolean
    ) {
        val x0 = floor((min(ax, bx) - radius).toDouble()).toInt().coerceIn(0, maskW - 1)
        val x1 = ceil((max(ax, bx) + radius).toDouble()).toInt().coerceIn(0, maskW - 1)
        val y0 = floor((min(ay, by) - radius).toDouble()).toInt().coerceIn(0, maskH - 1)
        val y1 = ceil((max(ay, by) + radius).toDouble()).toInt().coerceIn(0, maskH - 1)

        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy

        for (my in y0..y1) {
            val py = my + 0.5f
            val row = my * maskW
            for (mx in x0..x1) {
                val px = mx + 0.5f
                val t = if (lenSq > 1e-6f) {
                    (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
                } else 0f
                val cx = ax + t * dx
                val cy = ay + t * dy
                val ddx = px - cx
                val ddy = py - cy
                if (ddx * ddx + ddy * ddy <= r2) {
                    mask[row + mx] = fillValue
                }
            }
        }
    }

    private fun computeMaskBoundaryDistance(hole: BooleanArray, w: Int, h: Int): IntArray {
        val dist = IntArray(w * h) { if (hole[it]) 0 else 1000 }
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                if (dist[i] == 0) continue
                var d = dist[i]
                if (x > 0) d = min(d, dist[i - 1] + 1)
                if (y > 0) d = min(d, dist[i - w] + 1)
                dist[i] = d
            }
        }
        for (y in h - 1 downTo 0) {
            val row = y * w
            for (x in w - 1 downTo 0) {
                val i = row + x
                if (dist[i] == 0) continue
                var d = dist[i]
                if (x < w - 1) d = min(d, dist[i + 1] + 1)
                if (y < h - 1) d = min(d, dist[i + w] + 1)
                dist[i] = d
            }
        }
        return dist
    }

    private fun dilateHole(hole: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        if (radius <= 0) return hole
        val dist = computeMaskBoundaryDistance(hole, w, h)
        return BooleanArray(w * h) { dist[it] <= radius }
    }

    private fun pyramidHarmonicInit(
        r: FloatArray,
        g: FloatArray,
        b: FloatArray,
        known: BooleanArray,
        w: Int,
        h: Int
    ) {
        val hasUnknown = known.any { !it }
        if (!hasUnknown) return

        if (w <= 8 || h <= 8) {
            // Seed unknown pixels with mean of known pixels
            var sR = 0f
            var sG = 0f
            var sB = 0f
            var cnt = 0
            for (i in known.indices) {
                if (known[i]) {
                    sR += r[i]
                    sG += g[i]
                    sB += b[i]
                    cnt++
                }
            }
            val mR = if (cnt > 0) sR / cnt else 128f
            val mG = if (cnt > 0) sG / cnt else 128f
            val mB = if (cnt > 0) sB / cnt else 128f
            for (i in known.indices) {
                if (!known[i]) {
                    r[i] = mR
                    g[i] = mG
                    b[i] = mB
                }
            }
            relaxHarmonic(r, g, b, known, w, h, iterations = 14)
            return
        }

        val cw = (w + 1) / 2
        val ch = (h + 1) / 2
        val cTotal = cw * ch
        val cR = FloatArray(cTotal)
        val cG = FloatArray(cTotal)
        val cB = FloatArray(cTotal)
        val cKnown = BooleanArray(cTotal)

        for (cy in 0 until ch) {
            val fy0 = cy * 2
            val fy1 = min(fy0 + 1, h - 1)
            for (cx in 0 until cw) {
                val fx0 = cx * 2
                val fx1 = min(fx0 + 1, w - 1)
                var sR = 0f
                var sG = 0f
                var sB = 0f
                var cnt = 0
                for (fy in fy0..fy1) {
                    val row = fy * w
                    for (fx in fx0..fx1) {
                        val idx = row + fx
                        if (known[idx]) {
                            sR += r[idx]
                            sG += g[idx]
                            sB += b[idx]
                            cnt++
                        }
                    }
                }
                val cIdx = cy * cw + cx
                if (cnt > 0) {
                    cR[cIdx] = sR / cnt
                    cG[cIdx] = sG / cnt
                    cB[cIdx] = sB / cnt
                    cKnown[cIdx] = true
                } else {
                    cKnown[cIdx] = false
                }
            }
        }

        pyramidHarmonicInit(cR, cG, cB, cKnown, cw, ch)

        // Upsample coarse fill into unknown pixels
        for (y in 0 until h) {
            val fy = (y * 0.5f).coerceIn(0f, (ch - 1).toFloat())
            val y0 = fy.toInt().coerceIn(0, ch - 1)
            val y1 = (y0 + 1).coerceAtMost(ch - 1)
            val wy = fy - y0
            val row = y * w
            val cRow0 = y0 * cw
            val cRow1 = y1 * cw
            for (x in 0 until w) {
                val idx = row + x
                if (known[idx]) continue
                val fx = (x * 0.5f).coerceIn(0f, (cw - 1).toFloat())
                val x0 = fx.toInt().coerceIn(0, cw - 1)
                val x1 = (x0 + 1).coerceAtMost(cw - 1)
                val wx = fx - x0

                val r0 = cR[cRow0 + x0] + (cR[cRow0 + x1] - cR[cRow0 + x0]) * wx
                val r1 = cR[cRow1 + x0] + (cR[cRow1 + x1] - cR[cRow1 + x0]) * wx
                val g0 = cG[cRow0 + x0] + (cG[cRow0 + x1] - cG[cRow0 + x0]) * wx
                val g1 = cG[cRow1 + x0] + (cG[cRow1 + x1] - cG[cRow1 + x0]) * wx
                val b0 = cB[cRow0 + x0] + (cB[cRow0 + x1] - cB[cRow0 + x0]) * wx
                val b1 = cB[cRow1 + x0] + (cB[cRow1 + x1] - cB[cRow1 + x0]) * wx

                r[idx] = r0 + (r1 - r0) * wy
                g[idx] = g0 + (g1 - g0) * wy
                b[idx] = b0 + (b1 - b0) * wy
            }
        }

        relaxHarmonic(r, g, b, known, w, h, iterations = 4)
    }

    private fun relaxHarmonic(
        r: FloatArray,
        g: FloatArray,
        b: FloatArray,
        known: BooleanArray,
        w: Int,
        h: Int,
        iterations: Int
    ) {
        repeat(iterations) {
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    if (known[idx]) continue
                    var sR = 0f
                    var sG = 0f
                    var sB = 0f
                    var wSum = 0f
                    for (dy in -1..1) {
                        val ny = y + dy
                        if (ny !in 0 until h) continue
                        val nRow = ny * w
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = x + dx
                            if (nx !in 0 until w) continue
                            val nIdx = nRow + nx
                            val wt = if (dx == 0 || dy == 0) 1f else 0.707f
                            sR += r[nIdx] * wt
                            sG += g[nIdx] * wt
                            sB += b[nIdx] * wt
                            wSum += wt
                        }
                    }
                    if (wSum > 0f) {
                        r[idx] = sR / wSum
                        g[idx] = sG / wSum
                        b[idx] = sB / wSum
                    }
                }
            }
        }
    }

    private fun criminisiExemplarInpaint(
        r: FloatArray,
        g: FloatArray,
        b: FloatArray,
        origKnown: BooleanArray,
        w: Int,
        h: Int
    ) {
        val total = w * h
        val rad = (min(w, h) / 38).coerceIn(3, 5)

        // Collect valid source patch centers (100% original known inside patch)
        val candidatesX = mutableListOf<Int>()
        val candidatesY = mutableListOf<Int>()

        val stride = if (total > 45_000) 2 else 1
        for (y in rad until (h - rad) step stride) {
            for (x in rad until (w - rad) step stride) {
                var allValid = true
                var py = -rad
                while (py <= rad && allValid) {
                    val pRow = (y + py) * w
                    var px = -rad
                    while (px <= rad) {
                        if (!origKnown[pRow + x + px]) {
                            allValid = false
                            break
                        }
                        px++
                    }
                    py++
                }
                if (allValid) {
                    candidatesX.add(x)
                    candidatesY.add(y)
                }
            }
        }

        if (candidatesX.isEmpty()) {
            // Fall back to already-computed smooth harmonic pyramid fill
            return
        }

        // Subsample uniformly if candidates exceed budget to guarantee snappy runtime
        val maxCandidates = 380
        val srcX: IntArray
        val srcY: IntArray
        if (candidatesX.size > maxCandidates) {
            val step = candidatesX.size.toFloat() / maxCandidates
            srcX = IntArray(maxCandidates) { idx -> candidatesX[(idx * step).toInt().coerceAtMost(candidatesX.lastIndex)] }
            srcY = IntArray(maxCandidates) { idx -> candidatesY[(idx * step).toInt().coerceAtMost(candidatesY.lastIndex)] }
        } else {
            srcX = candidatesX.toIntArray()
            srcY = candidatesY.toIntArray()
        }

        val filled = origKnown.copyOf()
        val conf = FloatArray(total) { if (origKnown[it]) 1f else 0f }

        var remainingUnknown = filled.count { !it }
        val patchArea = ((2 * rad + 1) * (2 * rad + 1)).toFloat()
        val frontier = IntArray(total)
        var guard = total

        while (remainingUnknown > 0 && guard-- > 0) {
            var frontierCount = 0
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    if (filled[idx]) continue
                    val hasFilledNeighbor =
                        (x > 0 && filled[idx - 1]) ||
                            (x < w - 1 && filled[idx + 1]) ||
                            (y > 0 && filled[idx - w]) ||
                            (y < h - 1 && filled[idx + w])
                    if (hasFilledNeighbor) {
                        frontier[frontierCount++] = idx
                    }
                }
            }
            if (frontierCount == 0) break

            var bestIdx = frontier[0]
            var bestPriority = -1f
            var bestConf = 0.25f

            for (fi in 0 until frontierCount) {
                val idx = frontier[fi]
                val px = idx % w
                val py = idx / w

                var confSum = 0f
                val yStart = max(0, py - rad)
                val yEnd = min(h - 1, py + rad)
                val xStart = max(0, px - rad)
                val xEnd = min(w - 1, px + rad)
                for (yy in yStart..yEnd) {
                    val rOff = yy * w
                    for (xx in xStart..xEnd) {
                        confSum += conf[rOff + xx]
                    }
                }
                val cTerm = confSum / patchArea

                // Boundary normal from filled indicator
                val leftF = if (px > 0 && filled[idx - 1]) 1f else 0f
                val rightF = if (px < w - 1 && filled[idx + 1]) 1f else 0f
                val upF = if (py > 0 && filled[idx - w]) 1f else 0f
                val downF = if (py < h - 1 && filled[idx + w]) 1f else 0f
                var nx = rightF - leftF
                var ny = downF - upF
                val nLen = sqrt(nx * nx + ny * ny)
                if (nLen > 1e-4f) {
                    nx /= nLen
                    ny /= nLen
                }

                // Image gradient from local filled pixels
                var maxGrad = 0f
                var bestGx = 0f
                var bestGy = 0f
                for (dy in -1..1) {
                    val gy0 = (py + dy).coerceIn(1, h - 2)
                    for (dx in -1..1) {
                        val gx0 = (px + dx).coerceIn(1, w - 2)
                        val cIdx = gy0 * w + gx0
                        if (!filled[cIdx]) continue
                        val gxVal = if (filled[cIdx + 1] && filled[cIdx - 1]) {
                            lum(r[cIdx + 1], g[cIdx + 1], b[cIdx + 1]) -
                                lum(r[cIdx - 1], g[cIdx - 1], b[cIdx - 1])
                        } else 0f
                        val gyVal = if (filled[cIdx + w] && filled[cIdx - w]) {
                            lum(r[cIdx + w], g[cIdx + w], b[cIdx + w]) -
                                lum(r[cIdx - w], g[cIdx - w], b[cIdx - w])
                        } else 0f
                        val mag = gxVal * gxVal + gyVal * gyVal
                        if (mag > maxGrad) {
                            maxGrad = mag
                            bestGx = gxVal
                            bestGy = gyVal
                        }
                    }
                }
                // Isophote = (-bestGy, bestGx)
                val dTerm = (abs(-bestGy * nx + bestGx * ny) / 255f) + 0.05f
                val priority = cTerm * dTerm
                if (priority > bestPriority) {
                    bestPriority = priority
                    bestIdx = idx
                    bestConf = cTerm.coerceIn(0.05f, 1f)
                }
            }

            val tx = bestIdx % w
            val ty = bestIdx / w

            // Collect relative offsets of known pixels inside target patch
            val kDx = IntArray(patchArea.toInt())
            val kDy = IntArray(patchArea.toInt())
            var kLen = 0
            for (dy in -rad..rad) {
                val py = ty + dy
                if (py !in 0 until h) continue
                val rowOff = py * w
                for (dx in -rad..rad) {
                    val px = tx + dx
                    if (px !in 0 until w) continue
                    if (filled[rowOff + px]) {
                        kDx[kLen] = dx
                        kDy[kLen] = dy
                        kLen++
                    }
                }
            }

            var bestCandidate = 0
            var bestScore = Float.MAX_VALUE
            val invKnown = 1f / kLen.coerceAtLeast(1)

            for (ci in srcX.indices) {
                val sx = srcX[ci]
                val sy = srcY[ci]
                val distPenalty = ((sx - tx) * (sx - tx) + (sy - ty) * (sy - ty)) * 0.015f
                if (distPenalty >= bestScore) continue

                var ssd = 0f
                val limit = (bestScore - distPenalty) / invKnown
                var aborted = false
                for (k in 0 until kLen) {
                    val dx = kDx[k]
                    val dy = kDy[k]
                    val tOff = (ty + dy) * w + (tx + dx)
                    val sOff = (sy + dy) * w + (sx + dx)
                    val dr = r[tOff] - r[sOff]
                    val dg = g[tOff] - g[sOff]
                    val db = b[tOff] - b[sOff]
                    ssd += dr * dr + dg * dg + db * db
                    if (ssd >= limit) {
                        aborted = true
                        break
                    }
                }
                if (!aborted) {
                    val score = ssd * invKnown + distPenalty
                    if (score < bestScore) {
                        bestScore = score
                        bestCandidate = ci
                    }
                }
            }

            val qx = srcX[bestCandidate]
            val qy = srcY[bestCandidate]
            for (dy in -rad..rad) {
                val py = ty + dy
                if (py !in 0 until h) continue
                val sy = qy + dy
                for (dx in -rad..rad) {
                    val px = tx + dx
                    if (px !in 0 until w) continue
                    val dst = py * w + px
                    if (!filled[dst]) {
                        val src = sy * w + (qx + dx)
                        r[dst] = r[src]
                        g[dst] = g[src]
                        b[dst] = b[src]
                        filled[dst] = true
                        conf[dst] = bestConf
                        remainingUnknown--
                    }
                }
            }
        }

        // Light boundary seam blend (only on synthesized pixels near original known border)
        repeat(2) {
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val idx = row + x
                    if (origKnown[idx]) continue
                    val touchesOrig = origKnown[idx - 1] || origKnown[idx + 1] || origKnown[idx - w] || origKnown[idx + w]
                    if (!touchesOrig) continue
                    val avgR = (r[idx - 1] + r[idx + 1] + r[idx - w] + r[idx + w]) * 0.25f
                    val avgG = (g[idx - 1] + g[idx + 1] + g[idx - w] + g[idx + w]) * 0.25f
                    val avgB = (b[idx - 1] + b[idx + 1] + b[idx - w] + b[idx + w]) * 0.25f
                    r[idx] = r[idx] * 0.65f + avgR * 0.35f
                    g[idx] = g[idx] * 0.65f + avgG * 0.35f
                    b[idx] = b[idx] * 0.65f + avgB * 0.35f
                }
            }
        }
    }

    private fun lum(r: Float, g: Float, b: Float): Float =
        0.299f * r + 0.587f * g + 0.114f * b

    private fun estimateBorderGrain(
        roiPixels: IntArray,
        hole: BooleanArray,
        w: Int,
        h: Int
    ): Float {
        var diffSum = 0f
        var count = 0
        for (y in 1 until h - 1 step 2) {
            val row = y * w
            for (x in 1 until w - 1 step 2) {
                val idx = row + x
                if (hole[idx] || hole[idx + 1] || hole[idx + w]) continue
                val c = roiPixels[idx]
                val r = roiPixels[idx + 1]
                val l0 = ((c ushr 16) and 0xFF) * 0.3f + ((c ushr 8) and 0xFF) * 0.59f + (c and 0xFF) * 0.11f
                val l1 = ((r ushr 16) and 0xFF) * 0.3f + ((r ushr 8) and 0xFF) * 0.59f + (r and 0xFF) * 0.11f
                diffSum += abs(l0 - l1)
                count++
            }
        }
        if (count == 0) return 0f
        return ((diffSum / count) * 0.35f).coerceIn(0f, 4.5f)
    }

    private fun pseudoNoise(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return ((n and 0xFF) / 127.5f) - 1f
    }
}
