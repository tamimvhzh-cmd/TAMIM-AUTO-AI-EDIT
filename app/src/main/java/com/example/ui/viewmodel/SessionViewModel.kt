package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveSessionEntity
import com.example.data.AppPublicConfig
import com.example.data.KeyRedeemResult
import com.example.data.LocalAccessRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AccessUiState {
    data object Loading : AccessUiState
    data class Ready(
        val deviceCode: String,
        val activeSession: ActiveSessionEntity?,
        val hasAccess: Boolean,
        val isExpired: Boolean,
        val expiresAtMillis: Long?,
        val activeKeyCode: String?,
    ) : AccessUiState
}

class SessionViewModel(
    private val repository: LocalAccessRepository,
) : ViewModel() {

    val deviceCode: String = repository.deviceCode

    private val _accessState = MutableStateFlow<AccessUiState>(AccessUiState.Loading)
    val accessState: StateFlow<AccessUiState> = _accessState.asStateFlow()

    private val _isAdminUnlocked = MutableStateFlow(false)
    val isAdminUnlocked: StateFlow<Boolean> = _isAdminUnlocked.asStateFlow()

    private val _adminPinError = MutableStateFlow<String?>(null)
    val adminPinError: StateFlow<String?> = _adminPinError.asStateFlow()

    private val _redeemLoading = MutableStateFlow(false)
    val redeemLoading: StateFlow<Boolean> = _redeemLoading.asStateFlow()

    private val _redeemMessage = MutableStateFlow<String?>(null)
    val redeemMessage: StateFlow<String?> = _redeemMessage.asStateFlow()

    private val _redeemError = MutableStateFlow<String?>(null)
    val redeemError: StateFlow<String?> = _redeemError.asStateFlow()

    val publicConfig: StateFlow<AppPublicConfig> = repository.publicConfig
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AppPublicConfig(),
        )

    init {
        viewModelScope.launch {
            repository.ensureDefaultsInitialized()
        }
        viewModelScope.launch {
            repository.activeSession.collect { session ->
                val now = System.currentTimeMillis()
                val hasSession = session != null && session.deviceCode == deviceCode
                val isLifetime = hasSession && session?.expiresAtMillis == Long.MAX_VALUE
                val isExpired = hasSession && !isLifetime && now >= (session?.expiresAtMillis ?: 0L)
                val hasAccess = hasSession && !isExpired

                _accessState.value = AccessUiState.Ready(
                    deviceCode = deviceCode,
                    activeSession = session,
                    hasAccess = hasAccess,
                    isExpired = isExpired,
                    expiresAtMillis = session?.expiresAtMillis,
                    activeKeyCode = session?.keyCodeDisplay,
                )
            }
        }
    }

    fun redeemKey(rawKey: String) {
        if (_redeemLoading.value) return
        _redeemError.value = null
        _redeemMessage.value = null
        _redeemLoading.value = true
        viewModelScope.launch {
            when (val result = repository.redeemAccessKey(rawKey)) {
                is KeyRedeemResult.Success -> {
                    _redeemMessage.value = if (result.durationDays == 0) {
                        "স্থায়ী (Lifetime) আনলক হয়েছে!"
                    } else {
                        "সফলভাবে আনলক হয়েছে! (${result.durationDays} দিন মেয়াদ)"
                    }
                }
                is KeyRedeemResult.Failure -> {
                    _redeemError.value = result.messageBnEn
                }
            }
            _redeemLoading.value = false
        }
    }

    fun unlockAdminWithPin(pin: String, onSuccess: () -> Unit) {
        _adminPinError.value = null
        viewModelScope.launch {
            val ok = repository.verifyAdminPin(pin)
            if (ok) {
                _isAdminUnlocked.value = true
                onSuccess()
            } else {
                _adminPinError.value = "ভুল অ্যাডমিন পিন! আবার চেষ্টা করুন।"
            }
        }
    }

    fun clearAdminPinError() {
        _adminPinError.value = null
    }

    fun lockAdmin() {
        _isAdminUnlocked.value = false
    }

    fun lockStudioSession() {
        viewModelScope.launch {
            repository.clearSession()
            _redeemMessage.value = null
            _redeemError.value = null
        }
    }
}
