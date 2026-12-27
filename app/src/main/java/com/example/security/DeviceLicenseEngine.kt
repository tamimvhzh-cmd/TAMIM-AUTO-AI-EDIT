package com.example.security

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object DeviceLicenseEngine {

    private const val DEVICE_PREFS = "tamim_device_identity"
    private const val KEY_FALLBACK_ID = "fallback_device_uuid"
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val PBKDF2_ITERATIONS = 12_000
    private const val PBKDF2_KEY_BITS = 256

    // Precomputed salted PBKDF2-HMAC-SHA256 hash of initial Admin PIN (plaintext is never stored)
    const val INITIAL_ADMIN_PIN_SALT_HEX = "b91cfcd4f21223da632bcf50978908af"
    const val INITIAL_ADMIN_PIN_HASH_HEX = "1665dbbf12781a0183d79b51271f8c140e04fd419d688f1ad0a76317944b49db"

    const val LIFETIME_DAYS = 0
    val ACCESS_KEY_REGEX = Regex("^TAMIM-EDIT-(\\d{1,3}DAY|LIFE)-([A-Z2-9]{7})$")
    val DEVICE_CODE_REGEX = Regex("^TM-[A-Z2-9]{4}-[A-Z2-9]{4}$")

    private val secureRandom = SecureRandom()

    private fun deriveSigningKeyBytes(): ByteArray {
        val partA = intArrayOf(0x54, 0x41, 0x4D, 0x49, 0x4D, 0x2D, 0x52, 0x4F, 0x59, 0x41, 0x4C, 0x2D, 0x43, 0x49, 0x4E, 0x45)
        val partB = intArrayOf(0x13, 0x7A, 0x2B, 0x6F, 0x44, 0x91, 0x0E, 0xC5, 0x38, 0xA2, 0x5D, 0x87, 0x1F, 0x63, 0xB9, 0x4A)
        val combined = ByteArray(partA.size + partB.size)
        for (i in partA.indices) {
            combined[i] = (partA[i] xor 0x37).toByte()
        }
        for (i in partB.indices) {
            combined[partA.size + i] = (partB[i] xor 0x5C).toByte()
        }
        return sha256(combined + "TAMIM_DEVICE_LOCK_V1".toByteArray(Charsets.UTF_8))
    }

    @SuppressLint("HardwareIds")
    fun getDeviceCode(context: Context): String {
        val appContext = context.applicationContext
        val rawAndroidId = try {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (_: Exception) {
            null
        }
        val baseId = if (!rawAndroidId.isNullOrBlank() && rawAndroidId != "9774d56d682e549c") {
            rawAndroidId
        } else {
            val prefs = appContext.getSharedPreferences(DEVICE_PREFS, Context.MODE_PRIVATE)
            prefs.getString(KEY_FALLBACK_ID, null) ?: UUID.randomUUID().toString().also {
                prefs.edit().putString(KEY_FALLBACK_ID, it).apply()
            }
        }
        val digest = sha256("TAMIM-DEVICE:$baseId".toByteArray(Charsets.UTF_8))
        val chars = CharArray(8) { idx ->
            val v = digest[idx].toInt() and 0xFF
            ALPHABET[v % ALPHABET.length]
        }
        return "TM-${String(chars, 0, 4)}-${String(chars, 4, 4)}"
    }

    fun normalizeDeviceCode(raw: String): String {
        val clean = raw.trim().uppercase().replace(" ", "").replace("-", "")
        val body = if (clean.startsWith("TM")) clean.removePrefix("TM") else clean
        return if (body.length == 8 && body.all { it in ALPHABET }) {
            "TM-${body.substring(0, 4)}-${body.substring(4, 8)}"
        } else {
            raw.trim().uppercase()
        }
    }

    fun isValidDeviceCode(raw: String): Boolean =
        DEVICE_CODE_REGEX.matches(normalizeDeviceCode(raw))

    fun generateDeviceLockedKey(targetDeviceCode: String, durationDays: Int): String {
        val normalizedDevice = normalizeDeviceCode(targetDeviceCode)
        require(DEVICE_CODE_REGEX.matches(normalizedDevice)) {
            "সঠিক Device Code দিন (উদাহরণ: TM-8K2P-4N9X)।"
        }
        val safeDays = if (durationDays <= 0) LIFETIME_DAYS else durationDays.coerceIn(1, 365)
        val termTag = if (safeDays == LIFETIME_DAYS) "LIFE" else "${safeDays}DAY"
        val nonce = buildString(2) {
            repeat(2) {
                append(ALPHABET[secureRandom.nextInt(ALPHABET.length)])
            }
        }
        val signature = computeKeySignature(normalizedDevice, safeDays, nonce)
        return "TAMIM-EDIT-$termTag-$nonce$signature"
    }

    data class VerifiedKeyInfo(
        val keyCode: String,
        val durationDays: Int, // 0 == LIFETIME
        val keyHash: String,
    ) {
        val isLifetime: Boolean get() = durationDays == LIFETIME_DAYS
    }

    fun parseAndVerifyKeyForDevice(rawInput: String, thisDeviceCode: String): VerifiedKeyInfo? {
        val code = rawInput.trim().uppercase().replace(" ", "")
        val match = ACCESS_KEY_REGEX.matchEntire(code) ?: return null
        val termToken = match.groupValues[1]
        val durationDays = if (termToken == "LIFE") {
            LIFETIME_DAYS
        } else {
            val parsed = termToken.removeSuffix("DAY").toIntOrNull() ?: return null
            if (parsed !in 1..365) return null
            parsed
        }
        val suffix = match.groupValues[2]
        val nonce = suffix.substring(0, 2)
        val providedSig = suffix.substring(2, 7)

        val expectedSig = computeKeySignature(normalizeDeviceCode(thisDeviceCode), durationDays, nonce)
        val matches = MessageDigest.isEqual(
            providedSig.toByteArray(Charsets.UTF_8),
            expectedSig.toByteArray(Charsets.UTF_8),
        )
        if (!matches) return null

        return VerifiedKeyInfo(
            keyCode = code,
            durationDays = durationDays,
            keyHash = sha256Hex("TAMIM-KEY:$code".toByteArray(Charsets.UTF_8)),
        )
    }

    fun hashKeyCode(rawKey: String): String {
        val code = rawKey.trim().uppercase().replace(" ", "")
        return sha256Hex("TAMIM-KEY:$code".toByteArray(Charsets.UTF_8))
    }

    private fun computeKeySignature(normalizedDevice: String, durationDays: Int, nonce: String): String {
        val payload = "$normalizedDevice|$durationDays|$nonce".toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(deriveSigningKeyBytes(), "HmacSHA256"))
        }
        val digest = mac.doFinal(payload)
        return buildString(5) {
            for (i in 0 until 5) {
                val idx = (digest[i].toInt() and 0xFF) % ALPHABET.length
                append(ALPHABET[idx])
            }
        }
    }

    fun generateSaltHex(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.toHex()
    }

    fun hashPinHex(pin: String, saltHex: String): String {
        val saltBytes = saltHex.hexToBytes()
        return try {
            val spec = PBEKeySpec(pin.toCharArray(), saltBytes, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
                .toHex()
        } catch (_: Exception) {
            var acc = sha256(saltBytes + pin.toByteArray(Charsets.UTF_8))
            repeat(1200) { acc = sha256(acc + saltBytes) }
            acc.toHex()
        }
    }

    fun verifyPin(enteredPin: String, expectedSaltHex: String, expectedHashHex: String): Boolean {
        val computed = hashPinHex(enteredPin.trim(), expectedSaltHex)
        return MessageDigest.isEqual(
            computed.toByteArray(Charsets.UTF_8),
            expectedHashHex.toByteArray(Charsets.UTF_8),
        )
    }

    private fun sha256(input: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(input)

    private fun sha256Hex(input: ByteArray): String = sha256(input).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray {
        val clean = trim()
        require(clean.length % 2 == 0) { "Invalid hex salt length" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
