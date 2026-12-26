package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.extractFirestoreErrorMessage
import com.example.data.AccessKeyRecord
import com.example.data.AccessKeyStatus
import com.example.data.AccessRepository
import com.example.data.AppPublicConfig
import com.example.data.KeyRedeemResult
import com.example.data.UserProfileRecord
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AccessUiState {
    data object Loading : AccessUiState
    data class Ready(
        val profile: UserProfileRecord?,
        val activeKey: AccessKeyRecord?,
        val isAdmin: Boolean,
        val hasAccess: Boolean,
        val isBanned: Boolean,
        val isExpired: Boolean,
        val expiresAtMillis: Long?,
        val activeKeyCode: String?,
    ) : AccessUiState

    data class Error(val message: String) : AccessUiState
}

class SessionViewModel(
    private val repository: AccessRepository,
) : ViewModel() {

    private val _isAdmin = MutableStateFlow(repository.isCurrentUserBootstrappedAdmin())
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _redeemLoading = MutableStateFlow(false)
    val redeemLoading: StateFlow<Boolean> = _redeemLoading.asStateFlow()

    private val _redeemMessage = MutableStateFlow<String?>(null)
    val redeemMessage: StateFlow<String?> = _redeemMessage.asStateFlow()

    private val _redeemError = MutableStateFlow<String?>(null)
    val redeemError: StateFlow<String?> = _redeemError.asStateFlow()

    private val _profileState = MutableStateFlow<UserProfileRecord?>(null)
    private val _activeKeyState = MutableStateFlow<AccessKeyRecord?>(null)

    private val _accessState = MutableStateFlow<AccessUiState>(AccessUiState.Loading)
    val accessState: StateFlow<AccessUiState> = _accessState.asStateFlow()

    val publicConfig: StateFlow<AppPublicConfig> = repository.observePublicConfig()
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(AppPublicConfig())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AppPublicConfig(),
        )

    init {
        viewModelScope.launch {
            repository.ensureUserProfile()
            _isAdmin.value = repository.checkIsAdmin()
            recomputeAccess()
        }
        observeProfile()
        observeActiveKey()
    }

    private fun observeProfile() {
        viewModelScope.launch {
            repository.observeMyProfile()
                .map { profile -> profile }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    _accessState.value = AccessUiState.Error(
                        extractFirestoreErrorMessage(error, "প্রোফাইল লোড করা যায়নি।"),
                    )
                }
                .collect { profile ->
                    _profileState.value = profile
                    recomputeAccess()
                }
        }
    }

    private fun observeActiveKey() {
        viewModelScope.launch {
            repository.observeMyActiveKey()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                }
                .collect { key ->
                    _activeKeyState.value = key
                    recomputeAccess()
                }
        }
    }

    private fun recomputeAccess() {
        val profile = _profileState.value
        val activeKey = _activeKeyState.value
        val admin = _isAdmin.value
        val now = System.currentTimeMillis()

        val userBanned = profile?.banned == true
        val keyBanned = activeKey?.parsedStatus == AccessKeyStatus.BANNED ||
            activeKey?.parsedStatus == AccessKeyStatus.REVOKED
        val isBanned = !admin && (userBanned || keyBanned)

        val effectiveExpiry = activeKey?.expiresAtMillis ?: profile?.expiresAtMillis
        val effectiveKeyCode = activeKey?.code ?: profile?.activeKeyCode
        val hasKey = !effectiveKeyCode.isNullOrBlank() && effectiveExpiry != null
        val isExpired = hasKey && effectiveExpiry != null && now >= effectiveExpiry
        val hasAccess = admin || (!isBanned && hasKey && !isExpired)

        _accessState.value = AccessUiState.Ready(
            profile = profile,
            activeKey = activeKey,
            isAdmin = admin,
            hasAccess = hasAccess,
            isBanned = isBanned,
            isExpired = isExpired,
            expiresAtMillis = effectiveExpiry,
            activeKeyCode = effectiveKeyCode,
        )
    }

    fun redeemKey(rawKey: String) {
        if (_redeemLoading.value) return
        _redeemError.value = null
        _redeemMessage.value = null
        _redeemLoading.value = true
        viewModelScope.launch {
            when (val result = repository.redeemAccessKey(rawKey)) {
                is KeyRedeemResult.Success -> {
                    _redeemMessage.value = "সফলভাবে আনলক হয়েছে! (${result.keyCode})"
                    recomputeAccess()
                }
                is KeyRedeemResult.Failure -> {
                    _redeemError.value = result.messageBnEn
                }
            }
            _redeemLoading.value = false
        }
    }

    fun clearFeedback() {
        _redeemError.value = null
        _redeemMessage.value = null
    }
}
