package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.contacts.DeviceContactsReader
import com.example.data.firebase.PhoneNumberUtils
import com.example.data.model.PublicProfileDoc
import com.example.ui.components.CollTalkShareHelper
import com.example.ui.components.ProfileQrCard
import com.example.ui.theme.BrandSecondaryTeal
import com.example.ui.theme.LocalCollTalkColors
import com.example.ui.viewmodel.CollTalkUiState
import kotlinx.coroutines.launch

/**
 * Exact mandatory pre-permission disclosure text required before requesting READ_CONTACTS.
 */
const val CONTACTS_PERMISSION_DISCLOSURE =
    "Find people you already know who use CollTalk. You can skip this step."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsAndDiscoveryScreen(
    uiState: CollTalkUiState,
    onBack: () -> Unit,
    onStartDirectChat: (PublicProfileDoc) -> Unit,
    onLookupUsername: (String) -> Unit,
    onSearchPeople: (query: String, institution: String, skill: String, interest: String) -> Unit,
    onMatchContacts: (List<String>) -> Unit,
    onResolveProfileLink: (String) -> Unit,
    onFollowUser: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onUnfollowUser: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onSendConnectionRequest: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onAcceptConnectionRequest: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onRemoveConnection: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onBlockUser: (uid: String, displayName: String) -> Unit = { _, _ -> },
    onViewProfile: (PublicProfileDoc) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ext = LocalCollTalkColors.current

    var showContactsDisclosure by remember { mutableStateOf(false) }
    var contactsPermissionDenied by remember { mutableStateOf(false) }
    var manualCountry by remember { mutableStateOf(PhoneNumberUtils.supportedCountries.first()) }
    var manualCountryMenu by remember { mutableStateOf(false) }
    var manualPhoneInput by remember { mutableStateOf("") }

    // Username quick lookup
    var usernameQuery by remember { mutableStateOf("") }

    // Discover people filters
    var peopleQuery by remember { mutableStateOf("") }
    var institutionFilter by remember { mutableStateOf("") }
    var skillFilter by remember { mutableStateOf("") }
    var interestFilter by remember { mutableStateOf("") }
    var showAdvancedFilters by remember { mutableStateOf(false) }

    // QR / Profile Link lookup
    var qrPayloadInput by remember { mutableStateOf("") }
    var showMyQrCard by remember { mutableStateOf(false) }

    fun scanContactsAfterConsent() {
        scope.launch {
            val numbers = DeviceContactsReader.readNormalizedPhoneNumbers(context)
            onMatchContacts(numbers)
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactsPermissionDenied = false
            scanContactsAfterConsent()
        } else {
            contactsPermissionDenied = true
        }
    }

    // Zero-permission single-contact picker fallback when READ_CONTACTS is denied
    val singleContactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val e164 = DeviceContactsReader.readSinglePickedContactPhone(context, uri, manualCountry.dialCode)
                if (e164 != null) {
                    onMatchContacts(listOf(e164))
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Contacts & People Discovery", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("discovery_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // =================================================================
            // SECTION 1: CONTACTS ON COLLTALK (OPTIONAL, EXPLICIT CONSENT ONLY)
            // =================================================================
            item {
                DiscoveryCard(title = "Contacts on CollTalk", icon = Icons.Outlined.Contacts) {
                    Text(
                        text = "Optional: check which of your contacts already have an opted-in CollTalk account. Phone numbers are matched privately via server-side hashing and are never stored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val alreadyGranted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_CONTACTS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (alreadyGranted) {
                                    scanContactsAfterConsent()
                                } else {
                                    showContactsDisclosure = true
                                }
                            },
                            enabled = !uiState.isMatchingContacts,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("find_contacts_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (uiState.isMatchingContacts) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.PersonSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Find Contacts")
                            }
                        }

                        OutlinedButton(
                            onClick = { singleContactPickerLauncher.launch(null) },
                            modifier = Modifier.testTag("pick_single_contact_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Pick 1")
                        }
                    }

                    if (contactsPermissionDenied) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Contacts permission was skipped — CollTalk works fully without it.",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Use @username search, QR code sharing, single-contact picker, or manual phone lookup below.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    // Manual single-number privacy-respecting lookup (works even when READ_CONTACTS is denied)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            OutlinedButton(
                                onClick = { manualCountryMenu = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Text(manualCountry.dialCode)
                            }
                            DropdownMenu(expanded = manualCountryMenu, onDismissRequest = { manualCountryMenu = false }) {
                                PhoneNumberUtils.supportedCountries.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text("${c.name} (${c.dialCode})") },
                                        onClick = {
                                            manualCountry = c
                                            manualCountryMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = manualPhoneInput,
                            onValueChange = { manualPhoneInput = it.filter { c -> c.isDigit() || c == '+' }.take(15) },
                            label = { Text("Manual phone lookup") },
                            placeholder = { Text("9876543210") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(
                            onClick = {
                                val e164 = PhoneNumberUtils.normalizeToE164(manualCountry.dialCode, manualPhoneInput)
                                if (e164 != null) {
                                    onMatchContacts(listOf(e164))
                                }
                            },
                            enabled = PhoneNumberUtils.normalizeToE164(manualCountry.dialCode, manualPhoneInput) != null
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = "Lookup phone")
                        }
                    }

                    if (!uiState.contactMatchStatus.isNullOrBlank()) {
                        Text(
                            text = uiState.contactMatchStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }

                    uiState.contactMatches.forEach { matched ->
                        DiscoverablePersonRow(
                            profile = matched,
                            isFollowing = matched.uid in uiState.followingUids,
                            isFollowPending = matched.uid in uiState.pendingOutgoingFollowUids,
                            isConnected = matched.uid in uiState.acceptedConnectionUids,
                            isIncomingConnection = matched.uid in uiState.incomingConnectionRequestUids,
                            isOutgoingConnection = matched.uid in uiState.pendingOutgoingConnectionUids,
                            onViewProfile = { onViewProfile(matched) },
                            onMessage = { onStartDirectChat(matched) },
                            onFollowToggle = {
                                val label = matched.displayName.ifBlank { "@${matched.username}" }
                                if (matched.uid in uiState.followingUids || matched.uid in uiState.pendingOutgoingFollowUids) {
                                    onUnfollowUser(matched.uid, label)
                                } else {
                                    onFollowUser(matched.uid, label)
                                }
                            },
                            onConnectionAction = {
                                val label = matched.displayName.ifBlank { "@${matched.username}" }
                                when {
                                    matched.uid in uiState.incomingConnectionRequestUids -> onAcceptConnectionRequest(matched.uid, label)
                                    matched.uid in uiState.acceptedConnectionUids || matched.uid in uiState.pendingOutgoingConnectionUids -> onRemoveConnection(matched.uid, label)
                                    else -> onSendConnectionRequest(matched.uid, label)
                                }
                            },
                            onBlock = {
                                onBlockUser(matched.uid, matched.displayName.ifBlank { "@${matched.username}" })
                            }
                        )
                    }
                }
            }

            // =================================================================
            // SECTION 2: SEARCH BY USERNAME
            // =================================================================
            item {
                DiscoveryCard(title = "Search by username", icon = Icons.Outlined.AlternateEmail) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = usernameQuery,
                            onValueChange = { usernameQuery = it.take(44) },
                            label = { Text("Exact @username") },
                            placeholder = { Text("@alex.kumar") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("discovery_username_input")
                        )
                        Button(
                            onClick = { onLookupUsername(usernameQuery) },
                            enabled = usernameQuery.trim().removePrefix("@").length >= 3,
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("discovery_username_search_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Find")
                        }
                    }
                }
            }

            // =================================================================
            // SECTION 3: DISCOVER PEOPLE (NAME / INSTITUTION / SKILLS / INTERESTS)
            // =================================================================
            item {
                DiscoveryCard(title = "Discover people", icon = Icons.Outlined.Groups) {
                    OutlinedTextField(
                        value = peopleQuery,
                        onValueChange = { peopleQuery = it.take(64) },
                        label = { Text("Search name, @handle, or department") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discover_people_query_input")
                    )

                    TextButton(
                        onClick = { showAdvancedFilters = !showAdvancedFilters },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            imageVector = if (showAdvancedFilters) Icons.Rounded.ExpandLess else Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (showAdvancedFilters) "Hide institution / skill / interest filters" else "Filter by institution, skills & interests")
                    }

                    if (showAdvancedFilters) {
                        OutlinedTextField(
                            value = institutionFilter,
                            onValueChange = { institutionFilter = it.take(80) },
                            label = { Text("Institution") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = skillFilter,
                                onValueChange = { skillFilter = it.take(48) },
                                label = { Text("Skill") },
                                placeholder = { Text("Kotlin, AI") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = interestFilter,
                                onValueChange = { interestFilter = it.take(48) },
                                label = { Text("Interest") },
                                placeholder = { Text("Robotics") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onSearchPeople(peopleQuery, institutionFilter, skillFilter, interestFilter)
                        },
                        enabled = !uiState.isSearchingPeople,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discover_people_search_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (uiState.isSearchingPeople) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Search Discoverable People")
                        }
                    }

                    if (!uiState.peopleSearchNote.isNullOrBlank()) {
                        Text(
                            text = uiState.peopleSearchNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }
                }
            }

            if (uiState.peopleSearchResults.isNotEmpty()) {
                items(uiState.peopleSearchResults, key = { it.uid }) { person ->
                    DiscoverablePersonRow(
                        profile = person,
                        isFollowing = person.uid in uiState.followingUids,
                        isFollowPending = person.uid in uiState.pendingOutgoingFollowUids,
                        isConnected = person.uid in uiState.acceptedConnectionUids,
                        isIncomingConnection = person.uid in uiState.incomingConnectionRequestUids,
                        isOutgoingConnection = person.uid in uiState.pendingOutgoingConnectionUids,
                        onViewProfile = { onViewProfile(person) },
                        onMessage = { onStartDirectChat(person) },
                        onFollowToggle = {
                            val label = person.displayName.ifBlank { "@${person.username}" }
                            if (person.uid in uiState.followingUids || person.uid in uiState.pendingOutgoingFollowUids) {
                                onUnfollowUser(person.uid, label)
                            } else {
                                onFollowUser(person.uid, label)
                            }
                        },
                        onConnectionAction = {
                            val label = person.displayName.ifBlank { "@${person.username}" }
                            when {
                                person.uid in uiState.incomingConnectionRequestUids -> onAcceptConnectionRequest(person.uid, label)
                                person.uid in uiState.acceptedConnectionUids || person.uid in uiState.pendingOutgoingConnectionUids -> onRemoveConnection(person.uid, label)
                                else -> onSendConnectionRequest(person.uid, label)
                            }
                        },
                        onBlock = {
                            onBlockUser(person.uid, person.displayName.ifBlank { "@${person.username}" })
                        }
                    )
                }
            }

            // =================================================================
            // SECTION 4: SCAN PROFILE QR / MY QR CODE
            // =================================================================
            item {
                DiscoveryCard(title = "Scan profile QR & My QR", icon = Icons.Outlined.QrCode2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showMyQrCard = !showMyQrCard },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("toggle_my_qr_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (showMyQrCard) "Hide My QR" else "Show My QR")
                        }
                        OutlinedButton(
                            onClick = {
                                CollTalkShareHelper.shareProfile(
                                    context = context,
                                    displayName = uiState.profile.fullName,
                                    username = uiState.profile.username
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share Link")
                        }
                    }

                    if (showMyQrCard) {
                        ProfileQrCard(
                            displayName = uiState.profile.fullName,
                            username = uiState.profile.username,
                            institution = uiState.profile.institution,
                            onShareProfile = {
                                CollTalkShareHelper.shareProfile(
                                    context = context,
                                    displayName = uiState.profile.fullName,
                                    username = uiState.profile.username
                                )
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = qrPayloadInput,
                            onValueChange = { qrPayloadInput = it.take(120) },
                            label = { Text("Paste scanned QR or colltalk.app/@handle") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qr_payload_input")
                        )
                        FilledTonalButton(
                            onClick = { onResolveProfileLink(qrPayloadInput) },
                            enabled = qrPayloadInput.isNotBlank(),
                            modifier = Modifier.testTag("qr_open_button")
                        ) {
                            Text("Open")
                        }
                    }
                }
            }

            // =================================================================
            // SECTION 5: INVITE A FRIEND (EXPLICIT USER-TRIGGERED SHARE SHEET)
            // =================================================================
            item {
                DiscoveryCard(title = "Invite a friend", icon = Icons.Outlined.Send) {
                    Text(
                        text = "Share your CollTalk invite link via WhatsApp, Messages, Email, or any app you choose. CollTalk never sends invitations automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                    Button(
                        onClick = {
                            CollTalkShareHelper.shareInvite(context, uiState.profile.username)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invite_friend_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Invite a Friend via Share Sheet")
                    }
                }
            }
        }
    }

    // Mandatory pre-permission disclosure dialog before requesting READ_CONTACTS
    if (showContactsDisclosure) {
        AlertDialog(
            onDismissRequest = { showContactsDisclosure = false },
            icon = { Icon(Icons.Outlined.Contacts, contentDescription = null) },
            title = { Text("Contacts Discovery (Optional)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = CONTACTS_PERMISSION_DISCLOSURE,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "CollTalk reads only phone numbers on your device, checks them securely using server-side hashing, never stores your address book, and never sends automatic messages.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showContactsDisclosure = false
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    },
                    modifier = Modifier.testTag("contacts_disclosure_continue")
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showContactsDisclosure = false },
                    modifier = Modifier.testTag("contacts_disclosure_skip")
                ) {
                    Text("Skip")
                }
            }
        )
    }
}

@Composable
private fun DiscoveryCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun DiscoverablePersonRow(
    profile: PublicProfileDoc,
    isFollowing: Boolean = false,
    isFollowPending: Boolean = false,
    isConnected: Boolean = false,
    isIncomingConnection: Boolean = false,
    isOutgoingConnection: Boolean = false,
    onViewProfile: () -> Unit = {},
    onMessage: () -> Unit,
    onFollowToggle: () -> Unit = {},
    onConnectionAction: () -> Unit = {},
    onBlock: () -> Unit = {}
) {
    val ext = LocalCollTalkColors.current
    var showOverflow by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onViewProfile)
            .testTag("discoverable_person_${profile.uid}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, ext.divider)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = (profile.displayName.firstOrNull() ?: profile.username.firstOrNull() ?: 'C').uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = profile.displayName.ifBlank { "@${profile.username}" },
                            fontWeight = FontWeight.SemiBold
                        )
                        if (profile.approvedVerificationStatus == "Verified") {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = "Verified",
                                tint = BrandSecondaryTeal,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = "@${profile.username}" + if (profile.institution.isNotBlank()) " · ${profile.institution}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.textSecondary
                    )
                    if (profile.skills.isNotEmpty()) {
                        Text(
                            text = profile.skills.take(3).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { showOverflow = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More actions",
                            tint = ext.textSecondary
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Block user") },
                            leadingIcon = { Icon(Icons.Outlined.Block, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                onBlock()
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val followLabel = when {
                    isFollowing -> "Following"
                    isFollowPending -> "Requested"
                    else -> "Follow"
                }
                if (isFollowing || isFollowPending) {
                    OutlinedButton(
                        onClick = onFollowToggle,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("follow_button_${profile.uid}"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(followLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                } else {
                    Button(
                        onClick = onFollowToggle,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("follow_button_${profile.uid}"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(followLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }

                val connLabel = when {
                    isIncomingConnection -> "Accept"
                    isConnected -> "Connected"
                    isOutgoingConnection -> "Pending"
                    else -> "Connect"
                }
                if (isIncomingConnection) {
                    Button(
                        onClick = onConnectionAction,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("connect_button_${profile.uid}"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(connLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                } else {
                    OutlinedButton(
                        onClick = onConnectionAction,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("connect_button_${profile.uid}"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(connLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }

                FilledTonalButton(
                    onClick = onMessage,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("message_button_${profile.uid}"),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text("Message", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

