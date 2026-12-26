package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "TamimAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class PhotoEditRecipe(
    val styleName: String,
    val brightness: Float,      // -0.35f .. 0.45f
    val contrast: Float,        // 0.85f .. 1.45f
    val saturation: Float,      // 0.70f .. 1.55f
    val warmth: Float,          // -0.35f .. 0.45f
    val faceLift: Float,        // 0.0f .. 0.65f (portrait skin brightening)
    val backgroundBlur: Float,  // 0.0f .. 1.0f (bokeh depth strength)
    val sharpness: Float,       // 0.0f .. 1.0f
    val vignette: Float,        // 0.0f .. 0.75f
    val faceCenterX: Float,     // 0.15f .. 0.85f (normalized)
    val faceCenterY: Float,     // 0.12f .. 0.75f (normalized)
    val subjectRadius: Float,   // 0.22f .. 0.55f (normalized)
    val summaryBn: String,
    val summaryEn: String,
    val appliedSteps: List<String>,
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

class AiAnalysisEngine {

    private val photoRecipeSchema = Schema.obj(
        properties = mapOf(
            "styleName" to Schema.string("Short pro edit style name, e.g. Royal Portrait Glow"),
            "brightness" to Schema.double("Brightness delta between -0.35 and 0.45"),
            "contrast" to Schema.double("Contrast multiplier between 0.85 and 1.45"),
            "saturation" to Schema.double("Saturation multiplier between 0.70 and 1.55"),
            "warmth" to Schema.double("Warmth shift between -0.35 (cool) and 0.45 (warm golden)"),
            "faceLift" to Schema.double("Face/skin brightening lift from 0.0 to 0.65 (higher if face is dark)"),
            "backgroundBlur" to Schema.double("Portrait bokeh blur amount from 0.0 to 1.0"),
            "sharpness" to Schema.double("Crisp detail sharpening from 0.0 to 1.0"),
            "vignette" to Schema.double("Cinematic edge vignette from 0.0 to 0.75"),
            "faceCenterX" to Schema.double("Estimated subject/face center X normalized 0.15 to 0.85"),
            "faceCenterY" to Schema.double("Estimated subject/face center Y normalized 0.12 to 0.75"),
            "subjectRadius" to Schema.double("Protected sharp subject radius normalized 0.22 to 0.55"),
            "summaryBn" to Schema.string("Natural Bengali explanation of exact flaws found and fixes applied"),
            "summaryEn" to Schema.string("Concise English summary of applied edits"),
            "appliedSteps" to Schema.array(
                items = Schema.string(),
                description = "4 to 6 short Bengali+English bullet steps applied to this photo",
            ),
        ),
    )

    private val slowMoSegmentSchema = Schema.obj(
        properties = mapOf(
            "startMs" to Schema.integer("Segment start time in milliseconds"),
            "endMs" to Schema.integer("Segment end time in milliseconds"),
            "speed" to Schema.double("Speed factor, e.g. 0.5 for slow-motion"),
            "reasonBn" to Schema.string("Short Bengali reason why slow-mo enhances this moment"),
        ),
    )

    private val videoPlanSchema = Schema.obj(
        properties = mapOf(
            "styleName" to Schema.string("Short cinematic preset title, e.g. Emerald Gold Cinema"),
            "brightness" to Schema.double("Brightness delta between -0.30 and 0.35"),
            "contrast" to Schema.double("Contrast multiplier between 0.90 and 1.45"),
            "saturation" to Schema.double("Saturation multiplier between 0.75 and 1.50"),
            "warmth" to Schema.double("Warmth shift between -0.30 and 0.40"),
            "fade" to Schema.double("Subtle film fade from 0.0 to 0.25"),
            "trimStartMs" to Schema.integer("Recommended trim start timestamp in ms (>=0)"),
            "trimEndMs" to Schema.integer("Recommended trim end timestamp in ms (<= video duration)"),
            "suggestedGlobalSpeed" to Schema.double("Recommended overall playback speed from 0.5 to 1.25"),
            "slowMoSegments" to Schema.array(
                items = slowMoSegmentSchema,
                description = "1 to 3 cinematic slow-motion segments inside the video timeline",
            ),
            "backgroundAdviceBn" to Schema.string("Bengali note on background mood, blur, and lighting balance"),
            "summaryBn" to Schema.string("Natural Bengali overview of the full auto-edit plan"),
            "summaryEn" to Schema.string("Short English summary of the edit plan"),
            "cutNotes" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 concise bilingual cut/grade action notes",
            ),
        ),
    )

    private fun photoConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = photoRecipeSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun videoConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = videoPlanSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPhotoModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = photoConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackPhotoModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = photoConfig(ThinkingLevel.MINIMAL),
        )
    }

    private val primaryVideoModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = videoConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackVideoModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = videoConfig(ThinkingLevel.MINIMAL),
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzePhoto(analysisBitmap: Bitmap): PhotoEditRecipe {
        val prompt = content {
            image(analysisBitmap)
            text(
                """
                You are an elite portrait and cinema photo retoucher for TAMIM AUTO EDIT AI.
                Inspect every zone of this photo carefully:
                1. Check if the subject/face is underexposed, dull, or dark — if so, boost faceLift naturally (never overblow highlights).
                2. Check the background — if busy or distracting, choose an aesthetic DSLR backgroundBlur strength (0.25 to 0.85); if already clean/bokeh, keep blur mild (0.05 to 0.25).
                3. Locate the primary subject/face center (faceCenterX, faceCenterY) and safe radius so background blur never blurs the subject.
                4. Balance exposure (brightness), contrast, saturation, warmth, crispness (sharpness), and gentle cinematic vignette so the photo looks professionally color-graded in one click.
                Return ONLY the structured JSON matching the schema. Write summaryBn and appliedSteps in clear natural Bengali (mixing common English editing terms like Bokeh, Contrast, Face Lift, Warmth).
                """.trimIndent(),
            )
        }

        val jsonText = runWithFallback(primaryPhotoModel, fallbackPhotoModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI খালি রেসপন্স দিয়েছে। আবার চেষ্টা করুন।")
        }

        val json = JSONObject(jsonText)
        val stepsArray = json.optJSONArray("appliedSteps")
        val steps = buildList {
            if (stepsArray != null) {
                for (i in 0 until stepsArray.length()) {
                    add(stepsArray.getString(i))
                }
            }
        }

        return PhotoEditRecipe(
            styleName = json.optString("styleName", "Royal Cinema Auto Grade"),
            brightness = json.optDouble("brightness", 0.08).toFloat().coerceIn(-0.35f, 0.45f),
            contrast = json.optDouble("contrast", 1.12).toFloat().coerceIn(0.85f, 1.45f),
            saturation = json.optDouble("saturation", 1.12).toFloat().coerceIn(0.70f, 1.55f),
            warmth = json.optDouble("warmth", 0.06).toFloat().coerceIn(-0.35f, 0.45f),
            faceLift = json.optDouble("faceLift", 0.22).toFloat().coerceIn(0.0f, 0.65f),
            backgroundBlur = json.optDouble("backgroundBlur", 0.40).toFloat().coerceIn(0.0f, 1.0f),
            sharpness = json.optDouble("sharpness", 0.35).toFloat().coerceIn(0.0f, 1.0f),
            vignette = json.optDouble("vignette", 0.22).toFloat().coerceIn(0.0f, 0.75f),
            faceCenterX = json.optDouble("faceCenterX", 0.50).toFloat().coerceIn(0.15f, 0.85f),
            faceCenterY = json.optDouble("faceCenterY", 0.40).toFloat().coerceIn(0.12f, 0.75f),
            subjectRadius = json.optDouble("subjectRadius", 0.34).toFloat().coerceIn(0.22f, 0.55f),
            summaryBn = json.optString("summaryBn", "ছবির আলো, রঙ ও ব্যাকগ্রাউন্ড ব্যালান্স করে অটো এডিট করা হয়েছে।"),
            summaryEn = json.optString("summaryEn", "Auto-balanced lighting, skin tone, bokeh depth, and color grade."),
            appliedSteps = steps.ifEmpty {
                listOf("Auto Exposure & Contrast", "Face Lift & Skin Balance", "Smart Background Bokeh", "Cinematic Color Grade")
            },
        )
    }

    suspend fun analyzeVideo(
        frames: List<Bitmap>,
        durationMs: Long,
        width: Int,
        height: Int,
    ): VideoEditPlan {
        val durationSec = (durationMs / 1000.0)
        val prompt = content {
            frames.forEachIndexed { index, bitmap ->
                text("Keyframe ${index + 1}/${frames.size} sampled along timeline:")
                image(bitmap)
            }
            text(
                """
                You are a senior cinematic video editor and colorist for TAMIM AUTO EDIT AI.
                Video metadata: duration=${durationMs}ms (${"%.1f".format(durationSec)}s), resolution=${width}x${height}.
                Design a complete one-click cinematic auto-edit blueprint tailored to this exact footage:
                - Choose optimal trimStartMs and trimEndMs (keeping at least 50% of video duration unless very short; avoid dead intro/outro).
                - Identify 1 to 3 dramatic slowMoSegments (startMs, endMs, speed 0.5-0.75) inside [0, $durationMs] for cinematic punch.
                - Choose suggestedGlobalSpeed (typically 0.85 to 1.0, or 0.65 for ultra short dramatic clips).
                - Pick balanced cinematic color grading (brightness, contrast, saturation, warmth, fade).
                - Explain background lighting/focus adjustments in backgroundAdviceBn.
                - Write summaryBn, backgroundAdviceBn, reasonBn, and cutNotes in natural Bengali mixed with pro editing terms.
                Return ONLY valid structured JSON matching the schema.
                """.trimIndent(),
            )
        }

        val jsonText = runWithFallback(primaryVideoModel, fallbackVideoModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("ভিডিও বিশ্লেষণে AI খালি রেসপন্স দিয়েছে।")
        }

        val json = JSONObject(jsonText)
        val safeDuration = durationMs.coerceAtLeast(1_000L)
        val rawTrimStart = json.optLong("trimStartMs", 0L).coerceIn(0L, (safeDuration - 1000L).coerceAtLeast(0L))
        val rawTrimEnd = json.optLong("trimEndMs", safeDuration).coerceIn((rawTrimStart + 1000L).coerceAtMost(safeDuration), safeDuration)

        val segArr = json.optJSONArray("slowMoSegments")
        val segments = buildList {
            if (segArr != null) {
                for (i in 0 until segArr.length()) {
                    val obj = segArr.optJSONObject(i) ?: continue
                    val s = obj.optLong("startMs", 0L).coerceIn(0L, safeDuration)
                    val e = obj.optLong("endMs", safeDuration).coerceIn(s, safeDuration)
                    if (e > s) {
                        add(
                            SlowMoSegment(
                                startMs = s,
                                endMs = e,
                                speed = obj.optDouble("speed", 0.5).toFloat().coerceIn(0.35f, 0.9f),
                                reasonBn = obj.optString("reasonBn", "সিনেমাটিক মোমেন্ট হাইলাইট"),
                            ),
                        )
                    }
                }
            }
        }

        val notesArr = json.optJSONArray("cutNotes")
        val notes = buildList {
            if (notesArr != null) {
                for (i in 0 until notesArr.length()) {
                    add(notesArr.getString(i))
                }
            }
        }

        return VideoEditPlan(
            styleName = json.optString("styleName", "Emerald Gold Cinema"),
            brightness = json.optDouble("brightness", 0.05).toFloat().coerceIn(-0.30f, 0.35f),
            contrast = json.optDouble("contrast", 1.15).toFloat().coerceIn(0.90f, 1.45f),
            saturation = json.optDouble("saturation", 1.15).toFloat().coerceIn(0.75f, 1.50f),
            warmth = json.optDouble("warmth", 0.08).toFloat().coerceIn(-0.30f, 0.40f),
            fade = json.optDouble("fade", 0.05).toFloat().coerceIn(0.0f, 0.25f),
            trimStartMs = rawTrimStart,
            trimEndMs = rawTrimEnd,
            suggestedGlobalSpeed = json.optDouble("suggestedGlobalSpeed", 1.0).toFloat().coerceIn(0.5f, 1.25f),
            slowMoSegments = segments,
            backgroundAdviceBn = json.optString(
                "backgroundAdviceBn",
                "ব্যাকগ্রাউন্ডের এক্সপোজার ও কালার কনট্রাস্ট ব্যালান্স করা হয়েছে।",
            ),
            summaryBn = json.optString("summaryBn", "ভিডিওর জন্য সিনেমাটিক কালার গ্রেডিং ও কাট প্ল্যান তৈরি করা হয়েছে।"),
            summaryEn = json.optString("summaryEn", "Cinematic trim, slow-mo cues, and color grade generated."),
            cutNotes = notes.ifEmpty {
                listOf("Smart Cut Trim", "Slow-Mo Highlight Timing", "Cinematic Color Matrix", "Film Fade Finish")
            },
        )
    }
}
