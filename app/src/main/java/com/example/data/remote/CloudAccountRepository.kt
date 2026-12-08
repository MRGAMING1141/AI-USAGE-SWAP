package com.example.data.remote

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.example.R
import com.example.domain.model.AuthMode
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class CloudAccountDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val accountEmail: String? = null,
    val providerType: String = ProviderType.GEMINI.name,
    val authMode: String = AuthMode.ACCOUNT_SESSION.name,
    val selectedModelId: String = "gemini-4-hydrogen",
    val priority: Long = 1L,
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

class CloudAccountRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before syncing accounts.")
        }
        return uid
    }

    suspend fun ensureUserWorkspace(displayName: String, email: String?): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().ifBlank { "Claude Switch User" }.take(120)
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val updates = buildMap<String, Any?> {
                    put("displayName", cleanName)
                    put("email", email?.trim()?.take(254))
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                docRef.update(updates).await()
            } else {
                val payload = buildMap<String, Any?> {
                    put("userId", uid)
                    put("displayName", cleanName)
                    put("email", email?.trim()?.take(254))
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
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

    fun observeCloudAccounts(): Flow<List<CloudAccountDto>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/accounts"
        emitAll(
            db.collection("users").document(uid).collection("accounts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudAccountDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncAccountProfile(profile: ProviderProfile): Result<Unit> {
        var path = "users/unauthenticated/accounts/${profile.id}"
        return try {
            val uid = requireUserId()
            val safeId = profile.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
            require(safeId.isNotBlank()) { "Account ID must not be blank" }
            val docRef = db.collection("users").document(uid).collection("accounts").document(safeId)
            path = docRef.path
            val existing = docRef.get().await()
            val cleanName = profile.name.trim().ifBlank { profile.providerType.displayName }.take(100)
            val cleanModel = profile.selectedModelId.trim().ifBlank { "gemini-4-hydrogen" }.take(120)
            val cleanEmail = profile.accountEmail?.trim()?.take(254)?.ifBlank { null }

            if (existing.exists()) {
                val updateMap = buildMap<String, Any?> {
                    put("name", cleanName)
                    if (cleanEmail != null) put("accountEmail", cleanEmail)
                    put("providerType", profile.providerType.name)
                    put("authMode", profile.authMode.name)
                    put("selectedModelId", cleanModel)
                    put("priority", profile.priority.coerceIn(1, 1000))
                    put("enabled", profile.isEnabled)
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                docRef.update(updateMap).await()
            } else {
                val createMap = buildMap<String, Any?> {
                    put("userId", uid)
                    put("name", cleanName)
                    if (cleanEmail != null) put("accountEmail", cleanEmail)
                    put("providerType", profile.providerType.name)
                    put("authMode", profile.authMode.name)
                    put("selectedModelId", cleanModel)
                    put("priority", profile.priority.coerceIn(1, 1000))
                    put("enabled", profile.isEnabled)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAccountProfile(profileId: String): Result<Unit> {
        var path = "users/unauthenticated/accounts/$profileId"
        return try {
            val uid = requireUserId()
            val safeId = profileId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
            val docRef = db.collection("users").document(uid).collection("accounts").document(safeId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
