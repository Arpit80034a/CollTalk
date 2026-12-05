# CollTalk — Data Retention, Privacy & Deletion Policy Specification

**Document Version:** `1.0.0`  
**Status:** Authoritative Privacy & Compliance Contract  
**Related Legal Documents:** `PRIVACY_POLICY.md`, `TERMS_OF_SERVICE.md`, `CHILD_SAFETY_STANDARDS.md`, `public/legal/account-deletion.html`

---

## 1. Retention Schedule by Entity

| Entity / Data Category | Active Retention | Behavior on Account Deletion (`purgeUserData`) | Legal / Security Basis |
|---|---|---|---|
| **Firebase Auth Record (`uid`)** | While account active | **Deleted** (after checkpointed data purge completes) | User erasure request |
| **Private Account (`users/{uid}`), `settings/*`, `devices/*`, `savedContent/*`, `notifications/*`, `conversationIndex/*`, `feedItems/*`** | While account active | **Hard deleted** | Data minimization (`NFR-PRIV-001`) |
| **Public Profile (`publicProfiles/{uid}`), `usernames/{norm}`, `usernameOwners/{uid}`** | While account active | **Hard deleted**; username released for reuse after purge | Identity erasure |
| **Phone Lookup Index (`_phoneLookupIndex/{hmac}`)** | While phone verified & discovery enabled | **Hard deleted** immediately on unlink, opt-out, or account deletion | Privacy & anti-enumeration |
| **Uploaded Address Book Contacts** | **0 seconds (Never stored)** | N/A — processed transiently in RAM only during `matchContacts` | Strict zero-retention |
| **Social Graph (`follows`, `connections`, `blocks`)** | While relationship active | **Hard deleted** for all edges referencing deleted `uid` | Relationship cleanup |
| **Shared Messages (`conversations/{id}/messages/{id}`)** | While conversation active | **Anonymized** (`senderUid` detached or labeled `"Deleted User"`, private attachments purged) so other participants' conversation history is not corrupted unexpectedly; fully deleted when all participants delete/leave | Multi-party messaging integrity (explicitly disclosed in `account-deletion.html`) |
| **Media Assets (`media/{id}` & Cloud Storage objects)** | While parent entity active | Profile avatars, covers, verification docs, and user-owned post/story media **hard deleted** from Storage + `media/{id}` | Storage hygiene |
| **Stories (`stories/{id}` & `viewers/{uid}`)** | **24 hours** (`expiresAt`) | Hidden immediately at `expiresAt` in rules, callables, and UI; scheduled backend cleanup purges expired records & blobs within 48h | Ephemeral content contract |
| **Institutional Verification Evidence (`verificationDocuments/{uid}/*`)** | Reviewed within 30 days | **Hard deleted** within 30 days after final verification decision (or immediately upon account deletion); decision metadata retained in `auditLogs` | Sensitive document minimization |
| **Moderation Reports, Restrictions & Audit Logs (`reports`, `moderationActions`, `accountRestrictions`, `auditLogs`)** | Up to 24 months (or legal hold) | Retained with minimal pseudonymous identifiers as required for trust, safety, abuse prevention, and CSAE compliance | Platform safety & legal compliance |
| **Operational Records (`_systemEvents`, `_deletionJobs`, `_rateLimits`)** | 7–30 days rolling TTL | Purged automatically once terminal/expired | Operational reliability |

---

## 2. Account Deletion Flows (Google Play Compliant)

1. **In-App Account Deletion (`FR-AUTH-011`):**
   - Available inside **Profile → Settings → Account & Privacy → Delete Account**.
   - Requires fresh re-authentication (`<= 5 minutes`) and explicit confirmation.
   - Executes checkpointed `_deletionJobs/{uid}` via `purgeUserData` callable: cleans private subcollections, social graph, `usernames` + `usernameOwners`, `(default)` Storage mirror docs, Storage blobs, and Firebase Auth account. Partial failures record `failedStep` and support safe idempotent retry (`R11`, `R12`).
2. **External Web Account Deletion Portal (`public/legal/account-deletion.html`):**
   - Required by Google Play Policy for users who already uninstalled CollTalk.
   - Submits a rate-limited HTTPS request to `submitWebDeletionRequest` storing a hashed email + tracking code (`DEL-...`) in `deletionRequests/{id}`, verifiable via `scripts/colltalk-admin.js`.
   - Must be hosted over HTTPS and linked in Google Play Console **Data safety → Account deletion URL**.

---

## 3. Backup & Recovery Policy (`NFR-OPS-001`)

- Enable **Firestore Point-in-Time Recovery (PITR)** and daily scheduled managed exports (`gcloud firestore export`) to a restricted regional GCS bucket with 30-day lifecycle expiry before Production launch.
- Restore tests MUST verify that deleted accounts present in `deletionRequests` / `_deletionJobs` are re-purged if an older backup is ever restored.
