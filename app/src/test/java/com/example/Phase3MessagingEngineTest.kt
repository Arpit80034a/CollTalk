package com.example

import com.example.data.FeatureFlags
import com.example.data.model.CollTalkTaxonomy
import com.example.data.model.ConversationIdFactory
import com.example.data.model.MessageDeliveryState
import com.example.data.model.MessageDeliveryStateMachine
import com.example.data.model.ReceiptCursorSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CollTalk Phase 3 — Complete Real-Time Communication Engine JVM unit tests.
 *
 * Verifies:
 * - Honest, strictly monotonic message delivery state machine (never simulates delivery/read)
 * - Sender's own receipt can never advance their own message to DELIVERED or READ
 * - Forward-only receipt cursor advancement
 * - Stale typing indicator expiry window
 * - Privacy-aware presence formatting
 * - Canonical symmetric direct conversation IDs
 * - Real-time folder taxonomy & disabled WebRTC fake-call guard
 */
class Phase3MessagingEngineTest {

    @Test
    fun `unconfirmed local outbox states remain QUEUED, SENDING, or FAILED`() {
        val queued = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_local_1",
            senderUid = "uid_sender",
            isServerConfirmed = false,
            messageCreatedAtMs = 1_700_000_000_000L,
            outboxState = MessageDeliveryState.QUEUED
        )
        val sending = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_local_2",
            senderUid = "uid_sender",
            isServerConfirmed = false,
            messageCreatedAtMs = 1_700_000_000_000L,
            outboxState = MessageDeliveryState.SENDING
        )
        val failed = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_local_3",
            senderUid = "uid_sender",
            isServerConfirmed = false,
            messageCreatedAtMs = 1_700_000_000_000L,
            outboxState = MessageDeliveryState.FAILED
        )

        assertEquals(MessageDeliveryState.QUEUED, queued)
        assertEquals(MessageDeliveryState.SENDING, sending)
        assertEquals(MessageDeliveryState.FAILED, failed)
    }

    @Test
    fun `server confirmation advances outgoing message ONLY to SENT and never to DELIVERED or READ`() {
        val resolved = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_100",
            senderUid = "uid_sender",
            isServerConfirmed = true,
            messageCreatedAtMs = 1_700_000_000_000L,
            receipts = emptyList()
        )
        assertEquals(MessageDeliveryState.SENT, resolved)
    }

    @Test
    fun `sender own receipt never advances own message to DELIVERED or READ`() {
        val selfReceipt = ReceiptCursorSnapshot(
            uid = "uid_sender",
            lastDeliveredMessageId = "msg_200",
            lastDeliveredAtMs = 1_700_000_010_000L,
            lastReadMessageId = "msg_200",
            lastReadAtMs = 1_700_000_020_000L
        )
        val resolved = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_200",
            senderUid = "uid_sender",
            isServerConfirmed = true,
            messageCreatedAtMs = 1_700_000_000_000L,
            receipts = listOf(selfReceipt)
        )
        assertEquals(MessageDeliveryState.SENT, resolved)
    }

    @Test
    fun `peer delivered cursor advances to DELIVERED and peer read cursor advances to READ`() {
        val peerDeliveredOnly = ReceiptCursorSnapshot(
            uid = "uid_peer",
            lastDeliveredMessageId = "msg_300",
            lastDeliveredAtMs = 1_700_000_005_000L,
            lastReadMessageId = "",
            lastReadAtMs = 0L
        )
        val deliveredState = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_300",
            senderUid = "uid_sender",
            isServerConfirmed = true,
            messageCreatedAtMs = 1_700_000_000_000L,
            receipts = listOf(peerDeliveredOnly)
        )
        assertEquals(MessageDeliveryState.DELIVERED, deliveredState)

        val peerRead = peerDeliveredOnly.copy(
            lastReadMessageId = "msg_300",
            lastReadAtMs = 1_700_000_010_000L
        )
        val readState = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_300",
            senderUid = "uid_sender",
            isServerConfirmed = true,
            messageCreatedAtMs = 1_700_000_000_000L,
            receipts = listOf(peerRead),
            previousState = deliveredState
        )
        assertEquals(MessageDeliveryState.READ, readState)
    }

    @Test
    fun `state progression is strictly monotonic and never moves backwards`() {
        assertEquals(
            MessageDeliveryState.READ,
            MessageDeliveryStateMachine.promoteState(MessageDeliveryState.READ, MessageDeliveryState.DELIVERED)
        )
        assertEquals(
            MessageDeliveryState.DELIVERED,
            MessageDeliveryStateMachine.promoteState(MessageDeliveryState.DELIVERED, MessageDeliveryState.SENT)
        )
        assertEquals(
            MessageDeliveryState.SENT,
            MessageDeliveryStateMachine.promoteState(MessageDeliveryState.SENT, MessageDeliveryState.FAILED)
        )
        assertEquals(
            MessageDeliveryState.QUEUED,
            MessageDeliveryStateMachine.promoteState(MessageDeliveryState.FAILED, MessageDeliveryState.QUEUED)
        )

        val resolvedNeverRegresses = MessageDeliveryStateMachine.resolveOutgoingState(
            messageId = "msg_400",
            senderUid = "uid_sender",
            isServerConfirmed = true,
            messageCreatedAtMs = 1_700_000_000_000L,
            receipts = emptyList(),
            previousState = MessageDeliveryState.READ
        )
        assertEquals(MessageDeliveryState.READ, resolvedNeverRegresses)
    }

    @Test
    fun `cursor advancement rejects backward timestamps and blank message IDs`() {
        assertTrue(
            MessageDeliveryStateMachine.shouldAdvanceCursor(
                existingCursorAtMs = 1_000L,
                existingMessageId = "msg_1",
                candidateAtMs = 2_000L,
                candidateMessageId = "msg_2"
            )
        )
        assertFalse(
            MessageDeliveryStateMachine.shouldAdvanceCursor(
                existingCursorAtMs = 2_000L,
                existingMessageId = "msg_2",
                candidateAtMs = 1_000L,
                candidateMessageId = "msg_1"
            )
        )
        assertFalse(
            MessageDeliveryStateMachine.shouldAdvanceCursor(
                existingCursorAtMs = 1_000L,
                existingMessageId = "",
                candidateAtMs = 2_000L,
                candidateMessageId = ""
            )
        )
    }

    @Test
    fun `typing indicator expires automatically outside freshness window and ignores self`() {
        val now = 1_700_000_010_000L
        val freshPeer = ReceiptCursorSnapshot(
            uid = "uid_peer",
            typing = true,
            typingUpdatedAtMs = now - 2_000L
        )
        val stalePeer = ReceiptCursorSnapshot(
            uid = "uid_peer",
            typing = true,
            typingUpdatedAtMs = now - 9_000L
        )
        val selfTyping = ReceiptCursorSnapshot(
            uid = "uid_me",
            typing = true,
            typingUpdatedAtMs = now - 500L
        )

        assertTrue(MessageDeliveryStateMachine.isTypingFresh(freshPeer, "uid_me", now))
        assertFalse(MessageDeliveryStateMachine.isTypingFresh(stalePeer, "uid_me", now))
        assertFalse(MessageDeliveryStateMachine.isTypingFresh(selfTyping, "uid_me", now))
    }

    @Test
    fun `presence label respects hidden privacy setting and formats online or relative last seen`() {
        val now = 1_700_000_300_000L
        assertEquals(
            "",
            MessageDeliveryStateMachine.formatPresenceLabel(
                online = true,
                visible = false,
                lastSeenAtMs = now - 1_000L,
                nowMs = now
            )
        )
        assertEquals(
            "Online",
            MessageDeliveryStateMachine.formatPresenceLabel(
                online = true,
                visible = true,
                lastSeenAtMs = now - 15_000L,
                nowMs = now
            )
        )
        assertEquals(
            "Last seen 5m ago",
            MessageDeliveryStateMachine.formatPresenceLabel(
                online = false,
                visible = true,
                lastSeenAtMs = now - 300_000L,
                nowMs = now
            )
        )
    }

    @Test
    fun `canonical direct conversation IDs, folder taxonomy, and disabled fake call flag are enforced`() {
        val idAB = ConversationIdFactory.directId("uid_alpha", "uid_beta")
        val idBA = ConversationIdFactory.directId("uid_beta", "uid_alpha")
        assertEquals("dm_uid_alpha_uid_beta", idAB)
        assertEquals(idAB, idBA)

        val expectedFolders = listOf("All", "Unread", "Personal", "Groups", "Campus", "Communities", "Channels")
        assertTrue(CollTalkTaxonomy.defaultFolders.containsAll(expectedFolders))

        assertFalse("Fake WebRTC call UI must remain disabled", FeatureFlags.webrtcCallsEnabled)
        assertFalse("Demo data fallback must remain disabled", FeatureFlags.includeDemoDataFallback)
    }
}
