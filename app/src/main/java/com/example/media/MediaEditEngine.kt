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
     * Real on-device Photo Auto-Edit Pipeline:
     * 1) ColorMatrix pass (exposure/brightness, contrast, saturation, warmth)
     * 2) Feathered portrait-safe background blur (DSLR bokeh)
     * 3) Face/subject brightening glow lift
     * 4) Crispness sharpening accent & cinematic edge vignette
     */
    suspend fun applyPhotoRecipe(source: Bitmap, recipe: PhotoEditRecipe): Bitmap =
        withContext(Dispatchers.Default) {
            val w = source.width
            val h = source.height
            val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(base)

            // 1. Background blur layer (downsampled blur for high speed & creamy bokeh)
            if (recipe.backgroundBlur > 0.04f) {
                val blurScale = (0.18f - recipe.backgroundBlur * 0.09f).coerceIn(0.06f, 0.20f)
                val sw = (w * blurScale).roundToInt().coerceAtLeast(16)
                val sh = (h * blurScale).roundToInt().coerceAtLeast(16)
                val tiny = Bitmap.createScaledBitmap(source, sw, sh, true)
                val blurredTiny = fastBoxBlur(tiny, radius = (2 + (recipe.backgroundBlur * 6).roundToInt()).coerceIn(2, 9))
                val blurredFull = Bitmap.createScaledBitmap(blurredTiny, w, h, true)
                if (tiny != blurredTiny) tiny.recycle()
                blurredTiny.recycle()

                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(buildColorMatrix(recipe))
                }
                canvas.drawBitmap(blurredFull, 0f, 0f, bgPaint)
                blurredFull.recycle()

                // Subject sharp mask blended seamlessly over bokeh background
                val subjectLayer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val subCanvas = Canvas(subjectLayer)
                val sharpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(buildColorMatrix(recipe))
                }
                subCanvas.drawBitmap(source, 0f, 0f, sharpPaint)

                val cx = w * recipe.faceCenterX
                val cy = h * recipe.faceCenterY
                val radius = max(w, h) * recipe.subjectRadius
                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = RadialGradient(
                        cx,
                        cy,
                        radius.coerceAtLeast(40f),
                        intArrayOf(
                            Color.WHITE,
                            Color.WHITE,
                            Color.argb(110, 255, 255, 255),
                            Color.TRANSPARENT,
                        ),
                        floatArrayOf(0f, 0.52f, 0.78f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                subCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), maskPaint)
                canvas.drawBitmap(subjectLayer, 0f, 0f, null)
                subjectLayer.recycle()
            } else {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(buildColorMatrix(recipe))
                }
                canvas.drawBitmap(source, 0f, 0f, paint)
            }

            // 2. Portrait Face / Skin Brightening Lift
            if (recipe.faceLift > 0.02f) {
                val cx = w * recipe.faceCenterX
                val cy = h * recipe.faceCenterY
                val liftRadius = max(w, h) * (recipe.subjectRadius * 0.85f).coerceAtLeast(0.18f)
                val alpha = (recipe.faceLift * 88f).roundToInt().coerceIn(0, 68)
                val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                    shader = RadialGradient(
                        cx,
                        cy,
                        liftRadius,
                        intArrayOf(
                            Color.argb(alpha, 255, 240, 224),
                            Color.argb((alpha * 0.45f).roundToInt(), 255, 232, 210),
                            Color.TRANSPARENT,
                        ),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), facePaint)
            }

            // 3. Subtle Crispness / Micro-Contrast Pass
            if (recipe.sharpness > 0.1f) {
                val crispMatrix = ColorMatrix().apply {
                    val s = 1f + recipe.sharpness * 0.16f
                    val o = -128f * (s - 1f) * 0.35f
                    set(
                        floatArrayOf(
                            s, 0f, 0f, 0f, o,
                            0f, s, 0f, 0f, o,
                            0f, 0f, s, 0f, o,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    )
                }
                val crispPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (recipe.sharpness * 90f).roundToInt().coerceIn(0, 85)
                    colorFilter = ColorMatrixColorFilter(crispMatrix)
                }
                canvas.drawBitmap(base, 0f, 0f, crispPaint)
            }

            // 4. Cinematic Edge Vignette
            if (recipe.vignette > 0.03f) {
                val vigRadius = (max(w, h) * 0.78f).coerceAtLeast(100f)
                val edgeAlpha = (recipe.vignette * 175f).roundToInt().coerceIn(0, 160)
                val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w / 2f,
                        h / 2f,
                        vigRadius,
                        intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(edgeAlpha, 5, 10, 8)),
                        floatArrayOf(0f, 0.56f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vigPaint)
            }

            base
        }

    private fun buildColorMatrix(recipe: PhotoEditRecipe): ColorMatrix {
        val sat = ColorMatrix().apply { setSaturation(recipe.saturation) }
        val c = recipe.contrast
        val b = recipe.brightness * 255f
        val warmR = recipe.warmth * 34f
        val warmB = -recipe.warmth * 30f
        val translate = 128f * (1f - c) + b
        val adjust = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, translate + warmR,
                0f, c, 0f, 0f, translate + (recipe.warmth * 8f),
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
