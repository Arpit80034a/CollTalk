package com.example.data.demo

import androidx.compose.ui.graphics.Color
import com.example.data.model.*

/**
 * Dedicated Demonstration Data Adapter.
 * Keeps all fictional University of Delhi demonstration content cleanly separated
 * from live Cloud Firestore records and Gemini AI responses.
 */
object DemoDataAdapter {

    val defaultFolders = listOf(
        "All",
        "Unread",
        "Personal",
        "Campus",
        "Communities",
        "Channels"
    )

    val conversations: List<ConversationItem> = listOf(
        ConversationItem(
            id = "conv_placement",
            name = "Official Placement Cell",
            avatarTag = "briefcase",
            avatarColorHex = 0xFFEEF2FF,
            kind = ChatKind.CHANNEL,
            verification = VerificationTier.OFFICIAL_CELL,
            lastPreview = "New internship opportunity available",
            timestampLabel = "10:42 AM",
            unreadCount = 3,
            pinned = true,
            membersSummary = "1,840 subscribers · Official Channel",
            pinnedMessage = "Summer 2027 Internship Portal registration closes Friday 5 PM.",
            folderTags = listOf("Campus", "Channels")
        ),
        ConversationItem(
            id = "conv_cse2028",
            name = "B.Tech CSE 2028",
            avatarTag = "group",
            avatarColorHex = 0xFFD1FAE5,
            kind = ChatKind.CAMPUS_LOUNGE,
            verification = VerificationTier.STUDENT,
            lastSenderPrefix = "Riya",
            lastPreview = "Anyone coming to the workshop?",
            timestampLabel = "10:38 AM",
            unreadCount = 12,
            pinned = true,
            membersSummary = "142 members · 28 online",
            pinnedMessage = "Computer Networks Lab 4 submission extended to Thursday.",
            folderTags = listOf("Campus", "Communities")
        ),
        ConversationItem(
            id = "conv_ashi",
            name = "Ashi",
            avatarTag = "person",
            avatarColorHex = 0xFFFCE7F3,
            kind = ChatKind.PERSONAL,
            verification = VerificationTier.STUDENT,
            lastPreview = "I've uploaded the project files.",
            timestampLabel = "10:21 AM",
            unreadCount = 2,
            membersSummary = "Online · B.Tech CSE 2028",
            typingIndicator = "Ashi is typing...",
            folderTags = listOf("Personal")
        ),
        ConversationItem(
            id = "conv_fot",
            name = "Faculty of Technology",
            avatarTag = "school",
            avatarColorHex = 0xFFDBEAFE,
            kind = ChatKind.CHANNEL,
            verification = VerificationTier.INSTITUTION,
            lastPreview = "New academic circular published",
            timestampLabel = "9:58 AM",
            unreadCount = 1,
            membersSummary = "2,410 subscribers · Verified Institution",
            pinnedMessage = "End Semester Examination Schedule (May 2027) published.",
            folderTags = listOf("Campus", "Channels")
        ),
        ConversationItem(
            id = "conv_terravue",
            name = "TerraVue Research Team",
            avatarTag = "layers",
            avatarColorHex = 0xFFEDE9FE,
            kind = ChatKind.GROUP,
            verification = VerificationTier.STUDENT,
            lastSenderPrefix = "Yash",
            lastPreview = "Let's discuss the new architecture",
            timestampLabel = "9:30 AM",
            unreadCount = 0,
            membersSummary = "5 members · 3 online",
            typingIndicator = "Ashi is typing...",
            pinnedMessage = "Project meeting at 6 PM.",
            folderTags = listOf("Personal", "Communities")
        ),
        ConversationItem(
            id = "conv_robotics",
            name = "Robotics Society",
            avatarTag = "robot",
            avatarColorHex = 0xFFFFEDD5,
            kind = ChatKind.COMMUNITY,
            verification = VerificationTier.OFFICIAL_CLUB,
            lastPreview = "Workshop registrations are open!",
            timestampLabel = "Yesterday",
            unreadCount = 5,
            membersSummary = "318 members · 19 online",
            pinnedMessage = "ROS2 & Manipulator Arm Workshop this Saturday in Lab 204.",
            folderTags = listOf("Campus", "Communities")
        ),
        ConversationItem(
            id = "conv_cv",
            name = "Computer Vision Community",
            avatarTag = "vision",
            avatarColorHex = 0xFFCCFBF1,
            kind = ChatKind.COMMUNITY,
            verification = VerificationTier.STUDENT,
            lastPreview = "Shared a research paper",
            timestampLabel = "Yesterday",
            unreadCount = 0,
            membersSummary = "486 members · 41 online",
            pinnedMessage = "Weekly Paper Reading: Monocular Depth & 3D Gaussian Splatting.",
            folderTags = listOf("Communities")
        ),
        ConversationItem(
            id = "conv_alumni",
            name = "Alumni Connect",
            avatarTag = "hub",
            avatarColorHex = 0xFFE0E7FF,
            kind = ChatKind.COMMUNITY,
            verification = VerificationTier.ALUMNI,
            lastPreview = "Welcome to our new members.",
            timestampLabel = "Yesterday",
            unreadCount = 0,
            membersSummary = "620 members · Mentorship Lounge",
            folderTags = listOf("Communities")
        ),
        ConversationItem(
            id = "conv_saved",
            name = "Saved Messages",
            avatarTag = "bookmark",
            avatarColorHex = 0xFFE0F2FE,
            kind = ChatKind.PERSONAL,
            lastPreview = "PyTorch CUDA calibration notes",
            timestampLabel = "Mon",
            unreadCount = 0,
            archived = true,
            membersSummary = "Personal cloud notes",
            folderTags = listOf("Personal")
        ),
        ConversationItem(
            id = "conv_hostel",
            name = "North Campus Hostel Lounge",
            avatarTag = "group",
            avatarColorHex = 0xFFF3E8FF,
            kind = ChatKind.CAMPUS_LOUNGE,
            lastSenderPrefix = "Kabir",
            lastPreview = "Shuttle timings updated for exams",
            timestampLabel = "Sun",
            unreadCount = 0,
            archived = true,
            membersSummary = "410 members",
            folderTags = listOf("Campus")
        ),
        ConversationItem(
            id = "conv_opensource",
            name = "Open Source Developers",
            avatarTag = "code",
            avatarColorHex = 0xFFD1FAE5,
            kind = ChatKind.COMMUNITY,
            lastSenderPrefix = "Meera",
            lastPreview = "GSoC proposal review slots open",
            timestampLabel = "Sat",
            unreadCount = 0,
            archived = true,
            membersSummary = "275 members",
            folderTags = listOf("Communities")
        ),
        ConversationItem(
            id = "conv_scholarship",
            name = "Scholarship Alerts",
            avatarTag = "school",
            avatarColorHex = 0xFFFEF3C7,
            kind = ChatKind.CHANNEL,
            verification = VerificationTier.INSTITUTION,
            lastPreview = "Merit-cum-Means renewal deadline",
            timestampLabel = "Fri",
            unreadCount = 0,
            archived = true,
            membersSummary = "1,190 subscribers",
            folderTags = listOf("Channels")
        )
    )

    val seedMessagesByConversation: Map<String, List<UiChatMessage>> = mapOf(
        "conv_terravue" to listOf(
            UiChatMessage(
                id = "demo_tv_1",
                conversationId = "conv_terravue",
                senderName = "Ashi",
                senderColor = Color(0xFF635BFF),
                text = "I've completed the depth estimation module. We can integrate it with the 3D grid now.",
                timeLabel = "10:21 AM",
                fromSelf = false
            ),
            UiChatMessage(
                id = "demo_tv_2",
                conversationId = "conv_terravue",
                senderName = "You",
                senderColor = Color(0xFF4338CA),
                text = "Great! Let's test the camera calibration and reconstruction pipeline together.",
                timeLabel = "10:23 AM",
                fromSelf = true,
                delivered = true,
                read = true
            ),
            UiChatMessage(
                id = "demo_tv_3",
                conversationId = "conv_terravue",
                senderName = "Yash",
                senderColor = Color(0xFF14B8A6),
                text = "Here is the updated benchmark ablation report.",
                timeLabel = "10:25 AM",
                fromSelf = false,
                attachmentType = "pdf",
                attachmentTitle = "TerraVue_Report.pdf",
                attachmentSubtitle = "2.4 MB · PDF document"
            ),
            UiChatMessage(
                id = "demo_tv_4",
                conversationId = "conv_terravue",
                senderName = "Ashi",
                senderColor = Color(0xFF635BFF),
                text = "Shared our updated Project Marketplace listing for the Graphics Developer role.",
                timeLabel = "10:26 AM",
                fromSelf = false,
                attachmentType = "project",
                attachmentTitle = "TerraVue",
                attachmentSubtitle = "Computer Vision · 3D Reconstruction",
                attachmentRefId = "proj_terravue"
            )
        ),
        "conv_placement" to listOf(
            UiChatMessage(
                id = "demo_pl_1",
                conversationId = "conv_placement",
                senderName = "Official Placement Cell",
                senderColor = Color(0xFF2563EB),
                text = "Summer Research & Software Internship Drive (Batch 2028) is now live. Check eligibility before registering.",
                timeLabel = "10:35 AM",
                fromSelf = false
            ),
            UiChatMessage(
                id = "demo_pl_2",
                conversationId = "conv_placement",
                senderName = "Official Placement Cell",
                senderColor = Color(0xFF2563EB),
                text = "New internship opportunity available",
                timeLabel = "10:42 AM",
                fromSelf = false,
                attachmentType = "opportunity",
                attachmentTitle = "Computer Vision Research Intern",
                attachmentSubtitle = "Research Laboratory · Python · PyTorch",
                attachmentRefId = "opp_cv_intern"
            )
        ),
        "conv_cse2028" to listOf(
            UiChatMessage(
                id = "demo_cse_1",
                conversationId = "conv_cse2028",
                senderName = "Dev",
                senderColor = Color(0xFF14B8A6),
                text = "Has anyone completed the computer networks assignment?",
                timeLabel = "10:15 AM",
                fromSelf = false
            ),
            UiChatMessage(
                id = "demo_cse_2",
                conversationId = "conv_cse2028",
                senderName = "Riya",
                senderColor = Color(0xFF635BFF),
                text = "Anyone coming to the workshop? Registration for the robotics workshop closes tomorrow.",
                timeLabel = "10:38 AM",
                fromSelf = false
            )
        ),
        "conv_ashi" to listOf(
            UiChatMessage(
                id = "demo_ashi_1",
                conversationId = "conv_ashi",
                senderName = "Ashi",
                senderColor = Color(0xFF635BFF),
                text = "I've uploaded the project files and calibrated the intrinsic matrix for North Campus scenes.",
                timeLabel = "10:21 AM",
                fromSelf = false,
                attachmentType = "pdf",
                attachmentTitle = "Intrinsic_Calibration_v2.pdf",
                attachmentSubtitle = "1.1 MB · PDF document"
            )
        ),
        "conv_fot" to listOf(
            UiChatMessage(
                id = "demo_fot_1",
                conversationId = "conv_fot",
                senderName = "Faculty of Technology",
                senderColor = Color(0xFF2563EB),
                text = "The department has uploaded a new official circular regarding End Semester Examination Schedules.",
                timeLabel = "9:58 AM",
                fromSelf = false,
                attachmentType = "pdf",
                attachmentTitle = "FoT_Exam_Circular_2027.pdf",
                attachmentSubtitle = "840 KB · Official Circular"
            )
        ),
        "conv_robotics" to listOf(
            UiChatMessage(
                id = "demo_rob_1",
                conversationId = "conv_robotics",
                senderName = "Robotics Society",
                senderColor = Color(0xFFF59E0B),
                text = "Workshop registrations are open! Hands-on inverse kinematics on the 6-DOF yellow manipulator arm.",
                timeLabel = "Yesterday",
                fromSelf = false
            )
        ),
        "conv_cv" to listOf(
            UiChatMessage(
                id = "demo_cv_1",
                conversationId = "conv_cv",
                senderName = "Dr. Ananya Rao",
                senderColor = Color(0xFF14B8A6),
                text = "I am looking for a teammate for a computer vision project on real-time monocular depth.",
                timeLabel = "Yesterday",
                fromSelf = false
            )
        ),
        "conv_alumni" to listOf(
            UiChatMessage(
                id = "demo_al_1",
                conversationId = "conv_alumni",
                senderName = "Vikram Mehta '22",
                senderColor = Color(0xFF635BFF),
                text = "Welcome to our new members. Can someone share their research internship experience or drop questions here!",
                timeLabel = "Yesterday",
                fromSelf = false
            )
        )
    )

    val stories: List<StoryItem> = listOf(
        StoryItem("st_1", "Robotics Lab", "Robotics Society", "Testing 6-DOF gripper telemetry ahead of Saturday's demo.", "18m ago", MediaVisualType.PHOTO_ROBOTICS),
        StoryItem("st_2", "FoT Hackathon", "Innovation Cell", "24 hours in — 38 student teams pitching prototypes.", "1h ago", MediaVisualType.PHOTO_HACKATHON),
        StoryItem("st_3", "TerraVue", "CV Research", "Live LiDAR + monocular mesh overlay of Faculty Block!", "2h ago", MediaVisualType.PHOTO_TERRAVUE),
        StoryItem("st_4", "Central Library", "North Campus", "Late-evening exam prep sprint in Reading Wing B.", "4h ago", MediaVisualType.PHOTO_LIBRARY)
    )

    val exploreCategories = listOf(
        "For You", "My Campus", "Research", "Projects", "Campus Life", "Clubs", "Events", "Opportunities"
    )

    val exploreItems: List<ExploreItem> = listOf(
        ExploreItem(
            id = "exp_1",
            authorName = "Cultural Council DU",
            authorHandle = "du.cultural",
            institution = "University of Delhi",
            verification = VerificationTier.OFFICIAL_CLUB,
            category = "Campus Life",
            caption = "Spring Pratibha Fest opening parade across North Campus courtyard! Thank you to 40+ student societies.",
            timeAgo = "2h ago",
            visual = MediaVisualType.ART_CAMPUS_FEST,
            mediaBadge = "MULTI",
            likesCount = 184,
            comments = listOf("Riya" to "Best campus energy all semester!", "Kabir" to "Photography club crushed the coverage.")
        ),
        ExploreItem(
            id = "exp_2",
            authorName = "Robotics Society",
            authorHandle = "robotics.fot",
            institution = "Faculty of Technology",
            verification = VerificationTier.OFFICIAL_CLUB,
            category = "Clubs",
            caption = "Calibrating inverse kinematics on our 6-DOF articulated arm in Lab 204. Open workshop registrations close tomorrow!",
            timeAgo = "3h ago",
            visual = MediaVisualType.PHOTO_ROBOTICS,
            mediaBadge = "VIDEO",
            likesCount = 142,
            comments = listOf("Yash" to "Just registered our 3-member squad!"),
            skills = listOf("ROS2", "C++", "Embedded Systems")
        ),
        ExploreItem(
            id = "exp_3",
            authorName = "Campus Innovation Cell",
            authorHandle = "hack.fot",
            institution = "University of Delhi",
            verification = VerificationTier.OFFICIAL_CLUB,
            category = "Events",
            caption = "System architecture whiteboarding at 2 AM during the Campus Innovation Hackathon. 38 verified student teams building live.",
            timeAgo = "4h ago",
            visual = MediaVisualType.PHOTO_HACKATHON,
            mediaBadge = "EVENT",
            likesCount = 219,
            comments = listOf("Ashi" to "Our vision pipeline finally converged at 3:15 AM!"),
            linkedEventId = "evt_hackathon"
        ),
        ExploreItem(
            id = "exp_4",
            authorName = "Student Researcher",
            authorHandle = "student.research",
            institution = "University of Delhi",
            verification = VerificationTier.STUDENT,
            category = "Projects",
            caption = "TerraVue v0.9: Geometry-guided monocular depth & dense 3D reconstruction of the Faculty of Technology wing.",
            timeAgo = "5h ago",
            visual = MediaVisualType.PHOTO_TERRAVUE,
            mediaBadge = "PROJECT",
            likesCount = 276,
            comments = listOf("Dr. Ananya Rao" to "Impressive depth consistency on the stairwell geometry."),
            repoLink = "https://github.com/student-research/terravue",
            skills = listOf("Python", "PyTorch", "OpenCV", "OpenGL"),
            linkedProjectId = "proj_terravue"
        ),
        ExploreItem(
            id = "exp_5",
            authorName = "Central Science Library",
            authorHandle = "library.north",
            institution = "University of Delhi",
            verification = VerificationTier.INSTITUTION,
            category = "My Campus",
            caption = "Extended 24x7 reading hall hours begin Monday ahead of end-semester examinations. Quiet study pods available via booking.",
            timeAgo = "7h ago",
            visual = MediaVisualType.PHOTO_LIBRARY,
            likesCount = 128,
            comments = listOf("Meera" to "Lifesaver for Algorithms revision!")
        ),
        ExploreItem(
            id = "exp_6",
            authorName = "Orbital AI Lab",
            authorHandle = "orbital.research",
            institution = "Faculty of Technology",
            verification = VerificationTier.FACULTY,
            category = "Research",
            caption = "Space Debris Detection using Deep Learning — real-time LEO object trajectory tracking & collision probability matrix.",
            timeAgo = "9h ago",
            visual = MediaVisualType.ART_DEBRIS_ORBIT,
            mediaBadge = "PROJECT",
            likesCount = 195,
            comments = listOf("Siddharth" to "Would love to contribute to the Kalman filter tracker."),
            repoLink = "https://github.com/orbital-ai/debris-detection",
            skills = listOf("Deep Learning", "PyTorch", "Signal Processing"),
            linkedProjectId = "proj_debris"
        ),
        ExploreItem(
            id = "exp_7",
            authorName = "ECE Hardware Guild",
            authorHandle = "ece.guild",
            institution = "Faculty of Technology",
            verification = VerificationTier.OFFICIAL_CLUB,
            category = "Projects",
            caption = "Oscilloscope verification of our custom low-noise IMU sensor board for autonomous campus rovers.",
            timeAgo = "1d ago",
            visual = MediaVisualType.ART_ELECTRONICS_LAB,
            likesCount = 94,
            comments = listOf("Arjun" to "Clean PWM trace on channel 2!"),
            skills = listOf("PCB Design", "STM32", "Embedded C")
        ),
        ExploreItem(
            id = "exp_8",
            authorName = "Sports Society",
            authorHandle = "sports.du",
            institution = "University of Delhi",
            verification = VerificationTier.OFFICIAL_CLUB,
            category = "Campus Life",
            caption = "Drone top-down match analytics from the Inter-Department Football Finals at North Campus Grounds.",
            timeAgo = "1d ago",
            visual = MediaVisualType.ART_AERIAL_PITCH,
            mediaBadge = "VIDEO",
            likesCount = 163,
            comments = listOf("Tanvi" to "CSE vs ECE went all the way to penalties!")
        ),
        ExploreItem(
            id = "exp_9",
            authorName = "Music & Performing Arts",
            authorHandle = "arts.campus",
            institution = "University of Delhi",
            verification = VerificationTier.OFFICIAL_CLUB,
            category = "Events",
            caption = "Acoustic evening under the Faculty Amphitheatre lights — thank you to everyone who joined after lab hours.",
            timeAgo = "2d ago",
            visual = MediaVisualType.ART_NIGHT_STAGE,
            mediaBadge = "MULTI",
            likesCount = 241,
            comments = listOf("Neha" to "Unforgettable night!")
        )
    )

    val officialNotices: List<OfficialNoticeItem> = listOf(
        OfficialNoticeItem(
            id = "notice_exam",
            publisher = "Department of CSE",
            department = "Faculty of Technology",
            category = "Examinations",
            headline = "End Semester Examination Schedule",
            summary = "The examination schedule is now available for all eligible students.",
            fullBody = "Official Circular No. FoT/CSE/2027/041: The End Semester Theory & Practical Examination datesheet for B.Tech CSE (Semesters II, IV, VI) has been published. Admit cards will be issued digitally through the student portal 7 days prior to the first paper. Students with attendance queries must contact the Academic Office before Friday.",
            timeAgo = "2h ago",
            audience = "B.Tech CSE · Batch 2028 & 2027",
            priority = "Urgent",
            deadline = "May 14, 2027",
            attachmentName = "CSE_EndSem_Schedule_2027.pdf",
            pinned = true
        ),
        OfficialNoticeItem(
            id = "notice_placement",
            publisher = "Placement Cell",
            department = "Training & Placement Office",
            category = "Placement",
            headline = "Upcoming Internship Drive",
            summary = "Registration is open for eligible students.",
            fullBody = "Official Notice No. TPO/2027/18: Verified pre-final and second-year B.Tech students may now submit resumes for the Summer Research & Software Engineering Internship Drive. Ensure your CollTalk Academic Portfolio and verified GPA transcript are up to date before the closing window.",
            timeAgo = "4h ago",
            audience = "Faculty of Technology · Eligible Batches",
            priority = "Important",
            deadline = "Apr 28, 2027",
            attachmentName = "Internship_Drive_Guidelines.pdf",
            pinned = true
        ),
        OfficialNoticeItem(
            id = "notice_scholarship",
            publisher = "Office of Dean Students' Welfare",
            department = "University Administration",
            category = "Scholarships",
            headline = "Merit-cum-Means Research Grant 2027",
            summary = "Applications invited for undergraduate research stipends and lab equipment grants.",
            fullBody = "Undergraduate teams working on faculty-endorsed research projects in AI, Sustainability, Robotics, or Biomedical Engineering may apply for micro-grants up to INR 40,000 for compute and hardware components.",
            timeAgo = "1d ago",
            audience = "All Verified Students",
            priority = "Standard",
            deadline = "May 05, 2027",
            attachmentName = "UG_Research_Grant_Form.pdf"
        )
    )

    val campusEvents: List<CampusEventItem> = listOf(
        CampusEventItem(
            id = "evt_hackathon",
            title = "Campus Innovation Hackathon",
            organizer = "Faculty of Technology",
            category = "Technical Event",
            dateLabel = "May 10 – 11, 2027",
            timeLabel = "9:00 AM IST",
            venue = "FoT Main Auditorium, North Campus",
            deadline = "May 06, 2027",
            eligibility = "Verified UG/PG students (Teams of 2–4)",
            description = "36-hour flagship engineering hackathon featuring tracks in Computer Vision, Edge Robotics, Climate Tech, and EdTech. Mentored by verified alumni and faculty researchers.",
            spotsLeft = 18,
            visual = MediaVisualType.PHOTO_HACKATHON,
            campusScope = "My Campus"
        ),
        CampusEventItem(
            id = "evt_robotics_ws",
            title = "6-DOF Robotics & ROS2 Lab Workshop",
            organizer = "Robotics Society",
            category = "Technical Workshop",
            dateLabel = "May 04, 2027",
            timeLabel = "2:30 PM IST",
            venue = "Robotics Lab 204",
            deadline = "May 02, 2027",
            eligibility = "Open to all B.Tech branches",
            description = "Hands-on trajectory planning, sensor fusion, and real-time servo control on the club's articulated arm testbed.",
            spotsLeft = 9,
            visual = MediaVisualType.PHOTO_ROBOTICS,
            campusScope = "My Campus"
        ),
        CampusEventItem(
            id = "evt_cv_symposium",
            title = "Inter-University 3D Vision Symposium",
            organizer = "Computer Vision Community",
            category = "Research Seminar",
            dateLabel = "May 19, 2027",
            timeLabel = "11:00 AM IST",
            venue = "Hybrid · Seminar Hall 1",
            deadline = "May 16, 2027",
            eligibility = "Open to Verified Students & Researchers",
            description = "Student poster sessions and keynote talks on Monocular Depth Estimation, Neural Radiance Fields, and Satellite Reconstruction.",
            spotsLeft = 42,
            visual = MediaVisualType.PHOTO_TERRAVUE,
            campusScope = "Inter-College"
        )
    )

    val communities: List<CampusCommunityItem> = listOf(
        CampusCommunityItem(
            id = "comm_fot_lounge",
            name = "Faculty of Technology Lounge",
            type = "Campus Community",
            description = "Official verified hub for all departments under Faculty of Technology — timetables, lab updates, and cross-branch discussions.",
            membersCount = 2410,
            verified = true,
            channelsCount = 6,
            rules = listOf("Verified FoT students & faculty only", "Keep official circulars separate from casual chat"),
            linkedChatId = "conv_fot"
        ),
        CampusCommunityItem(
            id = "comm_cse_2028",
            name = "B.Tech CSE 2028",
            type = "Batch Community",
            description = "Batch lounge for Computer Science & Engineering Class of 2028 — assignments, study groups, and project teams.",
            membersCount = 142,
            verified = true,
            channelsCount = 4,
            rules = listOf("Respectful academic collaboration", "No exam leaks or plagiarism"),
            linkedChatId = "conv_cse2028"
        ),
        CampusCommunityItem(
            id = "comm_cv_research",
            name = "Computer Vision Research",
            type = "Research Community",
            description = "Inter-college community discussing monocular depth, SLAM, 3D reconstruction, and open-source PyTorch implementations.",
            membersCount = 486,
            verified = true,
            channelsCount = 5,
            rules = listOf("Cite papers and repositories", "Constructive peer reviews only"),
            linkedChatId = "conv_cv"
        ),
        CampusCommunityItem(
            id = "comm_robotics",
            name = "Robotics and Automation",
            type = "Technical Community",
            description = "Hardware prototyping, ROS2 simulation, embedded firmware, and autonomous navigation challenges.",
            membersCount = 318,
            verified = true,
            channelsCount = 5,
            rules = listOf("Follow lab safety guidelines", "Document build schematics"),
            linkedChatId = "conv_robotics"
        )
    )

    val clubs: List<ClubItem> = listOf(
        ClubItem("club_robotics", "Robotics Society", "Technical Club", "Designing autonomous rovers, manipulator arms, and embedded vision systems.", "Prof. R. K. Verma", "Yash Tiwari", 318, true, "ROS2 Workshop · Sat 2:30 PM"),
        ClubItem("club_coding", "Coding & Algorithms Club", "Technical Club", "Weekly ICPC prep, systems design circles, and open-source sprints.", "Dr. Meenakshi Nair", "Riya Kapoor", 412, true, "Graph DP Sprint · Thu 5 PM"),
        ClubItem("club_ecell", "Entrepreneurship Cell", "Innovation Society", "Connecting student builders with alumni founders and campus micro-grants.", "Prof. S. Malhotra", "Kabir Sen", 225, false, "Founder Fireside · Next Week"),
        ClubItem("club_photo", "Photography & Media Club", "Cultural Society", "Documenting campus life, research labs, and annual university festivals.", "Dr. Priya Gill", "Aarohi Jain", 174, true, "Campus Photo Walk · Sun 7 AM")
    )

    val academicResources: List<AcademicResourceItem> = listOf(
        AcademicResourceItem("res_1", "Computer Networks Complete Lecture Notes", "Computer Networks", "Semester IV", "Notes", "Prof. R. K. Verma", "4.8 MB · PDF", true),
        AcademicResourceItem("res_2", "Design & Analysis of Algorithms PYQ (2022–2026)", "Algorithms", "Semester IV", "PYQ", "Academic Archive", "3.1 MB · PDF", true),
        AcademicResourceItem("res_3", "Projective Geometry & Multi-View Vision Slides", "Computer Vision", "Elective", "Slides", "Dr. Ananya Rao", "8.6 MB · PDF", true),
        AcademicResourceItem("res_4", "Operating Systems Kernel Lab Manual", "Operating Systems", "Semester IV", "Lab Manual", "CSE Lab Team", "2.2 MB · PDF", true)
    )

    val facultyMembers: List<FacultyMemberItem> = listOf(
        FacultyMemberItem("fac_1", "Dr. Ananya Rao", "Associate Professor", "Computer Science & Engineering", listOf("Computer Vision", "3D Reconstruction", "Medical Imaging"), "Tue & Thu · 3:00–4:30 PM", true, 34),
        FacultyMemberItem("fac_2", "Prof. R. K. Verma", "Professor & Head", "Robotics & Embedded Systems", listOf("Autonomous Systems", "Control Theory", "Edge AI"), "Wed · 2:00–4:00 PM", true, 58),
        FacultyMemberItem("fac_3", "Dr. Meenakshi Nair", "Assistant Professor", "Computer Science & Engineering", listOf("Distributed Systems", "Formal Verification", "Compilers"), "Mon & Fri · 4:00–5:00 PM", false, 19)
    )

    val anonymousQuestions: List<AnonymousQuestionItem> = listOf(
        AnonymousQuestionItem(
            id = "anon_1",
            category = "Placement Preparation",
            title = "How early should a 2nd-year B.Tech student start cold-emailing research labs?",
            body = "I have two solid PyTorch projects and decent coursework grades, but no published paper yet. Should I apply for summer research internships now or wait until 3rd year?",
            timeAgo = "3h ago",
            answers = listOf(
                "Verified Senior · CSE '26" to "Start right now! Professors value working GitHub demos and clean ablation reports far more than a publication in 2nd year.",
                "Verified Alumni · ML Researcher" to "Keep emails concise (under 150 words) and link directly to a 1-minute demo video of your strongest project."
            ),
            helpfulCount = 24
        ),
        AnonymousQuestionItem(
            id = "anon_2",
            category = "Academic Difficulties",
            title = "Struggling to balance Computer Networks labs with hackathon prep",
            body = "Any tips from seniors on structuring weekly lab submissions so mid-sem GPA doesn't dip while building side projects?",
            timeAgo = "1d ago",
            answers = listOf(
                "Verified Senior · FoT '27" to "Finish core lab write-ups on weekday mornings and reserve Fri–Sat evenings purely for projects/clubs."
            ),
            helpfulCount = 17
        )
    )

    val schoolBridgeUniversities: List<UniversityBridgeItem> = listOf(
        UniversityBridgeItem(
            id = "uni_du",
            name = "University of Delhi — Faculty of Technology",
            location = "New Delhi, India",
            programmes = listOf("B.Tech CSE", "B.Tech ECE", "B.Tech EE"),
            verifiedMentorsCount = 64,
            officialAdmissionNote = "Official admissions are governed strictly by JEE Main ranks via the University of Delhi CSAS portal.",
            studentExperienceQuote = "Verified Student (CSE '28): Strong peer research culture and direct access to North Campus clubs and libraries.",
            visual = MediaVisualType.PHOTO_LIBRARY
        ),
        UniversityBridgeItem(
            id = "uni_iiit",
            name = "Indraprastha Institute of Information Technology (Demo)",
            location = "New Delhi, India",
            programmes = listOf("B.Tech CSAI", "B.Tech CSD", "B.Tech ECE"),
            verifiedMentorsCount = 41,
            officialAdmissionNote = "Refer to official JAC Delhi counseling brochures for verified seat matrices and cutoffs.",
            studentExperienceQuote = "Verified Alumni ('24): Heavy project-based curriculum from Semester 1 with active research labs.",
            visual = MediaVisualType.PHOTO_HACKATHON
        )
    )

    val opportunities: List<OpportunityItem> = listOf(
        OpportunityItem(
            id = "opp_cv_intern",
            title = "Computer Vision Research Intern",
            organization = "Research Laboratory",
            category = "Research",
            mode = "Hybrid",
            location = "New Delhi / Remote",
            duration = "10 Weeks · Summer 2027",
            compensation = "Stipend disclosed on shortlist (Demo)",
            deadline = "May 18, 2027 (Illustrative)",
            eligibility = "B.Tech / M.Tech students with PyTorch & OpenCV experience",
            skills = listOf("Research", "Python", "PyTorch", "OpenCV"),
            relevanceReason = "Matches your computer vision interests",
            description = "Collaborate with senior vision researchers on monocular depth estimation, 3D scene reconstruction, and real-time geometric calibration benchmarks."
        ),
        OpportunityItem(
            id = "opp_ml_intern",
            title = "Machine Learning Intern",
            organization = "Technology Organization",
            category = "Internship",
            mode = "Remote",
            location = "Remote",
            duration = "12 Weeks",
            compensation = "Competitive Student Stipend (Demo)",
            deadline = "May 25, 2027 (Illustrative)",
            eligibility = "UG students graduating 2027–2028",
            skills = listOf("Internship", "Remote", "Python", "PyTorch"),
            relevanceReason = "Matches your machine learning skills",
            description = "Build evaluation pipelines, fine-tune multimodal encoders, and optimize inference latency for edge mobile devices."
        ),
        OpportunityItem(
            id = "opp_robotics_ra",
            title = "Robotics Research Assistant",
            organization = "Autonomous Systems Center",
            category = "Research Assistantship",
            mode = "Onsite",
            location = "North Campus Lab",
            duration = "1 Semester",
            compensation = "Academic Credit + Lab Grant (Demo)",
            deadline = "May 12, 2027 (Illustrative)",
            eligibility = "Verified FoT Students",
            skills = listOf("C++", "ROS2", "SLAM", "OpenGL"),
            relevanceReason = "Open to your academic year & department",
            description = "Assist with real-time visual-inertial odometry integration on mobile quadruped and wheeled lab robots."
        ),
        OpportunityItem(
            id = "opp_oss_fellow",
            title = "Open Source Fellowship",
            organization = "Global Academic OSS Foundation",
            category = "Fellowship",
            mode = "Remote",
            location = "Global Remote",
            duration = "12 Weeks",
            compensation = "Fellowship Grant (Demo)",
            deadline = "Jun 02, 2027 (Illustrative)",
            eligibility = "Verified students worldwide",
            skills = listOf("Open Source", "Kotlin", "Python", "Git"),
            relevanceReason = "Recommended for your project portfolio",
            description = "Contribute production pull requests to open scientific computing and computer vision libraries under maintainer mentorship."
        )
    )

    val placementDrives: List<PlacementDriveItem> = listOf(
        PlacementDriveItem("pd_1", "Apex Vision Systems (Demo)", "Computer Vision Intern", "B.Tech CSE/ECE · CGPA >= 7.5", "Illustrative Demo Drive", "May 15, 2027", "Registrations Open"),
        PlacementDriveItem("pd_2", "CloudScale Labs (Demo)", "Software Engineering Intern", "All B.Tech · Batch 2028", "Illustrative Demo Drive", "May 22, 2027", "Pre-Placement Talk"),
        PlacementDriveItem("pd_3", "AeroSense Robotics (Demo)", "Embedded Perception Intern", "B.Tech CSE/ECE/EE", "Illustrative Demo Drive", "Jun 01, 2027", "Upcoming")
    )

    val alumniDirectory: List<AlumniMemberItem> = listOf(
        AlumniMemberItem("al_1", "Vikram Mehta", "Class of 2022", "CSE", "Senior ML Engineer", "PerceptAI (Demo)", "Bengaluru", listOf("Computer Vision", "PyTorch", "C++"), true, true, "Led the Robotics Society during college; now builds 3D perception pipelines for autonomous mapping."),
        AlumniMemberItem("al_2", "Priyanka Deshmukh", "Class of 2021", "CSE", "Research Scientist", "ETH Vision Group (Demo)", "Zurich", listOf("3D Reconstruction", "Research", "SLAM"), true, false, "Published 4 CVPR/ICCV papers on neural surface reconstruction; mentors UG research applicants."),
        AlumniMemberItem("al_3", "Rohan Kulkarni", "Class of 2023", "ECE", "Staff Android Engineer", "FinFlow Tech (Demo)", "Hyderabad", listOf("Kotlin", "Jetpack Compose", "Architecture"), true, true, "Helps juniors transition from college hackathons into production mobile engineering.")
    )

    val mentors: List<MentorItem> = listOf(
        MentorItem("mnt_1", "Priyanka Deshmukh", "Research Scientist · Alumni '21", "Research Guidance", listOf("CVPR Papers", "Grad School", "3D Vision"), "Sat · 4:00–6:00 PM", "30 min", 4),
        MentorItem("mnt_2", "Vikram Mehta", "Senior ML Engineer · Alumni '22", "Interview Preparation", listOf("ML Systems", "C++", "Portfolio Review"), "Sun · 11:00 AM–1:00 PM", "30 min", 6),
        MentorItem("mnt_3", "Dr. Ananya Rao", "Associate Professor · FoT", "Academic Guidance", listOf("Undergraduate Thesis", "Lab Projects"), "Thu · 3:00–4:30 PM", "20 min", 8)
    )

    val projects: List<ProjectItem> = listOf(
        ProjectItem(
            id = "proj_terravue",
            title = "TerraVue",
            subtitle = "3D Reconstruction",
            ownerName = "Student Researcher",
            institution = "University of Delhi · FoT",
            category = "Computer Vision & 3D Reconstruction",
            stage = "Active Prototype (v0.9)",
            duration = "Ongoing · 4 Months",
            teamSize = "5 Members",
            description = "Develop a geometry-guided monocular depth and 3D reconstruction system capable of mapping university buildings from handheld mobile video.",
            problemStatement = "Dense 3D campus mapping normally requires expensive LiDAR rigs. TerraVue combines learned monocular depth priors with projective multi-view geometry for real-time consumer reconstruction.",
            skills = listOf("Python", "C++", "OpenCV", "PyTorch", "OpenGL", "Projective Geometry"),
            openRoles = listOf("Machine Learning Developer", "Mathematical Modelling Researcher", "Graphics Developer"),
            repoUrl = "https://github.com/student-research/terravue",
            visual = MediaVisualType.PHOTO_TERRAVUE,
            linkedChatId = "conv_terravue"
        ),
        ProjectItem(
            id = "proj_debris",
            title = "Debris Detection",
            subtitle = "Deep Learning",
            ownerName = "Student Researcher & Orbital Lab",
            institution = "University of Delhi · FoT",
            category = "Deep Learning & Space Systems",
            stage = "Research Evaluation",
            duration = "3 Months",
            teamSize = "4 Members",
            description = "Space Debris Detection using Deep Learning on synthetic and open telescopic LEO star-field sequences with real-time bounding-box velocity estimation.",
            problemStatement = "Small orbital fragments create faint streak signatures easily confused with sensor noise. Our spatio-temporal transformer isolates sub-pixel trajectories reliably.",
            skills = listOf("Python", "PyTorch", "Computer Vision", "Signal Processing"),
            openRoles = listOf("Data Pipeline Engineer", "CUDA Optimization Contributor"),
            repoUrl = "https://github.com/student-research/debris-detection",
            visual = MediaVisualType.ART_DEBRIS_ORBIT,
            linkedChatId = "conv_cv"
        ),
        ProjectItem(
            id = "proj_rover",
            title = "Autonomous Robotics Platform",
            subtitle = "Robotics & SLAM",
            ownerName = "Robotics Society",
            institution = "Faculty of Technology",
            category = "Robotics & Embedded Systems",
            stage = "Hardware Integration",
            duration = "6 Months",
            teamSize = "7 Members",
            description = "Modular ROS2 indoor campus delivery and mapping rover built with low-cost stereo cameras and STM32 motor controllers.",
            problemStatement = "Students need an affordable, reproducible hardware testbed for testing SLAM and path planning algorithms across real campus hallways.",
            skills = listOf("ROS2", "C++", "Embedded Systems", "SLAM"),
            openRoles = listOf("Firmware Engineer", "CAD & Mechanical Designer"),
            repoUrl = "https://github.com/robotics-fot/rover-platform",
            visual = MediaVisualType.PHOTO_ROBOTICS,
            linkedChatId = "conv_robotics"
        )
    )

    val sponsors: List<SponsorItem> = listOf(
        SponsorItem("sp_1", "NeuralCompute Cloud (Demo)", "AI Infrastructure", listOf("Hackathons", "Research Grants", "GPU Credits"), "Technical Festivals & AI Hackathons", "Pan-India Campuses", "Provides compute credits and mentor judges for verified college technical events."),
        SponsorItem("sp_2", "MakerForge Hardware (Demo)", "Robotics & IoT", listOf("Robotics Competitions", "Hardware Workshops"), "Engineering Clubs & Societies", "Delhi NCR & Online", "Supplies microcontroller kits, sensors, and prototyping benches for student clubs."),
        SponsorItem("sp_3", "DevCraft Systems (Demo)", "Developer Tools", listOf("Student Conferences", "Open Source Sprints"), "All Verified Student Chapters", "Global", "Supports venue logistics, swag, and workshop speakers.")
    )

    val notifications: List<AppNotificationItem> = listOf(
        AppNotificationItem("not_1", "Official Announcements", "Department of CSE published a circular", "End Semester Examination Schedule is now available.", "2h ago", true, MainTab.CAMPUS, "notice_exam"),
        AppNotificationItem("not_2", "Messages", "Ashi shared TerraVue in TerraVue Research Team", "Computer Vision · 3D Reconstruction project card.", "3h ago", true, MainTab.CHATS, "conv_terravue"),
        AppNotificationItem("not_3", "Opportunity Deadlines", "Computer Vision Research Intern matches your profile", "Matches your computer vision & PyTorch skills.", "5h ago", true, MainTab.CAREER, "opp_cv_intern"),
        AppNotificationItem("not_4", "Event Reminders", "Campus Innovation Hackathon registrations open", "18 verified team spots remaining.", "1d ago", false, MainTab.CAMPUS, "evt_hackathon")
    )

    val reputationBadges = listOf(
        "Project Collaborator",
        "Research Explorer",
        "Helpful Contributor"
    )

    val reputationDimensions = listOf(
        ReputationDimension("Academic Contribution", 160, "Accepted answers in Computer Vision & Networks discussions + verified notes."),
        ReputationDimension("Project Collaboration", 210, "Active technical lead on TerraVue and Debris Detection open repositories."),
        ReputationDimension("Mentorship & Peer Support", 85, "Guided junior batch students during Robotics Lab onboarding."),
        ReputationDimension("Verified Achievements", 140, "Hackathon finalist recognition & Faculty of Technology seminar presentation.")
    )

    val achievements = listOf(
        Triple("Campus Innovation Hackathon — 1st Runner-Up", "Verified · Faculty of Technology", "Built real-time monocular depth prototype in 36 hours."),
        Triple("Open Source Contributor — OpenCV Contrib", "Self-Reported · Linked GitHub", "Submitted camera calibration helper patches and unit tests."),
        Triple("Undergraduate Research Presenter", "Verified · CV Symposium 2026", "Presented geometry-guided depth consistency poster.")
    )
}
