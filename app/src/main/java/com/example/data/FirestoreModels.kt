package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AccessKeyStatus {
    ACTIVE,
    BANNED,
    REVOKED,
    ;

    companion object {
        fun fromRaw(raw: String?): AccessKeyStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

@Keep
@IgnoreExtraProperties
data class AccessKeyRecord(
    @DocumentId val code: String = "",
    val durationDays: Long = 1L,
    val status: String = AccessKeyStatus.ACTIVE.name,
    val boundUserId: String? = null,
    val boundUserEmail: String? = null,
    val boundUserName: String? = null,
    val note: String? = null,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    val activatedAt: Timestamp? = null,
    val expiresAtMillis: Long? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: AccessKeyStatus
        get() = AccessKeyStatus.fromRaw(status)

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val exp = expiresAtMillis ?: return false
        return nowMillis > exp
    }

    val isClaimed: Boolean
        get() = !boundUserId.isNullOrBlank()
}

@Keep
@IgnoreExtraProperties
data class UserProfileRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val banned: Boolean = false,
    val activeKeyCode: String? = null,
    val expiresAtMillis: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun hasValidAccess(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (banned) return false
        if (activeKeyCode.isNullOrBlank()) return false
        val exp = expiresAtMillis ?: return false
        return nowMillis < exp
    }
}

@Keep
@IgnoreExtraProperties
data class AppPublicConfig(
    val telegramUrl: String = DEFAULT_TELEGRAM_URL,
    val supportMessage: String = DEFAULT_SUPPORT_MESSAGE,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    companion object {
        const val DEFAULT_TELEGRAM_URL = "https://t.me/Tamim_supports"
        const val DEFAULT_SUPPORT_MESSAGE =
            "পাসওয়ার্ড সংগ্রহ, মেয়াদ বৃদ্ধি বা যেকোনো সাহায্যের জন্য আমাদের অফিসিয়াল টেলিগ্রামে যোগাযোগ করুন (@Tamim_supports)।"
    }
}

@Keep
@IgnoreExtraProperties
data class AdminRecord(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

val BOOTSTRAPPED_ADMIN_EMAILS = setOf(
    "tamimvhzh@gmail.com",
    "biddutsheikh500@gmail.com",
)
val ACCESS_KEY_REGEX = Regex("^TAMIM-EDIT-[0-9]{1,3}DAY-[A-Z0-9]{4,8}$")
