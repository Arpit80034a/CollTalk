package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.R
import com.example.data.model.*
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.functions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

private const val CAREER_REPO_TAG = "CareerHubRepo"

class CareerHubRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val functions: FirebaseFunctions = Firebase.functions("us-central1"),
    private val storageRepository: StorageRepository = StorageRepository(),
) {
    constructor(context: Context, storageRepository: StorageRepository = StorageRepository()) : this(
        firestore = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
        auth = Firebase.auth,
        functions = Firebase.functions("us-central1"),
        storageRepository = storageRepository,
    )
    private fun requireUid(): String = auth.currentUser?.uid
        ?: throw IllegalStateException("Authentication required.")

    // =========================================================================
    // 1. OPPORTUNITY ENGINE & INTERNAL / EXTERNAL APPLICATIONS
    // =========================================================================

    fun observeOpportunities(): Flow<List<OpportunityDoc>> = callbackFlow {
        val reg = firestore.collection("opportunities")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(CAREER_REPO_TAG, "observeOpportunities error: ${err.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(OpportunityDoc::class.java)?.copy(id = doc.id)
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun publishOpportunity(
        profile: UserProfileDoc,
        title: String,
        organization: String,
        type: String,
        description: String,
        eligibility: String,
        eligibleProgrammes: List<String>,
        minGraduationYear: Int,
        maxGraduationYear: Int,
        skills: List<String>,
        interests: List<String>,
        location: String,
        workMode: String,
        deadline: String,
        duration: String,
        compensation: String,
        applicationMethod: String,
        officialSourceUrl: String,
    ): Result<String> = runCatching {
        val uid = requireUid()
        val validationError = CareerDomainEngine.validateOpportunityDraft(
            title = title,
            organization = organization,
            applicationMethod = applicationMethod,
            officialSourceUrl = officialSourceUrl,
        )
        require(validationError == null) { validationError ?: "Invalid opportunity fields." }
        require(CareerDomainEngine.canPublishVerifiedOpportunity(profile)) {
            "Only verified recruiters, placement cells, faculty, or institutional publishers may publish verified listings."
        }

        val now = Timestamp.now()
        val oppId = "opp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val payload = hashMapOf<String, Any>(
            "publisherUid" to uid,
            "publisherName" to profile.fullName.ifBlank { "Authorized Publisher" },
            "institutionId" to profile.verifiedInstitutionId.ifBlank { profile.requestedInstitutionId },
            "institutionName" to profile.institution,
            "title" to title.trim().take(120),
            "organization" to organization.trim().take(100),
            "type" to CareerOpportunityType.fromWire(type).wireValue,
            "description" to description.trim().take(2000),
            "eligibility" to eligibility.trim().take(400),
            "eligibleProgrammes" to eligibleProgrammes.map { it.trim() }.filter { it.isNotBlank() }.take(10),
            "minGraduationYear" to minGraduationYear.coerceAtLeast(0),
            "maxGraduationYear" to maxGraduationYear.coerceAtLeast(0),
            "skills" to skills.map { it.trim() }.filter { it.isNotBlank() }.take(10),
            "interests" to interests.map { it.trim() }.filter { it.isNotBlank() }.take(10),
            "location" to location.trim().take(80),
            "workMode" to workMode.lowercase().takeIf { it in setOf("remote", "hybrid", "onsite") }.orEmpty().ifBlank { "remote" },
            "deadline" to deadline.trim().take(40),
            "duration" to duration.trim().take(40),
            "compensation" to compensation.trim().take(80),
            "officialSourceUrl" to officialSourceUrl.trim(),
            "applicationMethod" to if (applicationMethod == "external") "external" else "internal",
            "verificationStatus" to "verified",
            "publicationStatus" to "published",
            "status" to "published",
            "createdAt" to now,
            "updatedAt" to now,
        )
        firestore.collection("opportunities").document(oppId).set(payload).await()
        oppId
    }

    fun observeMyOpportunityApplications(): Flow<List<OpportunityApplicationDoc>> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val reg = firestore.collectionGroup("applications")
            .whereEqualTo("applicantId", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(CAREER_REPO_TAG, "observeMyOpportunityApplications error: ${err.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    val parentCol = doc.reference.parent.parent?.parent?.id
                    if (parentCol != "opportunities") return@mapNotNull null
                    val oppId = doc.reference.parent.parent?.id.orEmpty()
                    doc.toObject(OpportunityApplicationDoc::class.java)?.copy(
                        id = doc.id,
                        opportunityId = oppId,
                    )
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun loadApplicationsForOpportunity(opportunityId: String): Result<List<OpportunityApplicationDoc>> = runCatching {
        val snap = firestore.collection("opportunities").document(opportunityId)
            .collection("applications")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .get().await()
        snap.documents.mapNotNull { doc ->
            doc.toObject(OpportunityApplicationDoc::class.java)?.copy(
                id = doc.id,
                opportunityId = opportunityId,
            )
        }
    }

    suspend fun submitOrSaveOpportunityApplication(
        context: Context,
        opportunity: OpportunityDoc,
        profile: UserProfileDoc,
        coverNote: String,
        portfolioUrl: String,
        resumeUri: Uri?,
        asDraft: Boolean,
        existingApplication: OpportunityApplicationDoc? = null,
    ): Result<String> = runCatching {
        val uid = requireUid()
        if (portfolioUrl.isNotBlank()) {
            require(CareerDomainEngine.isValidHttpsUrl(portfolioUrl)) {
                "Portfolio link must start with https://"
            }
        }
        var resumePath = existingApplication?.resumePath.orEmpty()
        if (resumeUri != null) {
            val upload = storageRepository.uploadPrivateApplicationResume(
                context = context,
                parentId = opportunity.id,
                uri = resumeUri,
            ).getOrThrow()
            resumePath = upload.storagePath
        }

        val now = Timestamp.now()
        val nextStatus = if (asDraft) "draft" else "submitted"
        val historyEntry = mapOf(
            "status" to nextStatus,
            "actorUid" to uid,
            "note" to if (asDraft) "Saved as draft" else "Submitted application",
            "changedAtMs" to System.currentTimeMillis(),
        )
        val appId = existingApplication?.id?.takeIf { it.isNotBlank() } ?: "app_$uid"
        val ref = firestore.collection("opportunities").document(opportunity.id)
            .collection("applications").document(appId)

        if (existingApplication != null && existingApplication.status == "draft") {
            val updatedHistory = existingApplication.statusHistory + historyEntry
            val updates = hashMapOf<String, Any>(
                "coverNote" to coverNote.trim().take(1200),
                "resumePath" to resumePath,
                "portfolioUrl" to portfolioUrl.trim(),
                "submissionData" to mapOf(
                    "programme" to profile.programme,
                    "graduationYear" to profile.graduationYear,
                    "institution" to profile.institution,
                ),
                "status" to nextStatus,
                "statusHistory" to updatedHistory,
                "updatedAt" to now,
            )
            if (!asDraft) updates["submittedAt"] = now
            ref.update(updates).await()
        } else {
            val payload = hashMapOf<String, Any>(
                "applicantId" to uid,
                "applicantName" to profile.fullName.ifBlank { "Applicant" },
                "opportunityId" to opportunity.id,
                "opportunityTitle" to opportunity.title,
                "organization" to opportunity.organization,
                "coverNote" to coverNote.trim().take(1200),
                "resumePath" to resumePath,
                "portfolioUrl" to portfolioUrl.trim(),
                "submissionData" to mapOf(
                    "programme" to profile.programme,
                    "graduationYear" to profile.graduationYear,
                    "institution" to profile.institution,
                ),
                "status" to nextStatus,
                "statusHistory" to listOf(historyEntry),
                "createdAt" to now,
                "updatedAt" to now,
            )
            if (!asDraft) payload["submittedAt"] = now
            ref.set(payload).await()
        }
        appId
    }

    suspend fun updateOpportunityApplicationStatus(
        opportunityId: String,
        application: OpportunityApplicationDoc,
        nextStatus: CareerApplicationStatus,
        reviewNote: String = "",
        isReviewer: Boolean,
    ): Result<Unit> = runCatching {
        val uid = requireUid()
        val current = CareerApplicationStatus.fromWire(application.status)
        val isApplicant = application.applicantId == uid
        require(
            CareerDomainEngine.canTransitionApplicationStatus(
                from = current,
                to = nextStatus,
                isReviewer = isReviewer,
                isApplicant = isApplicant,
            ),
        ) { "Status transition ${current.label} -> ${nextStatus.label} is not permitted for your role." }

        val now = Timestamp.now()
        val entry = mapOf(
            "status" to nextStatus.wireValue,
            "actorUid" to uid,
            "note" to reviewNote.trim().take(240),
            "changedAtMs" to System.currentTimeMillis(),
        )
        val updates = hashMapOf<String, Any>(
            "status" to nextStatus.wireValue,
            "statusHistory" to (application.statusHistory + entry),
            "updatedAt" to now,
        )
        if (isReviewer) {
            updates["reviewerUid"] = uid
            updates["reviewNote"] = reviewNote.trim().take(400)
        }
        firestore.collection("opportunities").document(opportunityId)
            .collection("applications").document(application.id)
            .update(updates).await()
    }

    // =========================================================================
    // 2. PLACEMENT MODULE (INSTITUTION-SCOPED DRIVES & PROTECTED RECORDS)
    // =========================================================================

    fun observePlacementDrives(institutionId: String): Flow<List<PlacementDriveDoc>> = callbackFlow {
        val query = if (institutionId.isNotBlank()) {
            firestore.collection("placementDrives")
                .whereEqualTo("institutionId", institutionId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
        } else {
            firestore.collection("placementDrives")
                .whereEqualTo("visibility", "public")
                .limit(30)
        }
        val reg = query.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(CAREER_REPO_TAG, "observePlacementDrives error: ${err.message}")
                trySend(emptyList())
                return@addSnapshotListener
            }
            val list = snap?.documents?.mapNotNull { doc ->
                doc.toObject(PlacementDriveDoc::class.java)?.copy(id = doc.id)
            }.orEmpty()
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    suspend fun publishPlacementDrive(
        profile: UserProfileDoc,
        title: String,
        role: String,
        companyName: String,
        companyDescription: String,
        companyWebsite: String,
        industry: String,
        eligibility: String,
        packageRange: String,
        scheduleDate: String,
        deadline: String,
    ): Result<String> = runCatching {
        val uid = requireUid()
        require(CareerDomainEngine.canPublishPlacementDrive(profile)) {
            "Only verified institution placement cells or faculty representatives may publish placement drives."
        }
        if (companyWebsite.isNotBlank()) {
            require(CareerDomainEngine.isValidHttpsUrl(companyWebsite)) {
                "Company website must start with https://"
            }
        }
        val now = Timestamp.now()
        val driveId = "drive_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val payload = hashMapOf<String, Any>(
            "institutionId" to profile.verifiedInstitutionId,
            "institutionName" to profile.institution,
            "publisherUid" to uid,
            "publisherName" to profile.fullName.ifBlank { "Placement Cell" },
            "title" to title.trim().take(120),
            "role" to role.trim().take(100),
            "companyName" to companyName.trim().take(100),
            "companyDescription" to companyDescription.trim().take(800),
            "companyWebsite" to companyWebsite.trim(),
            "industry" to industry.trim().take(60),
            "eligibility" to eligibility.trim().take(400),
            "packageRange" to packageRange.trim().take(80),
            "scheduleDate" to scheduleDate.trim().take(60),
            "deadline" to deadline.trim().take(40),
            "visibility" to "institution",
            "status" to "open",
            "createdAt" to now,
            "updatedAt" to now,
        )
        firestore.collection("placementDrives").document(driveId).set(payload).await()
        driveId
    }

    suspend fun registerForPlacementDrive(
        context: Context,
        drive: PlacementDriveDoc,
        profile: UserProfileDoc,
        cgpa: String,
        note: String,
        resumeUri: Uri?,
    ): Result<String> = runCatching {
        val uid = requireUid()
        require(profile.approvedVerificationStatus == "Verified" && profile.verifiedInstitutionId == drive.institutionId) {
            "Only verified members of ${drive.institutionName.ifBlank { "this institution" }} may register for this drive."
        }
        var resumePath = ""
        if (resumeUri != null) {
            resumePath = storageRepository.uploadPrivateApplicationResume(
                context = context,
                parentId = drive.id,
                uri = resumeUri,
            ).getOrThrow().storagePath
        }
        val now = Timestamp.now()
        val appId = "papp_$uid"
        val payload = hashMapOf<String, Any>(
            "applicantId" to uid,
            "applicantName" to profile.fullName.ifBlank { "Student" },
            "programme" to profile.programme,
            "graduationYear" to profile.graduationYear,
            "cgpa" to cgpa.trim().take(12),
            "resumePath" to resumePath,
            "note" to note.trim().take(600),
            "status" to "submitted",
            "statusHistory" to listOf(
                mapOf("status" to "submitted", "actorUid" to uid, "note" to "Registered for drive", "changedAtMs" to System.currentTimeMillis()),
            ),
            "createdAt" to now,
            "updatedAt" to now,
        )
        firestore.collection("placementDrives").document(drive.id)
            .collection("applications").document(appId)
            .set(payload).await()
        appId
    }

    suspend fun loadPlacementDriveApplications(driveId: String): Result<List<PlacementApplicationDoc>> = runCatching {
        val snap = firestore.collection("placementDrives").document(driveId)
            .collection("applications")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .get().await()
        snap.documents.mapNotNull { doc ->
            doc.toObject(PlacementApplicationDoc::class.java)?.copy(id = doc.id, driveId = driveId)
        }
    }

    suspend fun reviewPlacementApplication(
        driveId: String,
        application: PlacementApplicationDoc,
        nextStatus: String,
        interviewSlot: String = "",
        interviewLocation: String = "",
        reviewNote: String = "",
    ): Result<Unit> = runCatching {
        val uid = requireUid()
        val now = Timestamp.now()
        val entry = mapOf(
            "status" to nextStatus,
            "actorUid" to uid,
            "note" to reviewNote.ifBlank { interviewSlot }.take(200),
            "changedAtMs" to System.currentTimeMillis(),
        )
        val updates = hashMapOf<String, Any>(
            "status" to nextStatus,
            "reviewerUid" to uid,
            "reviewNote" to reviewNote.trim().take(300),
            "interviewSlot" to interviewSlot.trim().take(100),
            "interviewLocation" to interviewLocation.trim().take(120),
            "statusHistory" to (application.statusHistory + entry),
            "updatedAt" to now,
        )
        firestore.collection("placementDrives").document(driveId)
            .collection("applications").document(application.id)
            .update(updates).await()
    }

    // =========================================================================
    // 3. ALUMNI NETWORK & ANTI-BULK-MESSAGING REQUESTS
    // =========================================================================

    fun observeVerifiedAlumni(): Flow<List<PublicProfileDoc>> = callbackFlow {
        val reg = firestore.collection("publicProfiles")
            .whereEqualTo("approvedVerificationStatus", "Verified")
            .whereEqualTo("approvedRole", "Alumni")
            .limit(80)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(CAREER_REPO_TAG, "observeVerifiedAlumni error: ${err.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(PublicProfileDoc::class.java)?.copy(uid = doc.id)
                }.orEmpty().filter { it.discoverable && it.accountStatus == "active" }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeAlumniNetworkingRequests(): Flow<List<AlumniNetworkingRequestDoc>> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val outgoing = mutableListOf<AlumniNetworkingRequestDoc>()
        val incoming = mutableListOf<AlumniNetworkingRequestDoc>()
        fun emitMerged() {
            val merged = (outgoing + incoming)
                .distinctBy { it.id }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
            trySend(merged)
        }
        val regOut = firestore.collection("alumniNetworkingRequests")
            .whereEqualTo("senderUid", uid)
            .limit(40)
            .addSnapshotListener { snap, _ ->
                outgoing.clear()
                snap?.documents?.mapNotNull { d ->
                    d.toObject(AlumniNetworkingRequestDoc::class.java)?.copy(id = d.id)
                }?.let { outgoing.addAll(it) }
                emitMerged()
            }
        val regIn = firestore.collection("alumniNetworkingRequests")
            .whereEqualTo("alumniUid", uid)
            .limit(40)
            .addSnapshotListener { snap, _ ->
                incoming.clear()
                snap?.documents?.mapNotNull { d ->
                    d.toObject(AlumniNetworkingRequestDoc::class.java)?.copy(id = d.id)
                }?.let { incoming.addAll(it) }
                emitMerged()
            }
        awaitClose {
            regOut.remove()
            regIn.remove()
        }
    }

    suspend fun sendAlumniNetworkingRequest(
        senderProfile: UserProfileDoc,
        alumni: PublicProfileDoc,
        topic: String,
        note: String,
        existingSentRequests: List<AlumniNetworkingRequestDoc>,
    ): Result<String> = runCatching {
        val uid = requireUid()
        require(note.trim().length in 8..600) { "Write a short personalized note (8–600 characters)." }
        val remaining = CareerDomainEngine.remainingAlumniRequestsToday(existingSentRequests)
        require(remaining > 0) {
            "Daily alumni networking request limit (${CareerDomainEngine.ALUMNI_OUTREACH_DAILY_CAP}/day) reached to prevent unsolicited bulk messaging."
        }

        // Prefer trusted callable with server-side rate limiter; fallback directly to rules-enforced Firestore write if Functions not yet deployed
        try {
            val res = functions.getHttpsCallable("sendAlumniNetworkingRequest")
                .call(mapOf("alumniUid" to alumni.uid, "topic" to topic.trim(), "note" to note.trim()))
                .await()
            val data = res.getData() as? Map<*, *>
            val reqId = data?.get("requestId")?.toString()
            if (!reqId.isNullOrBlank()) return@runCatching reqId
        } catch (cfErr: Exception) {
            Log.w(CAREER_REPO_TAG, "sendAlumniNetworkingRequest callable fallback: ${cfErr.message}")
        }

        val now = Timestamp.now()
        val reqId = "alum_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        firestore.collection("alumniNetworkingRequests").document(reqId).set(
            hashMapOf(
                "senderUid" to uid,
                "senderName" to senderProfile.fullName.ifBlank { "CollTalk Member" },
                "alumniUid" to alumni.uid,
                "alumniName" to alumni.displayName.ifBlank { "@${alumni.username}" },
                "topic" to topic.trim().ifBlank { "Career Advice" }.take(80),
                "note" to note.trim().take(600),
                "status" to "pending",
                "createdAt" to now,
                "updatedAt" to now,
            ),
        ).await()
        reqId
    }

    suspend fun respondToAlumniNetworkingRequest(
        requestId: String,
        decision: String, // accepted or declined
        responseNote: String = "",
    ): Result<Unit> = runCatching {
        require(decision in setOf("accepted", "declined")) { "Invalid decision." }
        firestore.collection("alumniNetworkingRequests").document(requestId).update(
            mapOf(
                "status" to decision,
                "responseNote" to responseNote.trim().take(300),
                "updatedAt" to Timestamp.now(),
            ),
        ).await()
    }

    // =========================================================================
    // 4. MENTORSHIP WORKFLOW (REQUESTS, SESSIONS, COMPLETION, FOLLOW-UP)
    // =========================================================================

    fun observeAvailableMentors(): Flow<List<PublicProfileDoc>> = callbackFlow {
        val reg = firestore.collection("publicProfiles")
            .whereEqualTo("mentorshipAvailable", true)
            .limit(80)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(CAREER_REPO_TAG, "observeAvailableMentors error: ${err.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(PublicProfileDoc::class.java)?.copy(uid = doc.id)
                }.orEmpty().filter { it.discoverable && it.accountStatus == "active" }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeMentorshipRequests(): Flow<List<CareerMentorshipRequestDoc>> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val outgoing = mutableListOf<CareerMentorshipRequestDoc>()
        val incoming = mutableListOf<CareerMentorshipRequestDoc>()
        fun emitMerged() {
            trySend((outgoing + incoming).distinctBy { it.id }.sortedByDescending { it.createdAt?.seconds ?: 0L })
        }
        val regOut = firestore.collection("mentorshipRequests")
            .whereEqualTo("studentId", uid)
            .limit(50)
            .addSnapshotListener { snap, _ ->
                outgoing.clear()
                snap?.documents?.mapNotNull { d ->
                    d.toObject(CareerMentorshipRequestDoc::class.java)?.copy(id = d.id)
                }?.let { outgoing.addAll(it) }
                emitMerged()
            }
        val regIn = firestore.collection("mentorshipRequests")
            .whereEqualTo("mentorId", uid)
            .limit(50)
            .addSnapshotListener { snap, _ ->
                incoming.clear()
                snap?.documents?.mapNotNull { d ->
                    d.toObject(CareerMentorshipRequestDoc::class.java)?.copy(id = d.id)
                }?.let { incoming.addAll(it) }
                emitMerged()
            }
        awaitClose {
            regOut.remove()
            regIn.remove()
        }
    }

    fun observeMentorshipSessions(): Flow<List<CareerMentorshipSessionDoc>> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val asStudent = mutableListOf<CareerMentorshipSessionDoc>()
        val asMentor = mutableListOf<CareerMentorshipSessionDoc>()
        fun emitMerged() {
            trySend((asStudent + asMentor).distinctBy { it.id }.sortedByDescending { it.scheduledAt?.seconds ?: 0L })
        }
        val regS = firestore.collection("mentorshipSessions")
            .whereEqualTo("studentId", uid)
            .limit(50)
            .addSnapshotListener { snap, _ ->
                asStudent.clear()
                snap?.documents?.mapNotNull { d ->
                    d.toObject(CareerMentorshipSessionDoc::class.java)?.copy(id = d.id)
                }?.let { asStudent.addAll(it) }
                emitMerged()
            }
        val regM = firestore.collection("mentorshipSessions")
            .whereEqualTo("mentorId", uid)
            .limit(50)
            .addSnapshotListener { snap, _ ->
                asMentor.clear()
                snap?.documents?.mapNotNull { d ->
                    d.toObject(CareerMentorshipSessionDoc::class.java)?.copy(id = d.id)
                }?.let { asMentor.addAll(it) }
                emitMerged()
            }
        awaitClose {
            regS.remove()
            regM.remove()
        }
    }

    suspend fun sendMentorshipRequest(
        studentProfile: UserProfileDoc,
        mentor: PublicProfileDoc,
        topic: String,
        message: String,
        preferredSlot: String,
    ): Result<String> = runCatching {
        val uid = requireUid()
        require(topic.trim().length >= 3) { "Enter a mentorship topic." }
        val now = Timestamp.now()
        val reqId = "mreq_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        firestore.collection("mentorshipRequests").document(reqId).set(
            hashMapOf(
                "studentId" to uid,
                "studentName" to studentProfile.fullName.ifBlank { "Student" },
                "mentorId" to mentor.uid,
                "mentorName" to mentor.displayName.ifBlank { "@${mentor.username}" },
                "requestType" to "mentorship",
                "topic" to topic.trim().take(120),
                "message" to message.trim().take(800),
                "preferredSlot" to preferredSlot.trim().take(80),
                "status" to "pending",
                "createdAt" to now,
                "updatedAt" to now,
            ),
        ).await()
        reqId
    }

    suspend fun respondToMentorshipRequest(
        requestId: String,
        decision: String, // accepted, declined, withdrawn
        responseNote: String = "",
    ): Result<Unit> = runCatching {
        val updates = hashMapOf<String, Any>(
            "status" to decision,
            "updatedAt" to Timestamp.now(),
        )
        if (decision in setOf("accepted", "declined")) {
            updates["responseNote"] = responseNote.trim().take(300)
        }
        firestore.collection("mentorshipRequests").document(requestId).update(updates).await()
    }

    suspend fun scheduleMentorshipSession(
        request: CareerMentorshipRequestDoc,
        scheduledTimeMs: Long,
        notes: String,
        meetingLink: String,
    ): Result<String> = runCatching {
        require(request.status == "accepted") {
            "A mentorship session can only be scheduled after the mentor accepts the request."
        }
        if (meetingLink.isNotBlank()) {
            require(CareerDomainEngine.isValidHttpsUrl(meetingLink)) { "Meeting link must start with https://" }
        }
        val now = Timestamp.now()
        val sessionId = "msess_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        firestore.collection("mentorshipSessions").document(sessionId).set(
            hashMapOf(
                "studentId" to request.studentId,
                "studentName" to request.studentName,
                "mentorId" to request.mentorId,
                "mentorName" to request.mentorName,
                "requestId" to request.id,
                "topic" to request.topic,
                "notes" to notes.trim().take(600),
                "meetingLink" to meetingLink.trim(),
                "followUpResources" to emptyList<String>(),
                "status" to "scheduled",
                "scheduledAt" to Timestamp(Date(scheduledTimeMs)),
                "createdAt" to now,
                "updatedAt" to now,
            ),
        ).await()
        sessionId
    }

    suspend fun updateMentorshipSession(
        sessionId: String,
        status: String,
        notes: String,
        followUpResources: List<String>,
    ): Result<Unit> = runCatching {
        require(status in setOf("scheduled", "completed", "cancelled")) { "Invalid session status." }
        firestore.collection("mentorshipSessions").document(sessionId).update(
            mapOf(
                "status" to status,
                "notes" to notes.trim().take(800),
                "followUpResources" to followUpResources.map { it.trim() }.filter { it.isNotBlank() }.take(10),
                "updatedAt" to Timestamp.now(),
            ),
        ).await()
    }

    // =========================================================================
    // 5. PROJECT MARKETPLACE (COLLABORATION + PHASE 3 MESSAGING REUSE)
    // =========================================================================

    fun observeProjects(): Flow<List<ProjectDoc>> = callbackFlow {
        val reg = firestore.collection("projects")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(CAREER_REPO_TAG, "observeProjects error: ${err.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(ProjectDoc::class.java)?.copy(id = doc.id)
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun createProjectWithTeamChat(
        context: Context,
        profile: UserProfileDoc,
        title: String,
        category: String,
        description: String,
        objectives: String,
        skills: List<String>,
        openRoles: List<String>,
        duration: String,
        repoUrl: String,
        joinPolicy: String,
        mediaUri: Uri?,
    ): Result<String> = runCatching {
        val uid = requireUid()
        require(title.trim().length in 2..120) { "Project title must be 2–120 characters." }
        if (repoUrl.isNotBlank()) {
            require(CareerDomainEngine.isValidHttpsUrl(repoUrl)) { "Repository link must start with https://" }
        }
        val now = Timestamp.now()
        val projectId = "proj_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val conversationId = "grp_proj_${projectId.takeLast(14)}"

        // 1. Create canonical Phase 3 group conversation for project discussions
        val convRef = firestore.collection("conversations").document(conversationId)
        val batch = firestore.batch()
        batch.set(
            convRef,
            hashMapOf(
                "conversationId" to conversationId,
                "type" to "group",
                "title" to "${title.trim().take(60)} · Team",
                "description" to "Project collaboration chat for ${title.trim().take(80)}",
                "createdBy" to uid,
                "memberIds" to listOf(uid),
                "status" to "active",
                "allowMemberInvites" to false,
                "lastMessagePreview" to "Project workspace created",
                "lastMessageAt" to now,
                "createdAt" to now,
                "updatedAt" to now,
            ),
        )
        batch.set(
            convRef.collection("members").document(uid),
            hashMapOf(
                "uid" to uid,
                "role" to "owner",
                "membershipStatus" to "active",
                "joinedAt" to now,
            ),
        )
        // 2. Create project + owner member doc
        val projRef = firestore.collection("projects").document(projectId)
        batch.set(
            projRef,
            hashMapOf(
                "ownerId" to uid,
                "ownerName" to profile.fullName.ifBlank { "Project Owner" },
                "title" to title.trim().take(120),
                "category" to category.trim().ifBlank { "Engineering" }.take(60),
                "description" to description.trim().take(1200),
                "objectives" to objectives.trim().take(1200),
                "joinPolicy" to if (joinPolicy == "open") "open" else "approval_required",
                "institutionId" to profile.verifiedInstitutionId.ifBlank { profile.requestedInstitutionId },
                "institutionName" to profile.institution,
                "repoUrl" to repoUrl.trim(),
                "skills" to skills.map { it.trim() }.filter { it.isNotBlank() }.take(10),
                "openRoles" to openRoles.map { it.trim() }.filter { it.isNotBlank() }.take(10),
                "mediaPaths" to emptyList<String>(),
                "mediaUrls" to emptyList<String>(),
                "linkedConversationId" to conversationId,
                "duration" to duration.trim().ifBlank { "1 semester" }.take(40),
                "stage" to "Recruiting",
                "visibility" to "public",
                "status" to "active",
                "createdAt" to now,
                "updatedAt" to now,
            ),
        )
        batch.set(
            projRef.collection("members").document(uid),
            hashMapOf(
                "uid" to uid,
                "displayName" to profile.fullName.ifBlank { "Project Lead" },
                "role" to "owner",
                "assignedRoleTitle" to "Project Lead",
                "joinedAt" to now,
            ),
        )
        batch.commit().await()

        // 3. Optional project showcase media upload after project doc exists
        if (mediaUri != null) {
            storageRepository.uploadProjectMediaOrResource(
                context = context,
                projectId = projectId,
                uri = mediaUri,
                exposeDownloadUrl = true,
            ).onSuccess { uploaded ->
                projRef.update(
                    mapOf(
                        "mediaPaths" to listOf(uploaded.storagePath),
                        "mediaUrls" to listOfNotNull(uploaded.downloadUrl),
                        "updatedAt" to Timestamp.now(),
                    ),
                ).await()
            }
        }
        projectId
    }

    suspend fun applyToProject(
        projectId: String,
        profile: UserProfileDoc,
        role: String,
        pitch: String,
        portfolioUrl: String = "",
    ): Result<String> = runCatching {
        val uid = requireUid()
        require(role.trim().isNotBlank() && pitch.trim().isNotBlank()) { "Select a role and enter your pitch." }
        val now = Timestamp.now()
        val appId = "papp_$uid"
        firestore.collection("projects").document(projectId)
            .collection("applications").document(appId)
            .set(
                hashMapOf(
                    "applicantId" to uid,
                    "applicantName" to profile.fullName.ifBlank { "Applicant" },
                    "role" to role.trim().take(80),
                    "pitch" to pitch.trim().take(1000),
                    "portfolioUrl" to portfolioUrl.trim(),
                    "status" to "pending",
                    "createdAt" to now,
                    "updatedAt" to now,
                ),
            ).await()
        appId
    }

    suspend fun reviewProjectApplication(
        project: ProjectDoc,
        application: ProjectApplicationDoc,
        accept: Boolean,
        reviewNote: String = "",
    ): Result<Unit> = runCatching {
        val uid = requireUid()
        require(project.ownerId == uid) { "Only the project owner can review applications." }
        val decision = if (accept) "accepted" else "rejected"
        val now = Timestamp.now()

        val projRef = firestore.collection("projects").document(project.id)
        val appRef = projRef.collection("applications").document(application.id)
        val batch = firestore.batch()
        batch.update(
            appRef,
            mapOf(
                "status" to decision,
                "reviewNote" to reviewNote.trim().take(300),
                "reviewedAt" to now,
                "updatedAt" to now,
            ),
        )
        if (accept) {
            batch.set(
                projRef.collection("members").document(application.applicantId),
                hashMapOf(
                    "uid" to application.applicantId,
                    "displayName" to application.applicantName.ifBlank { "Collaborator" },
                    "role" to "collaborator",
                    "assignedRoleTitle" to application.role.ifBlank { "Collaborator" },
                    "joinedAt" to now,
                ),
            )
            if (project.linkedConversationId.isNotBlank()) {
                val convRef = firestore.collection("conversations").document(project.linkedConversationId)
                batch.set(
                    convRef.collection("members").document(application.applicantId),
                    hashMapOf(
                        "uid" to application.applicantId,
                        "role" to "member",
                        "membershipStatus" to "active",
                        "joinedAt" to now,
                    ),
                    SetOptions.merge(),
                )
                batch.update(
                    convRef,
                    mapOf(
                        "memberIds" to FieldValue.arrayUnion(application.applicantId),
                        "updatedAt" to now,
                    ),
                )
            }
        }
        batch.commit().await()
    }

    suspend fun loadProjectWorkspace(projectId: String): Result<ProjectWorkspaceSnapshot> = runCatching {
        val projRef = firestore.collection("projects").document(projectId)
        val members = projRef.collection("members").get().await().documents.mapNotNull {
            it.toObject(ProjectMemberDoc::class.java)?.copy(uid = it.id)
        }
        val milestones = projRef.collection("milestones").orderBy("createdAt", Query.Direction.ASCENDING)
            .get().await().documents.mapNotNull { it.toObject(ProjectMilestoneDoc::class.java)?.copy(id = it.id) }
        val updates = projRef.collection("updates").orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(30).get().await().documents.mapNotNull { it.toObject(ProjectUpdateDoc::class.java)?.copy(id = it.id) }
        val resources = runCatching {
            projRef.collection("resources").orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(30).get().await().documents.mapNotNull { it.toObject(ProjectResourceDoc::class.java)?.copy(id = it.id) }
        }.getOrDefault(emptyList())
        val applications = runCatching {
            projRef.collection("applications").orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50).get().await().documents.mapNotNull {
                    it.toObject(ProjectApplicationDoc::class.java)?.copy(id = it.id, projectId = projectId)
                }
        }.getOrDefault(emptyList())

        ProjectWorkspaceSnapshot(
            projectId = projectId,
            members = members,
            applications = applications,
            milestones = milestones,
            resources = resources,
            updates = updates,
        )
    }

    suspend fun addProjectMilestone(
        projectId: String,
        title: String,
        description: String,
        dueDateLabel: String,
    ): Result<Unit> = runCatching {
        val uid = requireUid()
        val id = "ms_${System.currentTimeMillis()}"
        firestore.collection("projects").document(projectId).collection("milestones").document(id).set(
            hashMapOf(
                "title" to title.trim().take(120),
                "description" to description.trim().take(500),
                "dueDateLabel" to dueDateLabel.trim().take(40),
                "status" to "open",
                "ownerUid" to uid,
                "createdAt" to Timestamp.now(),
            ),
        ).await()
    }

    suspend fun toggleProjectMilestoneStatus(projectId: String, milestone: ProjectMilestoneDoc): Result<Unit> = runCatching {
        val next = when (milestone.status) {
            "open" -> "in_progress"
            "in_progress" -> "completed"
            else -> "open"
        }
        firestore.collection("projects").document(projectId)
            .collection("milestones").document(milestone.id)
            .update("status", next).await()
    }

    suspend fun addProjectResource(
        context: Context,
        projectId: String,
        profile: UserProfileDoc,
        title: String,
        description: String,
        resourceUrl: String,
        fileUri: Uri?,
    ): Result<Unit> = runCatching {
        val uid = requireUid()
        if (resourceUrl.isNotBlank()) {
            require(CareerDomainEngine.isValidHttpsUrl(resourceUrl)) { "Resource URL must start with https://" }
        }
        var storagePath = ""
        var fileName = ""
        var mimeType = ""
        if (fileUri != null) {
            val uploaded = storageRepository.uploadProjectMediaOrResource(
                context = context,
                projectId = projectId,
                uri = fileUri,
                exposeDownloadUrl = false,
            ).getOrThrow()
            storagePath = uploaded.storagePath
            fileName = uploaded.fileName
            mimeType = uploaded.mimeType
        }
        val id = "pres_${System.currentTimeMillis()}"
        firestore.collection("projects").document(projectId).collection("resources").document(id).set(
            hashMapOf(
                "uploaderUid" to uid,
                "uploaderName" to profile.fullName.ifBlank { "Team Member" },
                "title" to title.trim().take(140),
                "description" to description.trim().take(500),
                "resourceUrl" to resourceUrl.trim(),
                "storagePath" to storagePath,
                "fileName" to fileName,
                "mimeType" to mimeType,
                "createdAt" to Timestamp.now(),
            ),
        ).await()
    }

    suspend fun publishProjectUpdate(
        projectId: String,
        profile: UserProfileDoc,
        headline: String,
        body: String,
    ): Result<Unit> = runCatching {
        val uid = requireUid()
        val id = "pupd_${System.currentTimeMillis()}"
        firestore.collection("projects").document(projectId).collection("updates").document(id).set(
            hashMapOf(
                "authorUid" to uid,
                "authorName" to profile.fullName.ifBlank { "Team Member" },
                "headline" to headline.trim().take(140),
                "body" to body.trim().take(1500),
                "createdAt" to Timestamp.now(),
            ),
        ).await()
    }

    // =========================================================================
    // 6. SPONSOR MARKETPLACE (VERIFIED SPONSORS & AUTHORIZED CLUB PROPOSALS)
    // =========================================================================

    fun observeSponsors(): Flow<List<SponsorProfileDoc>> = callbackFlow {
        val reg = firestore.collection("sponsors")
            .limit(60)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(CAREER_REPO_TAG, "observeSponsors error: ${err.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(SponsorProfileDoc::class.java)?.copy(id = doc.id)
                }.orEmpty().filter { it.verified && it.status == "active" }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeSponsorshipProposals(): Flow<List<SponsorshipProposalDoc>> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val submitted = mutableListOf<SponsorshipProposalDoc>()
        val received = mutableListOf<SponsorshipProposalDoc>()
        fun emitMerged() {
            trySend((submitted + received).distinctBy { it.id }.sortedByDescending { it.createdAt?.seconds ?: 0L })
        }
        val regSub = firestore.collection("sponsorshipProposals")
            .whereEqualTo("submitterId", uid)
            .limit(40)
            .addSnapshotListener { snap, _ ->
                submitted.clear()
                snap?.documents?.mapNotNull { d ->
                    d.toObject(SponsorshipProposalDoc::class.java)?.copy(id = d.id)
                }?.let { submitted.addAll(it) }
                emitMerged()
            }
        val regRec = firestore.collection("sponsorshipProposals")
            .whereEqualTo("sponsorUid", uid)
            .limit(40)
            .addSnapshotListener { snap, _ ->
                received.clear()
                snap?.documents?.mapNotNull { d ->
                    d.toObject(SponsorshipProposalDoc::class.java)?.copy(id = d.id)
                }?.let { received.addAll(it) }
                emitMerged()
            }
        awaitClose {
            regSub.remove()
            regRec.remove()
        }
    }

    suspend fun submitClubSponsorshipProposal(
        profile: UserProfileDoc,
        sponsor: SponsorProfileDoc,
        clubId: String,
        clubName: String,
        eventTitle: String,
        summary: String,
        sponsorshipTier: String,
        expectedAudience: String,
        budgetRange: String,
    ): Result<String> = runCatching {
        val uid = requireUid()
        require(eventTitle.trim().length >= 3) { "Enter the event title for this proposal." }
        require(sponsor.ownerUid.isNotBlank()) { "Sponsor account is not ready for proposals." }
        val now = Timestamp.now()
        val propId = "sprop_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        firestore.collection("sponsorshipProposals").document(propId).set(
            hashMapOf(
                "submitterId" to uid,
                "submitterName" to profile.fullName.ifBlank { "Club Representative" },
                "clubId" to clubId.trim(),
                "clubName" to clubName.trim().take(100),
                "institutionId" to profile.verifiedInstitutionId,
                "sponsorId" to sponsor.id,
                "sponsorUid" to sponsor.ownerUid,
                "sponsorName" to sponsor.name,
                "eventTitle" to eventTitle.trim().take(120),
                "summary" to summary.trim().take(1200),
                "budgetRange" to budgetRange.trim().take(80),
                "sponsorshipTier" to sponsorshipTier.trim().take(60),
                "expectedAudience" to expectedAudience.trim().take(80),
                "status" to "submitted",
                "createdAt" to now,
                "updatedAt" to now,
            ),
        ).await()
        propId
    }

    suspend fun updateSponsorshipProposalStatus(
        proposalId: String,
        nextStatus: String,
        reviewNote: String = "",
        linkedConversationId: String = "",
    ): Result<Unit> = runCatching {
        val updates = hashMapOf<String, Any>(
            "status" to nextStatus,
            "updatedAt" to Timestamp.now(),
        )
        if (nextStatus != "withdrawn") {
            updates["reviewNote"] = reviewNote.trim().take(300)
            if (linkedConversationId.isNotBlank()) {
                updates["linkedConversationId"] = linkedConversationId
            }
        }
        firestore.collection("sponsorshipProposals").document(proposalId).update(updates).await()
    }

    // =========================================================================
    // 7. PERSISTENT SAVED CAREER CONTENT (OPPORTUNITIES & PROJECTS)
    // =========================================================================

    fun observeSavedCareerContent(): Flow<List<SavedCareerContentDoc>> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val reg = firestore.collection("users").document(uid)
            .collection("savedContent")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(SavedCareerContentDoc::class.java)?.copy(id = doc.id)
                }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun toggleSavedCareerContent(
        targetId: String,
        targetType: String,
        title: String,
        subtitle: String,
        currentlySaved: Boolean,
    ): Result<Boolean> = runCatching {
        val uid = requireUid()
        val safeTargetType = when (targetType.lowercase()) {
            "opportunity", "project", "event", "resource", "announcement", "post", "message" -> targetType.lowercase()
            else -> "opportunity"
        }
        val safeDocId = "save_${safeTargetType}_${targetId}".replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(100)
        val ref = firestore.collection("users").document(uid)
            .collection("savedContent").document(safeDocId)
        if (currentlySaved) {
            ref.delete().await()
            false
        } else {
            val snapshotTitle = listOf(title.trim(), subtitle.trim())
                .filter { it.isNotBlank() }
                .joinToString(" · ")
                .take(200)
            ref.set(
                hashMapOf(
                    "savedId" to safeDocId,
                    "targetId" to targetId.take(128),
                    "targetType" to safeTargetType,
                    "titleSnapshot" to snapshotTitle,
                    "createdAt" to Timestamp.now(),
                ),
            ).await()
            true
        }
    }
}

data class ProjectWorkspaceSnapshot(
    val projectId: String = "",
    val members: List<ProjectMemberDoc> = emptyList(),
    val applications: List<ProjectApplicationDoc> = emptyList(),
    val milestones: List<ProjectMilestoneDoc> = emptyList(),
    val resources: List<ProjectResourceDoc> = emptyList(),
    val updates: List<ProjectUpdateDoc> = emptyList(),
)
