package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.ChatMessageDoc
import com.example.data.model.SocialPostDoc
import com.example.data.model.UserProfileDoc
import com.example.data.model.UserRecordDoc
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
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

class CollTalkRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDocRef(uid: String) = db.collection("users").document(uid)

    fun observeProfile(userId: String): Flow<UserProfileDoc?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        val path = "users/$uid"
        emitAll(
            userDocRef(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeMessages(userId: String): Flow<List<ChatMessageDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        val path = "users/$uid/messages"
        emitAll(
            userDocRef(uid).collection("messages")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observePosts(userId: String): Flow<List<SocialPostDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        val path = "users/$uid/posts"
        emitAll(
            userDocRef(uid).collection("posts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SocialPostDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeRecords(userId: String): Flow<List<UserRecordDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Session user mismatch" }
        val path = "users/$uid/records"
        emitAll(
            userDocRef(uid).collection("records")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(UserRecordDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun handleFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    suspend fun ensureProfileExists(
        displayName: String?,
        email: String?
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val ref = userDocRef(uid)
            val snap = ref.get().await()
            if (!snap.exists()) {
                val safeName = displayName?.trim()?.take(100)?.takeIf { it.isNotBlank() } ?: "Student Researcher"
                val emailPrefix = email?.substringBefore("@")
                    ?.lowercase()
                    ?.replace(Regex("[^a-z0-9._]"), "")
                    ?.take(30)
                    ?.takeIf { it.length >= 3 }
                    ?: "student.research"

                val payload = mapOf(
                    "userId" to uid,
                    "fullName" to safeName,
                    "username" to emailPrefix,
                    "role" to "College Student",
                    "institution" to "University of Delhi",
                    "campus" to "North Campus",
                    "faculty" to "Faculty of Technology",
                    "department" to "Department of Computer Science & Engineering",
                    "programme" to "B.Tech CSE",
                    "graduationYear" to "2028",
                    "bio" to "Computer Vision | AI | 3D Reconstruction",
                    "githubUrl" to "https://github.com/$emailPrefix",
                    "skills" to listOf("Python", "PyTorch", "OpenCV", "C++", "Kotlin"),
                    "interests" to listOf("Computer Vision", "3D Reconstruction", "Robotics", "AI"),
                    "verificationStatus" to "Unverified",
                    "themeMode" to "system",
                    "onboardingCompleted" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        fullName: String? = null,
        username: String? = null,
        role: String? = null,
        institution: String? = null,
        campus: String? = null,
        faculty: String? = null,
        department: String? = null,
        programme: String? = null,
        graduationYear: String? = null,
        bio: String? = null,
        githubUrl: String? = null,
        skills: List<String>? = null,
        interests: List<String>? = null,
        verificationStatus: String? = null,
        themeMode: String? = null,
        onboardingCompleted: Boolean? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            // Never permit client self-verification to "Verified"
            val safeVerification = verificationStatus?.let {
                if (it == "Pending Verification") "Pending Verification" else "Unverified"
            }
            val rawUpdates = mutableMapOf<String, Any?>(
                "fullName" to fullName?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                "username" to username?.trim()?.take(40)?.takeIf { it.length >= 3 },
                "role" to role,
                "institution" to institution?.trim()?.take(120)?.takeIf { it.isNotEmpty() },
                "campus" to campus?.trim()?.take(120),
                "faculty" to faculty?.trim()?.take(120),
                "department" to department?.trim()?.take(120),
                "programme" to programme?.trim()?.take(120),
                "graduationYear" to graduationYear?.trim()?.take(16),
                "bio" to bio?.trim()?.take(300),
                "githubUrl" to githubUrl?.trim()?.take(200),
                "skills" to skills?.take(20),
                "interests" to interests?.take(20),
                "verificationStatus" to safeVerification,
                "themeMode" to themeMode?.takeIf { it in listOf("system", "light", "dark") },
                "onboardingCompleted" to onboardingCompleted,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val updates = rawUpdates.filterValues { it != null } as Map<String, Any>
            userDocRef(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        conversationId: String,
        senderName: String,
        text: String,
        attachmentType: String = "none",
        attachmentTitle: String? = null,
        attachmentSubtitle: String? = null,
        attachmentRefId: String? = null,
        replyToText: String? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated/messages"
        return try {
            val uid = requireUserId()
            val trimmed = text.trim().take(2000)
            require(trimmed.isNotEmpty()) { "Message text cannot be empty" }
            val docRef = userDocRef(uid).collection("messages").document()
            docPath = docRef.path
            val payload = mapOf<String, Any?>(
                "userId" to uid,
                "conversationId" to conversationId.take(64),
                "senderName" to senderName.trim().take(80).ifEmpty { "You" },
                "text" to trimmed,
                "fromSelf" to true,
                "attachmentType" to attachmentType,
                "attachmentTitle" to attachmentTitle?.take(160)?.takeIf { it.isNotBlank() },
                "attachmentSubtitle" to attachmentSubtitle?.take(200)?.takeIf { it.isNotBlank() },
                "attachmentRefId" to attachmentRefId?.take(64)?.takeIf { it.isNotBlank() },
                "replyToText" to replyToText?.take(300)?.takeIf { it.isNotBlank() },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun reactToMessage(messageId: String, reaction: String): Result<Unit> {
        var docPath = "users/unauthenticated/messages/$messageId"
        return try {
            val uid = requireUserId()
            val docRef = userDocRef(uid).collection("messages").document(messageId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "reaction" to reaction.take(16),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createPost(
        authorName: String,
        authorHandle: String,
        institution: String,
        category: String,
        caption: String,
        mediaKey: String,
        repoLink: String = "",
        skills: List<String> = emptyList()
    ): Result<Unit> {
        var docPath = "users/unauthenticated/posts"
        return try {
            val uid = requireUserId()
            val trimmed = caption.trim().take(2000)
            require(trimmed.isNotEmpty()) { "Post caption cannot be empty" }
            val docRef = userDocRef(uid).collection("posts").document()
            docPath = docRef.path
            val payload = mapOf<String, Any?>(
                "userId" to uid,
                "authorName" to authorName.trim().take(80).ifEmpty { "Student Researcher" },
                "authorHandle" to authorHandle.trim().take(50).ifEmpty { "student.research" },
                "institution" to institution.trim().take(120).ifEmpty { "University of Delhi" },
                "category" to category.trim().take(40).ifEmpty { "Campus Life" },
                "caption" to trimmed,
                "mediaKey" to mediaKey.take(64),
                "repoLink" to repoLink.trim().take(200).takeIf { it.isNotEmpty() },
                "skills" to skills.take(10),
                "likesCount" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertRecord(
        recordId: String,
        recordType: String,
        targetId: String,
        title: String,
        subtitle: String = "",
        category: String = "",
        status: String = "Active",
        notes: String = ""
    ): Result<Unit> {
        var docPath = "users/unauthenticated/records/$recordId"
        return try {
            val uid = requireUserId()
            val safeId = recordId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
            require(safeId.isNotEmpty()) { "Record ID cannot be empty" }
            val docRef = userDocRef(uid).collection("records").document(safeId)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                val updates = mapOf<String, Any?>(
                    "title" to title.trim().take(160).ifEmpty { "Item" },
                    "subtitle" to subtitle.trim().take(240),
                    "status" to status.trim().take(40).ifEmpty { "Active" },
                    "notes" to notes.trim().take(1000),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updates).await()
            } else {
                val payload = mapOf<String, Any?>(
                    "userId" to uid,
                    "recordType" to recordType,
                    "targetId" to targetId.trim().take(100).ifEmpty { safeId },
                    "title" to title.trim().take(160).ifEmpty { "Item" },
                    "subtitle" to subtitle.trim().take(240).takeIf { it.isNotEmpty() },
                    "category" to category.trim().take(80).takeIf { it.isNotEmpty() },
                    "status" to status.trim().take(40).ifEmpty { "Active" },
                    "notes" to notes.trim().take(1000).takeIf { it.isNotEmpty() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteRecord(recordId: String): Result<Unit> {
        var docPath = "users/unauthenticated/records/$recordId"
        return try {
            val uid = requireUserId()
            val safeId = recordId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
            val docRef = userDocRef(uid).collection("records").document(safeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
