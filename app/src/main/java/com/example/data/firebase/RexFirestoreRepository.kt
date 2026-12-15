package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.domain.model.BackendJobEntity
import com.example.domain.model.JobStatus
import com.example.domain.model.PlatformSettingsEntity
import com.example.domain.model.RexProjectEntity
import com.example.domain.model.RexUserProfile
import com.example.security.isFirebaseInitialized
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class RexFirestoreRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = null
) {
    constructor(context: Context) : this(
        db = if (isFirebaseInitialized(context.applicationContext)) {
            runCatching {
                FirebaseFirestore.getInstance(
                    context.applicationContext.getString(R.string.firestore_database_id)
                )
            }.getOrNull()
        } else null,
        auth = if (isFirebaseInitialized(context.applicationContext)) {
            runCatching { Firebase.auth }.getOrNull()
        } else null
    )

    companion object {
        const val OWNER_EMAIL = "rakeshben35@gmail.com"
    }

    private fun requireDb(): FirebaseFirestore =
        db ?: throw IllegalStateException("Cloud Firestore is unavailable in builds without google-services.json.")

    private fun requireUserId(): String =
        auth?.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    // --- User Profile & Bootstrap ---

    suspend fun ensureUserProfile(user: FirebaseUser, preferredDisplayName: String = ""): Result<Unit> {
        val activeDb = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val path = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            val docRef = activeDb.collection("users").document(uid)
            val existing = docRef.get().await()
            val isBootstrappedOwner = user.email.equals(OWNER_EMAIL, ignoreCase = true) && user.isEmailVerified
            val resolvedName = preferredDisplayName.trim().take(60)
                .ifEmpty { user.displayName?.trim()?.take(60).orEmpty() }
                .ifEmpty { "REX Architect" }
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to (user.email ?: ""),
                    "displayName" to resolvedName,
                    "role" to if (isBootstrappedOwner) "owner" else "user",
                    "status" to "active",
                    "aiRequestsCount" to 0L,
                    "projectsCount" to 0L,
                    "apkUploadsCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updatedName = preferredDisplayName.trim().take(60)
                    .ifEmpty { user.displayName?.trim()?.take(60).orEmpty() }
                    .ifEmpty { existing.getString("displayName") ?: "REX Architect" }
                docRef.update(
                    mapOf(
                        "displayName" to updatedName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            if (isBootstrappedOwner) {
                val adminRef = activeDb.collection("admins").document(uid)
                if (!adminRef.get().await().exists()) {
                    adminRef.set(
                        mapOf(
                            "userId" to uid,
                            "email" to OWNER_EMAIL,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<RexUserProfile?> = flow {
        val activeDb = db
        if (activeDb == null) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            activeDb.collection("users").document(userId)
                .snapshots()
                .map { snap -> snap.toObject(RexUserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth?.currentUser?.uid == userId) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    // --- Projects (Scoped by ownerId) ---

    fun observeUserProjects(userId: String): Flow<List<RexProjectEntity>> = flow {
        val activeDb = db
        if (activeDb == null) {
            emit(emptyList())
            return@flow
        }
        val path = "projects"
        emitAll(
            activeDb.collection("projects")
                .whereEqualTo("ownerId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RexProjectEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth?.currentUser?.uid == userId) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveProject(
        projectId: String?,
        name: String,
        sourceType: String,
        sourceLocation: String,
        status: JobStatus,
        summary: String,
        verifiedEvidenceText: String,
        aiInferredText: String,
        activeVersion: Long,
        fileCount: Long,
        apkPackageName: String
    ): Result<String> {
        val activeDb = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val uid = auth?.currentUser?.uid
        val path = if (projectId.isNullOrBlank()) "projects" else "projects/$projectId"
        return try {
            val activeUid = requireUserId()
            val email = auth?.currentUser?.email.orEmpty()
            val safeName = name.trim().take(80).ifEmpty { "Untitled REX Project" }
            val safeSummary = summary.take(2000)
            val safeVerified = verifiedEvidenceText.take(12000)
            val safeInferred = aiInferredText.take(12000)

            if (projectId.isNullOrBlank()) {
                val docRef = activeDb.collection("projects").document()
                val payload = mapOf(
                    "ownerId" to activeUid,
                    "ownerEmail" to email,
                    "name" to safeName,
                    "sourceType" to sourceType,
                    "sourceLocation" to sourceLocation.take(300),
                    "status" to status.name,
                    "summary" to safeSummary,
                    "verifiedEvidenceText" to safeVerified,
                    "aiInferredText" to safeInferred,
                    "activeVersion" to activeVersion,
                    "fileCount" to fileCount,
                    "apkPackageName" to apkPackageName.take(150),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()

                // Increment user counter best-effort
                runCatching {
                    val userUpdates = mutableMapOf<String, Any>(
                        "projectsCount" to FieldValue.increment(1),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (sourceType.startsWith("APK")) {
                        userUpdates["apkUploadsCount"] = FieldValue.increment(1)
                    }
                    activeDb.collection("users").document(activeUid).update(userUpdates).await()
                }
                Result.success(docRef.id)
            } else {
                val docRef = activeDb.collection("projects").document(projectId)
                docRef.update(
                    mapOf(
                        "name" to safeName,
                        "status" to status.name,
                        "summary" to safeSummary,
                        "verifiedEvidenceText" to safeVerified,
                        "aiInferredText" to safeInferred,
                        "activeVersion" to activeVersion,
                        "fileCount" to fileCount,
                        "apkPackageName" to apkPackageName.take(150),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(projectId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (uid != null) handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun recordAiUsage(): Result<Unit> {
        val activeDb = db ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val uid = auth?.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        return try {
            activeDb.collection("users").document(uid).update(
                mapOf(
                    "aiRequestsCount" to FieldValue.increment(1),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun logBackendJob(
        projectId: String,
        projectName: String,
        sourceType: String,
        status: JobStatus,
        progress: Long,
        logsSummary: String,
        outputSummary: String = "",
        errorMessage: String = ""
    ): Result<String> {
        return try {
            val activeDb = requireDb()
            val uid = requireUserId()
            val docRef = activeDb.collection("jobs").document()
            val safeProjectId = projectId.trim().take(120).ifEmpty { "session_job" }
            val safeProjectName = projectName.trim().take(80).ifEmpty { "REX Analysis Job" }
            val payload = mapOf(
                "userId" to uid,
                "projectId" to safeProjectId,
                "projectName" to safeProjectName,
                "sourceType" to sourceType.take(40).ifEmpty { "APK_FILE" },
                "status" to status.name,
                "progress" to progress.coerceIn(0L, 100L),
                "logsSummary" to logsSummary.take(4000),
                "outputSummary" to outputSummary.take(1000),
                "errorMessage" to errorMessage.take(1000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "jobs")
            Result.failure(e)
        }
    }

    // --- User Jobs ---

    fun observeUserJobs(userId: String): Flow<List<BackendJobEntity>> = flow {
        val activeDb = db
        if (activeDb == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            activeDb.collection("jobs")
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(BackendJobEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth?.currentUser?.uid == userId) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, "jobs")
                    }
                    throw error
                }
        )
    }

    // --- Super Admin Operations (Enforced server-side by firestore.rules isAdmin()) ---

    fun observeAllUsersAdmin(): Flow<List<RexUserProfile>> = flow {
        val activeDb = db
        if (activeDb == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            activeDb.collection("users")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RexUserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "users")
                    throw error
                }
        )
    }

    fun observeAllProjectsAdmin(): Flow<List<RexProjectEntity>> = flow {
        val activeDb = db
        if (activeDb == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            activeDb.collection("projects")
                .snapshots()
                .map { snap ->
                    snap.toObjects(RexProjectEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "projects")
                    throw error
                }
        )
    }

    fun observeAllJobsAdmin(): Flow<List<BackendJobEntity>> = flow {
        val activeDb = db
        if (activeDb == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            activeDb.collection("jobs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(BackendJobEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "jobs")
                    throw error
                }
        )
    }

    fun observePlatformSettings(): Flow<PlatformSettingsEntity> = flow {
        val activeDb = db
        if (activeDb == null) {
            emit(PlatformSettingsEntity())
            return@flow
        }
        emitAll(
            activeDb.collection("platform_settings").document("global")
                .snapshots()
                .map { snap ->
                    snap.toObject(PlatformSettingsEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: PlatformSettingsEntity()
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.GET, "platform_settings/global")
                    throw error
                }
        )
    }

    suspend fun setUserBlockedStatus(targetUid: String, blocked: Boolean): Result<Unit> {
        val path = "users/$targetUid"
        return try {
            val activeDb = requireDb()
            requireUserId()
            val newStatus = if (blocked) "blocked" else "active"
            activeDb.collection("users").document(targetUid).update(
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePlatformSettings(
        defaultModel: String,
        maxUploadMb: Long,
        customEndpointsEnabled: Boolean,
        maintenanceMode: Boolean
    ): Result<Unit> {
        val path = "platform_settings/global"
        return try {
            val activeDb = requireDb()
            val uid = requireUserId()
            val payload = mapOf(
                "defaultModel" to defaultModel,
                "maxUploadMb" to maxUploadMb.coerceIn(5L, 500L),
                "customEndpointsEnabled" to customEndpointsEnabled,
                "maintenanceMode" to maintenanceMode,
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            activeDb.collection("platform_settings").document("global").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        val path = "projects/$projectId"
        return try {
            val activeDb = requireDb()
            requireUserId()
            activeDb.collection("projects").document(projectId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
