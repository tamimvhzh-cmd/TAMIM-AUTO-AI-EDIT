package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.ai.PhotoEditRecipe
import com.example.ai.VideoEditPlan
import com.example.data.MediaKind
import com.example.data.PendingMediaPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.roundToInt

data class VideoInspectionResult(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val keyframes: List<Bitmap>,
)

object MediaEditEngine {

    suspend fun loadOrientedBitmap(context: Context, uri: Uri, maxDim: Int = 1800): Bitmap =
        withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sampleSize = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: throw IllegalStateException("ছবিটি লোড করা যায়নি। অন্য একটি ছবি নির্বাচন করুন।")

            val rotation = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }

            if (rotation == 0f) return@withContext raw
            val matrix = Matrix().apply { postRotate(rotation) }
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated != raw) raw.recycle()
            rotated
        }

    fun downscaleForAi(source: Bitmap, maxDim: Int = 768): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxDim) return source
        val scale = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            source,
            (source.width * scale).roundToInt().coerceAtLeast(1),
            (source.height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
    }

    private fun ensureMutable(bitmap: Bitmap): Bitmap =
        if (bitmap.isMutable && bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, true)
        }

    /**
     * Pro Offline DSLR Outdoor Portrait Pipeline (Crash-Safe, Zero Banding, Zero Halo):
     * 1) Single neutral skin-safe tone/contrast matrix pass on full-res photo
     * 2) Single smooth continuous Selective HSL pass (zero hard cutoffs, zero grey-sky blocks!)
     * 3) Gentle luminance-only Unsharp Mask clarity pass (sharp eyes/hair/clothes, no halo)
     * 4) Midtone-gated neutral subject lift (brightens face while keeping black hair/jacket deep)
     * 5) Normalized masked 3-pass Gaussian-like DSLR bokeh from the SAME gradedFull image
     *    (zero double-grading & zero glowing aura around hair/shoulders!)
     */
    suspend fun applyPhotoRecipe(
        source: Bitmap,
        recipe: PhotoEditRecipe,
        personMask: Bitmap? = null,
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val colorFilter = ColorMatrixColorFilter(buildColorMatrix(recipe))

        // Step 1: Single color matrix grading pass (mutable ARGB_8888)
        val matrixGraded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(matrixGraded).drawBitmap(
            source,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.colorFilter = colorFilter
            },
        )

        // Step 2: Single smooth continuous Selective HSL pass (ZERO hard cutoffs!)
        val isSkyGreenBoost = recipe.styleName.contains("Sky", ignoreCase = true) ||
            recipe.styleName.contains("Vibrant", ignoreCase = true) ||
            recipe.styleName.contains("Emerald", ignoreCase = true)
        val isMoody = recipe.styleName.contains("Moody", ignoreCase = true)
        val skyBoost = when {
            isSkyGreenBoost -> 0.85f
            isMoody -> 0.25f
            else -> 0.45f
        }
        val greenBoost = when {
            isSkyGreenBoost -> 0.90f
            isMoody -> 0.20f
            else -> 0.45f
        }
        val gradedFull = applySelectiveOutdoorHsl(
            src = matrixGraded,
            skyBoost = skyBoost,
            greenBoost = greenBoost,
            blackDepth = when {
                isSkyGreenBoost -> 0.22f
                isMoody -> 0.30f
                else -> 0.14f
            },
        )
        if (gradedFull != matrixGraded) matrixGraded.recycle()

        // Step 3: Sharp foreground with luminance-only halo-free Unsharp Mask
        val sharpFg = ensureMutable(
            if (recipe.sharpness > 0.05f) {
                applyUnsharpMask(gradedFull, amount = recipe.sharpness * 0.72f)
            } else {
                gradedFull.copy(Bitmap.Config.ARGB_8888, true)
            },
        )

        // Step 4: Gentle midtone-gated neutral subject lift (never turns dark hair/jacket milky)
        if (recipe.faceLift > 0.03f) {
            applyMidtoneSubjectLift(
                target = sharpFg,
                amount = recipe.faceLift.coerceIn(0f, 0.38f),
                personMask = personMask,
            )
        }

        // Step 5: Composite sharp foreground over normalized masked bokeh from gradedFull
        // (NO second colorFilter, NO second HSL pass, NO dark/bright bleed from hair!)
        val output: Bitmap = if (personMask != null && !personMask.isRecycled && recipe.backgroundBlur > 0.04f) {
            val bokehBg = buildNormalizedBokehBackground(
                gradedFull = gradedFull,
                personMask = personMask,
                blurAmount = recipe.backgroundBlur.coerceIn(0f, 1f),
            )
            gradedFull.recycle()

            val canvas = Canvas(bokehBg)
            val subjectOnly = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val sc = Canvas(subjectOnly)
            sc.drawBitmap(sharpFg, 0f, 0f, null)
            sharpFg.recycle()

            val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            sc.drawBitmap(personMask, 0f, 0f, cutPaint)
            canvas.drawBitmap(subjectOnly, 0f, 0f, null)
            subjectOnly.recycle()
            bokehBg
        } else {
            gradedFull.recycle()
            sharpFg
        }

        val finalMutable = ensureMutable(output)
        if (recipe.vignette > 0.03f) {
            val vigRadius = (max(w, h) * 0.85f).coerceAtLeast(100f)
            val edgeAlpha = (recipe.vignette * 95f).roundToInt().coerceIn(0, 95)
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f,
                    h / 2f,
                    vigRadius,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(edgeAlpha, 8, 12, 14)),
                    floatArrayOf(0f, 0.62f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            Canvas(finalMutable).drawRect(0f, 0f, w.toFloat(), h.toFloat(), vigPaint)
        }
        finalMutable
    }

    /**
     * Smooth Continuous Selective HSL & Vibrance (ZERO hard if-thresholds = ZERO banding!):
     * - Every adjustment is multiplied by continuous smoothStep gates on hue, saturation & luma.
     * - Neutral grey/overcast clouds stay clean white-blue instead of jumping into blocky purple!
     * - Real green grass & trees gently shift cleaner toward fresh emerald/lime.
     * - South Asian skin tones (8°..44°) stay completely clean and protected from red/orange cast.
     */
    private fun applySelectiveOutdoorHsl(
        src: Bitmap,
        skyBoost: Float,
        greenBoost: Float,
        blackDepth: Float,
    ): Bitmap {
        val w = src.width
        val h = src.height
        val count = w * h
        val pix = IntArray(count)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val hsv = FloatArray(3)

        for (i in 0 until count) {
            val c = pix[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF

            Color.RGBToHSV(r, g, b, hsv)
            var hue = hsv[0]
            var sat = hsv[1]
            var value = hsv[2]

            // Natural Vibrance (lifts dull real colors softly without blowing out skin or grey sky)
            val vibranceGate = smoothStep(0.06f, 0.25f, sat) * (1f - smoothStep(0.65f, 0.96f, sat))
            val skinProtect = hueBell(hue, center = 24f, halfWidth = 24f)
            sat = (sat + 0.08f * vibranceGate * (1f - skinProtect * 0.85f)).coerceIn(0f, 0.95f)

            // Blue Sky & Cool Water (smooth bell centered at 212°, STRICT saturation gate so grey stays clean!)
            val skyHueW = hueBell(hue, center = 212f, halfWidth = 42f)
            val skySatGate = smoothStep(0.10f, 0.34f, sat)
            val skyValGate = smoothStep(0.20f, 0.45f, value)
            val skyW = skyBoost * skyHueW * skySatGate * skyValGate
            if (skyW > 0.001f) {
                sat = (sat + 0.16f * skyW).coerceIn(0f, 0.88f)
                value = (value * (1f - 0.035f * skyW)).coerceIn(0f, 1f)
            }

            // Lush Fresh Foliage Greens (smooth bell centered at 112°, gated smoothly!)
            val greenHueW = hueBell(hue, center = 112f, halfWidth = 52f)
            val greenSatGate = smoothStep(0.10f, 0.30f, sat)
            val greenValGate = smoothStep(0.10f, 0.32f, value)
            val greenW = greenBoost * greenHueW * greenSatGate * greenValGate
            if (greenW > 0.001f) {
                // Gentle pull from muddy yellow-green toward clean fresh emerald
                val targetHue = 118f
                hue += (targetHue - hue) * (0.14f * greenW)
                sat = (sat + 0.18f * greenW).coerceIn(0f, 0.88f)
                value = (value + 0.025f * greenW).coerceIn(0f, 1f)
            }

            // Crisp Sunny Yellow Accents (e.g. jacket stripes, flowers — never touches skin!)
            val yellowW = greenBoost * hueBell(hue, center = 56f, halfWidth = 14f) * smoothStep(0.32f, 0.58f, sat)
            if (yellowW > 0.001f) {
                sat = (sat + 0.09f * yellowW).coerceIn(0f, 0.94f)
                value = (value + 0.02f * yellowW).coerceIn(0f, 1f)
            }

            // Protect skin tones: remove excessive harsh redness smoothly
            val skinW = skinProtect * smoothStep(0.16f, 0.42f, sat)
            if (skinW > 0.001f) {
                sat = (sat * (1f - 0.05f * skinW)).coerceIn(0f, 0.85f)
            }

            // Subtle silky S-curve depth (crisp blacks & clean bright whites, never crushed)
            if (blackDepth > 0.01f) {
                val s = value * value * (3f - 2f * value)
                val mix = (blackDepth * 0.22f).coerceIn(0f, 0.14f)
                value = (value * (1f - mix) + s * mix).coerceIn(0f, 1f)
            }

            hsv[0] = ((hue % 360f) + 360f) % 360f
            hsv[1] = sat
            hsv[2] = value
            pix[i] = Color.HSVToColor(0xFF, hsv)
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Gentle luminance-only midtone lift on the subject so faces glow naturally
     * while deep black hair, eyebrows, sunglasses and dark jackets stay rich jet black.
     */
    private fun applyMidtoneSubjectLift(
        target: Bitmap,
        amount: Float,
        personMask: Bitmap?,
    ) {
        val w = target.width
        val h = target.height
        val count = w * h
        val pix = IntArray(count)
        target.getPixels(pix, 0, w, 0, 0, w, h)

        val maskPix: IntArray? = if (personMask != null && !personMask.isRecycled) {
            IntArray(count).also { mp ->
                val aligned = if (personMask.width == w && personMask.height == h) {
                    personMask
                } else {
                    Bitmap.createScaledBitmap(personMask, w, h, true)
                }
                aligned.getPixels(mp, 0, w, 0, 0, w, h)
                if (aligned != personMask) aligned.recycle()
            }
        } else {
            null
        }

        val gain = (amount * 0.18f).coerceIn(0f, 0.08f)
        val cx = w * 0.5f
        val cy = h * 0.42f
        val maxR = max(w, h) * 0.55f

        for (i in 0 until count) {
            val weight = if (maskPix != null) {
                ((maskPix[i] ushr 24) and 0xFF) / 255f
            } else {
                val x = (i % w) - cx
                val y = (i / w) - cy
                val d = kotlin.math.sqrt(x * x + y * y) / maxR
                (1f - smoothStep(0.15f, 1.0f, d)) * 0.65f
            }
            if (weight < 0.02f) continue

            val c = pix[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            // Protect deep shadows (<0.18) and bright highlights (>0.88) from milky wash or clipping
            val midtoneGate = smoothStep(0.14f, 0.40f, lum) * (1f - smoothStep(0.76f, 0.96f, lum))
            val boost = 1f + gain * weight * midtoneGate
            val nr = (r * boost).roundToInt().coerceIn(0, 255)
            val ng = (g * boost).roundToInt().coerceIn(0, 255)
            val nb = (b * boost).roundToInt().coerceIn(0, 255)
            pix[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
        target.setPixels(pix, 0, w, 0, 0, w, h)
    }

    /**
     * Normalized Masked DSLR Bokeh (Apple/Pixel Portrait Mode style):
     * Computes blur(bgColor * bgWeight) / blur(bgWeight) using a 3-pass separable box blur
     * (true Gaussian approximation) directly on the already-graded image.
     * Result: creamy recognizable optical bokeh with ZERO halo bleed from hair or shoulders!
     */
    private fun buildNormalizedBokehBackground(
        gradedFull: Bitmap,
        personMask: Bitmap,
        blurAmount: Float,
    ): Bitmap {
        val w = gradedFull.width
        val h = gradedFull.height
        val scale = (0.48f - blurAmount * 0.20f).coerceIn(0.26f, 0.48f)
        val sw = (w * scale).roundToInt().coerceAtLeast(48)
        val sh = (h * scale).roundToInt().coerceAtLeast(48)

        val smallImg = Bitmap.createScaledBitmap(gradedFull, sw, sh, true)
        val smallMask = Bitmap.createScaledBitmap(personMask, sw, sh, true)
        val count = sw * sh
        val imgPix = IntArray(count)
        val maskPix = IntArray(count)
        smallImg.getPixels(imgPix, 0, sw, 0, 0, sw, sh)
        smallMask.getPixels(maskPix, 0, sw, 0, 0, sw, sh)
        smallImg.recycle()
        smallMask.recycle()

        val sumR = FloatArray(count)
        val sumG = FloatArray(count)
        val sumB = FloatArray(count)
        val sumW = FloatArray(count)

        for (i in 0 until count) {
            val fgAlpha = ((maskPix[i] ushr 24) and 0xFF) / 255f
            // Exclude person pixels strongly so dark hair/clothes never bleed outward into sky/river
            val bgW = ((1f - fgAlpha) * (1f - fgAlpha)).coerceIn(0f, 1f)
            val c = imgPix[i]
            sumR[i] = ((c ushr 16) and 0xFF) * bgW
            sumG[i] = ((c ushr 8) and 0xFF) * bgW
            sumB[i] = (c and 0xFF) * bgW
            sumW[i] = bgW
        }

        val radius = (2 + (blurAmount * 4f).roundToInt()).coerceIn(2, 6)
        val tmp = FloatArray(count)
        // 3 passes approximate a true silky Gaussian lens bokeh kernel
        repeat(3) {
            boxBlurFloatChannel(sumR, tmp, sw, sh, radius)
            boxBlurFloatChannel(sumG, tmp, sw, sh, radius)
            boxBlurFloatChannel(sumB, tmp, sw, sh, radius)
            boxBlurFloatChannel(sumW, tmp, sw, sh, radius)
        }

        val outPix = IntArray(count)
        for (i in 0 until count) {
            val wt = sumW[i]
            if (wt > 0.01f) {
                val r = (sumR[i] / wt).roundToInt().coerceIn(0, 255)
                val g = (sumG[i] / wt).roundToInt().coerceIn(0, 255)
                val b = (sumB[i] / wt).roundToInt().coerceIn(0, 255)
                outPix[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            } else {
                outPix[i] = imgPix[i]
            }
        }

        val smallBokeh = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        smallBokeh.setPixels(outPix, 0, sw, 0, 0, sw, sh)
        val fullBokeh = Bitmap.createScaledBitmap(smallBokeh, w, h, true)
        if (fullBokeh != smallBokeh) smallBokeh.recycle()
        return ensureMutable(fullBokeh)
    }

    private fun boxBlurFloatChannel(data: FloatArray, tmp: FloatArray, w: Int, h: Int, radius: Int) {
        val norm = 1f / (radius * 2 + 1)
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (dx in -radius..radius) {
                sum += data[row + dx.coerceIn(0, w - 1)]
            }
            for (x in 0 until w) {
                tmp[row + x] = sum * norm
                val remX = (x - radius).coerceIn(0, w - 1)
                val addX = (x + radius + 1).coerceIn(0, w - 1)
                sum += data[row + addX] - data[row + remX]
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var sum = 0f
            for (dy in -radius..radius) {
                sum += tmp[dy.coerceIn(0, h - 1) * w + x]
            }
            for (y in 0 until h) {
                data[y * w + x] = sum * norm
                val remY = (y - radius).coerceIn(0, h - 1)
                val addY = (y + radius + 1).coerceIn(0, h - 1)
                sum += tmp[addY * w + x] - tmp[remY * w + x]
            }
        }
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Smooth raised-cosine circular hue bell returning 1.0 at center and 0.0 outside ±halfWidth. */
    private fun hueBell(hue: Float, center: Float, halfWidth: Float): Float {
        var diff = kotlin.math.abs(hue - center)
        if (diff > 180f) diff = 360f - diff
        if (diff >= halfWidth) return 0f
        val t = diff / halfWidth
        return 0.5f * (1f + kotlin.math.cos(t * kotlin.math.PI.toFloat()))
    }

    /**
     * Halo-free luminance-only Unsharp Mask sharpening (ALWAYS returns a MUTABLE Bitmap!).
     */
    private fun applyUnsharpMask(src: Bitmap, amount: Float): Bitmap {
        val safeAmount = amount.coerceIn(0f, 0.85f)
        if (safeAmount < 0.04f) return ensureMutable(src)
        val w = src.width
        val h = src.height
        val count = w * h

        val bw = (w / 2).coerceAtLeast(24)
        val bh = (h / 2).coerceAtLeast(24)
        val half = Bitmap.createScaledBitmap(src, bw, bh, true)
        val blurredHalf = fastBoxBlur(half, radius = 1)
        if (half != blurredHalf) half.recycle()
        val blurred = Bitmap.createScaledBitmap(blurredHalf, w, h, true)
        blurredHalf.recycle()

        val origPix = IntArray(count)
        val blurPix = IntArray(count)
        src.getPixels(origPix, 0, w, 0, 0, w, h)
        blurred.getPixels(blurPix, 0, w, 0, 0, w, h)
        blurred.recycle()

        val outPix = IntArray(count)
        for (i in 0 until count) {
            val o = origPix[i]
            val b = blurPix[i]
            val oR = (o ushr 16) and 0xFF
            val oG = (o ushr 8) and 0xFF
            val oB = o and 0xFF

            val oLum = 0.299f * oR + 0.587f * oG + 0.114f * oB
            val bLum = 0.299f * ((b ushr 16) and 0xFF) +
                0.587f * ((b ushr 8) and 0xFF) +
                0.114f * (b and 0xFF)
            val dLum = (oLum - bLum).coerceIn(-22f, 22f)
            // Soft coring avoids sharpening flat sky noise while crisping eyes/hair/fabric
            val core = smoothStep(3f, 11f, kotlin.math.abs(dLum))
            if (core > 0.01f) {
                val shift = (dLum * safeAmount * core).roundToInt()
                val nR = (oR + shift).coerceIn(0, 255)
                val nG = (oG + shift).coerceIn(0, 255)
                val nB = (oB + shift).coerceIn(0, 255)
                outPix[i] = (0xFF shl 24) or (nR shl 16) or (nG shl 8) or nB
            } else {
                outPix[i] = o
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPix, 0, w, 0, 0, w, h)
        return out
    }

    private fun buildColorMatrix(recipe: PhotoEditRecipe): ColorMatrix {
        val sat = ColorMatrix().apply { setSaturation(recipe.saturation.coerceIn(0.84f, 1.24f)) }
        val c = recipe.contrast.coerceIn(0.94f, 1.22f)
        val b = recipe.brightness.coerceIn(-0.14f, 0.16f) * 255f
        val wShift = recipe.warmth.coerceIn(-0.12f, 0.12f)
        val warmR = wShift * 10f
        val warmG = wShift * 1f
        val warmB = -wShift * 14f
        val translate = 128f * (1f - c) + b
        val adjust = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, translate + warmR,
                0f, c, 0f, 0f, translate + warmG,
                0f, 0f, c, 0f, translate + warmB,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.postConcat(adjust)
        return sat
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)

        repeat(2) {
            // Horizontal pass
            for (y in 0 until h) {
                var rs = 0
                var gs = 0
                var bs = 0
                val rowOffset = y * w
                val count = radius * 2 + 1
                for (dx in -radius..radius) {
                    val x = dx.coerceIn(0, w - 1)
                    val p = pix[rowOffset + x]
                    rs += Color.red(p)
                    gs += Color.green(p)
                    bs += Color.blue(p)
                }
                for (x in 0 until w) {
                    tmp[rowOffset + x] = Color.rgb(rs / count, gs / count, bs / count)
                    val removeX = (x - radius).coerceIn(0, w - 1)
                    val addX = (x + radius + 1).coerceIn(0, w - 1)
                    val pRem = pix[rowOffset + removeX]
                    val pAdd = pix[rowOffset + addX]
                    rs += Color.red(pAdd) - Color.red(pRem)
                    gs += Color.green(pAdd) - Color.green(pRem)
                    bs += Color.blue(pAdd) - Color.blue(pRem)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var rs = 0
                var gs = 0
                var bs = 0
                val count = radius * 2 + 1
                for (dy in -radius..radius) {
                    val y = dy.coerceIn(0, h - 1)
                    val p = tmp[y * w + x]
                    rs += Color.red(p)
                    gs += Color.green(p)
                    bs += Color.blue(p)
                }
                for (y in 0 until h) {
                    pix[y * w + x] = Color.rgb(rs / count, gs / count, bs / count)
                    val removeY = (y - radius).coerceIn(0, h - 1)
                    val addY = (y + radius + 1).coerceIn(0, h - 1)
                    val pRem = tmp[removeY * w + x]
                    val pAdd = tmp[addY * w + x]
                    rs += Color.red(pAdd) - Color.red(pRem)
                    gs += Color.green(pAdd) - Color.green(pRem)
                    bs += Color.blue(pAdd) - Color.blue(pRem)
                }
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        return out
    }

    suspend fun saveBitmapToCache(
        context: Context,
        bitmap: Bitmap,
        prefix: String = "TAMIM_AI",
    ): Result<PendingMediaPayload> = withContext(Dispatchers.IO) {
        try {
            val exportDir = File(context.cacheDir, "api_exports").apply { mkdirs() }
            val filename = "${prefix}_${System.currentTimeMillis()}.jpg"
            val outFile = File(exportDir, filename)
            FileOutputStream(outFile).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
                if (!ok) throw IllegalStateException("ছবি JPEG ফাইল তৈরি করা যায়নি।")
            }
            Result.success(
                PendingMediaPayload(
                    cacheFile = outFile,
                    displayName = filename,
                    mimeType = "image/jpeg",
                    sizeBytes = outFile.length(),
                    kind = MediaKind.PHOTO,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun copyFileToGallery(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val safeName = sanitizeDownloadFileName(displayName, mimeType)
            val safeMime = mimeType.ifBlank { "application/octet-stream" }.lowercase()
            val resolver = context.contentResolver
            val (collection, relativePath) = when {
                safeMime.startsWith("image/") -> {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/TamimAutoEditAI"
                }
                safeMime.startsWith("video/") -> {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/TamimAutoEditAI"
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/TamimAutoEditAI"
                }
                else -> {
                    // API 24–28 fallback without broad storage permissions: keep in app-specific external downloads
                    val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "TamimAutoEditAI")
                        .apply { mkdirs() }
                    val target = File(fallbackDir, safeName)
                    FileInputStream(sourceFile).use { inp ->
                        FileOutputStream(target).use { out -> inp.copyTo(out) }
                    }
                    return@withContext Result.success(Uri.fromFile(target))
                }
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, safeMime)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }

            val uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("গ্যালারিতে ফাইল তৈরি করা যায়নি।")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { inp -> inp.copyTo(out) }
            } ?: throw IllegalStateException("ফাইল সেভ করতে ব্যর্থ।")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            Result.success(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveBytesToGallery(
        context: Context,
        bytes: ByteArray,
        displayName: String,
        mimeType: String,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "api_exports").apply { mkdirs() }
        val tempFile = File(tempDir, "dl_${System.currentTimeMillis()}_${sanitizeDownloadFileName(displayName, mimeType)}")
        try {
            FileOutputStream(tempFile).use { it.write(bytes) }
            copyFileToGallery(context, tempFile, displayName, mimeType)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempFile.delete()
        }
    }

    fun sanitizeDownloadFileName(rawName: String, mimeType: String): String {
        val cleaned = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_', ' ')
            .take(80)
        val ext = when {
            cleaned.contains('.') -> ""
            mimeType.startsWith("image/png", true) -> ".png"
            mimeType.startsWith("image/webp", true) -> ".webp"
            mimeType.startsWith("image/", true) -> ".jpg"
            mimeType.startsWith("video/", true) -> ".mp4"
            else -> ".bin"
        }
        val base = cleaned.ifBlank { "TAMIM_AI_${System.currentTimeMillis()}" }
        return "$base$ext"
    }

    suspend fun saveBitmapToGallery(context: Context, bitmap: Bitmap, prefix: String = "TAMIM_AI"): Result<Uri> =
        withContext(Dispatchers.IO) {
            try {
                val filename = "${prefix}_${System.currentTimeMillis()}.jpg"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TamimAutoEditAI")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("গ্যালারিতে ফাইল তৈরি করা যায়নি।")
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
                } ?: throw IllegalStateException("ছবি সেভ করতে ব্যর্থ।")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                Result.success(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // --- VIDEO INSPECTION & MEDIA3 EXPORT ---

    suspend fun inspectVideo(context: Context, uri: Uri, frameCount: Int = 6): VideoInspectionResult =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(1000L) ?: 10_000L
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 1080
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 1920

                val safeCount = frameCount.coerceIn(3, 8)
                val frames = buildList {
                    for (i in 0 until safeCount) {
                        val fraction = if (safeCount == 1) 0.5 else (i + 0.5) / safeCount.toDouble()
                        val timeUs = (durationMs * 1000.0 * fraction).toLong()
                        val rawFrame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (rawFrame != null) {
                            val scaled = downscaleForAi(rawFrame, maxDim = 512)
                            if (scaled != rawFrame) rawFrame.recycle()
                            add(scaled)
                        }
                    }
                }
                if (frames.isEmpty()) {
                    throw IllegalStateException("ভিডিও থেকে ফ্রেম পড়া যায়নি। অন্য একটি MP4 ভিডিও নির্বাচন করুন।")
                }
                VideoInspectionResult(durationMs = durationMs, width = width, height = height, keyframes = frames)
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

    /**
     * Verified Media3 1.11.2 effect chain (exact 1:1 parity between ExoPlayer preview & MP4 export):
     * - HslAdjustment: saturation (-100..100, 0 = neutral), lightness (-100..100, 0 = neutral)
     * - Contrast: (-1..1, 0 = neutral)
     * - RgbAdjustment: clean channel scaling (1.0 = neutral) for crisp Sky & Green without red wash!
     */
    @OptIn(UnstableApi::class)
    fun buildVideoColorEffects(
        brightness: Float,
        contrast: Float,
        saturation: Float,
        warmth: Float,
        fade: Float,
    ): List<Effect> {
        val satDelta = ((saturation - 1f) * 55f).coerceIn(-35f, 45f)
        val lightDelta = (brightness * 28f + fade * 4f).coerceIn(-18f, 18f)
        val contrastDelta = ((contrast - 1f) * 0.55f).coerceIn(-0.22f, 0.30f)

        val w = warmth.coerceIn(-0.25f, 0.25f)
        val rScale = (1f + w * 0.16f).coerceIn(0.88f, 1.10f)
        val gScale = (1f + (if (w < 0f) 0.04f else 0.02f)).coerceIn(0.92f, 1.08f)
        val bScale = (1f - w * 0.22f).coerceIn(0.90f, 1.14f)

        return listOf(
            HslAdjustment.Builder()
                .adjustSaturation(satDelta)
                .adjustLightness(lightDelta)
                .build(),
            Contrast(contrastDelta),
            RgbAdjustment.Builder()
                .setRedScale(rScale)
                .setGreenScale(gScale)
                .setBlueScale(bScale)
                .build(),
        )
    }

    @OptIn(UnstableApi::class)
    suspend fun exportEditedVideoToCache(
        context: Context,
        inputUri: Uri,
        plan: VideoEditPlan,
        onProgress: (Float) -> Unit,
    ): Result<PendingMediaPayload> {
        val exportDir = File(context.cacheDir, "api_exports").apply { mkdirs() }
        val filename = "TAMIM_CINEMA_${System.currentTimeMillis()}.mp4"
        val outputFile = File(exportDir, filename)
        return try {
            withContext(Dispatchers.Main) {
                val clipConfig = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(plan.trimStartMs.coerceAtLeast(0L))
                    .setEndPositionMs(plan.trimEndMs.coerceAtLeast(plan.trimStartMs + 500L))
                    .build()

                val mediaItem = MediaItem.Builder()
                    .setUri(inputUri)
                    .setClippingConfiguration(clipConfig)
                    .build()

                val videoEffects = buildVideoColorEffects(
                    brightness = plan.brightness,
                    contrast = plan.contrast,
                    saturation = plan.saturation,
                    warmth = plan.warmth,
                    fade = plan.fade,
                ).toMutableList()

                val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
                val targetSpeed = plan.suggestedGlobalSpeed.coerceIn(0.5f, 1.5f)
                if (kotlin.math.abs(targetSpeed - 1f) > 0.02f) {
                    videoEffects.add(SpeedChangeEffect(targetSpeed))
                    audioProcessors.add(SonicAudioProcessor().apply { setSpeed(targetSpeed) })
                }

                val editedItem = EditedMediaItem.Builder(mediaItem)
                    .setEffects(Effects(audioProcessors, videoEffects))
                    .build()

                val composition = Composition.Builder(
                    androidx.media3.transformer.EditedMediaItemSequence.Builder(editedItem).build(),
                ).build()

                var isDone = false
                val progressHolder = ProgressHolder()
                lateinit var transformer: Transformer

                suspendCancellableCoroutine<ExportResult> { cont ->
                    transformer = Transformer.Builder(context)
                        .setVideoMimeType(MimeTypes.VIDEO_H264)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .addListener(
                            object : Transformer.Listener {
                                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                    isDone = true
                                    if (cont.isActive) cont.resume(exportResult)
                                }

                                override fun onError(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException,
                                ) {
                                    isDone = true
                                    if (cont.isActive) cont.resumeWithException(exportException)
                                }
                            },
                        )
                        .build()

                    transformer.start(composition, outputFile.absolutePath)

                    cont.invokeOnCancellation {
                        isDone = true
                        transformer.cancel()
                    }

                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    val ticker = object : Runnable {
                        override fun run() {
                            if (isDone) return
                            val state = transformer.getProgress(progressHolder)
                            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                                onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.99f))
                            }
                            handler.postDelayed(this, 250L)
                        }
                    }
                    handler.postDelayed(ticker, 200L)
                }

                onProgress(1f)
                delay(50)
                Result.success(
                    PendingMediaPayload(
                        cacheFile = outputFile,
                        displayName = filename,
                        mimeType = "video/mp4",
                        sizeBytes = outputFile.length(),
                        kind = MediaKind.VIDEO,
                    ),
                )
            }
        } catch (e: CancellationException) {
            outputFile.delete()
            throw e
        } catch (e: Exception) {
            outputFile.delete()
            Result.failure(e)
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun exportEditedVideoToGallery(
        context: Context,
        inputUri: Uri,
        plan: VideoEditPlan,
        onProgress: (Float) -> Unit,
    ): Result<Uri> {
        val cached = exportEditedVideoToCache(context, inputUri, plan, onProgress)
        return cached.fold(
            onSuccess = { payload ->
                try {
                    copyFileToGallery(context, payload.cacheFile, payload.displayName, payload.mimeType)
                } finally {
                    payload.cacheFile.delete()
                }
            },
            onFailure = { Result.failure(it) },
        )
    }
}
