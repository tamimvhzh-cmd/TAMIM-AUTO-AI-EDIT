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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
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
     * Pro Offline DSLR Outdoor Portrait Pipeline (Crash-Safe, Always Mutable):
     * 1) Neutral skin-safe tone/contrast matrix + clean black-point S-curve
     * 2) Selective HSL shaping (vivid azure sky + fresh emerald green foliage + shielded skin hues!)
     * 3) True mutable pixel-level Unsharp Mask clarity pass (razor-sharp eyes, hair, shirt)
     * 4) Optional neutral portrait subject exposure lift (zero orange/red glow)
     * 5) Real ML Kit pixel-accurate person cutout with smooth creamy DSLR background bokeh
     */
    suspend fun applyPhotoRecipe(
        source: Bitmap,
        recipe: PhotoEditRecipe,
        personMask: Bitmap? = null,
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val colorFilter = ColorMatrixColorFilter(buildColorMatrix(recipe))

        // Step 1: Graded sharp foreground source (mutable ARGB_8888)
        val gradedSharp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(gradedSharp).drawBitmap(
            source,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.colorFilter = colorFilter
            },
        )

        // Step 2: Selective Sky & Green HSL pop (skin-protected!) + clean black/white depth
        val isSkyGreenBoost = recipe.styleName.contains("Sky", ignoreCase = true) ||
            recipe.styleName.contains("Vibrant", ignoreCase = true) ||
            recipe.styleName.contains("Emerald", ignoreCase = true)
        val skyBoost = if (isSkyGreenBoost) 1.0f else if (recipe.styleName.contains("Moody", ignoreCase = true)) 0.35f else 0.55f
        val greenBoost = if (isSkyGreenBoost) 1.0f else if (recipe.styleName.contains("Moody", ignoreCase = true)) 0.25f else 0.45f
        val hslSharp = applySelectiveOutdoorHsl(
            src = gradedSharp,
            skyBoost = skyBoost,
            greenBoost = greenBoost,
            blackDepth = if (isSkyGreenBoost) 0.28f else 0.14f,
        )
        if (hslSharp != gradedSharp) gradedSharp.recycle()

        // Step 3: True Unsharp Mask Clarity Pass (guaranteed MUTABLE output!)
        val clarifiedSharp = ensureMutable(
            if (recipe.sharpness > 0.05f) {
                applyUnsharpMask(hslSharp, amount = recipe.sharpness * 1.1f).also {
                    if (it != hslSharp) hslSharp.recycle()
                }
            } else {
                hslSharp
            },
        )

        // Step 4: Gentle neutral subject exposure lift (no orange/red wash)
        if (recipe.faceLift > 0.03f) {
            val liftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                val liftAmount = (recipe.faceLift * 0.18f).coerceIn(0f, 0.12f)
                this.colorFilter = ColorMatrixColorFilter(
                    ColorMatrix(
                        floatArrayOf(
                            1f + liftAmount, 0f, 0f, 0f, liftAmount * 12f,
                            0f, 1f + liftAmount, 0f, 0f, liftAmount * 12f,
                            0f, 0f, 1f + liftAmount, 0f, liftAmount * 13f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    ),
                )
            }
            if (personMask != null && !personMask.isRecycled) {
                val lifted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val lc = Canvas(lifted)
                lc.drawBitmap(clarifiedSharp, 0f, 0f, liftPaint)
                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                }
                lc.drawBitmap(personMask, 0f, 0f, maskPaint)
                Canvas(clarifiedSharp).drawBitmap(lifted, 0f, 0f, null)
                lifted.recycle()
            } else {
                val lifted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val lc = Canvas(lifted)
                lc.drawBitmap(clarifiedSharp, 0f, 0f, liftPaint)
                val softMask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = RadialGradient(
                        w / 2f,
                        h * 0.45f,
                        max(w, h) * 0.55f,
                        intArrayOf(Color.WHITE, Color.argb(110, 255, 255, 255), Color.TRANSPARENT),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                lc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), softMask)
                Canvas(clarifiedSharp).drawBitmap(lifted, 0f, 0f, null)
                lifted.recycle()
            }
        }

        // Step 5: Composite real ML Kit DSLR background blur behind sharp person cutout
        val output: Bitmap = if (personMask != null && !personMask.isRecycled && recipe.backgroundBlur > 0.04f) {
            val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(base)

            // Build graded+HSL background with smooth creamy multi-pass DSLR bokeh
            val blurScale = (0.34f - recipe.backgroundBlur * 0.21f).coerceIn(0.11f, 0.34f)
            val sw = (w * blurScale).roundToInt().coerceAtLeast(32)
            val sh = (h * blurScale).roundToInt().coerceAtLeast(32)
            val small = Bitmap.createScaledBitmap(source, sw, sh, true)
            val radius = (2 + (recipe.backgroundBlur * 8f).roundToInt()).coerceIn(2, 11)
            val blurredSmall = fastBoxBlur(small, radius = radius)
            if (small != blurredSmall) small.recycle()
            val gradedBgSmall = applySelectiveOutdoorHsl(
                src = blurredSmall,
                skyBoost = skyBoost * 1.15f,
                greenBoost = greenBoost * 1.15f,
                blackDepth = if (isSkyGreenBoost) 0.22f else 0.10f,
            )
            if (gradedBgSmall != blurredSmall) blurredSmall.recycle()
            val blurredFull = Bitmap.createScaledBitmap(gradedBgSmall, w, h, true)
            if (blurredFull != gradedBgSmall) gradedBgSmall.recycle()

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.colorFilter = colorFilter
            }
            canvas.drawBitmap(blurredFull, 0f, 0f, bgPaint)
            blurredFull.recycle()

            // Layer razor-sharp person silhouette cleanly on top of creamy bokeh background
            val subjectOnly = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val sc = Canvas(subjectOnly)
            sc.drawBitmap(clarifiedSharp, 0f, 0f, null)
            val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            sc.drawBitmap(personMask, 0f, 0f, cutPaint)
            canvas.drawBitmap(subjectOnly, 0f, 0f, null)
            subjectOnly.recycle()
            clarifiedSharp.recycle()
            base
        } else {
            clarifiedSharp
        }

        val finalMutable = ensureMutable(output)
        if (recipe.vignette > 0.03f) {
            val vigRadius = (max(w, h) * 0.82f).coerceAtLeast(100f)
            val edgeAlpha = (recipe.vignette * 125f).roundToInt().coerceIn(0, 120)
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f,
                    h / 2f,
                    vigRadius,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(edgeAlpha, 6, 10, 12)),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            Canvas(finalMutable).drawRect(0f, 0f, w.toFloat(), h.toFloat(), vigPaint)
        }
        finalMutable
    }

    /**
     * Selective HSL Outdoor Enhancer (modeled after DSLR Sky-Blue & Fresh-Green portraits):
     * - Sky Blues (188°..252°): rich clean azure saturation & crisp brightness
     * - Foliage Greens (68°..165°): vibrant fresh emerald/lime green pop
     * - Warm Yellows (44°..68°): slight crisp accent lift
     * - Skin Hues (8°..44°): strictly PROTECTED so faces never turn red or orange
     * - Gentle shadow depth so black jackets look rich & whites stay bright clean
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
            val hue = hsv[0]
            var sat = hsv[1]
            var value = hsv[2]

            when {
                // Blue Sky & River Water (185°..255°): vibrant clean azure sky pop
                hue in 185f..255f && sat > 0.08f && value > 0.22f -> {
                    val weight = skyBoost * (1f - kotlin.math.abs(hue - 218f) / 45f).coerceIn(0.2f, 1f)
                    sat = (sat + 0.22f * weight).coerceIn(0f, 0.94f)
                    value = (value * (1f - 0.05f * weight)).coerceIn(0f, 1f)
                }
                // Lush Fresh Greens (68°..165°): crisp emerald/lime foliage pop
                hue in 68f..165f && sat > 0.09f && value > 0.14f -> {
                    val weight = greenBoost * (1f - kotlin.math.abs(hue - 108f) / 60f).coerceIn(0.25f, 1f)
                    sat = (sat + 0.24f * weight).coerceIn(0f, 0.92f)
                    value = (value + 0.03f * weight).coerceIn(0f, 1f)
                }
                // Yellow accent details (44°..68°): crisp sunny pop without affecting skin
                hue in 44f..68f && sat > 0.28f -> {
                    sat = (sat + 0.10f * greenBoost).coerceIn(0f, 0.95f)
                    value = (value + 0.02f * greenBoost).coerceIn(0f, 1f)
                }
                // Skin tones (8°..44°): keep completely clean & reduce excess redness slightly
                hue in 8f..44f && sat > 0.18f -> {
                    sat = (sat * 0.96f).coerceIn(0f, 0.85f)
                }
            }

            // Gentle S-curve depth (rich blacks on dark jackets, clean crisp highlights on white scarves)
            if (blackDepth > 0.01f) {
                val pivot = value - 0.45f
                value = (value + pivot * blackDepth * 0.22f).coerceIn(0f, 1f)
            }

            hsv[1] = sat
            hsv[2] = value
            pix[i] = Color.HSVToColor(0xFF, hsv)
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Genuine pixel-level Unsharp Mask sharpening (ALWAYS returns a MUTABLE Bitmap!).
     */
    private fun applyUnsharpMask(src: Bitmap, amount: Float): Bitmap {
        val safeAmount = amount.coerceIn(0f, 1.35f)
        if (safeAmount < 0.04f) return ensureMutable(src)
        val w = src.width
        val h = src.height
        val count = w * h

        val bw = (w / 2).coerceAtLeast(16)
        val bh = (h / 2).coerceAtLeast(16)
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

            val bR = (b ushr 16) and 0xFF
            val bG = (b ushr 8) and 0xFF
            val bB = b and 0xFF

            val dR = oR - bR
            val dG = oG - bG
            val dB = oB - bB

            val edge = kotlin.math.abs(dR) + kotlin.math.abs(dG) + kotlin.math.abs(dB)
            if (edge > 11) {
                val nR = (oR + dR * safeAmount).roundToInt().coerceIn(0, 255)
                val nG = (oG + dG * safeAmount).roundToInt().coerceIn(0, 255)
                val nB = (oB + dB * safeAmount).roundToInt().coerceIn(0, 255)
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
        val sat = ColorMatrix().apply { setSaturation(recipe.saturation.coerceIn(0.80f, 1.28f)) }
        val c = recipe.contrast.coerceIn(0.92f, 1.28f)
        val b = recipe.brightness.coerceIn(-0.18f, 0.20f) * 255f
        val wShift = recipe.warmth.coerceIn(-0.16f, 0.16f)
        val warmR = wShift * 14f
        val warmG = wShift * 2f
        val warmB = -wShift * 18f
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
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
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
    suspend fun exportEditedVideoToGallery(
        context: Context,
        inputUri: Uri,
        plan: VideoEditPlan,
        onProgress: (Float) -> Unit,
    ): Result<Uri> {
        val outputFile = File(context.cacheDir, "tamim_export_${System.currentTimeMillis()}.mp4")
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

                val exportResult = suspendCancellableCoroutine<ExportResult> { cont ->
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

                    // Poll progress cleanly on main looper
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

                // Move exported MP4 into MediaStore gallery
                val galleryUri = withContext(Dispatchers.IO) {
                    val filename = "TAMIM_CINEMA_${System.currentTimeMillis()}.mp4"
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, filename)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/TamimAutoEditAI")
                            put(MediaStore.Video.Media.IS_PENDING, 1)
                        }
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("ভিডিও গ্যালারিতে তৈরি করা যায়নি।")
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(outputFile).use { input ->
                            input.copyTo(out)
                        }
                    } ?: throw IllegalStateException("ভিডিও সেভ করতে ব্যর্থ।")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear()
                        values.put(MediaStore.Video.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    }
                    uri
                }
                onProgress(1f)
                delay(50)
                Result.success(galleryUri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            outputFile.delete()
        }
    }
}
