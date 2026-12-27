package com.example.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class PhotoEditRecipe(
    val styleName: String,
    val brightness: Float,      // -0.35f .. 0.45f
    val contrast: Float,        // 0.85f .. 1.45f
    val saturation: Float,      // 0.70f .. 1.55f
    val warmth: Float,          // -0.35f .. 0.45f
    val faceLift: Float,        // 0.0f .. 0.65f
    val backgroundBlur: Float,  // 0.0f .. 1.0f
    val sharpness: Float,       // 0.0f .. 1.0f
    val vignette: Float,        // 0.0f .. 0.75f
    val faceCenterX: Float,     // 0.15f .. 0.85f
    val faceCenterY: Float,     // 0.12f .. 0.75f
    val subjectRadius: Float,   // 0.22f .. 0.55f
    val summaryBn: String,
    val summaryEn: String,
    val appliedSteps: List<String>,
)

data class PhotoPreset(
    val id: String,
    val label: String,
    val transform: (PhotoEditRecipe) -> PhotoEditRecipe,
)

data class SlowMoSegment(
    val startMs: Long,
    val endMs: Long,
    val speed: Float,
    val reasonBn: String,
)

data class VideoEditPlan(
    val styleName: String,
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float,
    val fade: Float,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val suggestedGlobalSpeed: Float,
    val slowMoSegments: List<SlowMoSegment>,
    val backgroundAdviceBn: String,
    val summaryBn: String,
    val summaryEn: String,
    val cutNotes: List<String>,
)

data class VideoPreset(
    val id: String,
    val label: String,
    val styleName: String,
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float,
    val fade: Float,
)

object EditPresets {
    val photoPresets: List<PhotoPreset> = listOf(
        PhotoPreset("royal_auto", "Royal Auto") { base -> base },
        PhotoPreset("bright_face", "Bright Face") { base ->
            base.copy(
                styleName = "Bright Portrait Glow",
                brightness = (base.brightness + 0.06f).coerceIn(-0.35f, 0.45f),
                faceLift = max(base.faceLift, 0.42f),
                backgroundBlur = max(base.backgroundBlur, 0.48f),
                contrast = 1.12f,
                saturation = 1.10f,
                warmth = 0.08f,
                vignette = 0.16f,
            )
        },
        PhotoPreset("emerald_gold", "Emerald Gold") { base ->
            base.copy(
                styleName = "Emerald Gold Cinema",
                brightness = 0.04f,
                contrast = 1.24f,
                saturation = 1.18f,
                warmth = 0.16f,
                sharpness = 0.48f,
                vignette = 0.34f,
            )
        },
        PhotoPreset("moody_cinema", "Moody") { base ->
            base.copy(
                styleName = "Moody Crimson Film",
                brightness = -0.05f,
                contrast = 1.30f,
                saturation = 0.92f,
                warmth = -0.08f,
                sharpness = 0.42f,
                vignette = 0.48f,
            )
        },
        PhotoPreset("vivid_hd", "Vivid HD") { base ->
            base.copy(
                styleName = "Vivid HDR Pop",
                brightness = 0.08f,
                contrast = 1.20f,
                saturation = 1.34f,
                warmth = 0.05f,
                sharpness = 0.65f,
                vignette = 0.12f,
            )
        },
    )

    val videoPresets: List<VideoPreset> = listOf(
        VideoPreset("auto", "Auto", "Royal Auto Cinema", 0.04f, 1.15f, 1.14f, 0.08f, 0.04f),
        VideoPreset("golden", "Golden", "Golden Hour Film", 0.06f, 1.18f, 1.20f, 0.22f, 0.05f),
        VideoPreset("emerald", "Emerald", "Emerald Gold LUT", 0.02f, 1.24f, 1.16f, 0.04f, 0.08f),
        VideoPreset("moody", "Moody", "Moody Dark Cinema", -0.06f, 1.32f, 0.92f, -0.10f, 0.12f),
        VideoPreset("vivid", "Crisp HD", "Crisp Vivid Reel", 0.07f, 1.22f, 1.32f, 0.06f, 0.02f),
    )
}

/**
 * 100% offline, fast on-device smart image & video analyzer.
 * Measures real pixel luminance, skin-tone regions, color temperature, contrast spread,
 * background edge busyness, and video frame-to-frame motion energy.
 */
class AiAnalysisEngine {

    private data class FrameStats(
        val meanLum: Float,
        val stdLum: Float,
        val meanSat: Float,
        val colorTemp: Float,       // positive = warm/yellow, negative = cool/blue
        val centerLum: Float,
        val outerEdgeEnergy: Float,
        val skinWeightX: Float,
        val skinWeightY: Float,
        val skinRatio: Float,
    )

    private fun computeFrameStats(bitmap: Bitmap): FrameStats {
        val w = bitmap.width
        val h = bitmap.height
        val step = max(1, min(w, h) / 72)

        var totalCount = 0
        var lumSum = 0.0
        var lumSqSum = 0.0
        var satSum = 0.0
        var tempSum = 0.0

        var centerCount = 0
        var centerLumSum = 0.0

        var outerEdgeSum = 0.0
        var outerEdgeCount = 0

        var skinCount = 0
        var skinXSum = 0.0
        var skinYSum = 0.0

        var prevOuterLum = -1f
        val hsv = FloatArray(3)

        var y = 0
        while (y < h) {
            val ny = y.toFloat() / h
            var x = 0
            while (x < w) {
                val nx = x.toFloat() / w
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)

                val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
                Color.RGBToHSV(r, g, b, hsv)

                lumSum += lum
                lumSqSum += (lum * lum)
                satSum += hsv[1]
                tempSum += (r - b) / 255f
                totalCount++

                val inSubjectZone = nx in 0.24f..0.76f && ny in 0.16f..0.72f
                if (inSubjectZone) {
                    centerLumSum += lum
                    centerCount++

                    // Lightweight portrait skin-tone heuristic inside upper-center zone
                    val isSkin = r > 75 && g > 40 && b > 25 &&
                        (max(r, max(g, b)) - min(r, min(g, b))) > 12 &&
                        r > g && r > b && abs(r - g) > 8 &&
                        ny in 0.14f..0.66f
                    if (isSkin) {
                        skinCount++
                        skinXSum += nx
                        skinYSum += ny
                    }
                } else {
                    if (prevOuterLum >= 0f) {
                        outerEdgeSum += abs(lum - prevOuterLum)
                        outerEdgeCount++
                    }
                    prevOuterLum = lum
                }

                x += step
            }
            prevOuterLum = -1f
            y += step
        }

        val countF = max(1, totalCount).toFloat()
        val meanLum = (lumSum / countF).toFloat()
        val variance = max(0.0, (lumSqSum / countF) - (meanLum * meanLum))
        val stdLum = sqrt(variance).toFloat()
        val meanSat = (satSum / countF).toFloat()
        val colorTemp = (tempSum / countF).toFloat()
        val centerLum = if (centerCount > 0) (centerLumSum / centerCount).toFloat() else meanLum
        val outerEdgeEnergy = if (outerEdgeCount > 0) (outerEdgeSum / outerEdgeCount).toFloat() else 0.08f
        val skinRatio = if (centerCount > 0) skinCount.toFloat() / centerCount.toFloat() else 0f
        val faceX = if (skinCount >= 6) (skinXSum / skinCount).toFloat().coerceIn(0.22f, 0.78f) else 0.50f
        val faceY = if (skinCount >= 6) (skinYSum / skinCount).toFloat().coerceIn(0.18f, 0.62f) else 0.38f

        return FrameStats(
            meanLum = meanLum,
            stdLum = stdLum,
            meanSat = meanSat,
            colorTemp = colorTemp,
            centerLum = centerLum,
            outerEdgeEnergy = outerEdgeEnergy,
            skinWeightX = faceX,
            skinWeightY = faceY,
            skinRatio = skinRatio,
        )
    }

    suspend fun analyzePhoto(analysisBitmap: Bitmap): PhotoEditRecipe = withContext(Dispatchers.Default) {
        val stats = computeFrameStats(analysisBitmap)
        val isPortrait = stats.skinRatio > 0.045f

        // Exposure correction based on overall brightness
        val brightness = when {
            stats.meanLum < 0.30f -> 0.22f
            stats.meanLum < 0.42f -> 0.13f
            stats.meanLum < 0.54f -> 0.06f
            stats.meanLum > 0.74f -> -0.09f
            else -> 0.02f
        }.coerceIn(-0.35f, 0.45f)

        // Dynamic contrast boost if photo looks flat/washed out
        val contrast = when {
            stats.stdLum < 0.16f -> 1.28f
            stats.stdLum < 0.23f -> 1.18f
            stats.stdLum > 0.33f -> 1.06f
            else -> 1.14f
        }.coerceIn(0.85f, 1.45f)

        // Saturation lift if dull
        val saturation = when {
            stats.meanSat < 0.20f -> 1.30f
            stats.meanSat < 0.32f -> 1.18f
            stats.meanSat > 0.56f -> 1.02f
            else -> 1.12f
        }.coerceIn(0.70f, 1.55f)

        // Auto white balance warmth shift
        val warmth = when {
            stats.colorTemp < -0.06f -> 0.16f
            stats.colorTemp < 0.01f -> 0.08f
            stats.colorTemp > 0.16f -> -0.07f
            else -> 0.04f
        }.coerceIn(-0.35f, 0.45f)

        // Face / subject brightening lift (stronger when subject center is dark)
        val faceLift = when {
            isPortrait && stats.centerLum < 0.36f -> 0.52f
            isPortrait && stats.centerLum < 0.50f -> 0.36f
            isPortrait -> 0.24f
            stats.centerLum < 0.38f -> 0.28f
            else -> 0.12f
        }.coerceIn(0.0f, 0.65f)

        // DSLR portrait bokeh proportional to outer background busyness
        val backgroundBlur = when {
            isPortrait && stats.outerEdgeEnergy > 0.09f -> 0.64f
            isPortrait && stats.outerEdgeEnergy > 0.05f -> 0.48f
            isPortrait -> 0.34f
            stats.outerEdgeEnergy > 0.11f -> 0.26f
            else -> 0.12f
        }.coerceIn(0.0f, 1.0f)

        val sharpness = (if (stats.stdLum < 0.20f) 0.55f else 0.38f).coerceIn(0.0f, 1.0f)
        val vignette = (if (isPortrait) 0.26f else 0.18f).coerceIn(0.0f, 0.75f)
        val styleName = when {
            isPortrait && stats.centerLum < 0.44f -> "Royal Portrait Glow"
            isPortrait -> "DSLR Bokeh Portrait"
            stats.meanSat < 0.22f -> "Vivid HDR Cinema"
            else -> "Emerald Gold Auto Grade"
        }

        val steps = buildList {
            if (brightness > 0.08f) add("Exposure Boost (+${(brightness * 100).toInt()}%) — ছবির আলো বাড়ানো হয়েছে")
            else if (brightness < -0.03f) add("Highlight Recovery — অতিরিক্ত আলো ব্যালান্স করা হয়েছে")
            else add("Auto Exposure Balance — প্রাকৃতিক আলো রাখা হয়েছে")

            add("Face Lift (${(faceLift * 100).toInt()}%) — মুখ ও সাবজেক্ট উজ্জ্বল করা হয়েছে")
            if (backgroundBlur >= 0.30f) {
                add("DSLR Bokeh (${(backgroundBlur * 100).toInt()}%) — ব্যাকগ্রাউন্ড স্মুথ ব্লার করা হয়েছে")
            } else {
                add("Soft Depth Blur (${(backgroundBlur * 100).toInt()}%) — ব্যাকগ্রাউন্ড পরিষ্কার রাখা হয়েছে")
            }
            add("Contrast ${"%.2f".format(contrast)}x & Color Grade — সিনেমাটিক লুক যুক্ত হয়েছে")
            add("Crisp Sharpness (${(sharpness * 100).toInt()}%) & Vignette ফিনিশ")
        }

        val summaryBn = if (isPortrait) {
            "ছবিতে পোর্ট্রেট/মুখ শনাক্ত হয়েছে। মুখের আলো (${(faceLift * 100).toInt()}%) বাড়িয়ে, ব্যাকগ্রাউন্ডে স্মার্ট DSLR বোকেহ ব্লার (${(backgroundBlur * 100).toInt()}%) এবং সিনেমাটিক কালার গ্রেড অটো-অ্যাপ্লাই করা হয়েছে।"
        } else {
            "ছবির আলো, কনট্রাস্ট, স্যাচুরেশন ও রঙের ভারসাম্য বিশ্লেষণ করে এক ক্লিকে প্রফেশনাল HDR ও সিনেমাটিক কালার গ্রেড প্রয়োগ করা হয়েছে।"
        }

        PhotoEditRecipe(
            styleName = styleName,
            brightness = brightness,
            contrast = contrast,
            saturation = saturation,
            warmth = warmth,
            faceLift = faceLift,
            backgroundBlur = backgroundBlur,
            sharpness = sharpness,
            vignette = vignette,
            faceCenterX = stats.skinWeightX,
            faceCenterY = stats.skinWeightY,
            subjectRadius = if (isPortrait) 0.36f else 0.44f,
            summaryBn = summaryBn,
            summaryEn = "Smart on-device analysis applied exposure, face lift, bokeh blur, and color grading.",
            appliedSteps = steps,
        )
    }

    suspend fun analyzeVideo(
        frames: List<Bitmap>,
        durationMs: Long,
        width: Int,
        height: Int,
    ): VideoEditPlan = withContext(Dispatchers.Default) {
        val safeDuration = durationMs.coerceAtLeast(1_000L)
        val statsList = frames.map { computeFrameStats(it) }
        val avgLum = statsList.map { it.meanLum }.average().toFloat()
        val avgStd = statsList.map { it.stdLum }.average().toFloat()
        val avgSat = statsList.map { it.meanSat }.average().toFloat()
        val avgTemp = statsList.map { it.colorTemp }.average().toFloat()
        val avgEdge = statsList.map { it.outerEdgeEnergy }.average().toFloat()

        // Measure simple motion energy between consecutive keyframes
        val motionScores = if (frames.size >= 2) {
            (0 until frames.size - 1).map { i ->
                computeMotionDiff(frames[i], frames[i + 1])
            }
        } else {
            listOf(0.1f)
        }

        val brightness = when {
            avgLum < 0.32f -> 0.16f
            avgLum < 0.45f -> 0.08f
            avgLum > 0.72f -> -0.07f
            else -> 0.03f
        }.coerceIn(-0.30f, 0.35f)

        val contrast = (if (avgStd < 0.18f) 1.24f else 1.15f).coerceIn(0.90f, 1.45f)
        val saturation = (if (avgSat < 0.24f) 1.24f else 1.14f).coerceIn(0.75f, 1.50f)
        val warmth = (if (avgTemp < -0.03f) 0.14f else 0.07f).coerceIn(-0.30f, 0.40f)
        val fade = 0.05f

        // Gentle smart trim for longer clips to skip dark intro/outro frames
        val trimStartMs = if (safeDuration >= 15_000L && statsList.first().meanLum < 0.14f) {
            (safeDuration * 0.06f).toLong().coerceAtMost(2_500L)
        } else {
            0L
        }
        val trimEndMs = if (safeDuration >= 15_000L && statsList.last().meanLum < 0.14f) {
            (safeDuration - (safeDuration * 0.05f).toLong().coerceAtMost(2_500L)).coerceAtLeast(trimStartMs + 2_000L)
        } else {
            safeDuration
        }

        // Select top 1-3 highest-motion dramatic moments for Slow-Mo cues
        val segmentCount = motionScores.size.coerceAtLeast(1)
        val topIndices = motionScores.withIndex()
            .sortedByDescending { it.value }
            .take(if (safeDuration >= 25_000L) 3 else 1)
            .map { it.index }
            .sorted()

        val slowMoSegments = topIndices.map { idx ->
            val segStart = (safeDuration * idx / segmentCount.toLong()).coerceIn(0L, safeDuration - 1000L)
            val segLen = (safeDuration / (segmentCount.toLong() * 2L)).coerceIn(1_500L, 6_000L)
            val segEnd = (segStart + segLen).coerceAtMost(safeDuration)
            val speed = if (safeDuration <= 20_000L) 0.5f else 0.65f
            SlowMoSegment(
                startMs = segStart,
                endMs = segEnd,
                speed = speed,
                reasonBn = "উচ্চ মোশন ও সিনেমাটিক অ্যাকশন মোমেন্ট (${speed}x স্লো-মো রিকমেন্ডেড)",
            )
        }

        val suggestedGlobalSpeed = if (safeDuration in 1..15_000L) 0.75f else 1.0f
        val styleName = when {
            avgLum < 0.35f -> "Low-Light Emerald Cinema"
            avgSat < 0.24f -> "Golden Vivid Reel"
            else -> "Royal Gold Cinema LUT"
        }

        val backgroundAdviceBn = if (avgEdge > 0.09f) {
            "ব্যাকগ্রাউন্ডে বেশি ডিটেইল/মোশন আছে — ডিপ কনট্রাস্ট ও হালকা ফিল্ম ফেড সাবজেক্টকে আলাদা করে তুলে ধরবে।"
        } else {
            "ব্যাকগ্রাউন্ড পরিষ্কার — ওয়ার্ম গোল্ড কালার গ্রেড ভিডিওটিকে প্রিমিয়াম সিনেমাটিক লুক দেবে।"
        }

        val cutNotes = listOf(
            " Smart Resolution: ${width}x${height} H.264 MP4 এক্সপোর্ট",
            "Auto Color Grade: Brightness ${"%+.2f".format(brightness)}, Contrast ${"%.2f".format(contrast)}x",
            "${slowMoSegments.size}টি Slow-Mo হাইলাইট কিউ চিহ্নিত হয়েছে",
            if (trimStartMs > 0L || trimEndMs < safeDuration) "অপ্রয়োজনীয় ডার্ক ইন্ট্রো/আউট্রো ট্রিম করা হয়েছে" else "পুরো ভিডিও ক্লিপের সেরা ফ্রেম সংরক্ষিত",
        )

        VideoEditPlan(
            styleName = styleName,
            brightness = brightness,
            contrast = contrast,
            saturation = saturation,
            warmth = warmth,
            fade = fade,
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs,
            suggestedGlobalSpeed = suggestedGlobalSpeed,
            slowMoSegments = slowMoSegments,
            backgroundAdviceBn = backgroundAdviceBn,
            summaryBn = "অফলাইন স্মার্ট বিশ্লেষণ সম্পন্ন! (${styleName}) — সিনেমাটিক কালার গ্রেড, কাট টাইমিং ও স্লো-মো সাজেশন তৈরি হয়েছে।",
            summaryEn = "Offline frame analysis generated trim range, slow-mo cues, and cinema color grade.",
            cutNotes = cutNotes,
        )
    }

    private fun computeMotionDiff(a: Bitmap, b: Bitmap): Float {
        val w = min(a.width, b.width)
        val h = min(a.height, b.height)
        val step = max(1, min(w, h) / 28)
        var diffSum = 0.0
        var count = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p1 = a.getPixel(x, y)
                val p2 = b.getPixel(x, y)
                val d = abs(Color.red(p1) - Color.red(p2)) +
                    abs(Color.green(p1) - Color.green(p2)) +
                    abs(Color.blue(p1) - Color.blue(p2))
                diffSum += d / (255.0 * 3.0)
                count++
                x += step
            }
            y += step
        }
        return if (count > 0) (diffSum / count).toFloat() else 0f
    }
}
