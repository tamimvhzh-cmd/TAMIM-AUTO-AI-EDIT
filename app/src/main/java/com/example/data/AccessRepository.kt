package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.Date

sealed interface KeyRedeemResult {
    data class Success(val keyCode: String, val expiresAtMillis: Long) : KeyRedeemResult
    data class Failure(val messageBnEn: String) : KeyRedeemResult
}

class AccessRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private val auth = Firebase.auth
    private val secureRandom = SecureRandom()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google first.")

    fun isCurrentUserBootstrappedAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        val email = user.email?.lowercase() ?: return false
        return email in BOOTSTRAPPED_ADMIN_EMAILS && user.isEmailVerified
    }

    suspend fun checkIsAdmin(): Boolean {
        val uid = auth.currentUser?.uid ?: return false
        if (isCurrentUserBootstrappedAdmin()) return true
        return try {
            val doc = db.collection("admins").document(uid).get().await()
            doc.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "admins/$uid")
            false
        }
    }

    suspend fun ensureUserProfile(): Result<UserProfileRecord> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Google Sign-In প্রয়োজন।"))
        val uid = user.uid
        val docRef = db.collection("users").document(uid)
        val path = docRef.path
        return try {
            val snap = docRef.get().await()
            val displayName = (user.displayName ?: "User").take(120)
            val email = (user.email ?: "").take(160)
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "banned" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
                Result.success(
                    UserProfileRecord(
                        id = uid,
                        userId = uid,
                        displayName = displayName,
                        email = email,
                        banned = false,
                    ),
                )
            } else {
                val record = snap.toObject(
                    UserProfileRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                ) ?: UserProfileRecord(id = uid, userId = uid, displayName = displayName, email = email)
                if (!record.banned && (record.displayName != displayName || record.email != email)) {
                    docRef.update(
                        mapOf(
                            "displayName" to displayName,
                            "email" to email,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                }
                Result.success(record)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeMyProfile(): Flow<UserProfileRecord?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        UserProfileRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val ex = fsError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                },
        )
    }

    fun observePublicConfig(): Flow<AppPublicConfig> = flow {
        requireUserId()
        val path = "appConfig/public"
        emitAll(
            db.collection("appConfig").document("public")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) {
                        AppPublicConfig()
                    } else {
                        snap.toObject(
                            AppPublicConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        ) ?: AppPublicConfig()
                    }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    // Fallback cleanly to default config if admin hasn't saved one yet
                    emit(AppPublicConfig())
                },
        )
    }

    fun observeMyActiveKey(): Flow<AccessKeyRecord?> = flow {
        val uid = requireUserId()
        val path = "accessKeys"
        emitAll(
            db.collection("accessKeys")
                .whereEqualTo("boundUserId", uid)
                .snapshots()
                .map { snap ->
                    val list = snap.toObjects(
                        AccessKeyRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                    list.maxByOrNull { it.expiresAtMillis ?: 0L }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val ex = fsError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    suspend fun redeemAccessKey(rawInput: String): KeyRedeemResult {
        val user = auth.currentUser
            ?: return KeyRedeemResult.Failure("প্রথমে Google দিয়ে সাইন-ইন করুন।")
        val uid = user.uid
        val code = rawInput.trim().uppercase()

        if (!ACCESS_KEY_REGEX.matches(code)) {
            return KeyRedeemResult.Failure(
                "পাসওয়ার্ড ফরম্যাট সঠিক নয়।\nউদাহরণ: TAMIM-EDIT-1DAY-A7K9P",
            )
        }

        val keyRef = db.collection("accessKeys").document(code)
        val userRef = db.collection("users").document(uid)

        return try {
            val profileResult = ensureUserProfile()
            val profile = profileResult.getOrNull()
            if (profile?.banned == true) {
                return KeyRedeemResult.Failure(
                    "আপনার অ্যাকাউন্ট ব্যান করা হয়েছে (Banned)। সহায়তার জন্য টেলিগ্রামে যোগাযোগ করুন।",
                )
            }

            val keySnap = keyRef.get().await()
            if (!keySnap.exists()) {
                return KeyRedeemResult.Failure(
                    "এই পাসওয়ার্ডটি পাওয়া যায়নি (Invalid Key)। অ্যাডমিনের কাছ থেকে সঠিক পাসওয়ার্ড নিন।",
                )
            }

            val key = keySnap.toObject(
                AccessKeyRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: return KeyRedeemResult.Failure("পাসওয়ার্ড তথ্য পড়া যায়নি।")

            when (key.parsedStatus) {
                AccessKeyStatus.BANNED -> return KeyRedeemResult.Failure(
                    "এই পাসওয়ার্ডটি ব্যান করা হয়েছে (Key Banned)।",
                )
                AccessKeyStatus.REVOKED -> return KeyRedeemResult.Failure(
                    "এই পাসওয়ার্ডটি বাতিল করা হয়েছে (Key Revoked)।",
                )
                AccessKeyStatus.ACTIVE -> Unit
            }

            val nowMillis = System.currentTimeMillis()
            if (key.boundUserId != null && key.boundUserId != uid) {
                return KeyRedeemResult.Failure(
                    "এই পাসওয়ার্ডটি ইতোমধ্যে অন্য একটি অ্যাকাউন্টে ব্যবহৃত হচ্ছে।",
                )
            }

            if (key.boundUserId == uid) {
                val exp = key.expiresAtMillis ?: 0L
                if (nowMillis >= exp) {
                    return KeyRedeemResult.Failure(
                        "এই পাসওয়ার্ডের মেয়াদ শেষ হয়ে গেছে (Expired)। নতুন পাসওয়ার্ডের জন্য টেলিগ্রামে যোগাযোগ করুন।",
                    )
                }
                return KeyRedeemResult.Success(code, exp)
            }

            // First-time claim: atomically bind key and update user profile
            val durationDays = key.durationDays.coerceIn(1L, 365L)
            val expiresAtMillis = nowMillis + (durationDays * 86_400_000L) - 5_000L
            val displayName = (user.displayName ?: "User").take(120)
            val email = (user.email ?: "").take(160)

            val batch = db.batch()
            batch.update(
                keyRef,
                mapOf(
                    "boundUserId" to uid,
                    "boundUserEmail" to email,
                    "boundUserName" to displayName,
                    "activatedAt" to FieldValue.serverTimestamp(),
                    "expiresAtMillis" to expiresAtMillis,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.update(
                userRef,
                mapOf(
                    "displayName" to displayName,
                    "email" to email,
                    "activeKeyCode" to code,
                    "expiresAtMillis" to expiresAtMillis,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()

            KeyRedeemResult.Success(code, expiresAtMillis)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, keyRef.path)
            KeyRedeemResult.Failure(
                extractUserFriendlyRedeemError(e),
            )
        }
    }

    private fun extractUserFriendlyRedeemError(e: Exception): String {
        val msg = e.localizedMessage.orEmpty()
        return when {
            msg.contains("PERMISSION_DENIED", ignoreCase = true) ->
                "পাসওয়ার্ড যাচাইয়ের অনুমতি মেলেনি — কী-টি হয়তো ব্যানড বা ব্যবহৃত।"
            msg.contains("UNAVAILABLE", ignoreCase = true) ->
                "ইন্টারনেট সংযোগ চেক করে আবার চেষ্টা করুন।"
            else -> "পাসওয়ার্ড যাচাই ব্যর্থ হয়েছে: $msg"
        }
    }

    // --- ADMIN OPERATIONS ---

    fun observeAllKeys(): Flow<List<AccessKeyRecord>> = flow {
        val uid = requireUserId()
        val path = "accessKeys"
        emitAll(
            db.collection("accessKeys")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        AccessKeyRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val ex = fsError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    fun observeAllUsers(): Flow<List<UserProfileRecord>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        UserProfileRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val ex = fsError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    fun generateKeyCode(durationDays: Int): String {
        val safeDays = durationDays.coerceIn(1, 365)
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = buildString {
            repeat(5) {
                append(alphabet[secureRandom.nextInt(alphabet.length)])
            }
        }
        return "TAMIM-EDIT-${safeDays}DAY-$suffix"
    }

    suspend fun createAccessKey(durationDays: Int, note: String): Result<String> {
        val path = "accessKeys"
        return try {
            val uid = requireUserId()
            val safeDays = durationDays.coerceIn(1, 365)
            val code = generateKeyCode(safeDays)
            val cleanNote = note.trim().take(200)
            val payload = buildMap<String, Any> {
                put("durationDays", safeDays.toLong())
                put("status", AccessKeyStatus.ACTIVE.name)
                put("createdBy", uid)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
                if (cleanNote.isNotEmpty()) {
                    put("note", cleanNote)
                }
            }
            db.collection("accessKeys").document(code).set(payload).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun setKeyStatus(keyCode: String, status: AccessKeyStatus): Result<Unit> {
        val path = "accessKeys/$keyCode"
        return try {
            requireUserId()
            db.collection("accessKeys").document(keyCode)
                .update(
                    mapOf(
                        "status" to status.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAccessKey(keyCode: String): Result<Unit> {
        val path = "accessKeys/$keyCode"
        return try {
            requireUserId()
            db.collection("accessKeys").document(keyCode).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun setUserBanned(userId: String, banned: Boolean): Result<Unit> {
        val path = "users/$userId"
        return try {
            requireUserId()
            db.collection("users").document(userId)
                .update(
                    mapOf(
                        "banned" to banned,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun savePublicConfig(telegramUrl: String, supportMessage: String): Result<Unit> {
        val path = "appConfig/public"
        return try {
            requireUserId()
            val trimmedUrl = telegramUrl.trim()
            require(trimmedUrl.isEmpty() || trimmedUrl.startsWith("https://t.me/")) {
                "টেলিগ্রাম লিংক অবশ্যই https://t.me/ দিয়ে শুরু হতে হবে।"
            }
            val cleanMsg = supportMessage.trim().take(300)
            val docRef = db.collection("appConfig").document("public")
            val exists = docRef.get().await().exists()
            val payload = mapOf(
                "telegramUrl" to trimmedUrl.take(200),
                "supportMessage" to cleanMsg,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (exists) {
                docRef.update(payload).await()
            } else {
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}

fun formatRemainingDuration(expiresAtMillis: Long?, nowMillis: Long = System.currentTimeMillis()): String {
    if (expiresAtMillis == null) return "Not activated"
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

fun Timestamp?.toShortDateLabel(): String {
    val date: Date = this?.toDate() ?: return "—"
    return android.text.format.DateFormat.format("dd MMM, hh:mm a", date).toString()
}
