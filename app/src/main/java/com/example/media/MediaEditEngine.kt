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
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.RgbMatrix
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

    /**
     * Pro Offline Photo Auto-Edit Pipeline:
     * 1) Pixel-accurate ML Kit person cutout separates subject (sharp) from entire background (creamy DSLR bokeh)
     * 2) Neutral skin-safe color matrix (zero reddish/orange wash)
     * 3) Gentle neutral subject exposure lift (optional Portrait Glow)
     * 4) True pixel-level Unsharp Mask clarity pass (eyes, hair, eyebrows & fabric become crisp HD!)
     * 5) Clean subtle edge vignette
     */
    suspend fun applyPhotoRecipe(
        source: Bitmap,
        recipe: PhotoEditRecipe,
        personMask: Bitmap? = null,
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val colorFilter = ColorMatrixColorFilter(buildColorMatrix(recipe))

        // Step 1: Graded sharp foreground source
        val gradedSharp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(gradedSharp).drawBitmap(
            source,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.colorFilter = colorFilter
            },
        )

        // Step 2: True Unsharp Mask Clarity Pass on sharp subject/frame
        val clarifiedSharp = if (recipe.sharpness > 0.05f) {
            applyUnsharpMask(gradedSharp, amount = recipe.sharpness * 1.15f).also {
                if (it != gradedSharp) gradedSharp.recycle()
            }
        } else {
            gradedSharp
        }

        // Step 3: Subtle neutral exposure lift ONLY on the subject (no orange/red glow!)
        if (recipe.faceLift > 0.03f) {
            val liftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                val liftAmount = (recipe.faceLift * 0.22f).coerceIn(0f, 0.14f)
                this.colorFilter = ColorMatrixColorFilter(
                    ColorMatrix(
                        floatArrayOf(
                            1f + liftAmount, 0f, 0f, 0f, liftAmount * 14f,
                            0f, 1f + liftAmount, 0f, 0f, liftAmount * 14f,
                            0f, 0f, 1f + liftAmount, 0f, liftAmount * 15f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    ),
                )
            }
            if (personMask != null && !personMask.isRecycled) {
                // Apply neutral lift strictly inside the detected person silhouette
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
                // Mild center-soft neutral lift when no person mask is available
                val lifted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val lc = Canvas(lifted)
                lc.drawBitmap(clarifiedSharp, 0f, 0f, liftPaint)
                val softMask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = RadialGradient(
                        w / 2f,
                        h * 0.45f,
                        max(w, h) * 0.55f,
                        intArrayOf(Color.WHITE, Color.argb(140, 255, 255, 255), Color.TRANSPARENT),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                lc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), softMask)
                Canvas(clarifiedSharp).drawBitmap(lifted, 0f, 0f, null)
                lifted.recycle()
            }
        }

        // Step 4: Composite real ML Kit DSLR background blur behind sharp person cutout
        val output: Bitmap = if (personMask != null && !personMask.isRecycled && recipe.backgroundBlur > 0.04f) {
            val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(base)

            // Higher-resolution smooth bokeh pass (eliminates blocky pixelation)
            val blurScale = (0.32f - recipe.backgroundBlur * 0.19f).coerceIn(0.11f, 0.34f)
            val sw = (w * blurScale).roundToInt().coerceAtLeast(32)
            val sh = (h * blurScale).roundToInt().coerceAtLeast(32)
            val small = Bitmap.createScaledBitmap(source, sw, sh, true)
            val radius = (2 + (recipe.backgroundBlur * 7f).roundToInt()).coerceIn(2, 10)
            val blurredSmall = fastBoxBlur(small, radius = radius)
            if (small != blurredSmall) small.recycle()
            val blurredFull = Bitmap.createScaledBitmap(blurredSmall, w, h, true)
            blurredSmall.recycle()

            // Background gets slightly richer depth so sharp person pops naturally
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.colorFilter = colorFilter
            }
            canvas.drawBitmap(blurredFull, 0f, 0f, bgPaint)
            blurredFull.recycle()

            // Cut exact person silhouette out of clarifiedSharp and layer cleanly on top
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

        // Step 5: Clean, subtle cinematic edge vignette
        if (recipe.vignette > 0.03f) {
            val vigRadius = (max(w, h) * 0.80f).coerceAtLeast(100f)
            val edgeAlpha = (recipe.vignette * 135f).roundToInt().coerceIn(0, 130)
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f,
                    h / 2f,
                    vigRadius,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(edgeAlpha, 8, 12, 10)),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            Canvas(output).drawRect(0f, 0f, w.toFloat(), h.toFloat(), vigPaint)
        }

        output
    }

    /**
     * Genuine pixel-level Unsharp Mask sharpening:
     *   output = orig + amount * (orig - localBlur)
     * Gives real crispness to eyes, eyebrows, hair, and clothing without hazy contrast stacking.
     */
    private fun applyUnsharpMask(src: Bitmap, amount: Float): Bitmap {
        val safeAmount = amount.coerceIn(0f, 1.4f)
        if (safeAmount < 0.04f) return src
        val w = src.width
        val h = src.height
        val count = w * h

        // Build lightweight local blur at 1/2 scale for fast, smooth halos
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

            // Threshold noise so flat skin stays smooth while real edges pop crisply
            val edge = kotlin.math.abs(dR) + kotlin.math.abs(dG) + kotlin.math.abs(dB)
            if (edge > 12) {
                val nR = (oR + dR * safeAmount).roundToInt().coerceIn(0, 255)
                val nG = (oG + dG * safeAmount).roundToInt().coerceIn(0, 255)
                val nB = (oB + dB * safeAmount).roundToInt().coerceIn(0, 255)
                outPix[i] = (0xFF shl 24) or (nR shl 16) or (nG shl 8) or nB
            } else {
                outPix[i] = o
            }
        }
        return Bitmap.createBitmap(outPix, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun buildColorMatrix(recipe: PhotoEditRecipe): ColorMatrix {
        val sat = ColorMatrix().apply { setSaturation(recipe.saturation.coerceIn(0.75f, 1.38f)) }
        val c = recipe.contrast.coerceIn(0.90f, 1.32f)
        val b = recipe.brightness.coerceIn(-0.22f, 0.25f) * 255f
        // Gentle white-balance shift (less aggressive than before to prevent red/orange skin)
        val wShift = recipe.warmth.coerceIn(-0.20f, 0.20f)
        val warmR = wShift * 18f
        val warmG = wShift * 2f
        val warmB = -wShift * 22f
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

    @OptIn(UnstableApi::class)
    fun buildVideoColorEffect(
        brightness: Float,
        contrast: Float,
        saturation: Float,
        warmth: Float,
        fade: Float,
    ): Effect = RgbMatrix { _, _ ->
        val c = contrast.coerceIn(0.8f, 1.5f)
        val b = brightness.coerceIn(-0.4f, 0.4f)
        val s = saturation.coerceIn(0.5f, 1.8f)
        val w = warmth.coerceIn(-0.4f, 0.4f)
        val f = fade.coerceIn(0f, 0.3f)

        val lumR = 0.2126f
        val lumG = 0.7152f
        val lumB = 0.0722f

        val sr = (1f - s) * lumR
        val sg = (1f - s) * lumG
        val sb = (1f - s) * lumB

        val rGain = c * (1f + w * 0.24f)
        val gGain = c * (1f + w * 0.04f)
        val bGain = c * (1f - w * 0.24f)

        val offset = 0.5f * (1f - c) + b + f * 0.25f

        // Column-major 4x4 matrix expected by OpenGL / Media3 RgbMatrix
        floatArrayOf(
            (sr + s) * rGain, sg * gGain, sb * bGain, 0f,
            sr * rGain, (sg + s) * gGain, sb * bGain, 0f,
            sr * rGain, sg * gGain, (sb + s) * bGain, 0f,
            offset + w * 0.05f, offset, offset - w * 0.05f, 1f,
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

                val videoEffect = buildVideoColorEffect(
                    brightness = plan.brightness,
                    contrast = plan.contrast,
                    saturation = plan.saturation,
                    warmth = plan.warmth,
                    fade = plan.fade,
                )

                val editedItem = EditedMediaItem.Builder(mediaItem)
                    .setEffects(Effects(emptyList(), listOf(videoEffect)))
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
