# CollTalk — Social Graph, Discovery & Academic Reputation Specification

**Document Version:** `1.0.0`  
**Status:** Authoritative Social Graph Contract (Gate A/B)

---

## 1. Distinct Relationship Primitives

CollTalk strictly separates **three independent relationship types**—a one-way follow is NEVER treated as an accepted mutual connection, and a block ALWAYS overrides both.

### 1.1 Follows (`follows/{edgeId}` — Planned Phase 3)
- **Direction:** Asymmetric (`followerUid` → `followingUid`).
- **Canonical Document ID:** `follow_<followerUid>_<followingUid>` (prevents duplicate follow edges by construction).
- **Fields:** `followerUid`, `followingUid`, `status` (`requested` | `accepted` | `rejected`), `createdAt`, `updatedAt`.
- **State Transitions:**
  - Public profile (`profileVisibility == public`): created directly as `accepted`.
  - Private profile (`profileVisibility == private`): created as `requested`; only `followingUid` may transition `requested` → `accepted` | `rejected`.
  - `followerUid` may delete (unfollow) at any time.
- **Purpose:** Subscribing to a peer's or researcher's `followers`-scoped posts and stories.

### 1.2 Connections (`connections/{connectionId}` — Planned Phase 3)
- **Direction:** Symmetric mutual academic/professional relationship between two users.
- **Canonical Document ID:** `conn_<sortedUidA>_<sortedUidB>` (guarantees at most ONE connection document between any pair of users).
- **Fields:** `userAUid`, `userBUid`, `requestedBy`, `status` (`pending` | `accepted` | `declined` | `removed`), `createdAt`, `updatedAt`.
- **State Transitions:**
  - Requester creates `pending` (`requestedBy == auth.uid`, neither user blocked).
  - Recipient (the non-requester party) transitions `pending` → `accepted` | `declined`.
  - Either party may transition `accepted` → `removed` (or requester may cancel `pending` → `removed`).
- **Purpose:** Unlocking `connections`-scoped posts, `connections_only` messaging preference, mentorship trust signals, and peer portfolio endorsements.

### 1.3 Blocks (`users/{uid}/blocks/{blockedUid}` — Implemented, Phase 3 Graph Cascade)
- **Authoritative Source of Truth:** `users/{blockerUid}/blocks/{blockedUid}` (mirrored to `(default)` DB by `mirrorUserBlockAuth` for Cloud Storage Rules v2 enforcement).
- **Mandatory Enforcement Everywhere:**
  - **Direct Messaging:** Mutual block denies DM creation and new messages in `firestore.rules`.
  - **Public Profiles & Discovery:** `publicProfiles/{uid}` `get` denies blocked viewers; `searchDiscoverableProfiles` and `matchContacts` exclude mutually blocked users.
  - **Explore Feed & Stories:** `getAuthorizedFeed` and `getAuthorizedStories` exclude mutually blocked authors; direct collection `list` is restricted (`R1`, `R2`).
  - **Cloud Storage:** `storage.rules` denies reading restricted post media of a mutually blocked author (`S2`).
  - **Graph Cascade (Phase 3 Trigger):** Writing a block automatically removes any active/pending `follows` and `connections` edges between `blockerUid` and `blockedUid`.

---

## 2. Real User Discovery Architecture (`FR-AUTH-007`, `FR-AUTH-008`)

Why discovery failed in the prototype: `CollTalkRepository.observeDiscoverableProfiles()` only listed existing chat partners while `searchDiscoverableProfiles` existed only as an undeployed Cloud Function.

Production discovery combines three real, privacy-respecting paths:
1. **Exact Handle Lookup (`findUserByUsername`):** Reads `usernames/{normalizedUsername}` → `publicProfiles/{uid}`. Works immediately without collection scanning.
2. **Backend Search (`searchDiscoverableProfiles` Callable):** Prefix/token search over `publicProfiles` (`discoverable == true && accountStatus == active`) with optional `institutionId` filter, rate-limited and mutually-block filtered.
3. **Consent-Gated Contact Discovery (`matchContacts` Callable):** Server-keyed HMAC lookup against `_phoneLookupIndex` (never stores contacts; honors `contactDiscovery` setting).

---

## 3. Academic Reputation Architecture (`FR-SOC-005` — Planned Phase 3/7)

CollTalk emphasizes **Academic Reputation** over vanity follower counts. Reputation MUST NEVER be hardcoded (unlike the legacy `DemoDataAdapter.reputationBadges` and `reputationDimensions`).

- **Authoritative Ledger:** `reputationEvents/{eventId}` (server-written ONLY; client writes strictly denied):
  - `uid`, `eventType` (`project_published`, `project_milestone_completed`, `helpful_answer_accepted`, `verified_achievement`, `mentorship_completed`, `event_organized`, `peer_endorsement`), `pointsDelta`, `sourceEntityType`, `sourceEntityId`, `createdAt`.
- **Achievements (`achievements/{achievementId}`):** User-submitted academic milestones (`title`, `category`, `issuer`, `issuedDate`, `evidenceMediaId`, `verificationStatus`), visibly labeled `Self-Reported` unless institution-verified (`Verified`).
- **Fresh User State:** Every new account starts with `0` reputation points, `0` achievements, and `0` earned badges until real activity generates `reputationEvents`.
