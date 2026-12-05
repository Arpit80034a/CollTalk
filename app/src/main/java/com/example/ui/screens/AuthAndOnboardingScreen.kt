package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import coil.compose.AsyncImage
import com.example.data.firebase.AuthRepository
import com.example.data.firebase.CountryDialCode
import com.example.data.firebase.PhoneNumberUtils
import com.example.data.firebase.PhoneOtpSession
import com.example.data.firebase.onGoogleSignInClicked
import com.example.data.model.CollTalkTaxonomy
import com.example.data.model.ConversationIdFactory
import com.example.data.model.UserProfileDoc
import com.example.data.model.UsernameAvailability
import com.example.ui.components.CollTalkLogoMark
import com.example.ui.components.CollTalkWordmark
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandSecondaryTeal
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.LocalCollTalkColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AuthTab { PHONE, EMAIL, GOOGLE }

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val ext = LocalCollTalkColors.current

    var selectedTab by remember { mutableStateOf(AuthTab.PHONE) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    // Phone OTP state
    var selectedCountry by remember { mutableStateOf(PhoneNumberUtils.supportedCountries.first()) }
    var countryDropdownExpanded by remember { mutableStateOf(false) }
    var nationalNumber by remember { mutableStateOf("") }
    var otpSession by remember { mutableStateOf<PhoneOtpSession?>(null) }
    var otpCode by remember { mutableStateOf("") }
    var resendCooldownSeconds by remember { mutableIntStateOf(0) }

    // Email & Password state
    var isRegisterMode by remember { mutableStateOf(false) }
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var resetEmailInput by remember { mutableStateOf("") }

    LaunchedEffect(resendCooldownSeconds) {
        if (resendCooldownSeconds > 0) {
            delay(1000L)
            resendCooldownSeconds -= 1
        }
    }

    val normalizedPhonePreview = remember(selectedCountry, nationalNumber) {
        PhoneNumberUtils.normalizeToE164(selectedCountry.dialCode, nationalNumber)
    }

    fun sendPhoneOtp(forceResend: Boolean = false) {
        val e164 = normalizedPhonePreview
        if (e164 == null) {
            errorMessage = "Enter a valid mobile number for ${selectedCountry.name} (${selectedCountry.dialCode})."
            return
        }
        val hostActivity = activity
        if (hostActivity == null) {
            errorMessage = "Unable to launch phone verification from this context."
            return
        }
        isLoading = true
        errorMessage = null
        infoMessage = null
        AuthRepository.requestPhoneOtp(
            activity = hostActivity,
            e164Phone = e164,
            resendToken = if (forceResend) otpSession?.resendToken else null,
            onCodeSent = { session ->
                isLoading = false
                otpSession = session
                resendCooldownSeconds = 60
                infoMessage = "Verification code sent via SMS to ${session.phoneE164}."
            },
            onAutoVerified = { credential ->
                scope.launch {
                    AuthRepository.signInWithPhoneCredential(credential)
                        .onSuccess {
                            isLoading = false
                            onAuthSuccess()
                        }
                        .onFailure { err ->
                            isLoading = false
                            errorMessage = err.message ?: "Automatic verification failed."
                        }
                }
            },
            onFailed = { message ->
                isLoading = false
                errorMessage = message
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(10.dp))

            // Brand header
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                BrandPrimary.copy(alpha = 0.14f),
                                BrandViolet.copy(alpha = 0.10f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                CollTalkLogoMark(size = 56.dp)
            }

            Spacer(Modifier.height(12.dp))
            CollTalkWordmark(fontSize = 30.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Campus Communication & Academic Collaboration",
                style = MaterialTheme.typography.bodyMedium,
                color = ext.textSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(20.dp))

            // Provider tabs: Phone OTP | Email | Google
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_provider_tabs")
            ) {
                val tabs = listOf(
                    AuthTab.PHONE to "Phone OTP",
                    AuthTab.EMAIL to "Email",
                    AuthTab.GOOGLE to "Google"
                )
                tabs.forEachIndexed { idx, (tab, label) ->
                    SegmentedButton(
                        selected = selectedTab == tab,
                        onClick = {
                            selectedTab = tab
                            errorMessage = null
                            infoMessage = null
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabs.size),
                        modifier = Modifier.testTag("auth_tab_${tab.name.lowercase()}")
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Main authentication card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.divider)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        AuthTab.PHONE -> {
                            if (otpSession == null) {
                                Text(
                                    text = "Sign in with mobile number",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "We'll send a one-time SMS verification code via Firebase Authentication.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.textSecondary
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box {
                                        OutlinedButton(
                                            onClick = { countryDropdownExpanded = true },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .height(56.dp)
                                                .testTag("country_code_picker")
                                        ) {
                                            Text("${selectedCountry.iso} ${selectedCountry.dialCode}")
                                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Select country code")
                                        }
                                        DropdownMenu(
                                            expanded = countryDropdownExpanded,
                                            onDismissRequest = { countryDropdownExpanded = false }
                                        ) {
                                            PhoneNumberUtils.supportedCountries.forEach { country ->
                                                DropdownMenuItem(
                                                    text = { Text("${country.name} (${country.dialCode})") },
                                                    onClick = {
                                                        selectedCountry = country
                                                        countryDropdownExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = nationalNumber,
                                        onValueChange = { input ->
                                            nationalNumber = input.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(18)
                                        },
                                        label = { Text("Mobile Number") },
                                        placeholder = { Text("9876543210") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("phone_number_input")
                                    )
                                }

                                if (normalizedPhonePreview != null) {
                                    Text(
                                        text = "Normalized E.164: $normalizedPhonePreview",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BrandSecondaryTeal
                                    )
                                }

                                Button(
                                    onClick = { sendPhoneOtp(forceResend = false) },
                                    enabled = !isLoading && normalizedPhonePreview != null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("phone_send_otp_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Send OTP")
                                    }
                                }
                            } else {
                                val session = otpSession!!
                                Text(
                                    text = "Enter 6-digit OTP",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Sent to ${session.phoneE164}. Automatic verification runs where supported by Google Play Services.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.textSecondary
                                )

                                OutlinedTextField(
                                    value = otpCode,
                                    onValueChange = { otpCode = it.filter(Char::isDigit).take(6) },
                                    label = { Text("6-digit verification code") },
                                    placeholder = { Text("123456") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("phone_otp_input")
                                )

                                Button(
                                    onClick = {
                                        isLoading = true
                                        errorMessage = null
                                        scope.launch {
                                            AuthRepository.signInWithPhoneCode(session.verificationId, otpCode)
                                                .onSuccess {
                                                    isLoading = false
                                                    onAuthSuccess()
                                                }
                                                .onFailure { err ->
                                                    isLoading = false
                                                    errorMessage = err.message ?: "Verification failed."
                                                }
                                        }
                                    },
                                    enabled = !isLoading && otpCode.length == 6,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("phone_verify_otp_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text("Verify & Continue")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            otpSession = null
                                            otpCode = ""
                                            errorMessage = null
                                        }
                                    ) {
                                        Text("Change number")
                                    }
                                    TextButton(
                                        onClick = { sendPhoneOtp(forceResend = true) },
                                        enabled = !isLoading && resendCooldownSeconds == 0,
                                        modifier = Modifier.testTag("phone_resend_otp_button")
                                    ) {
                                        Text(
                                            if (resendCooldownSeconds > 0) "Resend in ${resendCooldownSeconds}s"
                                            else "Resend OTP"
                                        )
                                    }
                                }
                            }
                        }

                        AuthTab.EMAIL -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isRegisterMode) "Create account with Email" else "Sign in with Email",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                TextButton(
                                    onClick = {
                                        isRegisterMode = !isRegisterMode
                                        errorMessage = null
                                        infoMessage = null
                                    },
                                    modifier = Modifier.testTag("email_mode_toggle")
                                ) {
                                    Text(if (isRegisterMode) "Have an account?" else "New user?")
                                }
                            }

                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = { emailInput = it.trim() },
                                label = { Text("Email address") },
                                placeholder = { Text("name@university.edu") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("email_input")
                            )

                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text("Password") },
                                singleLine = true,
                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = "Toggle password visibility"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("password_input")
                            )

                            if (isRegisterMode) {
                                val strengthError = PhoneNumberUtils.validatePasswordStrength(passwordInput)
                                Text(
                                    text = strengthError ?: "Strong password ready. A verification email will be sent automatically.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (strengthError == null) BrandSecondaryTeal else ext.textSecondary
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                    TextButton(
                                        onClick = {
                                            resetEmailInput = emailInput
                                            showForgotPasswordDialog = true
                                        },
                                        modifier = Modifier.testTag("forgot_password_button")
                                    ) {
                                        Text("Forgot password?")
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    isLoading = true
                                    errorMessage = null
                                    infoMessage = null
                                    scope.launch {
                                        val res = if (isRegisterMode) {
                                            AuthRepository.registerWithEmail(emailInput, passwordInput)
                                        } else {
                                            AuthRepository.signInWithEmail(emailInput, passwordInput)
                                        }
                                        isLoading = false
                                        res.onSuccess { onAuthSuccess() }
                                            .onFailure { err -> errorMessage = err.message ?: "Email authentication failed." }
                                    }
                                },
                                enabled = !isLoading && emailInput.isNotBlank() && passwordInput.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("email_submit_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text(if (isRegisterMode) "Create Account" else "Sign In")
                                }
                            }
                        }

                        AuthTab.GOOGLE -> {
                            Text(
                                text = "Continue with Google",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Use your Google account via Android Credential Manager. You can link Phone OTP or Email later under Account & Security.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                            Button(
                                onClick = {
                                    isLoading = true
                                    errorMessage = null
                                    infoMessage = null
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onAuthSuccess = {
                                            isLoading = false
                                            onAuthSuccess()
                                        },
                                        onAuthError = { err ->
                                            isLoading = false
                                            errorMessage = err
                                        },
                                        onAuthCancelled = {
                                            isLoading = false
                                        }
                                    )
                                },
                                enabled = !isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("google_sign_in_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Continue with Google", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    if (infoMessage != null) {
                        Surface(
                            color = BrandSecondaryTeal.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = infoMessage.orEmpty(),
                                color = BrandSecondaryTeal,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (errorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            if (selectedTab != AuthTab.GOOGLE) {
                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = {
                        isLoading = true
                        errorMessage = null
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onAuthSuccess = {
                                isLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { err ->
                                isLoading = false
                                errorMessage = err
                            },
                            onAuthCancelled = {
                                isLoading = false
                            }
                        )
                    },
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .height(48.dp)
                        .testTag("quick_google_sign_in_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Or continue with Google")
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = "One canonical CollTalk UID across Phone, Google & Email · 18+ higher-education launch",
                style = MaterialTheme.typography.labelSmall,
                color = ext.textSecondary,
                textAlign = TextAlign.Center
            )
        }
    }

    if (showForgotPasswordDialog) {
        AlertDialog(
            onDismissRequest = { showForgotPasswordDialog = false },
            title = { Text("Reset Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your account email and we'll send a Firebase password recovery link.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = resetEmailInput,
                        onValueChange = { resetEmailInput = it.trim() },
                        label = { Text("Email address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            AuthRepository.sendPasswordReset(resetEmailInput)
                                .onSuccess {
                                    infoMessage = "Password reset link sent to $resetEmailInput."
                                    errorMessage = null
                                }
                                .onFailure { err ->
                                    errorMessage = err.message ?: "Unable to send password reset email."
                                }
                            showForgotPasswordDialog = false
                        }
                    }
                ) { Text("Send Link") }
            },
            dismissButton = {
                TextButton(onClick = { showForgotPasswordDialog = false }) { Text("Cancel") }
            }
        )
    }
}

data class OnboardingSubmission(
    val fullName: String,
    val username: String,
    val role: String,
    val institution: String,
    val faculty: String,
    val department: String,
    val programme: String,
    val graduationYear: String,
    val skills: List<String>,
    val interests: List<String>,
    val ageConfirmed18Plus: Boolean,
    val discoverableByUsername: Boolean,
    val phoneDiscoveryEnabled: Boolean,
    val directMessagePolicy: String,
    val photoUri: Uri?
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnboardingSetupScreen(
    initialProfile: UserProfileDoc,
    usernameAvailability: UsernameAvailability = UsernameAvailability.IDLE,
    onCheckUsername: (String) -> Unit = {},
    onComplete: (OnboardingSubmission) -> Unit
) {
    val ext = LocalCollTalkColors.current

    var fullName by remember(initialProfile.userId) { mutableStateOf(initialProfile.fullName) }
    var username by remember(initialProfile.userId) { mutableStateOf(initialProfile.username) }
    var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var ageEligibilitySelection by remember { mutableStateOf<Boolean?>(true) } // true = 18+, false = under 18
    var role by remember(initialProfile.userId) {
        mutableStateOf(
            if (initialProfile.role in CollTalkTaxonomy.roles) initialProfile.role else CollTalkTaxonomy.roles.first()
        )
    }
    var institution by remember(initialProfile.userId) { mutableStateOf(initialProfile.institution) }
    var faculty by remember(initialProfile.userId) { mutableStateOf(initialProfile.faculty) }
    var department by remember(initialProfile.userId) { mutableStateOf(initialProfile.department) }
    var programme by remember(initialProfile.userId) { mutableStateOf(initialProfile.programme) }
    var graduationYear by remember(initialProfile.userId) { mutableStateOf(initialProfile.graduationYear) }
    var skillsCsv by remember(initialProfile.userId) { mutableStateOf(initialProfile.skills.joinToString(", ")) }
    var selectedInterests by remember(initialProfile.userId) { mutableStateOf(initialProfile.interests.toSet()) }
    var discoverableByUsername by remember { mutableStateOf(true) }
    var phoneDiscoveryEnabled by remember { mutableStateOf(false) }
    var directMessagePolicy by remember { mutableStateOf("everyone") }
    var roleExpanded by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) selectedPhotoUri = uri
    }

    LaunchedEffect(username) {
        val clean = ConversationIdFactory.normalizeUsername(username)
        if (clean.length >= 3) {
            delay(350L)
            onCheckUsername(clean)
        }
    }

    val normalizedHandle = remember(username) { ConversationIdFactory.normalizeUsername(username) }
    val isUnder18Rejected = ageEligibilitySelection == false
    val canSubmit = fullName.trim().length >= 2 &&
        normalizedHandle.length >= 3 &&
        usernameAvailability != UsernameAvailability.TAKEN &&
        ageEligibilitySelection == true

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CollTalkLogoMark(size = 38.dp)
                Column {
                    Text(
                        text = "Set up your CollTalk identity",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Required fields take seconds — optional academic details can be skipped or updated later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }
            }

            // Optional Profile Photo (Android Photo Picker — zero storage permissions)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.divider)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .clickable {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                            .testTag("onboarding_photo_picker"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selectedPhotoUri != null) {
                            AsyncImage(
                                model = selectedPhotoUri,
                                contentDescription = "Selected profile photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AddAPhoto,
                                contentDescription = "Add optional profile photo",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Profile Photo (Optional)", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Uses Android Photo Picker with no broad storage access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }
                    if (selectedPhotoUri != null) {
                        TextButton(onClick = { selectedPhotoUri = null }) { Text("Remove") }
                    } else {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        ) { Text("Choose") }
                    }
                }
            }

            // Core Identity
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it.take(100) },
                label = { Text("Display Name *") },
                placeholder = { Text("Your full name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("onboarding_name_input")
            )

            OutlinedTextField(
                value = username,
                onValueChange = { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '.' || c == '_' }.take(40) },
                label = { Text("Unique @username *") },
                prefix = { Text("@") },
                singleLine = true,
                supportingText = {
                    val (statusText, statusColor) = when (usernameAvailability) {
                        UsernameAvailability.CHECKING -> "Checking availability..." to ext.textSecondary
                        UsernameAvailability.AVAILABLE -> "@$normalizedHandle is available" to BrandSecondaryTeal
                        UsernameAvailability.OWNED_BY_ME -> "@$normalizedHandle is reserved for your account" to BrandSecondaryTeal
                        UsernameAvailability.TAKEN -> "@$normalizedHandle is already taken. Choose another." to MaterialTheme.colorScheme.error
                        UsernameAvailability.INVALID -> "Use 3–40 lowercase letters, numbers, dots, or underscores." to MaterialTheme.colorScheme.error
                        UsernameAvailability.IDLE -> "Used for @username search, QR code, and profile links." to ext.textSecondary
                    }
                    Text(statusText, color = statusColor)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("onboarding_username_input")
            )

            // Age Eligibility Confirmation (18+ enforcement for v1.0)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isUnder18Rejected) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (isUnder18Rejected) MaterialTheme.colorScheme.error else ext.divider
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Age Eligibility Confirmation *",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = ageEligibilitySelection == true,
                            onClick = { ageEligibilitySelection = true },
                            label = { Text("I confirm I am 18+") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("age_confirm_18_plus")
                        )
                        FilterChip(
                            selected = ageEligibilitySelection == false,
                            onClick = { ageEligibilitySelection = false },
                            label = { Text("Under 18 / School") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("age_under_18")
                        )
                    }
                    if (isUnder18Rejected) {
                        Text(
                            text = "CollTalk v1.0 is currently open only to higher-education adults aged 18+. School Student onboarding is blocked until minor-safety compliance is approved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.testTag("under_18_rejection_banner")
                        )
                    }
                }
            }

            // Role Selector
            ExposedDropdownMenuBox(
                expanded = roleExpanded,
                onExpandedChange = { roleExpanded = it }
            ) {
                OutlinedTextField(
                    value = role,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Role *") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(
                    expanded = roleExpanded,
                    onDismissRequest = { roleExpanded = false }
                ) {
                    CollTalkTaxonomy.roles.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = {
                                role = option
                                roleExpanded = false
                            }
                        )
                    }
                }
            }

            // Optional Academic Details
            Text(
                text = "Academic Background (Optional — Skippable)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                value = institution,
                onValueChange = { institution = it.take(120) },
                label = { Text("Institution / University (Optional)") },
                placeholder = { Text("e.g. National Institute of Technology") },
                supportingText = {
                    Text("Selecting your institution does not verify your account. Verification requires review.")
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = department,
                    onValueChange = { department = it.take(120) },
                    label = { Text("Department") },
                    placeholder = { Text("Computer Science") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = faculty,
                    onValueChange = { faculty = it.take(120) },
                    label = { Text("Faculty / School") },
                    placeholder = { Text("Engineering") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = programme,
                    onValueChange = { programme = it.take(120) },
                    label = { Text("Course / Programme") },
                    placeholder = { Text("B.Tech, MBA, PhD") },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = graduationYear,
                    onValueChange = { graduationYear = it.filter(Char::isDigit).take(4) },
                    label = { Text("Grad Year") },
                    placeholder = { Text("2028") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.9f)
                )
            }

            OutlinedTextField(
                value = skillsCsv,
                onValueChange = { skillsCsv = it.take(200) },
                label = { Text("Skills (Optional, comma-separated)") },
                placeholder = { Text("Kotlin, Machine Learning, UI Design") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Interests (Optional)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CollTalkTaxonomy.interestTags.forEach { tag ->
                    val selected = tag in selectedInterests
                    FilterChip(
                        selected = selected,
                        onClick = {
                            selectedInterests = if (selected) selectedInterests - tag else (selectedInterests + tag).take(10).toSet()
                        },
                        label = { Text(tag) }
                    )
                }
            }

            // Privacy Preferences
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.divider)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Privacy & Discovery Preferences",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Discoverable by @username", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Allow people to find your public profile via search or QR.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                        }
                        Switch(
                            checked = discoverableByUsername,
                            onCheckedChange = { discoverableByUsername = it }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Phone number discovery (Opt-in)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Let contacts who have your verified phone number find you.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.textSecondary
                            )
                        }
                        Switch(
                            checked = phoneDiscoveryEnabled,
                            onCheckedChange = { phoneDiscoveryEnabled = it }
                        )
                    }
                    Text("Who can message you directly?", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("everyone" to "Everyone", "institution" to "Institution", "none" to "Nobody").forEach { (key, label) ->
                            FilterChip(
                                selected = directMessagePolicy == key,
                                onClick = { directMessagePolicy = key },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            // Action Buttons (Complete OR Skip Optional)
            Button(
                onClick = {
                    val parsedSkills = skillsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(10)
                    onComplete(
                        OnboardingSubmission(
                            fullName = fullName.trim(),
                            username = normalizedHandle,
                            role = role,
                            institution = institution.trim(),
                            faculty = faculty.trim(),
                            department = department.trim(),
                            programme = programme.trim(),
                            graduationYear = graduationYear.trim(),
                            skills = parsedSkills,
                            interests = selectedInterests.toList(),
                            ageConfirmed18Plus = ageEligibilitySelection == true,
                            discoverableByUsername = discoverableByUsername,
                            phoneDiscoveryEnabled = phoneDiscoveryEnabled,
                            directMessagePolicy = directMessagePolicy,
                            photoUri = selectedPhotoUri
                        )
                    )
                },
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("onboarding_complete_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Enter CollTalk", fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = {
                    onComplete(
                        OnboardingSubmission(
                            fullName = fullName.trim(),
                            username = normalizedHandle,
                            role = role,
                            institution = "",
                            faculty = "",
                            department = "",
                            programme = "",
                            graduationYear = "",
                            skills = emptyList(),
                            interests = emptyList(),
                            ageConfirmed18Plus = ageEligibilitySelection == true,
                            discoverableByUsername = discoverableByUsername,
                            phoneDiscoveryEnabled = phoneDiscoveryEnabled,
                            directMessagePolicy = directMessagePolicy,
                            photoUri = selectedPhotoUri
                        )
                    )
                },
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("onboarding_skip_optional_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Skip optional details & continue")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
