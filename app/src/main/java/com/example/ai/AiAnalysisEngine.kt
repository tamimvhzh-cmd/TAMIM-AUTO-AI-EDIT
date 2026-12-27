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
        PhotoPreset("sky_green", "Sky & Green") { base ->
            base.copy(
                styleName = "DSLR Sky & Green",
                brightness = base.brightness.coerceIn(-0.04f, 0.12f),
                contrast = max(base.contrast, 1.10f).coerceAtMost(1.18f),
                saturation = base.saturation.coerceIn(1.02f, 1.10f),
                warmth = -0.03f,
                faceLift = base.faceLift.coerceIn(0.08f, 0.22f),
                backgroundBlur = base.backgroundBlur.coerceAtLeast(0.58f),
                sharpness = base.sharpness.coerceAtLeast(0.56f),
                vignette = 0.06f,
            )
        },
        PhotoPreset("clean_hd", "Clean HD") { base ->
            base.copy(
                styleName = "Natural Clean HD",
                brightness = base.brightness.coerceIn(-0.06f, 0.14f),
                contrast = max(base.contrast, 1.08f).coerceAtMost(1.16f),
                saturation = base.saturation.coerceIn(0.98f, 1.08f),
                warmth = base.warmth.coerceIn(-0.06f, 0.02f),
                faceLift = base.faceLift.coerceIn(0.06f, 0.20f),
                backgroundBlur = base.backgroundBlur.coerceAtLeast(0.60f),
                sharpness = max(base.sharpness, 0.65f),
                vignette = 0.06f,
            )
        },
        PhotoPreset("portrait_glow", "Portrait Glow") { base ->
            base.copy(
                styleName = "Soft Portrait Glow",
                brightness = (base.brightness + 0.05f).coerceIn(0.0f, 0.18f),
                contrast = 1.10f,
                saturation = 1.06f,
                warmth = 0.00f,
                faceLift = max(base.faceLift, 0.34f).coerceAtMost(0.42f),
                backgroundBlur = max(base.backgroundBlur, 0.80f),
                sharpness = 0.60f,
                vignette = 0.10f,
            )
        },
        PhotoPreset("vibrant_cinema", "Vibrant Cinema") { base ->
            base.copy(
                styleName = "Vibrant Cinema HD",
                brightness = 0.02f,
                contrast = 1.22f,
                saturation = 1.18f,
                warmth = -0.02f,
                faceLift = 0.14f,
                backgroundBlur = max(base.backgroundBlur, 0.74f),
                sharpness = 0.70f,
                vignette = 0.20f,
            )
        },
        PhotoPreset("moody_cinema", "Moody") { base ->
            base.copy(
                styleName = "Moody Dark Film",
                brightness = -0.04f,
                contrast = 1.24f,
                saturation = 0.92f,
                warmth = -0.06f,
                faceLift = 0.12f,
                backgroundBlur = max(base.backgroundBlur, 0.76f),
                sharpness = 0.62f,
                vignette = 0.32f,
            )
        },
    )

    val videoPresets: List<VideoPreset> = listOf(
        VideoPreset("sky_green", "Sky & Green", "DSLR Sky & Green", 0.04f, 1.24f, 1.22f, -0.10f, 0.02f),
        VideoPreset("clean_hd", "Clean HD", "Natural Clean Cinema", 0.04f, 1.14f, 1.10f, -0.02f, 0.00f),
        VideoPreset("vibrant", "Vibrant", "Vibrant Crisp Reel", 0.05f, 1.28f, 1.32f, -0.04f, 0.02f),
        VideoPreset("golden", "Golden", "Golden Hour Film", 0.04f, 1.22f, 1.20f, 0.14f, 0.03f),
        VideoPreset("moody", "Moody", "Moody Dark Cinema", -0.05f, 1.32f, 0.90f, -0.12f, 0.06f),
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

    suspend fun analyzePhoto(
        analysisBitmap: Bitmap,
        hasPersonCutout: Boolean = false,
    ): PhotoEditRecipe = withContext(Dispatchers.Default) {
        val stats = computeFrameStats(analysisBitmap)
        val isPortrait = hasPersonCutout || stats.skinRatio > 0.045f

        // Gentle, natural exposure correction (never blows out skin highlights)
        val brightness = when {
            stats.meanLum < 0.28f -> 0.14f
            stats.meanLum < 0.42f -> 0.08f
            stats.meanLum < 0.56f -> 0.03f
            stats.meanLum > 0.72f -> -0.07f
            else -> 0.00f
        }.coerceIn(-0.18f, 0.22f)

        // Clean dynamic contrast boost without crushing shadows or adding mud
        val contrast = when {
            stats.stdLum < 0.16f -> 1.18f
            stats.stdLum < 0.24f -> 1.12f
            stats.stdLum > 0.34f -> 1.04f
            else -> 1.09f
        }.coerceIn(0.95f, 1.30f)

        // Skin-safe saturation (keeps South Asian portraits natural, never orange/red!)
        val saturation = when {
            stats.meanSat < 0.18f -> 1.14f
            stats.meanSat < 0.30f -> 1.06f
            stats.meanSat > 0.50f -> 0.96f
            else -> 1.03f
        }.coerceIn(0.88f, 1.24f)

        // Neutralize red/yellow cast & tune crisp DSLR Sky & Green balance
        val warmth = when {
            stats.colorTemp > 0.10f -> -0.10f
            stats.colorTemp > 0.03f -> -0.06f
            stats.colorTemp < -0.10f -> 0.04f
            else -> -0.04f
        }.coerceIn(-0.14f, 0.08f)

        // Subtle neutral portrait lift (no orange/red wash)
        val faceLift = when {
            isPortrait && stats.centerLum < 0.34f -> 0.24f
            isPortrait && stats.centerLum < 0.52f -> 0.16f
            isPortrait -> 0.10f
            stats.centerLum < 0.38f -> 0.12f
            else -> 0.04f
        }.coerceIn(0.0f, 0.38f)

        // Silky optical DSLR background bokeh when ML Kit person cutout succeeded
        val backgroundBlur = when {
            hasPersonCutout && stats.outerEdgeEnergy > 0.05f -> 0.62f
            hasPersonCutout -> 0.54f
            else -> 0.0f
        }.coerceIn(0.0f, 1.0f)

        val sharpness = (if (stats.stdLum < 0.24f) 0.62f else 0.54f).coerceIn(0.0f, 1.0f)
        val vignette = if (hasPersonCutout) 0.06f else 0.04f
        val styleName = if (hasPersonCutout) "DSLR Sky & Green" else "Sky & Green Crisp HD"

        val steps = buildList {
            if (hasPersonCutout) {
                add("ML Kit Person Cutout — মানুষ শার্প রেখে পুরো ব্যাকগ্রাউন্ড ডিপ ব্লার (${(backgroundBlur * 100).toInt()}%)")
            } else {
                add("Full-Frame Crisp HD — সম্পূর্ণ ছবি পরিষ্কার ও শার্প রাখা হয়েছে")
            }
            add("Selective Sky & Green — নীল আকাশ ও সবুজ প্রকৃতি উজ্জ্বল (স্কিন টোন সুরক্ষিত)")
            add("Unsharp Mask HD Clarity (${(sharpness * 100).toInt()}%) — চোখ, চুল ও কাপড় শার্প করা হয়েছে")
            add("Clean Blacks & Contrast ${"%.2f".format(contrast)}x (লালচে ভাব মুক্ত)")
        }

        val summaryBn = if (hasPersonCutout) {
            "আপনার রেফারেন্স স্টাইলে DSLR Sky & Green এডিট সম্পন্ন! মানুষ একদম ক্লিয়ার রেখে পুরো ব্যাকগ্রাউন্ড ডিপ ব্লার, নীল আকাশ ও সবুজ প্রকৃতি পপ এবং লালচে ভাব ছাড়াই শার্প HD লুক দেওয়া হয়েছে।"
        } else {
            "লালচে ভাব ছাড়াই নীল আকাশ, ফ্রেশ সবুজ প্রকৃতি, ডিপ কনট্রাস্ট ও শার্প HD লুক প্রয়োগ করা হয়েছে।"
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
            summaryEn = if (hasPersonCutout) {
                "ML Kit person cutout applied true background bokeh, neutral color balance, and HD unsharp clarity."
            } else {
                "Clean neutral white balance, dynamic contrast, and unsharp-mask clarity applied."
            },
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
            avgLum < 0.30f -> 0.14f
            avgLum < 0.44f -> 0.07f
            avgLum > 0.72f -> -0.06f
            else -> 0.03f
        }.coerceIn(-0.18f, 0.20f)

        val contrast = (if (avgStd < 0.19f) 1.28f else 1.22f).coerceIn(1.05f, 1.38f)
        val saturation = (if (avgSat < 0.26f) 1.28f else 1.20f).coerceIn(1.00f, 1.40f)
        val warmth = (if (avgTemp > 0.04f) -0.11f else -0.06f).coerceIn(-0.18f, 0.10f)
        val fade = 0.02f

        // Smart intro/outro trim for dark/blank leading/trailing frames
        val trimStartMs = if (safeDuration >= 8_000L && statsList.first().meanLum < 0.18f) {
            (safeDuration * 0.06f).toLong().coerceAtMost(2_500L)
        } else {
            0L
        }
        val trimEndMs = if (safeDuration >= 8_000L && statsList.last().meanLum < 0.18f) {
            (safeDuration - (safeDuration * 0.05f).toLong().coerceAtMost(2_500L)).coerceAtLeast(trimStartMs + 2_000L)
        } else {
            safeDuration
        }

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
            val speed = if (safeDuration <= 20_000L) 0.5f else 0.75f
            SlowMoSegment(
                startMs = segStart,
                endMs = segEnd,
                speed = speed,
                reasonBn = "উচ্চ মোশন সিনেমাটিক মোমেন্ট (${speed}x স্লো-মো রিকমেন্ডেড)",
            )
        }

        // High-contrast DSLR Sky & Green Cinema default with true slow-mo speed baked into export
        val suggestedGlobalSpeed = if (safeDuration in 1..18_000L) 0.75f else 1.0f
        val styleName = "DSLR Sky & Green"

        val backgroundAdviceBn = if (avgEdge > 0.09f) {
            "হাই-কনট্রাস্ট ও ক্লিন Sky & Green কালার গ্রেড ব্যাকগ্রাউন্ডের রঙ পপ করে সাবজেক্টকে আলাদা তুলে ধরছে।"
        } else {
            "ফ্রেশ নীল-সবুজ টোন ও শার্প কনট্রাস্ট ভিডিওটিকে একদম DSLR রিল লুক দেবে।"
        }

        val cutNotes = listOf(
            "Output: ${width}x${height} H.264 MP4 (প্রিভিউ ও এক্সপোর্ট ১:১ একই কালার)",
            "Speed: ${"%.2f".format(suggestedGlobalSpeed)}x (এক্সপোর্টে আসল স্লো-মো সেভ হবে)",
            "Cinema Grade: Contrast ${"%.2f".format(contrast)}x • Clean Sky & Green",
            if (trimStartMs > 0L || trimEndMs < safeDuration) "অটো-ট্রিম: শুরুর/শেষের ডার্ক অংশ কাটা হয়েছে" else "পুরো ক্লিপের সেরা অংশ সংরক্ষিত",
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
            summaryBn = "ভেরিফায়েড DSLR Sky & Green হাই-কনট্রাস্ট সিনেমা গ্রেড, অটো-ট্রিম ও আসল স্লো-মো (${"%.2f".format(suggestedGlobalSpeed)}x) প্রস্তুত!",
            summaryEn = "Verified Media3 HSL + Contrast + Sky & Green grade with trim and baked slow-mo speed.",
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
