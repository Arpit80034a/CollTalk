package com.example.data.firebase

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

private const val FCM_TAG = "CollTalkFCM"

object NotificationChannels {
    const val MESSAGES = "colltalk_messages"
    const val OFFICIAL = "colltalk_official"
    const val CAREER = "colltalk_career"

    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channels = listOf(
                NotificationChannel(
                    MESSAGES,
                    "CollTalk Messages",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "Direct messages, group chats, and mentions" },
                NotificationChannel(
                    OFFICIAL,
                    "Official Campus Notices",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "Verified institutional circulars and verification updates" },
                NotificationChannel(
                    CAREER,
                    "Career & Projects",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Project applications, mentorship requests, and opportunity deadlines" }
            )
            channels.forEach { manager.createNotificationChannel(it) }
        }
    }
}

object FcmTokenManager {
    private fun tokenDocId(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(40)
    }

    suspend fun syncCurrentToken(context: Context) {
        val uid = Firebase.auth.currentUser?.uid ?: return
        try {
            val token = FirebaseMessaging.getInstance().token.await()
            saveToken(context, uid, token)
        } catch (e: Exception) {
            Log.w(FCM_TAG, "Skipping FCM token sync (Play Services or config unavailable): ${e.message}")
        }
    }

    suspend fun saveToken(context: Context, uid: String, token: String) {
        if (token.length < 10) return
        try {
            val db = FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
            val docId = tokenDocId(token)
            val now = FieldValue.serverTimestamp()
            val userRef = db.collection("users").document(uid)

            // Canonical Phase 1/2 device registration document
            userRef.collection("devices")
                .document(docId)
                .set(
                    mapOf(
                        "deviceId" to docId,
                        "fcmToken" to token,
                        "platform" to "android",
                        "appVersion" to com.example.BuildConfig.VERSION_NAME,
                        "notificationsEnabled" to true,
                        "lastSeenAt" to now,
                        "tokenUpdatedAt" to now
                    )
                )
                .await()

            // Backwards-compatible legacy token document
            userRef.collection("deviceTokens")
                .document(docId)
                .set(
                    mapOf(
                        "token" to token,
                        "platform" to "android",
                        "updatedAt" to now
                    )
                )
                .await()
        } catch (e: Exception) {
            Log.w(FCM_TAG, "Failed to persist FCM device registration: ${e.message}")
        }
    }

    suspend fun removeCurrentTokenOnLogout(context: Context) {
        val uid = Firebase.auth.currentUser?.uid ?: return
        try {
            val token = FirebaseMessaging.getInstance().token.await()
            val db = FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
            val docId = tokenDocId(token)
            val userRef = db.collection("users").document(uid)
            runCatching { userRef.collection("devices").document(docId).delete().await() }
            runCatching { userRef.collection("deviceTokens").document(docId).delete().await() }
        } catch (e: Exception) {
            Log.w(FCM_TAG, "Failed to remove FCM device registration on logout: ${e.message}")
        }
    }
}

class CollTalkMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = Firebase.auth.currentUser?.uid ?: return
        serviceScope.launch {
            FcmTokenManager.saveToken(applicationContext, uid, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        NotificationChannels.ensureCreated(applicationContext)

        val channelId = when (message.data["channel"]) {
            "official" -> NotificationChannels.OFFICIAL
            "career" -> NotificationChannels.CAREER
            else -> NotificationChannels.MESSAGES
        }

        val hidePreview = message.data["privatePreview"] == "true"
        val title = message.notification?.title ?: message.data["title"] ?: "CollTalk"
        val body = if (hidePreview) {
            "New message on CollTalk"
        } else {
            message.notification?.body ?: message.data["body"] ?: "Open CollTalk to view"
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("deep_link_type", message.data["type"] ?: "chat")
            putExtra("deep_link_id", message.data["targetId"] ?: "")
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            (System.currentTimeMillis() % 10000).toInt(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification_colltalk)
            .setColor(getColor(R.color.colltalk_primary))
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
    }
}
