package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

object AccessKeyStatusValues {
    const val ACTIVE = "ACTIVE"
    const val BANNED = "BANNED"
}

@Entity(tableName = "active_session")
data class ActiveSessionEntity(
    @PrimaryKey val id: Int = 1,
    val deviceCode: String,
    val keyCodeHash: String,
    val keyCodeDisplay: String,
    val durationDays: Int,
    val activatedAtMillis: Long,
    val expiresAtMillis: Long,
)

@Entity(tableName = "consumed_keys")
data class ConsumedKeyEntity(
    @PrimaryKey val keyHash: String,
    val durationDays: Int,
    val consumedAtMillis: Long,
)

@Entity(tableName = "issued_keys")
data class IssuedKeyEntity(
    @PrimaryKey val keyCode: String,
    val targetDeviceCode: String,
    val durationDays: Int,
    val note: String,
    val status: String = AccessKeyStatusValues.ACTIVE,
    val createdAtMillis: Long,
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val adminPinHash: String,
    val adminPinSalt: String,
    val telegramUrl: String = AppPublicConfig.DEFAULT_TELEGRAM_URL,
    val supportMessage: String = AppPublicConfig.DEFAULT_SUPPORT_MESSAGE,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class AppPublicConfig(
    val telegramUrl: String = DEFAULT_TELEGRAM_URL,
    val supportMessage: String = DEFAULT_SUPPORT_MESSAGE,
) {
    companion object {
        const val DEFAULT_TELEGRAM_URL = "https://t.me/Tamim_supports"
        const val DEFAULT_SUPPORT_MESSAGE =
            "পাসওয়ার্ড নিতে আপনার Device Code নিচের টেলিগ্রামে পাঠান — @Tamim_supports"
    }
}
