package com.example

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.FeatureFlags
import com.example.data.firebase.PhoneNumberUtils
import com.example.data.firebase.ReliabilityMonitor
import com.example.data.local.CachedConversationEntity
import com.example.data.local.CachedMessageEntity
import com.example.data.local.MessagingLocalDb
import com.example.data.local.OutgoingMessageEntity
import com.example.data.local.PostDraftEntity
import com.example.data.model.CampusDomainEngine
import com.example.data.model.ConversationIdFactory
import com.example.data.model.MessageDeliveryState
import com.example.data.model.MessageDeliveryStateMachine
import com.example.data.model.ReceiptCursorSnapshot
import com.example.ui.components.CollTalkEmptyState
import com.example.ui.components.CollTalkErrorRetryBanner
import com.example.ui.theme.CollTalkTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.ThemePreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CollTalk Phase 9 — Android Robolectric Integration & Critical User Journey (CUJ) Suite.
 *
 * Verifies Room local outbox & account-switch isolation, DataStore theme persistence,
 * production feature-flag enforcement, cross-module domain integration, and Jetpack Compose
 * component rendering under Robolectric (SDK 36).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase9IntegrationAndCujTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var localDb: MessagingLocalDb

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        localDb = Room.inMemoryDatabaseBuilder(context, MessagingLocalDb::class.java)
            .allowMainThreadQueries()
            .build()
        ReliabilityMonitor.resetForTest()
    }

    @After
    fun tearDown() {
        localDb.close()
    }

    @Test
    fun cuj01_roomOutboxCacheDraftsAndAccountSwitchPurgeIsolateUsers() = runBlocking {
        val dao = localDb.messagingDao()
        val draftDao = localDb.postDraftDao()

        val convId = ConversationIdFactory.directId("uid_alice", "uid_bob")
        // 1. Offline outbox queueing + reconnect transition for Alice
        dao.upsertOutbox(
            OutgoingMessageEntity(
                clientMessageId = "client_msg_001",
                ownerUid = "uid_alice",
                conversationId = convId,
                text = "Queued offline before Wi-Fi reconnect",
                status = "QUEUED",
                createdAtMs = 1000L
            )
        )
        assertEquals(1, dao.getQueuedOutbox("uid_alice").size)
        assertEquals(0, dao.getQueuedOutbox("uid_bob").size)

        dao.updateOutboxStatus(
            ownerUid = "uid_alice",
            clientMessageId = "client_msg_001",
            status = "SENDING",
            errorMessage = "",
            retryCount = 1,
            updatedAtMs = 1500L
        )
        assertEquals("SENDING", dao.getOutboxItem("uid_alice", "client_msg_001")?.status)

        // 2. Cached messages, conversations, markDeletedForSelf, and Content Creator draft
        dao.upsertCachedConversations(
            listOf(
                CachedConversationEntity(
                    cacheKey = "uid_alice:$convId",
                    ownerUid = "uid_alice",
                    conversationId = convId,
                    type = "direct",
                    title = "Bob Nair",
                    avatarUrl = "",
                    lastMessagePreview = "Queued offline before Wi-Fi reconnect",
                    lastMessageSenderId = "uid_alice",
                    lastMessageAtMs = 1500L,
                    memberCount = 2,
                    pinnedMessageText = ""
                )
            )
        )
        dao.upsertCachedMessages(
            listOf(
                CachedMessageEntity(
                    cacheKey = "uid_alice:$convId:m1",
                    ownerUid = "uid_alice",
                    messageId = "m1",
                    conversationId = convId,
                    senderId = "uid_alice",
                    senderName = "Alice",
                    text = "Hello Bob",
                    messageType = "text",
                    clientMessageId = "client_msg_001",
                    replyToMessageId = "",
                    replyToPreview = "",
                    attachmentStoragePath = "",
                    attachmentUrl = "",
                    attachmentTitle = "",
                    attachmentSubtitle = "",
                    attachmentRefId = "",
                    attachmentMimeType = "",
                    attachmentDurationMs = 0L,
                    deleted = false,
                    editedAtMs = 0L,
                    createdAtMs = 1500L,
                    reactionsEncoded = "",
                    deliveryState = "SENT"
                )
            )
        )
        draftDao.upsertDraft(
            PostDraftEntity(
                draftId = "draft_1",
                ownerUid = "uid_alice",
                caption = "Offline rover showcase draft"
            )
        )
        assertEquals(1, dao.observeCachedMessages("uid_alice", convId).first().size)
        assertEquals(1, draftDao.observeDrafts("uid_alice").first().size)

        dao.markDeletedForSelf("uid_alice", convId, "m1")
        assertEquals(0, dao.observeCachedMessages("uid_alice", convId).first().size)

        // 3. Account switch to Bob immediately purges Alice's local outbox, cache & drafts
        localDb.purgeOtherAccounts("uid_bob")
        assertNull(dao.getOutboxItem("uid_alice", "client_msg_001"))
        assertEquals(0, dao.observeCachedConversations("uid_alice").first().size)
        assertEquals(0, draftDao.observeDrafts("uid_alice").first().size)

        // 4. Logout full purge clears everything
        dao.upsertOutbox(OutgoingMessageEntity(clientMessageId = "bob_m1", ownerUid = "uid_bob", conversationId = convId, text = "Hi"))
        localDb.purgeAllUserData()
        assertEquals(0, dao.observeAllOutbox("uid_bob").first().size)
    }

    @Test
    fun cuj02_themePreferencesPersistAcrossSystemLightAndDarkModes() = runBlocking {
        ThemePreferences.setThemeMode(context, ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, ThemePreferences.observeThemeMode(context).first())

        ThemePreferences.setThemeMode(context, ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, ThemePreferences.observeThemeMode(context).first())

        ThemePreferences.setThemeMode(context, ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, ThemePreferences.observeThemeMode(context).first())
    }

    @Test
    fun cuj03_productionFeatureFlagsAndAppMetadataEnforceReleaseGates() {
        assertEquals("CollTalk", context.getString(R.string.app_name))
        assertFalse("Demo data fallback must stay off", FeatureFlags.includeDemoDataFallback)
        assertFalse("School Bridge must remain locked off for 18+ release", FeatureFlags.schoolBridgeEnabled)
        assertFalse("WebRTC calling must remain disabled until implemented", FeatureFlags.webrtcCallsEnabled)
        assertFalse("Large-scale video distribution must remain disabled", FeatureFlags.largeScaleVideoDistributionEnabled)
        assertFalse("School Bridge policy must forbid interactive access", CampusDomainEngine.schoolBridgePolicyState().isInteractiveAllowed)
    }

    @Test
    fun cuj04_crossModuleDomainIntegrationReceiptsPhoneAndReliability() {
        // Canonical symmetric direct conversation ID
        val id1 = ConversationIdFactory.directId("uid_zoe", "uid_aarav")
        val id2 = ConversationIdFactory.directId("uid_aarav", "uid_zoe")
        assertEquals(id1, id2)

        // Honest monotonic receipt progression (never allows downgrade)
        val sent = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_1",
            senderUid = "uid_alice",
            isServerConfirmed = true,
            messageCreatedAtMs = 1000L,
            receipts = emptyList()
        )
        assertEquals(MessageDeliveryState.SENT, sent)

        val delivered = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_1",
            senderUid = "uid_alice",
            isServerConfirmed = true,
            messageCreatedAtMs = 1000L,
            receipts = listOf(
                ReceiptCursorSnapshot(
                    uid = "uid_bob",
                    lastDeliveredMessageId = "msg_1",
                    lastDeliveredAtMs = 1200L
                )
            )
        )
        assertEquals(MessageDeliveryState.DELIVERED, delivered)

        val read = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_1",
            senderUid = "uid_alice",
            isServerConfirmed = true,
            messageCreatedAtMs = 1000L,
            receipts = listOf(
                ReceiptCursorSnapshot(
                    uid = "uid_bob",
                    lastDeliveredMessageId = "msg_1",
                    lastDeliveredAtMs = 1200L,
                    lastReadMessageId = "msg_1",
                    lastReadAtMs = 1500L
                )
            )
        )
        assertEquals(MessageDeliveryState.READ, read)

        // Sender's own receipt can never advance to DELIVERED/READ
        val selfAttempt = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_1",
            senderUid = "uid_alice",
            isServerConfirmed = true,
            messageCreatedAtMs = 1000L,
            receipts = listOf(
                ReceiptCursorSnapshot(
                    uid = "uid_alice",
                    lastDeliveredMessageId = "msg_1",
                    lastDeliveredAtMs = 1200L,
                    lastReadMessageId = "msg_1",
                    lastReadAtMs = 1500L
                )
            )
        )
        assertEquals(MessageDeliveryState.SENT, selfAttempt)

        // E.164 normalization
        assertEquals("+919876543210", PhoneNumberUtils.normalizeToE164("+91", "98765 43210"))
        assertTrue(PhoneNumberUtils.isValidE164("+919876543210"))

        // Privacy-safe reliability monitor install + event tracking
        ReliabilityMonitor.install(context)
        ReliabilityMonitor.recordEvent(
            category = ReliabilityMonitor.EventCategory.MESSAGE_SEND_FAILURE,
            code = "OFFLINE_QUEUED",
            path = "conversations/dm_alice_bob/messages/m_99"
        )
        assertEquals(1, ReliabilityMonitor.snapshot.value.failedMessageSends)
    }

    @Test
    fun cuj05_composeEmptyStateAndErrorRetryBannerRenderAndRespondInDarkTheme() {
        var actionClicks = 0
        var retryClicks = 0

        composeTestRule.setContent {
            CollTalkTheme(themeMode = ThemeMode.DARK) {
                androidx.compose.foundation.layout.Column {
                    CollTalkEmptyState(
                        icon = Icons.Outlined.Forum,
                        title = "Start a conversation",
                        subtitle = "Find verified peers on CollTalk.",
                        actionLabel = "Find People",
                        onAction = { actionClicks++ },
                        testTag = "phase9_empty_state"
                    )
                    CollTalkErrorRetryBanner(
                        message = "Network unavailable. Queued messages will sync on reconnect.",
                        retryable = true,
                        onRetry = { retryClicks++ },
                        onDismiss = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("phase9_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithText("Start a conversation").assertIsDisplayed()
        composeTestRule.onNodeWithText("Find People").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, actionClicks)

        composeTestRule.onNodeWithTag("error_retry_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("Retry").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, retryClicks)
    }
}
