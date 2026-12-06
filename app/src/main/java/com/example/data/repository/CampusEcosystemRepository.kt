package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.data.model.*
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.functions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

/**
 * Phase 6 Verified Campus & Institutional Ecosystem repository.
 * Targets the canonical named Firestore database and enforces real, server-backed
 * institution hierarchy, verification, official publishing, communities (reusing Phase 3
 * conversations), clubs, events, academic resources, accountable anonymous help,
 * faculty directory, and permission-controlled institution administration.
 */
class CampusEcosystemRepository(
    private val db: FirebaseFirestore,
    private val storageRepository: StorageRepository = StorageRepository(),
    private val auth: FirebaseAuth = Firebase.auth,
    private val functions: FirebaseFunctions = Firebase.functions("us-central1"),
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sign in required.")

    // =========================================================================
    // 1. INSTITUTION DIRECTORY & HIERARCHY
    // =========================================================================
    fun observeInstitutions(): Flow<List<InstitutionDoc>> = flow {
        requireUid()
        emitAll(
            db.collection("institutions")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(InstitutionDoc::class.java)?.copy(id = doc.id)
                    }.filter { it.status == "active" }
                        .sortedBy { it.name.lowercase() }
                }
                .catch { emit(emptyList()) },
        )
    }

    fun observeHierarchyLevel(institutionId: String, subcollection: String): Flow<List<InstitutionHierarchyNodeDoc>> = flow {
        requireUid()
        if (institutionId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            db.collection("institutions").document(institutionId)
                .collection(subcollection)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(InstitutionHierarchyNodeDoc::class.java)?.copy(id = doc.id, level = subcollection)
                    }.sortedBy { it.name.lowercase() }
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun createHierarchyNode(
        institutionId: String,
        subcollection: String, // campuses | faculties | departments | programmes | batches
        name: String,
        code: String = "",
        parentId: String = "",
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(institutionId.isNotBlank() && name.trim().length >= 2) { "Provide valid institution and name." }
        val nodeId = "${subcollection.take(4)}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        db.collection("institutions").document(institutionId)
            .collection(subcollection).document(nodeId)
            .set(
                mapOf(
                    "name" to name.trim().take(120),
                    "code" to code.trim().take(24),
                    "parentId" to parentId.trim(),
                    "level" to subcollection,
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        nodeId
    }

    /**
     * Submits a request to add an unlisted institution.
     * NEVER automatically creates a verified institution.
     */
    suspend fun submitInstitutionAdditionRequest(
        requesterName: String,
        country: String,
        institutionName: String,
        city: String,
        officialDomain: String,
        website: String,
        notes: String,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(country.trim().length >= 2) { "Country is required." }
        require(institutionName.trim().length >= 3) { "Institution name must be at least 3 characters." }
        val reqId = "instreq_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        db.collection("institutionAdditionRequests").document(reqId)
            .set(
                mapOf(
                    "requesterUid" to uid,
                    "requesterName" to requesterName.trim().take(100),
                    "country" to country.trim().take(80),
                    "institutionName" to institutionName.trim().take(140),
                    "city" to city.trim().take(80),
                    "officialDomain" to officialDomain.trim().lowercase().take(120),
                    "website" to website.trim().take(200),
                    "notes" to notes.trim().take(500),
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        reqId
    }

    /**
     * Saves the user's self-selected institution preference on their profile.
     * Explicitly does NOT grant verified institutional membership!
     */
    suspend fun saveSelectedInstitutionPreference(selection: InstitutionHierarchySelection): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        val now = FieldValue.serverTimestamp()
        val profilePatch = mapOf(
            "institution" to selection.institutionName.trim().take(120),
            "department" to selection.department.trim().take(100),
            "course" to selection.programme.trim().take(100),
            "graduationYear" to selection.academicBatch.trim().take(24),
            "updatedAt" to now,
        )
        val batch = db.batch()
        batch.update(db.collection("users").document(uid), profilePatch)
        batch.update(db.collection("publicProfiles").document(uid), profilePatch)
        batch.commit().await()
    }

    // =========================================================================
    // 2. INSTITUTIONAL VERIFICATION
    // =========================================================================
    fun observeMyVerificationRequests(): Flow<List<VerificationRequestDoc>> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("verificationRequests")
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(VerificationRequestDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }.sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun submitVerificationRequest(
        context: Context,
        requesterName: String,
        institutionId: String,
        institutionName: String,
        requestedRole: String,
        verificationMethod: String, // institutional_email | document_review
        institutionalEmail: String,
        enrollmentId: String,
        department: String,
        programme: String,
        academicBatch: String,
        documentUri: Uri?,
        note: String,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(institutionId.isNotBlank()) { "Select an institution first." }
        require(institutionalEmail.contains("@")) { "Enter a valid institutional email address." }
        val reqId = "vr_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        var documentPath = ""
        if (documentUri != null) {
            val upload = storageRepository.uploadPrivateVerificationDocument(
                context = context,
                uri = documentUri,
                requestId = reqId,
            ).getOrThrow()
            documentPath = upload.storagePath
        }
        db.collection("verificationRequests").document(reqId)
            .set(
                mapOf(
                    "userId" to uid,
                    "requesterName" to requesterName.trim().take(100),
                    "requestedRole" to requestedRole.trim(),
                    "requestedInstitutionId" to institutionId.trim(),
                    "institutionName" to institutionName.trim().take(140),
                    "verificationMethod" to verificationMethod,
                    "institutionalEmail" to institutionalEmail.trim().lowercase().take(160),
                    "enrollmentId" to enrollmentId.trim().take(64),
                    "department" to department.trim().take(100),
                    "programme" to programme.trim().take(100),
                    "academicBatch" to academicBatch.trim().take(32),
                    "documentPath" to documentPath,
                    "note" to note.trim().take(300),
                    "status" to "pending_review",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        reqId
    }

    suspend fun verifyInstitutionalEmailViaCloudFunction(
        institutionId: String,
        requestedRole: String,
    ): Result<String> = runCatchingSafe {
        requireUid()
        val result = functions
            .getHttpsCallable("verifyInstitutionalEmail")
            .call(mapOf("institutionId" to institutionId, "requestedRole" to requestedRole))
            .await()
        val map = result.data as? Map<*, *>
        map?.get("institutionName")?.toString().orEmpty().ifBlank { "Verified" }
    }

    // =========================================================================
    // 3. OFFICIAL LAYER (OFFICIAL ANNOUNCEMENTS)
    // =========================================================================
    fun observeOfficialAnnouncements(institutionId: String): Flow<List<OfficialAnnouncementDoc>> = flow {
        requireUid()
        val query = if (institutionId.isNotBlank()) {
            db.collection("officialAnnouncements").whereEqualTo("institutionId", institutionId)
        } else {
            db.collection("officialAnnouncements").whereEqualTo("visibility", "public")
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    val raw = snap.documents.mapNotNull { doc ->
                        doc.toObject(OfficialAnnouncementDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }
                    CampusDomainEngine.filterOfficialAnnouncements(raw)
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun publishOfficialAnnouncement(
        context: Context,
        institutionId: String,
        institutionName: String,
        publisherName: String,
        publisherRole: String,
        headline: String,
        body: String,
        category: String,
        audience: String,
        priority: String,
        visibility: String,
        pinned: Boolean,
        expiryDays: Int?,
        attachmentUri: Uri?,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(headline.trim().length >= 3) { "Headline must be at least 3 characters." }
        require(body.trim().length >= 3) { "Announcement body must be at least 3 characters." }
        val annId = "ann_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        var storagePath = ""
        var attachmentName = ""
        if (attachmentUri != null) {
            val uploaded = storageRepository.uploadInstitutionResource(context, institutionId, attachmentUri).getOrThrow()
            storagePath = uploaded.storagePath
            attachmentName = uploaded.fileName
        }
        val data = mutableMapOf<String, Any>(
            "institutionId" to institutionId,
            "institutionName" to institutionName.trim().take(140),
            "publisherUid" to uid,
            "publisherName" to publisherName.trim().take(100),
            "publisherRole" to publisherRole.trim().take(64),
            "headline" to headline.trim().take(180),
            "body" to body.trim().take(4000),
            "category" to category.trim().take(48),
            "audience" to audience.trim().take(80),
            "priority" to priority.lowercase().takeIf { it in listOf("normal", "high", "urgent") }.orEmpty().ifBlank { "normal" },
            "circularStoragePath" to storagePath,
            "attachmentName" to attachmentName,
            "pinned" to pinned,
            "visibility" to if (visibility == "public") "public" else "institution",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (expiryDays != null && expiryDays > 0) {
            data["expiresAt"] = Timestamp(Date(System.currentTimeMillis() + expiryDays * 86_400_000L))
        }
        db.collection("officialAnnouncements").document(annId).set(data).await()
        annId
    }

    suspend fun toggleAnnouncementPin(announcementId: String, pinned: Boolean): Result<Unit> = runCatchingSafe {
        requireUid()
        db.collection("officialAnnouncements").document(announcementId)
            .update(mapOf("pinned" to pinned, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
    }

    suspend fun deleteOfficialAnnouncement(announcementId: String): Result<Unit> = runCatchingSafe {
        requireUid()
        db.collection("officialAnnouncements").document(announcementId).delete().await()
    }

    // =========================================================================
    // 4. COMMUNITIES (REUSING PHASE 3 CONVERSATIONS FOR LINKED GROUPS/CHANNELS)
    // =========================================================================
    fun observeCommunities(institutionId: String): Flow<List<CommunityDoc>> = flow {
        requireUid()
        val query = if (institutionId.isNotBlank()) {
            db.collection("communities").whereEqualTo("institutionId", institutionId)
        } else {
            db.collection("communities").whereEqualTo("joinPolicy", "open")
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(CommunityDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }.sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun createCommunityWithLinkedConversation(
        name: String,
        description: String,
        category: String,
        department: String,
        joinPolicy: String,
        institutionId: String,
        institutionName: String,
        creatorName: String,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(name.trim().length >= 2) { "Community name is required." }
        val communityId = "comm_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val linkedGroupId = "grp_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val now = FieldValue.serverTimestamp()

        val batch = db.batch()
        // 1. Create canonical Phase 3 group conversation (NO second chat system!)
        val convRef = db.collection("conversations").document(linkedGroupId)
        batch.set(
            convRef,
            mapOf(
                "type" to "group",
                "title" to "${name.trim()} Discussion",
                "description" to description.trim().take(200),
                "memberIds" to listOf(uid),
                "institutionId" to institutionId,
                "createdBy" to uid,
                "status" to "active",
                "lastMessageText" to "Community discussion group created",
                "lastMessageType" to "system",
                "createdAt" to now,
                "updatedAt" to now,
            ),
        )
        batch.set(
            convRef.collection("members").document(uid),
            mapOf(
                "uid" to uid,
                "role" to "owner",
                "membershipStatus" to "active",
                "joinedAt" to now,
            ),
        )
        // 2. Create community referencing linkedConversationId
        val commRef = db.collection("communities").document(communityId)
        batch.set(
            commRef,
            mapOf(
                "name" to name.trim().take(100),
                "description" to description.trim().take(500),
                "category" to category.trim().take(48),
                "department" to department.trim().take(100),
                "joinPolicy" to joinPolicy.takeIf { it in listOf("open", "institution_only", "private") }.orEmpty().ifBlank { "open" },
                "institutionId" to institutionId,
                "institutionName" to institutionName.trim().take(140),
                "linkedConversationId" to linkedGroupId,
                "linkedChannelId" to "",
                "memberCount" to 1,
                "createdBy" to uid,
                "status" to "active",
                "createdAt" to now,
                "updatedAt" to now,
            ),
        )
        batch.set(
            commRef.collection("members").document(uid),
            mapOf(
                "uid" to uid,
                "displayName" to creatorName.trim().take(100),
                "role" to "owner",
                "membershipStatus" to "active",
                "joinedAt" to now,
            ),
        )
        batch.commit().await()
        communityId
    }

    suspend fun joinCommunity(communityId: String, displayName: String): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        db.collection("communities").document(communityId)
            .collection("members").document(uid)
            .set(
                mapOf(
                    "uid" to uid,
                    "displayName" to displayName.trim().take(100),
                    "role" to "member",
                    "membershipStatus" to "active",
                    "joinedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    suspend fun requestToJoinCommunity(communityId: String, requesterName: String, note: String): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        db.collection("communities").document(communityId)
            .collection("joinRequests").document(uid)
            .set(
                mapOf(
                    "requesterUid" to uid,
                    "requesterName" to requesterName.trim().take(100),
                    "note" to note.trim().take(300),
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    suspend fun reviewCommunityJoinRequest(
        communityId: String,
        requesterUid: String,
        requesterName: String,
        approve: Boolean,
    ): Result<Unit> = runCatchingSafe {
        requireUid()
        val commRef = db.collection("communities").document(communityId)
        val batch = db.batch()
        batch.update(
            commRef.collection("joinRequests").document(requesterUid),
            mapOf("status" to if (approve) "approved" else "declined"),
        )
        if (approve) {
            batch.set(
                commRef.collection("members").document(requesterUid),
                mapOf(
                    "uid" to requesterUid,
                    "displayName" to requesterName.trim().take(100),
                    "role" to "member",
                    "membershipStatus" to "active",
                    "joinedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }
        batch.commit().await()
    }

    suspend fun leaveCommunity(communityId: String): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        db.collection("communities").document(communityId).collection("members").document(uid).delete().await()
    }

    // =========================================================================
    // 5. CLUBS & SOCIETIES
    // =========================================================================
    fun observeClubs(institutionId: String): Flow<List<ClubDoc>> = flow {
        requireUid()
        val query = if (institutionId.isNotBlank()) {
            db.collection("clubs").whereEqualTo("institutionId", institutionId)
        } else {
            db.collection("clubs").whereEqualTo("approvalStatus", "approved")
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(ClubDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }.sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun createOrProposeClub(
        name: String,
        institutionId: String,
        institutionName: String,
        description: String,
        category: String,
        facultyCoordinatorName: String,
        studentLeadName: String,
        recruiting: Boolean,
        recruitmentNote: String,
        isOfficialPublisher: Boolean,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(name.trim().length >= 2) { "Club name is required." }
        require(institutionId.isNotBlank()) { "Institution ID is required." }
        val clubId = "club_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        db.collection("clubs").document(clubId)
            .set(
                mapOf(
                    "name" to name.trim().take(100),
                    "institutionId" to institutionId,
                    "institutionName" to institutionName.trim().take(140),
                    "description" to description.trim().take(600),
                    "category" to category.trim().take(48),
                    "approvalStatus" to if (isOfficialPublisher) "approved" else "pending",
                    "facultyCoordinatorUid" to "",
                    "facultyCoordinatorName" to facultyCoordinatorName.trim().take(100),
                    "studentLeadUid" to uid,
                    "studentLeadName" to studentLeadName.trim().take(100),
                    "leaderUids" to listOf(uid),
                    "recruiting" to recruiting,
                    "recruitmentNote" to recruitmentNote.trim().take(240),
                    "linkedConversationId" to "",
                    "upcomingActivity" to "",
                    "memberCount" to 1,
                    "createdBy" to uid,
                    "status" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        clubId
    }

    suspend fun approveOrRejectClub(clubId: String, approve: Boolean): Result<Unit> = runCatchingSafe {
        requireUid()
        db.collection("clubs").document(clubId)
            .update(
                mapOf(
                    "approvalStatus" to if (approve) "approved" else "rejected",
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    suspend fun joinClub(clubId: String, displayName: String): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        db.collection("clubs").document(clubId).collection("members").document(uid)
            .set(
                mapOf(
                    "uid" to uid,
                    "displayName" to displayName.trim().take(100),
                    "role" to "member",
                    "joinedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    suspend fun applyToClub(clubId: String, applicantName: String, statement: String): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        db.collection("clubs").document(clubId).collection("applications").document(uid)
            .set(
                mapOf(
                    "applicantUid" to uid,
                    "applicantName" to applicantName.trim().take(100),
                    "statement" to statement.trim().take(500),
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    suspend fun postClubAnnouncement(clubId: String, authorName: String, title: String, body: String): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        val annId = "cann_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        db.collection("clubs").document(clubId).collection("announcements").document(annId)
            .set(
                mapOf(
                    "authorUid" to uid,
                    "authorName" to authorName.trim().take(100),
                    "title" to title.trim().take(120),
                    "body" to body.trim().take(1000),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    // =========================================================================
    // 6. EVENT HUB (REAL REGISTRATIONS & ATTENDANCE)
    // =========================================================================
    fun observeEvents(institutionId: String): Flow<List<EventDoc>> = flow {
        requireUid()
        val query = if (institutionId.isNotBlank()) {
            db.collection("events").whereEqualTo("institutionId", institutionId)
        } else {
            db.collection("events").whereEqualTo("visibility", "public")
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(EventDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }.sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun createEvent(
        title: String,
        description: String,
        category: String,
        institutionId: String,
        institutionName: String,
        organizerName: String,
        venue: String,
        dateLabel: String,
        timeLabel: String,
        eligibility: String,
        visibility: String,
        clubId: String = "",
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(title.trim().length >= 3) { "Event title must be at least 3 characters." }
        val eventId = "evt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        db.collection("events").document(eventId)
            .set(
                mapOf(
                    "title" to title.trim().take(140),
                    "description" to description.trim().take(2000),
                    "category" to category.trim().take(48),
                    "institutionId" to institutionId,
                    "institutionName" to institutionName.trim().take(140),
                    "clubId" to clubId,
                    "organizerUid" to uid,
                    "organizerName" to organizerName.trim().take(100),
                    "venue" to venue.trim().take(140),
                    "dateLabel" to dateLabel.trim().take(64),
                    "timeLabel" to timeLabel.trim().take(64),
                    "eligibility" to eligibility.trim().take(120),
                    "visibility" to if (visibility == "institution") "institution" else "public",
                    "status" to "published",
                    "registrationCount" to 0,
                    "attendanceCount" to 0,
                    "updateNote" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        eventId
    }

    suspend fun registerForEvent(eventId: String, applicantName: String, teamName: String = ""): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        db.collection("events").document(eventId)
            .collection("registrations").document(uid)
            .set(
                mapOf(
                    "applicantId" to uid,
                    "applicantName" to applicantName.trim().take(100),
                    "teamName" to teamName.trim().take(80),
                    "status" to "registered",
                    "attendanceStatus" to "registered",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    suspend fun cancelEventRegistration(eventId: String): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        db.collection("events").document(eventId)
            .collection("registrations").document(uid)
            .delete()
            .await()
    }

    suspend fun updateOrCancelEvent(eventId: String, status: String, updateNote: String): Result<Unit> = runCatchingSafe {
        requireUid()
        db.collection("events").document(eventId)
            .update(
                mapOf(
                    "status" to status,
                    "updateNote" to updateNote.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    suspend fun loadEventRegistrations(eventId: String): Result<List<EventRegistrationDoc>> = runCatchingSafe {
        requireUid()
        val snap = db.collection("events").document(eventId).collection("registrations").get().await()
        snap.documents.mapNotNull { doc ->
            doc.toObject(EventRegistrationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(applicantId = doc.id)
        }
    }

    suspend fun markEventAttendance(eventId: String, registrantUid: String, attended: Boolean): Result<Unit> = runCatchingSafe {
        requireUid()
        db.collection("events").document(eventId)
            .collection("registrations").document(registrantUid)
            .update(
                mapOf(
                    "attendanceStatus" to if (attended) "attended" else "absent",
                    "checkedInAt" to if (attended) FieldValue.serverTimestamp() else null,
                ),
            ).await()
    }

    // =========================================================================
    // 7. ACADEMIC RESOURCES (SECURE UPLOAD, ACCESS & REPORTING)
    // =========================================================================
    fun observeAcademicResources(institutionId: String): Flow<List<AcademicResourceDoc>> = flow {
        requireUid()
        val query = if (institutionId.isNotBlank()) {
            db.collection("academicResources").whereEqualTo("institutionId", institutionId)
        } else {
            db.collection("academicResources").whereEqualTo("visibility", "public")
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(AcademicResourceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }.sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun uploadAndPublishAcademicResource(
        context: Context,
        institutionId: String,
        institutionName: String,
        uploaderName: String,
        title: String,
        description: String,
        subject: String,
        department: String,
        programme: String,
        semester: String,
        resourceType: String,
        visibility: String,
        fileUri: Uri?,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(title.trim().length >= 2) { "Resource title is required." }
        val resId = "res_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        var storagePath = ""
        var fileName = ""
        var mimeType = ""
        var fileSizeBytes = 0L
        if (fileUri != null && institutionId.isNotBlank()) {
            val uploaded = storageRepository.uploadAcademicResource(
                context = context,
                institutionId = institutionId,
                resourceId = resId,
                uri = fileUri,
            ).getOrThrow()
            storagePath = uploaded.storagePath
            fileName = uploaded.fileName
            mimeType = uploaded.mimeType
            fileSizeBytes = uploaded.sizeBytes
        }
        db.collection("academicResources").document(resId)
            .set(
                mapOf(
                    "uploaderId" to uid,
                    "uploaderName" to uploaderName.trim().take(100),
                    "title" to title.trim().take(160),
                    "description" to description.trim().take(500),
                    "subject" to subject.trim().take(100),
                    "department" to department.trim().take(100),
                    "programme" to programme.trim().take(100),
                    "semester" to semester.trim().take(32),
                    "resourceType" to AcademicResourceCategory.fromKey(resourceType).key,
                    "institutionId" to institutionId,
                    "institutionName" to institutionName.trim().take(140),
                    "visibility" to if (visibility == "public") "public" else "institution",
                    "storagePath" to storagePath,
                    "fileName" to fileName,
                    "mimeType" to mimeType,
                    "fileSizeBytes" to fileSizeBytes,
                    "status" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        resId
    }

    suspend fun deleteAcademicResource(resourceId: String): Result<Unit> = runCatchingSafe {
        requireUid()
        db.collection("academicResources").document(resourceId).delete().await()
    }

    suspend fun reportCampusContent(
        targetType: String,
        targetId: String,
        institutionId: String,
        reason: String,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(reason.trim().length >= 3) { "Please describe the reason for reporting." }
        val reportId = "rep_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        db.collection("reports").document(reportId)
            .set(
                mapOf(
                    "reporterId" to uid,
                    "targetType" to targetType,
                    "targetId" to targetId,
                    "institutionId" to institutionId,
                    "reason" to reason.trim().take(1000),
                    "status" to "open",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        reportId
    }

    // =========================================================================
    // 8. ANONYMOUS HELP (ACCOUNTABLE ANONYMITY + PII/HARASSMENT GUARD)
    // =========================================================================
    fun observeAnonymousQuestions(institutionId: String): Flow<List<AnonymousQuestionDoc>> = flow {
        requireUid()
        emitAll(
            db.collection("anonymousQuestions")
                .whereEqualTo("moderationStatus", "active")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(AnonymousQuestionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }.filter { institutionId.isBlank() || it.institutionId.isBlank() || it.institutionId == institutionId }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun submitAnonymousQuestion(
        institutionId: String,
        category: String,
        title: String,
        question: String,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        val validation = CampusDomainEngine.validateAnonymousSubmission(title, question)
        require(validation.isValid) { validation.errorMessage }

        val questionId = "aq_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val now = FieldValue.serverTimestamp()
        val batch = db.batch()
        // Public question doc STRICTLY omits authorUid / authorName
        batch.set(
            db.collection("anonymousQuestions").document(questionId),
            mapOf(
                "institutionId" to institutionId.trim(),
                "category" to category.trim().take(48).ifBlank { "Academics" },
                "title" to title.trim().take(140),
                "question" to question.trim().take(1000),
                "answerCount" to 0,
                "helpfulCount" to 0,
                "moderationStatus" to "active",
                "createdAt" to now,
                "updatedAt" to now,
            ),
        )
        // Locked moderation-only accountability map
        batch.set(
            db.collection("anonymousQuestionAuthors").document(questionId),
            mapOf(
                "questionId" to questionId,
                "authorUid" to uid,
                "institutionId" to institutionId.trim(),
                "createdAt" to now,
            ),
        )
        batch.commit().await()
        questionId
    }

    suspend fun loadAnonymousAnswers(questionId: String): Result<List<AnonymousAnswerDoc>> = runCatchingSafe {
        requireUid()
        val snap = db.collection("anonymousQuestions").document(questionId)
            .collection("answers")
            .whereEqualTo("moderationStatus", "active")
            .get().await()
        snap.documents.mapNotNull { doc ->
            doc.toObject(AnonymousAnswerDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(id = doc.id)
        }.sortedBy { it.createdAt?.seconds ?: 0L }
    }

    suspend fun submitAnonymousAnswer(
        questionId: String,
        body: String,
        responderRoleLabel: String,
        isVerifiedResponder: Boolean,
    ): Result<String> = runCatchingSafe {
        requireUid()
        val validation = CampusDomainEngine.validateAnonymousSubmission("", body)
        require(validation.isValid) { validation.errorMessage }
        val ansId = "ans_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        db.collection("anonymousQuestions").document(questionId)
            .collection("answers").document(ansId)
            .set(
                mapOf(
                    "body" to body.trim().take(1000),
                    "responderRoleLabel" to responderRoleLabel.trim().take(48).ifBlank { "Peer Member" },
                    "isVerifiedResponder" to isVerifiedResponder,
                    "moderationStatus" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        ansId
    }

    // =========================================================================
    // 9. FACULTY DIRECTORY (APPROVED VERIFIED FACULTY PROFILES ONLY)
    // =========================================================================
    fun observeApprovedFaculty(institutionId: String): Flow<List<PublicProfileDoc>> = flow {
        requireUid()
        if (institutionId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            db.collection("publicProfiles")
                .whereEqualTo("verifiedInstitutionId", institutionId)
                .whereEqualTo("approvedVerificationStatus", "Verified")
                .whereEqualTo("approvedRole", "Faculty or Researcher")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(PublicProfileDoc::class.java)?.copy(uid = doc.id)
                    }.sortedBy { it.displayName.lowercase() }
                }
                .catch { emit(emptyList()) },
        )
    }

    // =========================================================================
    // 10. INSTITUTION ADMINISTRATION CONSOLE (AUTHORIZED REPS ONLY)
    // =========================================================================
    fun observeInstitutionVerificationRequests(institutionId: String): Flow<List<VerificationRequestDoc>> = flow {
        requireUid()
        if (institutionId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            db.collection("verificationRequests")
                .whereEqualTo("requestedInstitutionId", institutionId)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(VerificationRequestDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }.sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) },
        )
    }

    fun observeInstitutionMembers(institutionId: String): Flow<List<InstitutionMemberDoc>> = flow {
        requireUid()
        if (institutionId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            db.collection("institutions").document(institutionId)
                .collection("members")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(InstitutionMemberDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(uid = doc.id)
                    }.sortedBy { it.displayName.ifBlank { it.uid }.lowercase() }
                }
                .catch { emit(emptyList()) },
        )
    }

    fun observeInstitutionReports(institutionId: String): Flow<List<InstitutionReportDoc>> = flow {
        requireUid()
        if (institutionId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            db.collection("reports")
                .whereEqualTo("institutionId", institutionId)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(InstitutionReportDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(id = doc.id)
                    }.sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { emit(emptyList()) },
        )
    }

    suspend fun reviewInstitutionMembershipAsAdmin(
        institutionId: String,
        targetUid: String,
        requestId: String,
        decision: String, // approved | rejected | revoked
        approvedRole: String,
        reason: String = "",
    ): Result<Unit> = runCatchingSafe {
        requireUid()
        functions.getHttpsCallable("institutionAdminReviewMember")
            .call(
                mapOf(
                    "institutionId" to institutionId,
                    "targetUid" to targetUid,
                    "requestId" to requestId,
                    "decision" to decision,
                    "approvedRole" to approvedRole,
                    "reason" to reason,
                ),
            ).await()
    }

    suspend fun createOfficialInstitutionChannel(
        institutionId: String,
        title: String,
        description: String,
    ): Result<String> = runCatchingSafe {
        val uid = requireUid()
        require(title.trim().length >= 2) { "Channel title is required." }
        val channelId = "chn_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val now = FieldValue.serverTimestamp()
        val convRef = db.collection("conversations").document(channelId)
        val batch = db.batch()
        batch.set(
            convRef,
            mapOf(
                "type" to "channel",
                "title" to title.trim().take(100),
                "description" to description.trim().take(280),
                "memberIds" to listOf(uid),
                "institutionId" to institutionId,
                "createdBy" to uid,
                "status" to "active",
                "lastMessageText" to "Official institutional channel initialized",
                "lastMessageType" to "system",
                "createdAt" to now,
                "updatedAt" to now,
            ),
        )
        batch.set(
            convRef.collection("members").document(uid),
            mapOf(
                "uid" to uid,
                "role" to "owner",
                "membershipStatus" to "active",
                "joinedAt" to now,
            ),
        )
        batch.commit().await()
        channelId
    }

    suspend fun resolveInstitutionReport(
        reportId: String,
        status: String, // reviewing | resolved | dismissed
        moderatorNote: String,
    ): Result<Unit> = runCatchingSafe {
        val uid = requireUid()
        db.collection("reports").document(reportId)
            .update(
                mapOf(
                    "status" to status,
                    "moderatorNote" to moderatorNote.trim().take(500),
                    "resolvedBy" to uid,
                    "resolvedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }

    private suspend inline fun <T> runCatchingSafe(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
