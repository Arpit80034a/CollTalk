package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.data.firebase.AuthRepository
import com.example.data.firebase.PhoneNumberUtils
import com.example.data.firebase.PhoneOtpSession
import com.example.data.model.ConversationIdFactory
import com.example.data.model.UsernameAvailability
import com.example.ui.theme.BrandSecondaryTeal
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PhoneModalAction { LINK, CHANGE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSecurityScreen(
    uiState: CollTalkUiState,
    onBack: () -> Unit,
    onCheckUsername: (String) -> Unit,
    onChangeUsername: (String, (Boolean, String) -> Unit) -> Unit,
    onSavePrivacy: (Boolean, Boolean, String) -> Unit,
    onOpenSafetyModeration: () -> Unit = {},
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val ext = LocalCollTalkColors.current

    var providers by remember { mutableStateOf(AuthRepository.currentLinkedProviders()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    // Privacy local switches synced from Firestore
    var discoverableByUsername by remember(uiState.privacySettings.discoverableByUsername) {
        mutableStateOf(uiState.privacySettings.discoverableByUsername)
    }
    var phoneDiscoveryEnabled by remember(uiState.privacySettings.phoneDiscoveryEnabled) {
        mutableStateOf(uiState.privacySettings.phoneDiscoveryEnabled)
    }
    var directMessagePolicy by remember(uiState.privacySettings.directMessagePolicy) {
        mutableStateOf(uiState.privacySettings.directMessagePolicy)
    }

    // Dialog states
    var showChangeUsernameDialog by remember { mutableStateOf(false) }
    var desiredUsername by remember { mutableStateOf(uiState.profile.username) }

    var showLinkEmailDialog by remember { mutableStateOf(false) }
    var linkEmail by remember { mutableStateOf("") }
    var linkPassword by remember { mutableStateOf("") }

    var showChangeEmailDialog by remember { mutableStateOf(false) }
    var newEmailInput by remember { mutableStateOf("") }
    var reauthPasswordInput by remember { mutableStateOf("") }

    var activePhoneAction by remember { mutableStateOf<PhoneModalAction?>(null) }
    var phoneCountry by remember { mutableStateOf(PhoneNumberUtils.supportedCountries.first()) }
    var phoneCountryMenu by remember { mutableStateOf(false) }
    var phoneNational by remember { mutableStateOf("") }
    var phoneOtpSession by remember { mutableStateOf<PhoneOtpSession?>(null) }
    var phoneOtpCode by remember { mutableStateOf("") }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleteReauthPassword by remember { mutableStateOf("") }
    var deleteConfirmPhrase by remember { mutableStateOf("") }
    var deleteOtpSession by remember { mutableStateOf<PhoneOtpSession?>(null) }
    var deleteOtpCode by remember { mutableStateOf("") }

    fun refreshProviders() {
        scope.launch {
            AuthRepository.reloadCurrentUser()
            providers = AuthRepository.currentLinkedProviders()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Account & Security", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("account_security_back")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (statusBanner != null) {
                Surface(color = BrandSecondaryTeal.copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = statusBanner.orEmpty(),
                        color = BrandSecondaryTeal,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }
            if (errorBanner != null) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = errorBanner.orEmpty(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }

            // 1. Canonical Identity & Username
            SecuritySectionCard(title = "Canonical CollTalk Identity") {
                Text(
                    text = "Firebase UID: ${providers.uid.take(8)}…${providers.uid.takeLast(4)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.textSecondary
                )
                Text(
                    text = "All linked sign-in providers resolve to this single canonical UID. Conflicting credentials are never merged automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
                HorizontalDivider(color = ext.divider)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Username", style = MaterialTheme.typography.labelMedium, color = ext.textSecondary)
                        Text("@${uiState.profile.username}", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            desiredUsername = uiState.profile.username
                            showChangeUsernameDialog = true
                        },
                        modifier = Modifier.testTag("change_username_button")
                    ) {
                        Text("Change")
                    }
                }
            }

            // 2. Linked Sign-In Methods
            SecuritySectionCard(title = "Linked Sign-In Methods") {
                // Google Provider Row
                ProviderLinkRow(
                    icon = Icons.Rounded.AccountCircle,
                    title = "Google Sign-In",
                    subtitle = if (providers.hasGoogle) "Linked (${providers.email ?: "Google Account"})" else "Not linked",
                    isLinked = providers.hasGoogle,
                    actionLabel = "Link Google",
                    enabled = !busy,
                    testTag = "link_google_button",
                    onAction = {
                        busy = true
                        errorBanner = null
                        statusBanner = null
                        scope.launch {
                            AuthRepository.linkGoogleAccount(context, credentialManager)
                                .onSuccess {
                                    providers = AuthRepository.currentLinkedProviders(it)
                                    statusBanner = "Google account linked to your canonical CollTalk UID."
                                }
                                .onFailure { err -> errorBanner = err.message }
                            busy = false
                        }
                    }
                )

                HorizontalDivider(color = ext.divider)

                // Phone OTP Provider Row
                ProviderLinkRow(
                    icon = Icons.Rounded.PhoneAndroid,
                    title = "Mobile Phone (OTP)",
                    subtitle = if (providers.hasPhone) "Linked (${providers.phoneNumber ?: "Verified phone"})" else "Not linked",
                    isLinked = providers.hasPhone,
                    actionLabel = if (providers.hasPhone) "Change Phone" else "Link Phone",
                    alwaysShowAction = true,
                    enabled = !busy,
                    testTag = "link_or_change_phone_button",
                    onAction = {
                        phoneNational = ""
                        phoneOtpSession = null
                        phoneOtpCode = ""
                        activePhoneAction = if (providers.hasPhone) PhoneModalAction.CHANGE else PhoneModalAction.LINK
                    }
                )

                HorizontalDivider(color = ext.divider)

                // Email & Password Provider Row
                ProviderLinkRow(
                    icon = Icons.Rounded.Email,
                    title = "Email & Password",
                    subtitle = when {
                        providers.hasEmailPassword && providers.emailVerified -> "Verified (${providers.email})"
                        providers.hasEmailPassword -> "Unverified (${providers.email})"
                        else -> "Not linked"
                    },
                    isLinked = providers.hasEmailPassword,
                    actionLabel = if (providers.hasEmailPassword) "Change Email" else "Link Email",
                    alwaysShowAction = true,
                    enabled = !busy,
                    testTag = "link_or_change_email_button",
                    onAction = {
                        if (providers.hasEmailPassword) {
                            newEmailInput = ""
                            reauthPasswordInput = ""
                            showChangeEmailDialog = true
                        } else {
                            linkEmail = providers.email.orEmpty()
                            linkPassword = ""
                            showLinkEmailDialog = true
                        }
                    }
                )

                if (providers.hasEmailPassword && !providers.emailVerified) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    AuthRepository.sendEmailVerification()
                                        .onSuccess { statusBanner = "Verification email sent to ${providers.email}." }
                                        .onFailure { errorBanner = it.message }
                                }
                            }
                        ) { Text("Send verification email") }
                        TextButton(onClick = { refreshProviders() }) { Text("Refresh status") }
                    }
                }

                if (!providers.email.isNullOrBlank()) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                AuthRepository.sendPasswordReset(providers.email.orEmpty())
                                    .onSuccess { statusBanner = "Password recovery email sent to ${providers.email}." }
                                    .onFailure { errorBanner = it.message }
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.LockReset, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send password reset / recovery email")
                    }
                }
            }

            // 3. Discovery & Privacy Preferences
            SecuritySectionCard(title = "Discovery & Privacy") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Discoverable by @username", fontWeight = FontWeight.Medium)
                        Text(
                            "Allow others to find you in User Discovery and QR links.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }
                    Switch(
                        checked = discoverableByUsername,
                        onCheckedChange = { discoverableByUsername = it },
                        modifier = Modifier.testTag("privacy_discoverable_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow phone number discovery", fontWeight = FontWeight.Medium)
                        Text(
                            if (providers.hasPhone) "Opt-in: people who save your phone number can match via hashed lookup."
                            else "Link a verified phone number above to enable opt-in contact matching.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }
                    Switch(
                        checked = phoneDiscoveryEnabled,
                        enabled = providers.hasPhone || phoneDiscoveryEnabled,
                        onCheckedChange = { phoneDiscoveryEnabled = it },
                        modifier = Modifier.testTag("privacy_phone_discovery_switch")
                    )
                }

                Text("Direct Message Policy", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("everyone" to "Everyone", "institution" to "Institution", "none" to "Nobody").forEach { (key, label) ->
                        FilterChip(
                            selected = directMessagePolicy == key,
                            onClick = { directMessagePolicy = key },
                            label = { Text(label) }
                        )
                    }
                }

                Button(
                    onClick = {
                        onSavePrivacy(discoverableByUsername, phoneDiscoveryEnabled, directMessagePolicy)
                        statusBanner = "Privacy preferences updated."
                    },
                    modifier = Modifier.fillMaxWidth().testTag("save_privacy_settings_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save Privacy Preferences")
                }
            }

            // 4. Registered Devices (`users/{uid}/devices`)
            SecuritySectionCard(title = "Registered Devices (${uiState.registeredDevices.size})") {
                if (uiState.registeredDevices.isEmpty()) {
                    Text(
                        text = "No push devices registered yet. FCM token sync runs automatically on Google Play Services devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                } else {
                    uiState.registeredDevices.forEach { dev ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Android · v${dev.appVersion.ifBlank { "1.0" }}", fontWeight = FontWeight.Medium)
                                Text(
                                    text = "Device ID: ${dev.deviceId.take(12)}…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.textSecondary
                                )
                            }
                            Text(
                                text = if (dev.notificationsEnabled) "Active" else "Muted",
                                style = MaterialTheme.typography.labelSmall,
                                color = BrandSecondaryTeal
                            )
                        }
                    }
                }
            }

            // 5. Transport Security, Safety & Legal
            SecuritySectionCard(title = "Encryption, Safety & Moderation") {
                Text(
                    text = "Transport & Storage Protection: All data is encrypted in transit (HTTPS/TLS) and protected by server-side Firestore and Storage access controls. Messages are not end-to-end encrypted (E2EE) in this release.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
                OutlinedButton(
                    onClick = onOpenSafetyModeration,
                    modifier = Modifier.fillMaxWidth().testTag("security_open_safety_center_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Safety, Moderation, Appeals & Legal Docs")
                }
            }

            // 6. Session & Permanent Account Deletion
            SecuritySectionCard(title = "Session & Account Control") {
                Text(
                    text = "Account suspension (reversible moderation restriction) is distinct from permanent account deletion. You can also submit a web deletion request at /legal/account-deletion.html.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.textSecondary
                )
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth().testTag("security_sign_out_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out on This Device")
                }

                Button(
                    onClick = {
                        deleteReauthPassword = ""
                        deleteConfirmPhrase = ""
                        deleteOtpSession = null
                        deleteOtpCode = ""
                        showDeleteDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("security_delete_account_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Delete Account Permanently")
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    // Change Username Dialog
    if (showChangeUsernameDialog) {
        LaunchedEffect(desiredUsername) {
            val clean = ConversationIdFactory.normalizeUsername(desiredUsername)
            if (clean.length >= 3) {
                delay(300L)
                onCheckUsername(clean)
            }
        }
        AlertDialog(
            onDismissRequest = { showChangeUsernameDialog = false },
            title = { Text("Change @username") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Changing your username atomically releases your old handle and reserves the new one.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = desiredUsername,
                        onValueChange = { desiredUsername = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '.' || c == '_' }.take(40) },
                        prefix = { Text("@") },
                        singleLine = true,
                        supportingText = {
                            val hint = when (uiState.usernameAvailability) {
                                UsernameAvailability.AVAILABLE -> "Available"
                                UsernameAvailability.TAKEN -> "Already taken"
                                UsernameAvailability.OWNED_BY_ME -> "Current handle"
                                UsernameAvailability.CHECKING -> "Checking..."
                                UsernameAvailability.INVALID -> "3–40 chars (a-z, 0-9, ., _)"
                                else -> ""
                            }
                            Text(hint)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = uiState.usernameAvailability == UsernameAvailability.AVAILABLE,
                    onClick = {
                        onChangeUsername(desiredUsername) { ok, msg ->
                            if (ok) {
                                statusBanner = msg
                                errorBanner = null
                                showChangeUsernameDialog = false
                            } else {
                                errorBanner = msg
                            }
                        }
                    }
                ) { Text("Update") }
            },
            dismissButton = {
                TextButton(onClick = { showChangeUsernameDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Link Email & Password Dialog
    if (showLinkEmailDialog) {
        AlertDialog(
            onDismissRequest = { showLinkEmailDialog = false },
            title = { Text("Link Email & Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = linkEmail,
                        onValueChange = { linkEmail = it.trim() },
                        label = { Text("Email address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = linkPassword,
                        onValueChange = { linkPassword = it },
                        label = { Text("Password (8+ chars, letter + number)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            AuthRepository.linkEmailPassword(linkEmail, linkPassword)
                                .onSuccess {
                                    providers = AuthRepository.currentLinkedProviders(it)
                                    statusBanner = "Email linked & verification sent to $linkEmail."
                                    errorBanner = null
                                    showLinkEmailDialog = false
                                }
                                .onFailure { err -> errorBanner = err.message }
                            busy = false
                        }
                    }
                ) { Text("Link Email") }
            },
            dismissButton = {
                TextButton(onClick = { showLinkEmailDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Change Email Dialog (with reauthentication)
    if (showChangeEmailDialog) {
        AlertDialog(
            onDismissRequest = { showChangeEmailDialog = false },
            title = { Text("Change Email Address") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Reauthenticate to verify ownership, then we'll send a verification link to your new email.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = newEmailInput,
                        onValueChange = { newEmailInput = it.trim() },
                        label = { Text("New Email Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (providers.hasEmailPassword) {
                        OutlinedTextField(
                            value = reauthPasswordInput,
                            onValueChange = { reauthPasswordInput = it },
                            label = { Text("Current Password (for reauth)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            val reauthRes = if (providers.hasEmailPassword && reauthPasswordInput.isNotBlank()) {
                                AuthRepository.reauthenticateWithEmail(providers.email.orEmpty(), reauthPasswordInput)
                            } else if (providers.hasGoogle) {
                                AuthRepository.reauthenticateWithGoogle(context, credentialManager)
                            } else {
                                Result.success(Unit)
                            }
                            reauthRes.onSuccess {
                                AuthRepository.verifyBeforeUpdateEmail(newEmailInput)
                                    .onSuccess {
                                        statusBanner = "Verification link sent to $newEmailInput. Confirm it to complete the email update."
                                        errorBanner = null
                                        showChangeEmailDialog = false
                                    }
                                    .onFailure { errorBanner = it.message }
                            }.onFailure { errorBanner = it.message }
                            busy = false
                        }
                    }
                ) { Text("Send Verification") }
            },
            dismissButton = {
                TextButton(onClick = { showChangeEmailDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Link / Change Phone OTP Dialog
    val phoneModal = activePhoneAction
    if (phoneModal != null) {
        val e164Preview = PhoneNumberUtils.normalizeToE164(phoneCountry.dialCode, phoneNational)
        AlertDialog(
            onDismissRequest = { activePhoneAction = null },
            title = {
                Text(if (phoneModal == PhoneModalAction.LINK) "Link Mobile Number (OTP)" else "Change Mobile Number (OTP)")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (phoneOtpSession == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box {
                                OutlinedButton(onClick = { phoneCountryMenu = true }) {
                                    Text("${phoneCountry.iso} ${phoneCountry.dialCode}")
                                }
                                DropdownMenu(expanded = phoneCountryMenu, onDismissRequest = { phoneCountryMenu = false }) {
                                    PhoneNumberUtils.supportedCountries.forEach { c ->
                                        DropdownMenuItem(
                                            text = { Text("${c.name} (${c.dialCode})") },
                                            onClick = {
                                                phoneCountry = c
                                                phoneCountryMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = phoneNational,
                                onValueChange = { phoneNational = it.filter(Char::isDigit).take(15) },
                                label = { Text("Mobile Number") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (e164Preview != null) {
                            Text("E.164: $e164Preview", style = MaterialTheme.typography.labelSmall, color = BrandSecondaryTeal)
                        }
                    } else {
                        Text("Enter the 6-digit SMS code sent to ${phoneOtpSession?.phoneE164}:", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = phoneOtpCode,
                            onValueChange = { phoneOtpCode = it.filter(Char::isDigit).take(6) },
                            label = { Text("6-digit OTP") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                if (phoneOtpSession == null) {
                    Button(
                        enabled = !busy && e164Preview != null,
                        onClick = {
                            val host = activity ?: return@Button
                            busy = true
                            AuthRepository.requestPhoneOtp(
                                activity = host,
                                e164Phone = e164Preview!!,
                                onCodeSent = { session ->
                                    busy = false
                                    phoneOtpSession = session
                                },
                                onAutoVerified = { cred ->
                                    scope.launch {
                                        val res = if (phoneModal == PhoneModalAction.LINK) {
                                            AuthRepository.linkPhoneCredential(cred).map { Unit }
                                        } else {
                                            AuthRepository.updatePhoneNumberWithCredential(cred)
                                        }
                                        res.onSuccess {
                                            refreshProviders()
                                            statusBanner = "Phone number updated on your canonical CollTalk account."
                                            errorBanner = null
                                            activePhoneAction = null
                                        }.onFailure { errorBanner = it.message }
                                        busy = false
                                    }
                                },
                                onFailed = { msg ->
                                    busy = false
                                    errorBanner = msg
                                }
                            )
                        }
                    ) { Text("Send OTP") }
                } else {
                    Button(
                        enabled = !busy && phoneOtpCode.length == 6,
                        onClick = {
                            val sid = phoneOtpSession!!.verificationId
                            busy = true
                            scope.launch {
                                val res = if (phoneModal == PhoneModalAction.LINK) {
                                    AuthRepository.linkPhoneCode(sid, phoneOtpCode).map { Unit }
                                } else {
                                    AuthRepository.updatePhoneNumberWithCode(sid, phoneOtpCode)
                                }
                                res.onSuccess {
                                    refreshProviders()
                                    statusBanner = "Phone number verified and saved to your CollTalk account."
                                    errorBanner = null
                                    activePhoneAction = null
                                }.onFailure { errorBanner = it.message }
                                busy = false
                            }
                        }
                    ) { Text("Verify") }
                }
            },
            dismissButton = {
                TextButton(onClick = { activePhoneAction = null }) { Text("Cancel") }
            }
        )
    }

    // Reauthenticated Permanent Account Deletion Dialog (Email/Password, Google, or Phone OTP + DELETE confirmation)
    if (showDeleteDialog) {
        val phoneOnlyAccount = providers.hasPhone && !providers.hasEmailPassword && !providers.hasGoogle
        val typedConfirmed = deleteConfirmPhrase.trim().equals("DELETE", ignoreCase = false)
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete CollTalk Account Permanently?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "This permanently deletes your Firebase Auth account, public/private profile, @username reservation, device tokens, phone discovery index, portfolio items, and uploaded files. Shared conversation history is retained per Data Retention Policy with your membership removed. Reauthentication is required.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (providers.hasEmailPassword) {
                        OutlinedTextField(
                            value = deleteReauthPassword,
                            onValueChange = { deleteReauthPassword = it },
                            label = { Text("Confirm Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("delete_reauth_password_input")
                        )
                    } else if (phoneOnlyAccount) {
                        val phoneStr = providers.phoneNumber.orEmpty()
                        if (deleteOtpSession == null) {
                            OutlinedButton(
                                enabled = !busy && phoneStr.isNotBlank(),
                                onClick = {
                                    val host = activity ?: return@OutlinedButton
                                    busy = true
                                    AuthRepository.requestPhoneOtp(
                                        activity = host,
                                        e164Phone = phoneStr,
                                        onCodeSent = { session ->
                                            busy = false
                                            deleteOtpSession = session
                                        },
                                        onAutoVerified = {
                                            busy = false
                                            statusBanner = "Phone verified for deletion."
                                        },
                                        onFailed = { msg ->
                                            busy = false
                                            errorBanner = msg
                                        }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Send Verification OTP to $phoneStr")
                            }
                        } else {
                            OutlinedTextField(
                                value = deleteOtpCode,
                                onValueChange = { deleteOtpCode = it.filter(Char::isDigit).take(6) },
                                label = { Text("Enter 6-digit SMS OTP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("delete_reauth_otp_input")
                            )
                        }
                    } else if (providers.hasGoogle) {
                        Text(
                            "Tap below to verify your Google account before permanent deletion.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textSecondary
                        )
                    }

                    OutlinedTextField(
                        value = deleteConfirmPhrase,
                        onValueChange = { deleteConfirmPhrase = it.take(12) },
                        label = { Text("Type DELETE to confirm") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("delete_confirm_phrase_input")
                    )
                }
            },
            confirmButton = {
                val canProceed = !busy && typedConfirmed && (
                    (providers.hasEmailPassword && deleteReauthPassword.isNotBlank()) ||
                        providers.hasGoogle ||
                        (phoneOnlyAccount && deleteOtpSession != null && deleteOtpCode.length == 6) ||
                        (!providers.hasEmailPassword && !providers.hasGoogle && !phoneOnlyAccount)
                    )
                Button(
                    enabled = canProceed,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        busy = true
                        scope.launch {
                            val reauthResult = when {
                                providers.hasEmailPassword && deleteReauthPassword.isNotBlank() ->
                                    AuthRepository.reauthenticateWithEmail(providers.email.orEmpty(), deleteReauthPassword)
                                providers.hasGoogle ->
                                    AuthRepository.reauthenticateWithGoogle(context, credentialManager)
                                phoneOnlyAccount && deleteOtpSession != null ->
                                    AuthRepository.reauthenticateWithPhoneCode(deleteOtpSession!!.verificationId, deleteOtpCode)
                                else -> Result.failure(IllegalStateException("Fresh reauthentication is required before deleting your account."))
                            }
                            busy = false
                            reauthResult.onSuccess {
                                showDeleteDialog = false
                                onDeleteAccount()
                            }.onFailure { err ->
                                errorBanner = err.message
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirm_reauth_delete_button")
                ) { Text("Reauthenticate & Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SecuritySectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalCollTalkColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.divider)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}

@Composable
private fun ProviderLinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    isLinked: Boolean,
    actionLabel: String,
    alwaysShowAction: Boolean = false,
    enabled: Boolean,
    testTag: String,
    onAction: () -> Unit
) {
    val ext = LocalCollTalkColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (isLinked) BrandSecondaryTeal else ext.textSecondary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.textSecondary)
        }
        if (!isLinked || alwaysShowAction) {
            OutlinedButton(
                onClick = onAction,
                enabled = enabled,
                modifier = Modifier.testTag(testTag)
            ) {
                Text(actionLabel)
            }
        } else {
            Icon(Icons.Rounded.CheckCircle, contentDescription = "Linked", tint = BrandSecondaryTeal)
        }
    }
}
