package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.FeatureFlags
import com.example.data.firebase.ReliabilityMonitor
import com.example.data.firebase.appCheckBuildMode
import com.example.data.model.BackendHealthSnapshot
import com.example.ui.components.BackendStatusPill
import com.example.ui.components.ThinHairlineDivider
import com.example.ui.theme.LocalCollTalkColors
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Restricted Development Diagnostics screen (DEBUG builds only).
 * Displays non-sensitive Firebase runtime binding metadata and runs a live owner-scoped
 * Firestore health check. Never exposes API keys, auth tokens, or App Check secrets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevelopmentDiagnosticsScreen(
    health: BackendHealthSnapshot?,
    isChecking: Boolean,
    onRunHealthCheck: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalCollTalkColors.current
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        if (health == null && !isChecking) {
            onRunHealthCheck()
        }
    }

    val runtimeInfo = remember(context) {
        val options = runCatching { FirebaseApp.getInstance().options }.getOrNull()
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        val providers = user?.providerData
            ?.mapNotNull { it.providerId.takeIf { id -> id != "firebase" } }
            ?.distinct()
            ?.joinToString(", ")
            ?.ifBlank { "firebase" }
            ?: "Not signed in"

        listOf(
            "Environment" to if (BuildConfig.DEBUG) "Staging / Debug (Cloud Firebase)" else "Production",
            "Firebase Project ID" to (options?.projectId ?: "Unavailable"),
            "Android Application ID" to BuildConfig.APPLICATION_ID,
            "Build Version" to "${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
            "Active Auth Providers" to providers,
            "Firestore Database ID" to context.getString(R.string.firestore_database_id),
            "Storage Bucket" to (options?.storageBucket ?: "Unavailable"),
            "Cloud Functions Region" to "us-central1",
            "App Check Mode" to "${appCheckBuildMode()} (release excludes debug provider)",
            "School Bridge 18+ Lock" to if (FeatureFlags.schoolBridgeEnabled) "ENABLED" else "LOCKED OFF (18+ Adults Only)",
            "Demo Data Fallback" to if (FeatureFlags.includeDemoDataFallback) "ENABLED" else "DISABLED (Production-clean)"
        )
    }
    val telemetry by ReliabilityMonitor.snapshot.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                TopAppBar(
                    title = { Text("Development Diagnostics", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("diagnostics_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
                ThinHairlineDivider()
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ext.primarySoft,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BugReport,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Debug-only runtime inspection. Hidden automatically in release builds. No API keys, tokens, or secrets are displayed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Live Firestore Health Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("diagnostics_health_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Live Backend Verification", style = MaterialTheme.typography.titleSmall)
                        BackendStatusPill(
                            label = when {
                                isChecking -> "Checking..."
                                health?.firestoreReachable == true -> "Connected"
                                health != null -> "Check Failed"
                                else -> "Pending"
                            },
                            connected = health?.firestoreReachable == true
                        )
                    }

                    if (health != null) {
                        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(health.checkedAtMillis))
                        DiagnosticKVRow("Status", health.statusDetail)
                        DiagnosticKVRow("users/{uid} Profile", if (health.userProfileExists) "Present" else "Missing")
                        DiagnosticKVRow("publicProfiles/{uid}", if (health.publicProfileExists) "Present" else "Missing")
                        DiagnosticKVRow("users/{uid}/settings/*", if (health.settingsInitialized) "Initialized" else "Missing")
                        DiagnosticKVRow("Last Checked", timeStr)
                    } else if (!isChecking) {
                        Text(
                            text = "Tap below to verify live Cloud Firestore connectivity.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.textSecondary
                        )
                    }

                    Button(
                        onClick = onRunHealthCheck,
                        enabled = !isChecking,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("diagnostics_run_check_button")
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Verifying Firestore...")
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Test Firestore Connection")
                        }
                    }
                }
            }

            // Runtime Configuration Metadata Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Runtime Firebase Configuration", style = MaterialTheme.typography.titleSmall)
                    ThinHairlineDivider()
                    runtimeInfo.forEachIndexed { idx, (label, value) ->
                        DiagnosticKVRow(label, value)
                        if (idx < runtimeInfo.lastIndex) {
                            ThinHairlineDivider()
                        }
                    }
                }
            }

            // Privacy-Safe Reliability Telemetry Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.8.dp, ext.divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Client Reliability Counters (No PII / No Message Text)", style = MaterialTheme.typography.titleSmall)
                    ThinHairlineDivider()
                    DiagnosticKVRow("Recorded Crashes", "${telemetry.crashCount}" + if (telemetry.lastCrashClass.isNotBlank()) " (last: ${telemetry.lastCrashClass})" else "")
                    DiagnosticKVRow("Failed Message Sends", telemetry.failedMessageSends.toString())
                    DiagnosticKVRow("Failed Media Uploads", telemetry.failedMediaUploads.toString())
                    DiagnosticKVRow("Push Delivery Failures", telemetry.pushDeliveryFailures.toString())
                    DiagnosticKVRow("Firestore Permission Denied", telemetry.permissionDeniedEvents.toString())
                    DiagnosticKVRow("ANR / UI Stall Warnings", telemetry.anrWarnings.toString())
                }
            }
        }
    }
}

@Composable
private fun DiagnosticKVRow(label: String, value: String) {
    val ext = LocalCollTalkColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ext.textSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
