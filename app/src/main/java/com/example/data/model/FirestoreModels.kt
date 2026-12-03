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
    val institution: String = "University of Delhi",
    val campus: String = "North Campus",
    val faculty: String = "Faculty of Technology",
    val department: String = "Department of Computer Science & Engineering",
    val programme: String = "B.Tech CSE",
    val graduationYear: String = "2028",
    val bio: String = "Computer Vision | AI | 3D Reconstruction",
    val githubUrl: String = "https://github.com/student-research",
    val skills: List<String> = listOf("Python", "PyTorch", "OpenCV", "C++", "Kotlin"),
    val interests: List<String> = listOf("Computer Vision", "3D Reconstruction", "Robotics", "AI"),
    val verificationStatus: String = "Unverified",
    val themeMode: String = "system",
    val onboardingCompleted: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessageDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val senderName: String = "",
    val text: String = "",
    val fromSelf: Boolean = true,
    val attachmentType: String = "none",
    val attachmentTitle: String = "",
    val attachmentSubtitle: String = "",
    val attachmentRefId: String = "",
    val replyToText: String = "",
    val reaction: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SocialPostDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val institution: String = "",
    val category: String = "Campus Life",
    val caption: String = "",
    val mediaKey: String = "hackathon",
    val repoLink: String = "",
    val skills: List<String> = emptyList(),
    val likesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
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
