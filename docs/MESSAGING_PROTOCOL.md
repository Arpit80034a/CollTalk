# CollTalk — Real-Time Messaging Protocol Specification

**Document Version:** `1.0.0`  
**Status:** Authoritative Messaging Contract (Gate A/B)

---

## 1. Conversation Types & Deterministic Addressing

| `conversationType` | Participants & Addressing | Authorization Model |
|---|---|---|
| `direct` | Exactly 2 non-blocked users. Deterministic ID `dm_<sortedUidA>_<sortedUidB>` guarantees zero duplicate direct threads between the same pair. | Both participants hold `members/{uid}` (`membershipStatus = active`, `role = member`). Mutual block immediately denies new messages (`!blocked(uid, peerUid)`). |
| `group` | 2 to 250 members. Auto-generated UUID `grp_<uuid>`. | `owner` / `admin` / `moderator` manage membership; all `active` members may read and send messages. |
| `channel` | Broadcast / institutional announcement space (`ch_<uuid>`). | Only `owner` / `publisher` (and verified institutional publisher for institutional channels) may create messages; `subscriber` / `member` is read-only (`N9`). |
| `community` | Linked to `communities/{communityId}` (`comm_<uuid>`). | Active community members synced to `members/{uid}`; community moderators enforce rules. |

---

## 2. Message Lifecycle, Idempotency & Offline Outbox (`FR-CHAT-002`, `NFR-REL-001`, `NFR-REL-002`)

```text
[User taps Send]
      |
      v
1. Local Room Outbox (Phase 4):
   Insert OutboxMessageEntity(clientMessageId = UUID, state = QUEUED)
   UI shows "Sending" (clock icon) — NEVER "Sent" or "Delivered"!
      |
      v
2. Firestore Write (conversations/{id}/messages/{clientMessageId}):
   Using clientMessageId as document ID guarantees idempotent retries:
   network retry writes the exact same document rather than creating duplicates.
   Server stamps createdAt = FieldValue.serverTimestamp().
      |
      +---> [Write Confirmed by Server] -> UI shows "Sent" (single check ✓)
      |                                    Remove from Room Outbox.
      |
      +---> [Offline / Transient Failure] -> Remains QUEUED in Room;
                                             WorkManager retries automatically on reconnect.
                                             Permanent rule rejection -> state = FAILED (Retry/Delete UI).
```

### Message Validation Rules
- `senderUid` (and legacy `senderId`) MUST equal `request.auth.uid`.
- `messageType` MUST be in `{ text, image, video, audio, document, contact, link, poll, event, opportunity, project, system }`.
- Media messages MUST reference finalized `mediaIds[]` (`uploadStatus == ready`).
- Ordering uses `(createdAt ASC, messageId ASC)` with cursor pagination (`.limitToLast(40)` initial page, load older pages with `endBefore(firstSnapshot)`).

---

## 3. Honest Delivery & Read Receipt Architecture (`FR-CHAT-004`, `FR-CHAT-005`)

**Critical Honesty Rule:** A sender's device may NEVER write `deliveredAt` or `readAt` on behalf of a recipient. Every receipt transition requires a real write authenticated as `recipientUid == request.auth.uid`.

### 3.1 Scalable Two-Tier Receipt Model
| Conversation Size | Receipt Storage | Why |
|---|---|---|
| **Direct & Small Groups (`<= 25` active members)** | Per-message `conversations/{id}/messages/{msgId}/receipts/{recipientUid}` (`recipientUid`, `deliveredAt`, `readAt`, `updatedAt`) + `members/{uid}` cursors | Gives exact per-message ✓✓ (Delivered) and indigo ✓✓ (Read) ticks with bounded fan-in. |
| **Large Groups & Channels (`> 25` members)** | Member cursors ONLY on `conversations/{id}/members/{uid}` (`lastDeliveredCursor`, `lastReadCursor`) | Prevents N×M write amplification on broadcast threads. |

### 3.2 State Transitions & Visual Indicators
1. **Queued / Sending** (Clock icon): Exists only in local outbox; server has not acknowledged write.
2. **Sent** (Single gray check `✓`): Server committed `messages/{msgId}` with `createdAt`.
3. **Delivered** (Double gray check `✓✓`): Recipient's app or FCM handler received the message and wrote `deliveredAt` / advanced `lastDeliveredCursor`.
4. **Read** (Double indigo `#4F46E5` / `#818CF8` check `✓✓`): Recipient opened the conversation with the message visible AND recipient's `users/{uid}/settings/privacy.readReceipts == true`, writing `readAt` / advancing `lastReadCursor`. If either participant disables read receipts, mutual read ticks are withheld while unread counts still reset privately.

---

## 4. User Chat List Index & Atomic Member Removal (`FR-CHAT-006`, `FR-CHAT-007`)

- Each active member has an owner-readable index entry at `users/{uid}/conversationIndex/{conversationId}` storing `conversationType`, `lastMessagePreview`, `lastMessageAt`, `unreadCount`, `pinned`, `archived`, `muted`, `folderIds`, `membershipStatus`.
- **Atomic Removal Invariant (`R3`, `N8`):** Removing a member MUST atomically update `conversations/{id}/members/{targetUid}` (`membershipStatus = removed`, `removedAt = now`) AND remove `targetUid` from `conversations/{id}.memberIds`, enforced by `getAfter()` in `firestore.rules`. Cloud Functions immediately update `users/{targetUid}/conversationIndex/{id}` (`membershipStatus = removed`, stops preview updates) and sync `(default)` DB via `mirrorConversationMemberAuth` so Storage attachment access is revoked instantaneously.

---

## 5. Typing Indicators & Reactions

- **Typing Indicators:** Written only by active member `uid` to `conversations/{id}/receipts/{uid}` (`typing: true`, `updatedAt: serverTimestamp`). UI auto-expires any remote typing badge older than 8 seconds so stale indicators never stick after app crashes.
- **Reactions (`M-09`):** Migrated from inline message map to `conversations/{id}/messages/{msgId}/reactions/{uid}` (`uid`, `emoji`, `createdAt`, `updatedAt`). Active members may write/delete ONLY their own `{uid}` reaction document.

---

## 6. Push Notification Delivery Reliability (`onNewMessageNotify`)

Already implemented & tested (`functions.test.js` F14, R7, R8) in `functions/handlers.js`:
1. Triggered on `conversations/{id}/messages/{msgId}` creation.
2. Uses a recoverable state machine in `_systemEvents/msg_notify_{convId}_{msgId}`:
   - `pending` → `processing` (with 60s `leaseExpiresAtMs`) → `completed` | `retryable_failed` | `permanent_failed`.
   - Re-throws transient FCM/network errors for Cloud Functions retry (at-least-once semantics) while preventing duplicate bursts and concurrent overlapping executions.
3. Filters recipients: active members only, excludes sender, excludes muted threads, excludes mutually blocked peers, honors `hideMessagePreview` (replaces message body with `"New message"`), chunks FCM multicast in batches of 500, prunes invalid/unregistered tokens, and writes a persistent inbox entry to `users/{recipientUid}/notifications/{id}` (Phase 4 extension).
