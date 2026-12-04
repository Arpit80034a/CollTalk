package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "Student Researcher",
    val username: String = "student.research",
    val role: String = "College Student",
    val requestedRole: String = "College Student",
    val approvedRole: String = "Unassigned",
    val institution: String = "University of Delhi",
    val institutionId: String = "inst_du",
    val requestedInstitutionId: String = "",
    val verifiedInstitutionId: String = "",
    val campus: String = "North Campus",
    val faculty: String = "Faculty of Technology",
    val department: String = "Department of Computer Science & Engineering",
    val programme: String = "B.Tech CSE",
    val graduationYear: String = "2028",
    val bio: String = "Computer Vision | AI | 3D Reconstruction",
    val githubUrl: String = "https://github.com/student-research",
    val profileImageUrl: String = "",
    val skills: List<String> = listOf("Python", "PyTorch", "OpenCV", "C++", "Kotlin"),
    val interests: List<String> = listOf("Computer Vision", "3D Reconstruction", "Robotics", "AI"),
    val verificationStatus: String = "Unverified",
    val approvedVerificationStatus: String = "Unverified",
    val themeMode: String = "system",
    val onboardingCompleted: Boolean = true,
    val discoverable: Boolean = true,
    val messagingAvailability: String = "everyone",
    val hideMessagePreview: Boolean = false,
    val ageConfirmed18Plus: Boolean = true,
    val schoolBridgeApproved: Boolean = false,
    val tosAccepted: Boolean = false,
    val accountStatus: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PublicProfileDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val usernameLower: String = "",
    val profileImageUrl: String = "",
    val institution: String = "",
    val institutionId: String = "",
    val requestedInstitutionId: String = "",
    val verifiedInstitutionId: String = "",
    val faculty: String = "",
    val department: String = "",
    val programme: String = "",
    val bio: String = "",
    val skills: List<String> = emptyList(),
    val interests: List<String> = emptyList(),
    val approvedVerificationStatus: String = "Unverified",
    val messagingAvailability: String = "everyone",
    val discoverable: Boolean = true,
    val accountStatus: String = "active",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConversationDoc(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val type: String = "direct", // direct | group | channel | community
    val title: String = "",
    val createdBy: String = "",
    val memberIds: List<String> = emptyList(),
    val institutionId: String = "",
    val communityId: String = "",
    val lastMessagePreview: String = "",
    val lastMessageSenderId: String = "",
    val pinnedMessageText: String = "",
    val status: String = "active",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedMessageDoc(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val text: String = "",
    val messageType: String = "text", // text | image | pdf | project | opportunity | event | voice | system
    val replyToMessageId: String = "",
    val replyToPreview: String = "",
    val attachmentUrl: String = "",
    val attachmentStoragePath: String = "",
    val attachmentTitle: String = "",
    val attachmentSubtitle: String = "",
    val attachmentRefId: String = "",
    val deleted: Boolean = false,
    val reactions: Map<String, String> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val editedAt: Timestamp? = null
) {
    /** Authoritative ownership derived strictly from Firebase Auth UID comparison. */
    fun isOwnedBy(currentUid: String): Boolean = senderId.isNotBlank() && senderId == currentUid
}

@Keep
@IgnoreExtraProperties
data class ConversationReceiptDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val lastReadMessageId: String = "",
    val typing: Boolean = false,
    @ServerTimestamp val lastReadAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedPostDoc(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val institution: String = "",
    val institutionId: String = "inst_du",
    val communityId: String = "",
    val category: String = "Campus Life",
    val caption: String = "",
    val mediaUrl: String = "",
    val mediaStoragePath: String = "",
    val mediaKey: String = "hackathon",
    val mediaType: String = "image",
    val repoLink: String = "",
    val skills: List<String> = emptyList(),
    val visibility: String = "public",
    val moderationStatus: String = "active",
    val commentCount: Long = 0L,
    val reactionCount: Long = 0L,
    val linkedProjectId: String = "",
    val linkedEventId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PostCommentDoc(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BlockedUserDoc(
    @DocumentId val id: String = "",
    val blockedUid: String = "",
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val recordType: String = "saved",
    val targetId: String = "",
    val title: String = "",
    val subtitle: String = "",
    val category: String = "",
    val status: String = "Active",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object RecordTypes {
    const val SAVED = "saved"
    const val EVENT_REGISTRATION = "event_registration"
    const val OPPORTUNITY_APPLICATION = "opportunity_application"
    const val PROJECT_APPLICATION = "project_application"
    const val COMMUNITY_MEMBERSHIP = "community_membership"
    const val CUSTOM_FOLDER = "custom_folder"
    const val ANONYMOUS_QUESTION = "anonymous_question"
    const val MENTORSHIP_REQUEST = "mentorship_request"
    const val SPONSORSHIP_PROPOSAL = "sponsorship_proposal"
    const val VERIFICATION_REQUEST = "verification_request"
    const val REPORT = "report"
    const val CHAT_META = "chat_meta"
}

/** Deterministic direct-conversation ID ensuring Account A and Account B always join the same room. */
object ConversationIdFactory {
    fun directId(uidA: String, uidB: String): String {
        val sorted = listOf(uidA.trim(), uidB.trim()).sorted()
        return "dm_${sorted[0]}_${sorted[1]}".take(120)
    }

    fun normalizeUsername(raw: String): String {
        return raw.trim()
            .removePrefix("@")
            .lowercase()
            .replace(Regex("[^a-z0-9._]"), "")
            .take(40)
    }
}
