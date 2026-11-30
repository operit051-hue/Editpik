package com.bolpik.studio.engine

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.roundToInt

data class SubjectConfidenceMask(
    val width: Int,
    val height: Int,
    val confidenceBytes: ByteArray // 0..255 per pixel
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SubjectConfidenceMask) return false
        return width == other.width && height == other.height && confidenceBytes.contentEquals(other.confidenceBytes)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + confidenceBytes.contentHashCode()
        return result
    }
}

object BackgroundRemover {

    private val options by lazy {
        SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { e ->
            if (cont.isActive) cont.resumeWithException(e)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }

    /**
     * Runs Google ML Kit Subject Segmentation on [source], scaling down temporarily if needed
     * to keep RAM bounded while returning a smooth 0..255 confidence mask.
     */
    suspend fun segmentSubject(source: Bitmap, maxAnalysisDim: Int = 1024): SubjectConfidenceMask {
        val analysisBmp = withContext(Dispatchers.Default) {
            ImageProcessor.scaleDownIfNeeded(source, maxAnalysisDim)
        }
        val segmenter = SubjectSegmentation.getClient(options)
        return try {
            val inputImage = InputImage.fromBitmap(analysisBmp, 0)
            val result = segmenter.process(inputImage).awaitResult()
            val maskBuffer = result.foregroundConfidenceMask
                ?: throw IllegalStateException("ML Kit no devolvió máscara de sujeto")

            withContext(Dispatchers.Default) {
                maskBuffer.rewind()
                val w = analysisBmp.width
                val h = analysisBmp.height
                val total = w * h
                val bytes = ByteArray(total)
                var hasSubjectPixels = false
                for (i in 0 until total) {
                    val conf = if (maskBuffer.hasRemaining()) maskBuffer.get() else 0f
                    val quantized = (conf.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                    if (quantized >= 128) hasSubjectPixels = true
                    bytes[i] = quantized.toByte()
                }
                if (!hasSubjectPixels) {
                    throw IllegalStateException("No se detectó un sujeto principal claro en la imagen")
                }
                SubjectConfidenceMask(width = w, height = h, confidenceBytes = bytes)
            }
        } finally {
            runCatching { segmenter.close() }
            if (analysisBmp !== source && !analysisBmp.isRecycled) {
                analysisBmp.recycle()
            }
        }
    }

    /**
     * Applies [mask] to [source] using bilinear sampling so it works cleanly at both
     * preview resolution and full original export resolution without jaggies or OOM.
     */
    fun applyMaskToBitmap(
        source: Bitmap,
        mask: SubjectConfidenceMask,
        threshold: Float,
        feather: Float
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        applyMaskToPixels(pixels, w, h, mask, threshold, feather)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setHasAlpha(true)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    fun applyMaskToPixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        mask: SubjectConfidenceMask,
        threshold: Float,
        feather: Float
    ) {
        val mw = mask.width
        val mh = mask.height
        val mBytes = mask.confidenceBytes

        val t = threshold.coerceIn(0.10f, 0.90f)
        val halfBand = (feather.coerceIn(0f, 100f) / 100f) * 0.42f + 0.02f
        val lowEdge = (t - halfBand).coerceIn(0f, 0.98f)
        val highEdge = (t + halfBand).coerceIn(lowEdge + 0.01f, 1f)
        val invSpan = 1f / (highEdge - lowEdge)

        val scaleX = if (w > 1) (mw - 1).toFloat() / (w - 1).toFloat() else 0f
        val scaleY = if (h > 1) (mh - 1).toFloat() / (h - 1).toFloat() else 0f

        for (y in 0 until h) {
            val fy = y * scaleY
            val y0 = fy.toInt().coerceIn(0, mh - 1)
            val y1 = (y0 + 1).coerceAtMost(mh - 1)
            val wy = fy - y0
            val row0 = y0 * mw
            val row1 = y1 * mw
            val dstRow = y * w

            for (x in 0 until w) {
                val fx = x * scaleX
                val x0 = fx.toInt().coerceIn(0, mw - 1)
                val x1 = (x0 + 1).coerceAtMost(mw - 1)
                val wx = fx - x0

                val c00 = (mBytes[row0 + x0].toInt() and 0xFF)
                val c10 = (mBytes[row0 + x1].toInt() and 0xFF)
                val c01 = (mBytes[row1 + x0].toInt() and 0xFF)
                val c11 = (mBytes[row1 + x1].toInt() and 0xFF)

                val top = c00 + (c10 - c00) * wx
                val bot = c01 + (c11 - c01) * wx
                val conf = (top + (bot - top) * wy) / 255f

                val rawU = ((conf - lowEdge) * invSpan).coerceIn(0f, 1f)
                val smoothAlpha = rawU * rawU * (3f - 2f * rawU)

                val px = pixels[dstRow + x]
                val origA = (px ushr 24) and 0xFF
                val newA = (origA * smoothAlpha).roundToInt().coerceIn(0, 255)
                pixels[dstRow + x] = if (newA == 0) {
                    0
                } else {
                    (newA shl 24) or (px and 0x00FFFFFF)
                }
            }
        }
    }
}
