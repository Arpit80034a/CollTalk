package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.data.firebase.attemptAutoSignIn
import com.example.data.firebase.onGoogleSignInClicked
import com.example.data.model.UserProfileDoc
import com.example.ui.components.BackendStatusPill
import com.example.ui.components.CollTalkFilterChip
import com.example.ui.components.CollTalkLogoMark
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryDark
import com.example.ui.theme.LocalCollTalkColors

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val ext = LocalCollTalkColors.current

    var isAutoChecking by remember { mutableStateOf(true) }
    var isSigningIn by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var currentSlide by remember { mutableIntStateOf(0) }

    val slides = listOf(
        Triple(
            "Connect with your campus",
            "Organize personal chats, batch lounges, club groups, and verified official channels in one calm messenger.",
            Icons.Rounded.Forum
        ),
        Triple(
            "Discover projects & campus life",
            "Explore student research, robotics demos, hackathons, and campus culture without losing official circulars.",
            Icons.Rounded.Explore
        ),
        Triple(
            "Grow through Academic Reputation",
            "Earn recognition for helpful answers, open projects, mentorship, and verified achievements — not follower counts.",
            Icons.Rounded.WorkspacePremium
        )
    )

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isAutoChecking = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isAutoChecking = false
            },
            scope = scope
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (isAutoChecking) {
            // Minimal CollTalk Splash Screen
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CollTalkLogoMark(size = 76.dp)
                    Text(
                        text = "CollTalk",
                        style = MaterialTheme.typography.headlineLarge,
                        color = BrandPrimary
                    )
                    Text(
                        text = "Connect. Collaborate. Grow.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.textSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = BrandPrimary
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp)
                    .widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CollTalkLogoMark(size = 38.dp)
                            Text(
                                text = "CollTalk",
                                style = MaterialTheme.typography.titleLarge,
                                color = BrandPrimary
                            )
                        }
                        BackendStatusPill(label = "Firebase Auth", connected = true)
                    }

                    Spacer(Modifier.height(36.dp))

                    // Interactive onboarding highlight card
                    val (title, subtitle, icon) = slides[currentSlide]
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(BrandPrimaryDark, BrandPrimary)
                                )
                            )
                            .padding(24.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                slides.indices.forEach { idx ->
                                    Box(
                                        modifier = Modifier
                                            .height(6.dp)
                                            .width(if (idx == currentSlide) 22.dp else 6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (idx == currentSlide) Color.White
                                                else Color.White.copy(alpha = 0.35f)
                                            )
                                            .clickable { currentSlide = idx }
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = { currentSlide = (currentSlide + 1) % slides.size },
                                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                                ) {
                                    Text("Next")
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))

                    // Architecture transparency note
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.secondaryBackground,
                        border = BorderStroke(0.7.dp, ext.divider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Connected Cloud + Academic Demo",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Your profile, messages, posts, saves, and Gemini AI Academic Assistant sync live with Firebase. Sample University of Delhi directories and opportunities are clearly marked as demonstration data.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (errorMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.error.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.error,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            errorMessage = null
                            isSigningIn = true
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isSigningIn = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isSigningIn = false
                                    errorMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    isSigningIn = false
                                }
                            )
                        },
                        enabled = !isSigningIn,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("google_sign_in_button")
                    ) {
                        if (isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Signing in...")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Continue with Google", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    Text(
                        text = "Connect. Collaborate. Grow.",
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun OnboardingSetupScreen(
    initialProfile: UserProfileDoc,
    onComplete: (
        fullName: String,
        username: String,
        role: String,
        institution: String,
        faculty: String,
        programme: String,
        graduationYear: String,
        interests: List<String>
    ) -> Unit
) {
    val ext = LocalCollTalkColors.current
    // School Student role is excluded in v1.0 until minor-safety legal & technical review completes
    val roles = listOf(
        "College Student",
        "Alumni",
        "Faculty or Researcher",
        "Club Representative",
        "Placement Cell",
        "Institution Representative",
        "Recruiter",
        "Sponsor"
    )
    val interestOptions = listOf(
        "Computer Vision",
        "AI & ML",
        "3D Reconstruction",
        "Robotics",
        "Systems",
        "Open Source",
        "Hackathons",
        "Research"
    )

    var fullName by remember(initialProfile.fullName) { mutableStateOf(initialProfile.fullName) }
    var username by remember(initialProfile.username) { mutableStateOf(initialProfile.username) }
    var selectedRole by remember {
        mutableStateOf(if (initialProfile.role in roles) initialProfile.role else "College Student")
    }
    var institution by remember { mutableStateOf(initialProfile.institution) }
    var faculty by remember { mutableStateOf(initialProfile.faculty) }
    var programme by remember { mutableStateOf(initialProfile.programme) }
    var gradYear by remember { mutableStateOf(initialProfile.graduationYear) }
    var selectedInterests by remember { mutableStateOf(initialProfile.interests.toSet()) }
    var ageConfirmed18Plus by remember { mutableStateOf(true) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CollTalkLogoMark(size = 34.dp)
                    Column {
                        Text("Academic Identity", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Tailor your CollTalk campus network",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }
                }
                TextButton(
                    enabled = ageConfirmed18Plus,
                    onClick = {
                        onComplete(
                            fullName.ifBlank { "Student Researcher" },
                            username.ifBlank { "student.research" },
                            selectedRole,
                            institution.ifBlank { "University of Delhi" },
                            faculty,
                            programme,
                            gradYear,
                            selectedInterests.toList()
                        )
                    },
                    modifier = Modifier.testTag("skip_onboarding_button")
                ) {
                    Text("Skip")
                }
            }

            Text("Select your role", style = MaterialTheme.typography.titleSmall)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                roles.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { role ->
                            CollTalkFilterChip(
                                label = role,
                                selected = selectedRole == role,
                                onClick = { selectedRole = role },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text("Full Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("onboarding_fullname_input")
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it.lowercase().replace(" ", ".") },
                label = { Text("Username") },
                prefix = { Text("@") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = institution,
                onValueChange = { institution = it },
                label = { Text("Institution") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = programme,
                    onValueChange = { programme = it },
                    label = { Text("Programme") },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = gradYear,
                    onValueChange = { gradYear = it },
                    label = { Text("Batch") },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
            }

            Text("Academic & Technical Interests", style = MaterialTheme.typography.titleSmall)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                interestOptions.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { interest ->
                            val isSelected = interest in selectedInterests
                            CollTalkFilterChip(
                                label = interest,
                                selected = isSelected,
                                onClick = {
                                    selectedInterests = if (isSelected) selectedInterests - interest else selectedInterests + interest
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { ageConfirmed18Plus = !ageConfirmed18Plus }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = ageConfirmed18Plus,
                    onCheckedChange = { ageConfirmed18Plus = it },
                    modifier = Modifier.testTag("age_confirmation_checkbox")
                )
                Text(
                    text = "I confirm I am 18 or older and using CollTalk for higher-education or career collaboration.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
            }

            Spacer(Modifier.height(6.dp))

            Button(
                enabled = ageConfirmed18Plus,
                onClick = {
                    onComplete(
                        fullName.ifBlank { "Student Researcher" },
                        username.trim().ifBlank { "student.research" },
                        selectedRole,
                        institution.ifBlank { "University of Delhi" },
                        faculty,
                        programme,
                        gradYear,
                        selectedInterests.toList()
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("complete_onboarding_button")
            ) {
                Text("Enter CollTalk Chats", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
