package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAnalysisEngine
import com.example.ai.PhotoEditRecipe
import com.example.ai.VideoEditPlan
import com.example.media.MediaEditEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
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
    val recipe: PhotoEditRecipe? = null,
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

    private val _photoState = MutableStateFlow(PhotoEditorUiState())
    val photoState: StateFlow<PhotoEditorUiState> = _photoState.asStateFlow()

    private val _videoState = MutableStateFlow(VideoEditorUiState())
    val videoState: StateFlow<VideoEditorUiState> = _videoState.asStateFlow()

    // --- PHOTO AUTO-EDIT ---

    fun selectPhoto(context: Context, uri: Uri) {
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
                        recipe = null,
                        isLoadingImage = false,
                        statusBanner = "ছবি প্রস্তুত — এখন 'Auto Edit with AI' ট্যাপ করুন।",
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
                statusBanner = "AI ছবির আলো, মুখ, ব্যাকগ্রাউন্ড ও কালার স্ক্যান করছে...",
                savedUri = null,
            )
        }
        viewModelScope.launch {
            try {
                val previewForAi = MediaEditEngine.downscaleForAi(original, maxDim = 768)
                val recipe = aiEngine.analyzePhoto(previewForAi)
                if (previewForAi != original) previewForAi.recycle()

                _photoState.update {
                    it.copy(
                        isAnalyzing = false,
                        isRendering = true,
                        recipe = recipe,
                        statusBanner = "AI রেসিপি পাওয়া গেছে (${recipe.styleName}) — ছবি এডিট হচ্ছে...",
                    )
                }

                val edited = MediaEditEngine.applyPhotoRecipe(original, recipe)
                _photoState.update {
                    it.copy(
                        editedBitmap = edited,
                        isRendering = false,
                        statusBanner = "অটো এডিট সম্পন্ন! Before/After স্লাইড করে দেখুন।",
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Photo AI analysis timed out", e)
                _photoState.update {
                    it.copy(
                        isAnalyzing = false,
                        isRendering = false,
                        errorMessage = "AI সময়মতো উত্তর দিতে পারেনি (Timeout)। ইন্টারনেট চেক করে আবার চেষ্টা করুন।",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo AI analysis failed", e)
                _photoState.update {
                    it.copy(
                        isAnalyzing = false,
                        isRendering = false,
                        errorMessage = "AI অ্যানালাইসিস ব্যর্থ হয়েছে: ${e.localizedMessage ?: "Unknown error"}",
                    )
                }
            }
        }
    }

    fun tweakPhotoRecipe(transform: (PhotoEditRecipe) -> PhotoEditRecipe) {
        val current = _photoState.value
        val recipe = current.recipe ?: return
        val original = current.originalBitmap ?: return
        val updated = transform(recipe)
        _photoState.update { it.copy(recipe = updated, savedUri = null) }

        reRenderJob?.cancel()
        reRenderJob = viewModelScope.launch {
            _photoState.update { it.copy(isRendering = true) }
            try {
                val rendered = MediaEditEngine.applyPhotoRecipe(original, updated)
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

    fun saveEditedPhoto(context: Context) {
        val edited = _photoState.value.editedBitmap ?: return
        if (_photoState.value.isSaving) return
        _photoState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            MediaEditEngine.saveBitmapToGallery(context.applicationContext, edited)
                .onSuccess { uri ->
                    _photoState.update {
                        it.copy(
                            isSaving = false,
                            savedUri = uri,
                            statusBanner = "ছবি গ্যালারিতে সেভ হয়েছে! (Pictures/TamimAutoEditAI)",
                        )
                    }
                }
                .onFailure { error ->
                    _photoState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "ছবি সেভ করা যায়নি।",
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
                statusBanner = "AI ভিডিওর স্লো-মো, কাট পয়েন্ট ও সিনেমাটিক কালার তৈরি করছে...",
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
                _videoState.update {
                    it.copy(
                        plan = plan,
                        isAnalyzing = false,
                        statusBanner = "AI ভিডিও এডিট প্ল্যান প্রস্তুত (${plan.styleName})!",
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Video AI analysis timed out", e)
                _videoState.update {
                    it.copy(
                        isAnalyzing = false,
                        errorMessage = "AI ভিডিও অ্যানালাইসিস টাইমআউট হয়েছে। আবার চেষ্টা করুন।",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video AI analysis failed", e)
                _videoState.update {
                    it.copy(
                        isAnalyzing = false,
                        errorMessage = "ভিডিও AI অ্যানালাইসিস ব্যর্থ: ${e.localizedMessage ?: "Unknown error"}",
                    )
                }
            }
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
            val result = MediaEditEngine.exportEditedVideoToGallery(
                context = context.applicationContext,
                inputUri = uri,
                plan = plan,
                onProgress = { progress ->
                    _videoState.update { it.copy(exportProgress = progress) }
                },
            )
            result
                .onSuccess { saved ->
                    _videoState.update {
                        it.copy(
                            isExporting = false,
                            exportProgress = 1f,
                            savedUri = saved,
                            statusBanner = "ভিডিও গ্যালারিতে সেভ হয়েছে! (Movies/TamimAutoEditAI)",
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
