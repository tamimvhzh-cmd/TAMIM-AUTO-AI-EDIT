package com.example.media

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * 100% offline on-device person cutout helper powered by ML Kit Selfie Segmentation.
 * Returns a crisp alpha mask Bitmap matching the source image size where:
 *   - alpha = 255 -> foreground person (face, forehead, hair, ears, shoulders, shirt)
 *   - alpha = 0   -> background (receives smooth DSLR bokeh blur)
 * Returns null if no clear person is detected or if segmentation fails.
 */
object PersonSegmentationHelper {

    data class PersonMaskResult(
        val alphaMask: Bitmap,
        val foregroundRatio: Float,
    )

    suspend fun detectPersonMask(source: Bitmap): PersonMaskResult? = withContext(Dispatchers.Default) {
        try {
            val options = SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
            val segmenter = Segmentation.getClient(options)
            val input = InputImage.fromBitmap(source, 0)

            val rawMask = try {
                suspendCancellableCoroutine<SegmentationMask?> { cont ->
                    segmenter.process(input)
                        .addOnSuccessListener { mask ->
                            if (cont.isActive) cont.resume(mask)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
            } finally {
                try {
                    segmenter.close()
                } catch (_: Exception) {
                }
            } ?: return@withContext null

            val mw = rawMask.width
            val mh = rawMask.height
            val buffer: ByteBuffer = rawMask.buffer
            buffer.rewind()

            val pixels = IntArray(mw * mh)
            var personCount = 0
            for (i in 0 until (mw * mh)) {
                val conf = buffer.float.coerceIn(0f, 1f)
                // Smooth S-curve threshold: keeps hair/face/shoulders solid while cleanly cutting background
                val alphaF = smoothStep(0.32f, 0.72f, conf)
                if (alphaF >= 0.5f) personCount++
                val a = (alphaF * 255f).roundToInt().coerceIn(0, 255)
                pixels[i] = Color.argb(a, 255, 255, 255)
            }

            val ratio = personCount.toFloat() / (mw * mh).coerceAtLeast(1).toFloat()
            // Ignore degenerate masks (empty scene or full-frame false positive)
            if (ratio < 0.04f || ratio > 0.96f) {
                return@withContext null
            }

            val baseMask = Bitmap.createBitmap(pixels, mw, mh, Bitmap.Config.ARGB_8888)
            val scaledMask = if (mw != source.width || mh != source.height) {
                Bitmap.createScaledBitmap(baseMask, source.width, source.height, true).also {
                    if (it != baseMask) baseMask.recycle()
                }
            } else {
                baseMask
            }

            PersonMaskResult(
                alphaMask = scaledMask,
                foregroundRatio = ratio,
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
