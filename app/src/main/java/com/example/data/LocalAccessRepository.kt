package com.example.data

import android.content.Context
import androidx.room.withTransaction
import com.example.security.DeviceLicenseEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

sealed interface KeyRedeemResult {
    data class Success(val keyCode: String, val expiresAtMillis: Long, val durationDays: Int) : KeyRedeemResult
    data class Failure(val messageBnEn: String) : KeyRedeemResult
}

class LocalAccessRepository(context: Context) {

    private val appContext = context.applicationContext
    private val db = TamimDatabase.getInstance(appContext)
    private val sessionDao = db.activeSessionDao()
    private val consumedDao = db.consumedKeyDao()
    private val issuedDao = db.issuedKeyDao()
    private val settingsDao = db.appSettingsDao()

    val deviceCode: String = DeviceLicenseEngine.getDeviceCode(appContext)

    val activeSession: Flow<ActiveSessionEntity?> = sessionDao.observeSession()

    val issuedKeys: Flow<List<IssuedKeyEntity>> = issuedDao.observeAllIssuedKeys()

    val publicConfig: Flow<AppPublicConfig> = settingsDao.observeSettings().map { entity ->
        if (entity == null) {
            AppPublicConfig()
        } else {
            AppPublicConfig(
                telegramUrl = entity.telegramUrl.ifBlank { AppPublicConfig.DEFAULT_TELEGRAM_URL },
                supportMessage = entity.supportMessage.ifBlank { AppPublicConfig.DEFAULT_SUPPORT_MESSAGE },
            )
        }
    }

    suspend fun ensureDefaultsInitialized(): AppSettingsEntity = withContext(Dispatchers.IO) {
        val existing = settingsDao.getSettingsOnce()
        if (existing != null) return@withContext existing
        val initial = AppSettingsEntity(
            id = 1,
            adminPinHash = DeviceLicenseEngine.INITIAL_ADMIN_PIN_HASH_HEX,
            adminPinSalt = DeviceLicenseEngine.INITIAL_ADMIN_PIN_SALT_HEX,
            telegramUrl = AppPublicConfig.DEFAULT_TELEGRAM_URL,
            supportMessage = AppPublicConfig.DEFAULT_SUPPORT_MESSAGE,
            updatedAtMillis = System.currentTimeMillis(),
        )
        settingsDao.saveSettings(initial)
        initial
    }

    suspend fun redeemAccessKey(rawInput: String): KeyRedeemResult = withContext(Dispatchers.IO) {
        val cleanKey = rawInput.trim().uppercase().replace(" ", "")
        if (!DeviceLicenseEngine.ACCESS_KEY_REGEX.matches(cleanKey)) {
            return@withContext KeyRedeemResult.Failure(
                "পাসওয়ার্ড ফরম্যাট সঠিক নয়।\nউদাহরণ: TAMIM-EDIT-1DAY-A7K9P2M বা TAMIM-EDIT-LIFE-A7K9P2M",
            )
        }

        if (issuedDao.isDeviceBannedLocally(deviceCode)) {
            return@withContext KeyRedeemResult.Failure(
                "এই ডিভাইসটি ব্যান করা হয়েছে (BANNED)। আনব্যানের জন্য টেলিগ্রামে যোগাযোগ করুন।",
            )
        }

        val issuedEntry = issuedDao.findByKeyCode(cleanKey)
        if (issuedEntry?.status == AccessKeyStatusValues.BANNED) {
            return@withContext KeyRedeemResult.Failure(
                "এই পাসওয়ার্ডটি ব্যান করা হয়েছে (KEY BANNED)।",
            )
        }

        val keyHash = DeviceLicenseEngine.hashKeyCode(cleanKey)
        if (consumedDao.isKeyConsumed(keyHash)) {
            return@withContext KeyRedeemResult.Failure(
                "এই পাসওয়ার্ডটি আগে একবার ব্যবহার করা হয়েছে — একই পাসওয়ার্ড দ্বিতীয়বার ব্যবহার করা যাবে না।",
            )
        }

        val verified = DeviceLicenseEngine.parseAndVerifyKeyForDevice(cleanKey, deviceCode)
            ?: return@withContext KeyRedeemResult.Failure(
                "এই পাসওয়ার্ডটি এই ফোনের জন্য নয় অথবা ভুল পাসওয়ার্ড!\nসঠিক Device Code ($deviceCode) অ্যাডমিনকে পাঠিয়ে নতুন পাসওয়ার্ড নিন।",
            )

        val now = System.currentTimeMillis()
        val expiresAt = if (verified.isLifetime) {
            Long.MAX_VALUE
        } else {
            now + (verified.durationDays * 86_400_000L)
        }

        // Atomically mark key as permanently consumed and persist the unlocked session until expiry
        db.withTransaction {
            consumedDao.markConsumed(
                ConsumedKeyEntity(
                    keyHash = verified.keyHash,
                    durationDays = verified.durationDays,
                    consumedAtMillis = now,
                ),
            )
            sessionDao.saveSession(
                ActiveSessionEntity(
                    id = 1,
                    deviceCode = deviceCode,
                    keyCodeHash = verified.keyHash,
                    keyCodeDisplay = verified.keyCode,
                    durationDays = verified.durationDays,
                    activatedAtMillis = now,
                    expiresAtMillis = expiresAt,
                ),
            )
        }

        KeyRedeemResult.Success(
            keyCode = verified.keyCode,
            expiresAtMillis = expiresAt,
            durationDays = verified.durationDays,
        )
    }

    suspend fun clearSession(): Unit = withContext(Dispatchers.IO) {
        sessionDao.clearSession()
    }

    suspend fun verifyAdminPin(enteredPin: String): Boolean = withContext(Dispatchers.IO) {
        if (enteredPin.isBlank()) return@withContext false
        val settings = ensureDefaultsInitialized()
        DeviceLicenseEngine.verifyPin(
            enteredPin = enteredPin,
            expectedSaltHex = settings.adminPinSalt,
            expectedHashHex = settings.adminPinHash,
        )
    }

    suspend fun changeAdminPin(currentPin: String, newPin: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanNew = newPin.trim()
        if (cleanNew.length < 4 || cleanNew.length > 24) {
            return@withContext Result.failure(IllegalArgumentException("নতুন পিন ৪ থেকে ২৪ অক্ষরের মধ্যে হতে হবে।"))
        }
        val settings = ensureDefaultsInitialized()
        if (!DeviceLicenseEngine.verifyPin(currentPin, settings.adminPinSalt, settings.adminPinHash)) {
            return@withContext Result.failure(IllegalArgumentException("বর্তমান অ্যাডমিন পিন সঠিক নয়।"))
        }
        val newSalt = DeviceLicenseEngine.generateSaltHex()
        val newHash = DeviceLicenseEngine.hashPinHex(cleanNew, newSalt)
        settingsDao.saveSettings(
            settings.copy(
                adminPinHash = newHash,
                adminPinSalt = newSalt,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
        Result.success(Unit)
    }

    suspend fun createDeviceLockedKey(
        targetDeviceCode: String,
        durationDays: Int,
        note: String,
    ): Result<IssuedKeyEntity> = withContext(Dispatchers.IO) {
        try {
            val normalizedDevice = DeviceLicenseEngine.normalizeDeviceCode(targetDeviceCode)
            if (!DeviceLicenseEngine.isValidDeviceCode(normalizedDevice)) {
                return@withContext Result.failure(
                    IllegalArgumentException("সঠিক Device Code দিন (উদাহরণ: TM-8K2P-4N9X)।"),
                )
            }
            val safeDays = if (durationDays <= 0) DeviceLicenseEngine.LIFETIME_DAYS else durationDays.coerceIn(1, 365)
            val generated = DeviceLicenseEngine.generateDeviceLockedKey(normalizedDevice, safeDays)
            val entity = IssuedKeyEntity(
                keyCode = generated,
                targetDeviceCode = normalizedDevice,
                durationDays = safeDays,
                note = note.trim().take(120),
                status = AccessKeyStatusValues.ACTIVE,
                createdAtMillis = System.currentTimeMillis(),
            )
            issuedDao.insertKey(entity)
            Result.success(entity)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setIssuedKeyStatus(keyCode: String, banned: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val newStatus = if (banned) AccessKeyStatusValues.BANNED else AccessKeyStatusValues.ACTIVE
            issuedDao.updateStatus(keyCode, newStatus)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteIssuedKey(keyCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            issuedDao.deleteKey(keyCode)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveSupportConfig(telegramUrl: String, supportMessage: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cleanUrl = telegramUrl.trim()
            if (cleanUrl.isNotEmpty() && !cleanUrl.startsWith("https://t.me/")) {
                return@withContext Result.failure(
                    IllegalArgumentException("টেলিগ্রাম লিংক অবশ্যই https://t.me/ দিয়ে শুরু হতে হবে।"),
                )
            }
            val settings = ensureDefaultsInitialized()
            settingsDao.saveSettings(
                settings.copy(
                    telegramUrl = cleanUrl.ifBlank { AppPublicConfig.DEFAULT_TELEGRAM_URL }.take(200),
                    supportMessage = supportMessage.trim()
                        .ifBlank { AppPublicConfig.DEFAULT_SUPPORT_MESSAGE }
                        .take(300),
                    updatedAtMillis = System.currentTimeMillis(),
                ),
            )
            Result.success(Unit)
        }
}

fun formatRemainingDuration(expiresAtMillis: Long?, nowMillis: Long = System.currentTimeMillis()): String {
    if (expiresAtMillis == null) return "Inactive"
    if (expiresAtMillis == Long.MAX_VALUE) return "LIFETIME • স্থায়ী"
    val diff = expiresAtMillis - nowMillis
    if (diff <= 0L) return "Expired"
    val totalMinutes = diff / 60_000L
    val days = totalMinutes / (60L * 24L)
    val hours = (totalMinutes % (60L * 24L)) / 60L
    val minutes = totalMinutes % 60L
    return when {
        days > 0L -> "${days}d ${hours}h left"
        hours > 0L -> "${hours}h ${minutes}m left"
        else -> "${minutes.coerceAtLeast(1L)}m left"
    }
}

fun formatShortTimestamp(millis: Long): String =
    android.text.format.DateFormat.format("dd MMM, hh:mm a", millis).toString()
