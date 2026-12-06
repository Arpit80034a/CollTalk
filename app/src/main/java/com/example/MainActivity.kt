package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.firebase.NotificationChannels
import com.example.data.firebase.PhoneNumberUtils
import com.example.data.firebase.ReliabilityMonitor
import com.example.data.firebase.configureAppCheck
import com.example.ui.CollTalkRoot

class MainActivity : ComponentActivity() {
    private var pendingDeepLinkHandle by mutableStateOf<String?>(null)
    private var pendingChatDeepLinkId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ReliabilityMonitor.install(applicationContext)
        configureAppCheck(this, intent)
        NotificationChannels.ensureCreated(this)
        handleIncomingIntent(intent)
        setContent {
            CollTalkRoot(
                pendingProfileDeepLinkHandle = pendingDeepLinkHandle,
                onDeepLinkConsumed = { pendingDeepLinkHandle = null },
                pendingChatDeepLinkId = pendingChatDeepLinkId,
                onChatDeepLinkConsumed = { pendingChatDeepLinkId = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val deepLinkType = intent?.getStringExtra("deep_link_type")
        val deepLinkId = intent?.getStringExtra("deep_link_id")
        if (deepLinkType == "chat" && !deepLinkId.isNullOrBlank()) {
            pendingChatDeepLinkId = deepLinkId
        }

        val dataString = intent?.dataString ?: return
        val handle = PhoneNumberUtils.parseCollTalkProfileHandle(dataString)
        if (!handle.isNullOrBlank()) {
            pendingDeepLinkHandle = handle
        }
    }
}
