package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAnalysisEngine
import com.example.ai.PhotoEditRecipe
import com.example.ai.PhotoPreset
import com.example.ai.VideoEditPlan
import com.example.ai.VideoPreset
import com.example.data.PendingMediaPayload
import com.example.media.MediaEditEngine
import com.example.media.PersonSegmentationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "EditorViewModel"

data class PhotoEditorUiState(
    val sourceUri: Uri? = null,
    val originalBitmap: Bitmap? = null,
    val editedBitmap: Bitmap? = null,
    val hasPersonCutout: Boolean = false,
    val recipe: PhotoEditRecipe? = null,
    val baseAutoRecipe: PhotoEditRecipe? = null,
    val activePresetId: String = "sky_green",
    val isLoadingImage: Boolean = false,
    val isAnalyzing: Boolean = false,
    val isRendering: Boolean = false,
    val isSaving: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val savedUri: Uri? = null,
)

data class VideoEditorUiState(
    val sourceUri: Uri? = null,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val keyframes: List<Bitmap> = emptyList(),
    val plan: VideoEditPlan? = null,
    val activePresetId: String = "sky_green",
    val isInspecting: Boolean = false,
    val isAnalyzing: Boolean = false,
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val savedUri: Uri? = null,
)

class EditorViewModel : ViewModel() {

    private val aiEngine = AiAnalysisEngine()
    private var reRenderJob: Job? = null
    private var videoExportJob: Job? = null
    private var cachedPersonMask: Bitmap? = null

    private val _photoState = MutableStateFlow(PhotoEditorUiState())
    val photoState: StateFlow<PhotoEditorUiState> = _photoState.asStateFlow()

    private val _videoState = MutableStateFlow(VideoEditorUiState())
    val videoState: StateFlow<VideoEditorUiState> = _videoState.asStateFlow()

    private val _pendingApiMedia = MutableStateFlow<PendingMediaPayload?>(null)
    val pendingApiMedia: StateFlow<PendingMediaPayload?> = _pendingApiMedia.asStateFlow()

    private val _isApiSheetOpen = MutableStateFlow(false)
    val isApiSheetOpen: StateFlow<Boolean> = _isApiSheetOpen.asStateFlow()

    // --- PHOTO AUTO-EDIT ---

    fun selectPhoto(context: Context, uri: Uri) {
        reRenderJob?.cancel()
        cachedPersonMask?.recycle()
        cachedPersonMask = null
        _photoState.update {
            PhotoEditorUiState(sourceUri = uri, isLoadingImage = true)
        }
        viewModelScope.launch {
            try {
                val bitmap = MediaEditEngine.loadOrientedBitmap(context.applicationContext, uri, maxDim = 1600)
                _photoState.update {
                    it.copy(
                        originalBitmap = bitmap,
                        editedBitmap = null,
                        hasPersonCutout = false,
                        recipe = null,
                        baseAutoRecipe = null,
                        isLoadingImage = false,
                        statusBanner = "ছবি প্রস্তুত — এখন 'AI Auto Edit' ট্যাপ করুন।",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load selected photo", e)
                _photoState.update {
                    it.copy(
                        isLoadingImage = false,
                        errorMessage = e.localizedMessage ?: "ছবিটি লোড করা যায়নি।",
                    )
                }
            }
        }
    }

    fun runPhotoAutoEdit() {
        val original = _photoState.value.originalBitmap ?: return
        if (_photoState.value.isAnalyzing) return
        _photoState.update {
            it.copy(
                isAnalyzing = true,
                errorMessage = null,
                statusBanner = "ML Kit দিয়ে মানুষ ও ব্যাকগ্রাউন্ড আলাদা করা হচ্ছে...",
                savedUri = null,
            )
        }
        viewModelScope.launch {
            try {
                // Detect real pixel-accurate person cutout once and cache it for instant preset/slider tweaks
                val mask = cachedPersonMask ?: PersonSegmentationHelper.detectPersonMask(original)?.alphaMask?.also {
                    cachedPersonMask = it
                }
                val hasCutout = mask != null

                val previewForAnalysis = MediaEditEngine.downscaleForAi(original, maxDim = 512)
                val recipe = aiEngine.analyzePhoto(previewForAnalysis, hasPersonCutout = hasCutout)
                if (previewForAnalysis != original) previewForAnalysis.recycle()

                _photoState.update {
                    it.copy(
                        isAnalyzing = false,
                        isRendering = true,
                        hasPersonCutout = hasCutout,
                        statusBanner = if (hasCutout) {
                            "ব্যাকগ্রাউন্ড কাটআউট সম্পন্ন — DSLR Sky & Green রেন্ডার হচ্ছে..."
                        } else {
                            "DSLR Sky & Green ও HD শার্পনেস রেন্ডার হচ্ছে..."
                        },
                    )
                }

                val edited = MediaEditEngine.applyPhotoRecipe(original, recipe, mask)
                _photoState.update {
                    it.copy(
                        editedBitmap = edited,
                        recipe = recipe,
                        baseAutoRecipe = recipe,
                        activePresetId = "sky_green",
                        isRendering = false,
                        statusBanner = "অটো এডিট সম্পন্ন! Sky & Green, Clean HD, Portrait Glow অথবা Vibrant Cinema বেছে নিন।",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo analysis failed", e)
                _photoState.update {
                    it.copy(
                        isAnalyzing = false,
                        isRendering = false,
                        errorMessage = "ছবি এডিট ব্যর্থ হয়েছে: ${e.localizedMessage ?: "Unknown error"}",
                    )
                }
            }
        }
    }

    fun applyPhotoPreset(preset: PhotoPreset) {
        val current = _photoState.value
        val base = current.baseAutoRecipe ?: current.recipe ?: return
        val original = current.originalBitmap ?: return
        val rawUpdated = preset.transform(base)
        val updated = if (current.hasPersonCutout) rawUpdated else rawUpdated.copy(backgroundBlur = 0f)
        _photoState.update {
            it.copy(recipe = updated, activePresetId = preset.id, savedUri = null)
        }
        reRenderPhoto(original, updated)
    }

    fun tweakPhotoRecipe(transform: (PhotoEditRecipe) -> PhotoEditRecipe) {
        val current = _photoState.value
        val recipe = current.recipe ?: return
        val original = current.originalBitmap ?: return
        val updated = transform(recipe)
        _photoState.update { it.copy(recipe = updated, savedUri = null) }
        reRenderPhoto(original, updated)
    }

    private fun reRenderPhoto(original: Bitmap, recipe: PhotoEditRecipe) {
        reRenderJob?.cancel()
        reRenderJob = viewModelScope.launch {
            delay(80L) // Smooth debounce while dragging sliders
            _photoState.update { it.copy(isRendering = true) }
            try {
                val rendered = MediaEditEngine.applyPhotoRecipe(original, recipe, cachedPersonMask)
                _photoState.update { it.copy(editedBitmap = rendered, isRendering = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _photoState.update {
                    it.copy(isRendering = false, errorMessage = e.localizedMessage)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cachedPersonMask?.recycle()
        cachedPersonMask = null
        _pendingApiMedia.value?.cacheFile?.delete()
        _pendingApiMedia.value = null
    }

    fun dismissApiDownloadSheet() {
        _isApiSheetOpen.value = false
        _pendingApiMedia.value?.cacheFile?.delete()
        _pendingApiMedia.value = null
    }

    fun saveEditedPhoto(context: Context) {
        val edited = _photoState.value.editedBitmap ?: return
        if (_photoState.value.isSaving) return
        _photoState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            MediaEditEngine.saveBitmapToCache(context.applicationContext, edited)
                .onSuccess { payload ->
                    _pendingApiMedia.value?.cacheFile?.delete()
                    _pendingApiMedia.value = payload
                    _isApiSheetOpen.value = true
                    _photoState.update {
                        it.copy(
                            isSaving = false,
                            statusBanner = "API অটো-ডাউনলোড হাব খোলা হয়েছে!",
                        )
                    }
                }
                .onFailure { error ->
                    _photoState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "ছবি প্রস্তুত করা যায়নি।",
                        )
                    }
                }
        }
    }

    fun clearPhotoError() {
        _photoState.update { it.copy(errorMessage = null) }
    }

    // --- VIDEO AUTO-EDIT ---

    fun selectVideo(context: Context, uri: Uri) {
        videoExportJob?.cancel()
        _videoState.update {
            VideoEditorUiState(sourceUri = uri, isInspecting = true)
        }
        viewModelScope.launch {
            try {
                val result = MediaEditEngine.inspectVideo(context.applicationContext, uri, frameCount = 6)
                _videoState.update {
                    it.copy(
                        durationMs = result.durationMs,
                        width = result.width,
                        height = result.height,
                        keyframes = result.keyframes,
                        isInspecting = false,
                        statusBanner = "ভিডিও রেডি (${formatTimeMs(result.durationMs)}) — এখন 'Auto Edit Video' ট্যাপ করুন।",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to inspect video", e)
                _videoState.update {
                    it.copy(
                        isInspecting = false,
                        errorMessage = e.localizedMessage ?: "ভিডিও ফ্রেম বিশ্লেষণ করা যায়নি।",
                    )
                }
            }
        }
    }

    fun runVideoAutoEdit() {
        val state = _videoState.value
        if (state.keyframes.isEmpty() || state.isAnalyzing) return
        _videoState.update {
            it.copy(
                isAnalyzing = true,
                errorMessage = null,
                savedUri = null,
                statusBanner = "ভিডিওর স্লো-মো, কাট পয়েন্ট ও সিনেমাটিক কালার তৈরি হচ্ছে...",
            )
        }
        viewModelScope.launch {
            try {
                val plan = aiEngine.analyzeVideo(
                    frames = state.keyframes,
                    durationMs = state.durationMs,
                    width = state.width,
                    height = state.height,
                )
                delay(320L)
                _videoState.update {
                    it.copy(
                        plan = plan,
                        activePresetId = "sky_green",
                        isAnalyzing = false,
                        statusBanner = "ভিডিও এডিট প্ল্যান প্রস্তুত (${plan.styleName})!",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video analysis failed", e)
                _videoState.update {
                    it.copy(
                        isAnalyzing = false,
                        errorMessage = "ভিডিও বিশ্লেষণ ব্যর্থ: ${e.localizedMessage ?: "Unknown error"}",
                    )
                }
            }
        }
    }

    fun applyVideoPreset(preset: VideoPreset) {
        val currentPlan = _videoState.value.plan ?: return
        _videoState.update {
            it.copy(
                activePresetId = preset.id,
                savedUri = null,
                plan = currentPlan.copy(
                    styleName = preset.styleName,
                    brightness = preset.brightness,
                    contrast = preset.contrast,
                    saturation = preset.saturation,
                    warmth = preset.warmth,
                    fade = preset.fade,
                ),
            )
        }
    }

    fun setVideoSpeed(speed: Float) {
        val currentPlan = _videoState.value.plan ?: return
        _videoState.update {
            it.copy(
                savedUri = null,
                plan = currentPlan.copy(suggestedGlobalSpeed = speed.coerceIn(0.5f, 1.5f)),
            )
        }
    }

    fun tweakVideoPlan(transform: (VideoEditPlan) -> VideoEditPlan) {
        val currentPlan = _videoState.value.plan ?: return
        _videoState.update { it.copy(plan = transform(currentPlan), savedUri = null) }
    }

    fun exportEditedVideo(context: Context) {
        val state = _videoState.value
        val uri = state.sourceUri ?: return
        val plan = state.plan ?: return
        if (state.isExporting) return

        _videoState.update {
            it.copy(
                isExporting = true,
                exportProgress = 0.02f,
                errorMessage = null,
                savedUri = null,
                statusBanner = "সিনেমাটিক MP4 এক্সপোর্ট হচ্ছে...",
            )
        }
        videoExportJob = viewModelScope.launch {
            val result = MediaEditEngine.exportEditedVideoToCache(
                context = context.applicationContext,
                inputUri = uri,
                plan = plan,
                onProgress = { progress ->
                    _videoState.update { it.copy(exportProgress = progress) }
                },
            )
            result
                .onSuccess { payload ->
                    _pendingApiMedia.value?.cacheFile?.delete()
                    _pendingApiMedia.value = payload
                    _isApiSheetOpen.value = true
                    _videoState.update {
                        it.copy(
                            isExporting = false,
                            exportProgress = 1f,
                            statusBanner = "ভিডিও প্রস্তুত! API অটো-ডাউনলোড হাব খোলা হয়েছে।",
                        )
                    }
                }
                .onFailure { error ->
                    _videoState.update {
                        it.copy(
                            isExporting = false,
                            exportProgress = 0f,
                            errorMessage = "ভিডিও এক্সপোর্ট ব্যর্থ: ${error.localizedMessage ?: "Codec error"}",
                        )
                    }
                }
        }
    }

    fun cancelVideoExport() {
        videoExportJob?.cancel()
        _videoState.update {
            it.copy(isExporting = false, exportProgress = 0f, statusBanner = "এক্সপোর্ট বাতিল করা হয়েছে।")
        }
    }

    fun clearVideoError() {
        _videoState.update { it.copy(errorMessage = null) }
    }
}

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}
