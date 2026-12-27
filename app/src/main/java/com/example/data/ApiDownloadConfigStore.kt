package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class MediaKind {
    PHOTO,
    VIDEO,
}

data class PendingMediaPayload(
    val cacheFile: File,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: MediaKind,
)

class ApiDownloadConfigStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _apiUrl = MutableStateFlow(loadSavedUrl())
    val apiUrl: StateFlow<String> = _apiUrl.asStateFlow()

    private fun loadSavedUrl(): String {
        val stored = prefs.getString(KEY_API_URL, null)?.trim().orEmpty()
        return if (isValidHttpsUrl(stored)) stored else DEFAULT_API_URL
    }

    fun saveApiUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (!isValidHttpsUrl(trimmed)) {
            return Result.failure(
                IllegalArgumentException("সঠিক https:// API লিংক দিন (যেমন: https://example.com/api.html?k=...)"),
            )
        }
        prefs.edit().putString(KEY_API_URL, trimmed).apply()
        _apiUrl.value = trimmed
        return Result.success(trimmed)
    }

    fun resetToDefault(): String {
        prefs.edit().remove(KEY_API_URL).apply()
        _apiUrl.value = DEFAULT_API_URL
        return DEFAULT_API_URL
    }

    companion object {
        private const val PREFS_NAME = "tamim_api_download_prefs"
        private const val KEY_API_URL = "api_download_url"
        const val DEFAULT_API_URL = "https://tamimvhzh-cmd.github.io/Tamim/api.html?k=tm_amhmswjj"

        fun isValidHttpsUrl(url: String): Boolean {
            if (url.isBlank() || url.length > 1024) return false
            return try {
                val parsed = Uri.parse(url)
                parsed.scheme.equals("https", ignoreCase = true) && !parsed.host.isNullOrBlank()
            } catch (_: Exception) {
                false
            }
        }
    }
}
