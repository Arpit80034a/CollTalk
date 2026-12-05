package com.example.data.model

import kotlin.math.max

/**
 * Honest, monotonic message lifecycle state machine for CollTalk Phase 3.
 *
 * Guarantees:
 * - Outgoing messages start as [QUEUED] or [SENDING] while pending local outbox upload/write.
 * - Server write acknowledgement advances a message ONLY to [SENT] — never to [DELIVERED] or [READ].
 * - [DELIVERED] requires a genuine cursor acknowledgement from at least one OTHER participant.
 * - [READ] requires a genuine cursor acknowledgement from at least one OTHER participant whose
 *   read receipts are enabled.
 * - State progression is strictly monotonic ([SENT] -> [DELIVERED] -> [READ]) and never moves
 *   backwards once achieved.
 */
enum class MessageDeliveryState(val rank: Int) {
    FAILED(-1),
    QUEUED(0),
    SENDING(1),
    SENT(2),
    DELIVERED(3),
    READ(4)
}

/**
 * Pure Kotlin snapshot of a participant receipt used by both production UI and JVM unit tests
 * without requiring Firebase Android runtime initialization.
 */
data class ReceiptCursorSnapshot(
    val uid: String,
    val lastDeliveredMessageId: String = "",
    val lastDeliveredAtMs: Long = 0L,
    val lastReadMessageId: String = "",
    val lastReadAtMs: Long = 0L,
    val typing: Boolean = false,
    val typingUpdatedAtMs: Long = 0L
)

object MessageDeliveryStateMachine {

    const val DEFAULT_TYPING_STALE_WINDOW_MS = 6_000L

    /**
     * Strictly monotonic promotion between two delivery states.
     * - [FAILED] can transition to [QUEUED] / [SENDING] on explicit retry, or any server-confirmed state.
     * - Server-confirmed states ([SENT], [DELIVERED], [READ]) never regress to lower ranks.
     */
    fun promoteState(
        current: MessageDeliveryState,
        candidate: MessageDeliveryState
    ): MessageDeliveryState {
        if (current == MessageDeliveryState.FAILED) {
            return candidate
        }
        if (candidate == MessageDeliveryState.FAILED && current.rank < MessageDeliveryState.SENT.rank) {
            return MessageDeliveryState.FAILED
        }
        return if (candidate.rank >= current.rank) candidate else current
    }

    /**
     * Computes the honest delivery state for an outgoing message authored by [senderUid].
     *
     * Rules:
     * 1. If the message is still local-only (not yet acknowledged by Firestore with a server
     *    timestamp), returns [outboxState] clamped to {QUEUED, SENDING, FAILED}.
     * 2. Once server-acknowledged, baseline state is [MessageDeliveryState.SENT].
     * 3. Only receipts authored by another participant (`receipt.uid != senderUid`) may advance
     *    the state to [MessageDeliveryState.DELIVERED] or [MessageDeliveryState.READ].
     * 4. If [previousState] is provided (for example from local Room cache), the resolved state
     *    never moves backwards.
     */
    fun resolveOutgoingState(
        messageId: String,
        senderUid: String,
        isServerConfirmed: Boolean,
        messageCreatedAtMs: Long,
        outboxState: MessageDeliveryState = MessageDeliveryState.SENT,
        receipts: List<ReceiptCursorSnapshot> = emptyList(),
        previousState: MessageDeliveryState? = null
    ): MessageDeliveryState {
        if (!isServerConfirmed) {
            val localState = when (outboxState) {
                MessageDeliveryState.QUEUED,
                MessageDeliveryState.SENDING,
                MessageDeliveryState.FAILED -> outboxState
                else -> MessageDeliveryState.SENDING
            }
            return if (previousState != null && previousState.rank >= MessageDeliveryState.SENT.rank) {
                previousState
            } else {
                localState
            }
        }

        var resolved = MessageDeliveryState.SENT
        val peerReceipts = receipts.filter { it.uid.isNotBlank() && it.uid != senderUid }

        val deliveredByPeer = peerReceipts.any { receipt ->
            (messageId.isNotBlank() && receipt.lastDeliveredMessageId == messageId) ||
                (messageCreatedAtMs > 0L && receipt.lastDeliveredAtMs >= messageCreatedAtMs) ||
                (messageId.isNotBlank() && receipt.lastReadMessageId == messageId) ||
                (messageCreatedAtMs > 0L && receipt.lastReadAtMs >= messageCreatedAtMs)
        }
        if (deliveredByPeer) {
            resolved = MessageDeliveryState.DELIVERED
        }

        val readByPeer = peerReceipts.any { receipt ->
            (messageId.isNotBlank() && receipt.lastReadMessageId == messageId) ||
                (messageCreatedAtMs > 0L && receipt.lastReadAtMs >= messageCreatedAtMs)
        }
        if (readByPeer) {
            resolved = MessageDeliveryState.READ
        }

        return if (previousState != null) {
            promoteState(previousState, resolved)
        } else {
            resolved
        }
    }

    /**
     * Computes whether a new delivered or read cursor should be written so cursors only move forward.
     */
    fun shouldAdvanceCursor(
        existingCursorAtMs: Long,
        existingMessageId: String,
        candidateAtMs: Long,
        candidateMessageId: String
    ): Boolean {
        if (candidateMessageId.isBlank()) return false
        if (candidateAtMs > existingCursorAtMs) return true
        return candidateAtMs == existingCursorAtMs && existingMessageId.isBlank()
    }

    /**
     * Returns true only when [receipt] belongs to another user, `typing == true`, and its
     * timestamp is within [staleWindowMs] of [nowMs] (prevents stuck typing indicators).
     */
    fun isTypingFresh(
        receipt: ReceiptCursorSnapshot,
        currentUid: String,
        nowMs: Long,
        staleWindowMs: Long = DEFAULT_TYPING_STALE_WINDOW_MS
    ): Boolean {
        if (!receipt.typing) return false
        if (receipt.uid.isBlank() || receipt.uid == currentUid) return false
        if (receipt.typingUpdatedAtMs <= 0L) return false
        val age = nowMs - receipt.typingUpdatedAtMs
        return age in -2_000L..staleWindowMs
    }

    /**
     * Formats privacy-aware peer presence for the conversation header.
     * Returns an empty string when presence is hidden by privacy settings.
     */
    fun formatPresenceLabel(
        online: Boolean,
        visible: Boolean,
        lastSeenAtMs: Long,
        nowMs: Long,
        onlineStaleWindowMs: Long = 120_000L
    ): String {
        if (!visible) return ""
        if (online && lastSeenAtMs > 0L && (nowMs - lastSeenAtMs) <= onlineStaleWindowMs) {
            return "Online"
        }
        if (lastSeenAtMs <= 0L) return ""
        val diffMs = max(0L, nowMs - lastSeenAtMs)
        val minutes = diffMs / 60_000L
        return when {
            minutes < 1L -> "Last seen just now"
            minutes < 60L -> "Last seen ${minutes}m ago"
            minutes < 1_440L -> "Last seen ${minutes / 60L}h ago"
            else -> "Last seen ${minutes / 1_440L}d ago"
        }
    }
}
