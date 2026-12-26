package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.extractFirestoreErrorMessage
import com.example.data.AccessKeyRecord
import com.example.data.AccessKeyStatus
import com.example.data.AccessRepository
import com.example.data.AppPublicConfig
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

sealed interface AdminListState<out T> {
    data object Loading : AdminListState<Nothing>
    data class Success<T>(val items: List<T>) : AdminListState<T>
    data class Error(val message: String) : AdminListState<Nothing>
}

class AdminViewModel(
    private val repository: AccessRepository,
) : ViewModel() {

    val keysState: StateFlow<AdminListState<AccessKeyRecord>> = repository.observeAllKeys()
        .map<List<AccessKeyRecord>, AdminListState<AccessKeyRecord>> { AdminListState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(
                AdminListState.Error(
                    extractFirestoreErrorMessage(error, "পাসওয়ার্ড তালিকা লোড করা যায়নি।"),
                ),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AdminListState.Loading,
        )

    val usersState: StateFlow<AdminListState<UserProfileRecord>> = repository.observeAllUsers()
        .map<List<UserProfileRecord>, AdminListState<UserProfileRecord>> { AdminListState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(
                AdminListState.Error(
                    extractFirestoreErrorMessage(error, "ইউজার তালিকা লোড করা যায়নি।"),
                ),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AdminListState.Loading,
        )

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

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _lastGeneratedKey = MutableStateFlow<String?>(null)
    val lastGeneratedKey: StateFlow<String?> = _lastGeneratedKey.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    fun generateKey(durationDays: Int, note: String) {
        if (_isBusy.value) return
        val safeDays = durationDays.coerceIn(1, 365)
        _isBusy.value = true
        viewModelScope.launch {
            repository.createAccessKey(safeDays, note)
                .onSuccess { code ->
                    _lastGeneratedKey.value = code
                    _feedbackMessage.value = "নতুন পাসওয়ার্ড তৈরি হয়েছে: $code"
                }
                .onFailure { error ->
                    _feedbackMessage.value = extractFirestoreErrorMessage(error, "পাসওয়ার্ড তৈরি করা যায়নি।")
                }
            _isBusy.value = false
        }
    }

    fun toggleKeyBan(record: AccessKeyRecord) {
        val next = if (record.parsedStatus == AccessKeyStatus.BANNED) {
            AccessKeyStatus.ACTIVE
        } else {
            AccessKeyStatus.BANNED
        }
        viewModelScope.launch {
            repository.setKeyStatus(record.code, next)
                .onSuccess {
                    _feedbackMessage.value = if (next == AccessKeyStatus.BANNED) {
                        "${record.code} ব্যান করা হয়েছে।"
                    } else {
                        "${record.code} আনব্যান করা হয়েছে।"
                    }
                }
                .onFailure { error ->
                    _feedbackMessage.value = extractFirestoreErrorMessage(error, "স্ট্যাটাস আপডেট হয়নি।")
                }
        }
    }

    fun deleteKey(keyCode: String) {
        viewModelScope.launch {
            repository.deleteAccessKey(keyCode)
                .onSuccess { _feedbackMessage.value = "$keyCode ডিলিট করা হয়েছে।" }
                .onFailure { error ->
                    _feedbackMessage.value = extractFirestoreErrorMessage(error, "ডিলিট করা যায়নি।")
                }
        }
    }

    fun toggleUserBan(user: UserProfileRecord) {
        val targetBan = !user.banned
        viewModelScope.launch {
            repository.setUserBanned(user.userId, targetBan)
                .onSuccess {
                    _feedbackMessage.value = if (targetBan) {
                        "${user.displayName} ব্যান করা হয়েছে।"
                    } else {
                        "${user.displayName} আনব্যান করা হয়েছে।"
                    }
                }
                .onFailure { error ->
                    _feedbackMessage.value = extractFirestoreErrorMessage(error, "ইউজার স্ট্যাটাস আপডেট হয়নি।")
                }
        }
    }

    fun saveTelegramConfig(url: String, message: String) {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            repository.savePublicConfig(url, message)
                .onSuccess {
                    _feedbackMessage.value = "টেলিগ্রাম হেল্প সেটিংস সেভ হয়েছে।"
                }
                .onFailure { error ->
                    _feedbackMessage.value = extractFirestoreErrorMessage(error, "সেটিংস সেভ করা যায়নি।")
                }
            _isBusy.value = false
        }
    }

    fun consumeFeedback() {
        _feedbackMessage.value = null
    }
}
