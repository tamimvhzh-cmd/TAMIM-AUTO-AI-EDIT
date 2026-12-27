package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ApiDownloadConfigStore
import com.example.data.AppPublicConfig
import com.example.data.IssuedKeyEntity
import com.example.data.LocalAccessRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminViewModel(
    private val repository: LocalAccessRepository,
    private val apiConfigStore: ApiDownloadConfigStore,
) : ViewModel() {

    val thisDeviceCode: String = repository.deviceCode
    val apiDownloadUrl: StateFlow<String> = apiConfigStore.apiUrl

    val issuedKeys: StateFlow<List<IssuedKeyEntity>> = repository.issuedKeys
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    val publicConfig: StateFlow<AppPublicConfig> = repository.publicConfig
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AppPublicConfig(),
        )

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _lastGeneratedKey = MutableStateFlow<IssuedKeyEntity?>(null)
    val lastGeneratedKey: StateFlow<IssuedKeyEntity?> = _lastGeneratedKey.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    fun generateKey(targetDeviceCode: String, durationDays: Int, note: String) {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            repository.createDeviceLockedKey(targetDeviceCode, durationDays, note)
                .onSuccess { entity ->
                    _lastGeneratedKey.value = entity
                    val termLabel = if (entity.durationDays == 0) "Lifetime • স্থায়ী" else "${entity.durationDays} দিন"
                    _feedbackMessage.value = "ডিভাইস-লকড পাসওয়ার্ড তৈরি হয়েছে! ($termLabel)"
                }
                .onFailure { error ->
                    _feedbackMessage.value = error.message ?: "পাসওয়ার্ড তৈরি করা যায়নি।"
                }
            _isBusy.value = false
        }
    }

    fun setKeyBanned(keyCode: String, banned: Boolean) {
        viewModelScope.launch {
            repository.setIssuedKeyStatus(keyCode, banned)
                .onSuccess {
                    _feedbackMessage.value = if (banned) "কী ব্যান করা হয়েছে।" else "কী আনব্যান করা হয়েছে।"
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "স্ট্যাটাস আপডেট ব্যর্থ।"
                }
        }
    }

    fun deleteKey(keyCode: String) {
        viewModelScope.launch {
            repository.deleteIssuedKey(keyCode)
                .onSuccess { _feedbackMessage.value = "কী ডিলিট হয়েছে।" }
                .onFailure { err -> _feedbackMessage.value = err.message ?: "ডিলিট ব্যর্থ।" }
        }
    }

    fun changeAdminPin(currentPin: String, newPin: String, confirmPin: String) {
        if (newPin.trim() != confirmPin.trim()) {
            _feedbackMessage.value = "নতুন পিন এবং কনফার্ম পিন মিলছে না।"
            return
        }
        viewModelScope.launch {
            repository.changeAdminPin(currentPin, newPin)
                .onSuccess { _feedbackMessage.value = "অ্যাডমিন পিন সফলভাবে পরিবর্তন হয়েছে!" }
                .onFailure { err -> _feedbackMessage.value = err.message ?: "পিন পরিবর্তন ব্যর্থ।" }
        }
    }

    fun saveSupportConfig(telegramUrl: String, supportMessage: String) {
        viewModelScope.launch {
            repository.saveSupportConfig(telegramUrl, supportMessage)
                .onSuccess { _feedbackMessage.value = "সাপোর্ট তথ্য সেভ হয়েছে!" }
                .onFailure { err -> _feedbackMessage.value = err.message ?: "সেভ ব্যর্থ।" }
        }
    }

    fun saveApiDownloadUrl(rawUrl: String) {
        apiConfigStore.saveApiUrl(rawUrl)
            .onSuccess { _feedbackMessage.value = "API ডাউনলোড লিংক সেভ হয়েছে!" }
            .onFailure { err -> _feedbackMessage.value = err.message ?: "সঠিক https:// লিংক দিন।" }
    }

    fun resetApiDownloadUrl() {
        apiConfigStore.resetToDefault()
        _feedbackMessage.value = "ডিফল্ট API ডাউনলোড লিংক ফিরিয়ে আনা হয়েছে।"
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }
}
