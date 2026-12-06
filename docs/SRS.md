# CollTalk — Master Software Requirements Specification (SRS)

**Document Version:** `1.0.0`  
**Status:** Authoritative Engineering Contract (Gate A Baseline)  
**Product Name:** CollTalk  
**Platform:** Native Android (Kotlin, Jetpack Compose, Material 3, Firebase)  
**Repository:** `https://github.com/Arpit80034a/CollTalk.git` (`main`)  
**Primary Firestore Database ID:** `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`  
**Last Audited (UTC):** `2026-12-05`

---

## 1. Purpose & Product Scope

CollTalk is a native Android academic social networking and campus messaging platform built for verified university and college communities (18+ in v1.0). This Software Requirements Specification (SRS) establishes the single authoritative contract governing all sequential engineering phases transitioning CollTalk from a visual prototype with demonstration fallbacks (`DemoDataAdapter`) into a fully persistent, multi-user, cross-network, production-ready social platform suitable for Google Play distribution.

### 1.1 Non-Negotiable Engineering Principles
1. **Preserve Identity & Stack:** Retain Kotlin, Jetpack Compose, Material 3, the custom **CT monogram**, `CollTalk` two-tone wordmark, adaptive themes (`System Default`, `Light Mode`, `Dark Mode`), and the five primary navigation tabs (`Chats`, `Explore`, `Campus`, `Career`, `Profile`).
2. **Zero Fabricated State:** Never inject fictional conversations, messages, posts, institutional notices, internships, connections, badges, or profile statistics into live user accounts.
3. **Canonical Identity:** Every shared record MUST reference **Firebase Authentication UID** (`uid`). Never create separate user identities from email, phone number, username, display name, or local database IDs.
4. **Honest Acknowledgements:** Never display a message as *Delivered* or *Read* without a real recipient acknowledgement; never mark a media upload as *Ready* merely because a local file was picked.
5. **Truthful Verification:** Never mark a feature complete because a UI button exists, a screenshot renders, or a Gradle dependency is declared. Every phase must satisfy **Gates A–I** (Section 6).

---

## 2. Current Repository Audit Summary (Baseline Gap Statement)

Physical installation of the `1.0.0-rc.3` debug APK confirmed the UI launches cleanly on an Android smartphone, while code audit verified why it does not yet behave as a real social network:

| Observed Shortcoming | Audited Codebase Root Cause | Target Phase |
|---|---|---|
| Demo chats, posts, notices, internships & fake profile counts appear automatically | `FeatureFlags.includeDemoDataFallback = BuildConfig.DEBUG` merges `DemoDataAdapter` into `CollTalkViewModel`, `CampusScreen`, `CampusModulesSheet`, `CareerHubScreen`, `CareerModulesSheet`, `ExploreScreen`, `ProfileScreen`, `ConversationScreen`, and `UniversalSearchAndNotifications`. | Phase 1 (Demo Purge & Real Empty States) |
| New users cannot reliably discover existing accounts | `CollTalkRepository.observeDiscoverableProfiles()` only reads peers from existing `conversations`. `searchDiscoverableProfiles` exists in `functions/index.js` but is neither wired in Android nor deployed live. | Phase 2 (Identity, Auth & Discovery) |
| Phone number auth & contact discovery missing | `GoogleAuthHelper.kt` implements Google Sign-In only; no `PhoneAuthProvider`, no account linking, and no backend HMAC phone lookup index (`matchContacts`). | Phase 2 (Identity, Auth & Discovery) |
| Social graph (`follows`, `connections`) missing | No `follows/{edgeId}` or `connections/{connectionId}` collections exist in `firestore.rules`, `FirestoreModels.kt`, or `CollTalkRepository.kt`. | Phase 3 (Social Graph & Profile) |
| Message delivery/read acknowledgements incomplete | `conversations/{id}/receipts/{uid}` tracks `lastReadMessageId` and `typing`, but lacks `deliveredAt` / `lastDeliveredCursor` recipient acknowledgements, idempotent `clientMessageId`, and durable offline outbox. | Phase 4 (Real-Time Messaging Protocol) |
| Camera capture & voice message recording missing | `androidx.camera.*` dependencies are commented out in `app/build.gradle.kts`; `CAMERA` and `RECORD_AUDIO` are absent from `AndroidManifest.xml`; no `MediaRecorder` / CameraX UI or `media/{mediaId}` lifecycle exists. | Phase 5 (Media Pipeline, Camera & Voice) |
| Explore feed shows only own posts (or demo fallback) | `observeSharedPosts()` safely restricts to `authorId == uid`; `getAuthorizedFeed` / `getAuthorizedStories` callables exist in `functions/index.js` but are not wired to Android or deployed to Blaze. | Phase 6 (Social Feed, Stories & Search) |
| Campus & Career modules read static `DemoDataAdapter` lists | `CampusScreen`, `CampusModulesSheet`, `CareerHubScreen`, and `CareerModulesSheet` render static `DemoDataAdapter` arrays instead of live Firestore queries for `institutions`, `officialAnnouncements`, `communities`, `clubs`, `events`, `academicResources`, `opportunities`, `projects`, `mentorshipRequests`, `sponsors`. | Phase 7 (Campus Ecosystem & Career Hub) |

---

## 3. Functional Requirements Registry

Status tags: `Implemented` | `Partial` | `Backend-Only (Undeployed)` | `Not Started` | `Deferred`

### 3.1 Authentication, Identity & Account Lifecycle (`FR-AUTH`)
| ID | Requirement | Priority | Baseline Status |
|---|---|---|---|
| **FR-AUTH-001** | Register and sign in using verified E.164 phone number (Firebase Phone Auth OTP) with rate-limiting and Play Integrity/reCAPTCHA verification. | P0 | `Not Started` |
| **FR-AUTH-002** | Sign in using Google via Jetpack Credential Manager (`GetSignInWithGoogleOption`), mapping to canonical Firebase Auth UID. | P0 | `Implemented` (Device test pending) |
| **FR-AUTH-003** | Link and unlink multiple auth providers (Google + Phone) onto the same canonical Firebase Auth UID without duplicating accounts. | P0 | `Not Started` |
| **FR-AUTH-004** | Initialize private account (`users/{uid}`) and public profile (`publicProfiles/{uid}`) idempotently on first sign-in with zero fabricated demo records. | P0 | `Partial` (Defaults still contain placeholder bio/skills in `UserProfileDoc`) |
| **FR-AUTH-005** | Enforce 18+ age eligibility confirmation and Terms of Service / Privacy Policy acceptance during onboarding (School Bridge disabled in v1.0). | P0 | `Implemented` |
| **FR-AUTH-006** | Reserve and atomically change a globally unique normalized username (`usernames/{normalizedUsername}` + 1:1 `usernameOwners/{uid}` anti-hoarding). | P0 | `Implemented` |
| **FR-AUTH-007** | Discover real users by exact username, prefix search (`discoverUser` / `searchDiscoverableProfiles`), respecting `discoverable`, `accountStatus`, and mutual blocks. | P0 | `Partial` (Exact lookup works; search callable not wired/deployed) |
| **FR-AUTH-008** | Consent-gated contact discovery (`matchContacts`) using normalized E.164 numbers and server-keyed HMAC lookup without retaining uploaded address books. | P1 | `Not Started` |
| **FR-AUTH-009** | Register and revoke per-device FCM push tokens under `users/{uid}/devices/{deviceId}` without exposing tokens to other users. | P0 | `Partial` (Currently `users/{uid}/deviceTokens/{tokenHash}`) |
| **FR-AUTH-010** | Manage structured privacy, notification, and preference settings (`users/{uid}/settings/{privacy,notifications,preferences}`) while keeping local theme in DataStore. | P1 | `Partial` (Flat fields on `users/{uid}` today) |
| **FR-AUTH-011** | Execute checkpointed, re-authenticated in-app account deletion (`requestAccountDeletion` / `purgeUserData`) plus tracked web deletion request (`submitWebDeletionRequest`). | P0 | `Partial` (Callable & web page built; Functions undeployed) |

### 3.2 Social Graph & Academic Profile (`FR-SOC`)
| ID | Requirement | Priority | Baseline Status |
|---|---|---|---|
| **FR-SOC-001** | Follow / unfollow users (`follows/{edgeId}` supporting `requested`, `accepted`, `rejected` states) with duplicate-edge prevention. | P0 | `Not Started` |
| **FR-SOC-002** | Send, accept, decline, and remove mutual connections (`connections/{connectionId}`), distinct from one-way follows. | P0 | `Not Started` |
| **FR-SOC-003** | Block and unblock users (`blocks/{blockId}` / `users/{uid}/blocks/{blockedUid}`), immediately revoking DM creation, message sending, profile visibility, and feed/story visibility. | P0 | `Partial` (Implemented under `users/{uid}/blocks`; needs reconciliation & feed integration) |
| **FR-SOC-004** | View and edit rich academic profile & portfolio (avatar upload, cover photo upload, bio, skills, interests, GitHub link, real authored posts, real projects, real earned achievements, real reputation events). | P0 | `Partial` (Profile still renders `DemoDataAdapter` counts, badges, projects, achievements) |
| **FR-SOC-005** | Compute and display Academic Reputation strictly from verified `reputationEvents` and real contributions — zero hardcoded scores or badges. | P1 | `Not Started` |

### 3.3 Real-Time Messaging (`FR-CHAT`)
| ID | Requirement | Priority | Baseline Status |
|---|---|---|---|
| **FR-CHAT-001** | Create deterministic direct conversations (`direct`) between exactly two non-blocked users without duplicates. | P0 | `Implemented` (Needs two-phone verification & `conversationIndex` sync) |
| **FR-CHAT-002** | Send text messages with client-generated idempotency key (`clientMessageId`), server timestamp, and sender UID validation. | P0 | `Partial` (Missing `clientMessageId` idempotency & Room offline outbox) |
| **FR-CHAT-003** | Receive messages in real time on a separate physical smartphone across independent networks without desktop/AI Studio running. | P0 | `Partial` (Code exists; unverified on two devices) |
| **FR-CHAT-004** | Record recipient **delivery acknowledgement** (`deliveredAt` / `lastDeliveredCursor`) strictly written by the recipient device, never fabricated by the sender. | P0 | `Not Started` |
| **FR-CHAT-005** | Record recipient **read acknowledgement** (`readAt` / `lastReadCursor`), honoring recipient read-receipt privacy preference. | P0 | `Partial` (Basic `lastReadMessageId` exists; lacks privacy toggle & per-message receipt model) |
| **FR-CHAT-006** | Create groups, channels, and community chats; invite members, approve join requests, and atomically remove members (revoking metadata, previews, messages, and Storage attachments immediately). | P0 | `Partial` (Create & atomic remove implemented; invite/join approval incomplete) |
| **FR-CHAT-007** | Maintain per-user chat list index (`users/{uid}/conversationIndex/{conversationId}`) with folders, pin, mute, archive, and accurate unread counts; stop updates on member removal. | P0 | `Partial` (Rules exist; client still mixes `DemoDataAdapter` & local records) |
| **FR-CHAT-008** | Support message replies, edits (author-only), soft-deletes, emoji reactions (`reactions/{uid}`), typing indicators, and message pagination. | P0 | `Partial` (Replies, edits, deletes, inline reactions exist; pagination & subcollection reactions pending) |
| **FR-CHAT-009** | Send rich attachments in chat: images, camera photos, videos, voice notes (`audio`), PDFs/documents, shared projects, opportunities, and events. | P0 | `Partial` (Photo/doc upload exists; CameraX, voice recorder, video, and `media/{mediaId}` lifecycle missing) |

### 3.4 Media, Camera & Voice (`FR-MEDIA`)
| ID | Requirement | Priority | Baseline Status |
|---|---|---|---|
| **FR-MEDIA-001** | Track all uploaded files via authoritative `media/{mediaId}` records (`pending` → `uploading` → `uploaded` → `processing` → `ready` / `failed` / `deleted`). | P0 | `Not Started` |
| **FR-MEDIA-002** | Capture photos/videos in-app via CameraX with runtime `CAMERA` permission handling and graceful denial UX. | P1 | `Not Started` |
| **FR-MEDIA-003** | Record, preview, upload, and play voice messages (`audio/mp4` / AAC) with runtime `RECORD_AUDIO` permission handling. | P1 | `Not Started` |
| **FR-MEDIA-004** | Select gallery images/videos using zero-permission Android Photo Picker (`PickVisualMedia`) and documents via Storage Access Framework (`OpenDocument`). | P0 | `Implemented` |
| **FR-MEDIA-005** | Enforce authenticated private media downloads (`authorizeMediaAccess` / SDK authenticated reads) for private chats, restricted posts, and private verification documents—never exposing unguarded public URLs. | P0 | `Partial` (`StorageRepository` + `storage.rules` ready; `storage.rules` & mirror Functions undeployed) |

### 3.5 Social Feed, Explore & Stories (`FR-FEED`)
| ID | Requirement | Priority | Baseline Status |
|---|---|---|---|
| **FR-FEED-001** | Create, publish, edit, and delete posts (`text`, `image`, `carousel`, `video`, `question`, `poll`, `projectShowcase`, `achievement`, `researchUpdate`) with enforceable visibility modes. | P0 | `Partial` (Basic post create/delete exists; visibility modes & carousel/video/poll incomplete) |
| **FR-FEED-002** | View authorized posts from other real users via paginated authorization-aware feed (`getFeed` / `getAuthorizedFeed` + `users/{uid}/feed`), rechecking visibility, blocks, and moderation status. | P0 | `Backend-Only (Undeployed)` |
| **FR-FEED-003** | React to posts (`posts/{id}/reactions/{uid}`), comment (`posts/{id}/comments/{id}` with reply threading), and bookmark (`users/{uid}/savedContent/{id}`) with server-reconciled counters. | P0 | `Partial` (Basic react/comment works; server counter triggers undeployed; threaded comments pending) |
| **FR-FEED-004** | Create 24-hour Stories (`stories/{storyId}`), enforce hard expiry in queries and display, and record privacy-respecting viewer records (`stories/{id}/viewers/{uid}`). | P1 | `Partial` (Rules & `getAuthorizedStories` exist; Android Story creation/viewer UI uses `DemoDataAdapter`) |
| **FR-FEED-005** | Universal search (`searchContent`) across real discoverable profiles, posts, communities, projects, events, and opportunities—zero demo results. | P1 | `Not Started` (Currently filters `DemoDataAdapter`) |

### 3.6 Institutional Campus Ecosystem (`FR-CAMPUS`)
| ID | Requirement | Priority | Current Status |
|---|---|---|---|
| **FR-CAMPUS-001** | Browse real verified `institutions/{id}` and 7-level hierarchy (`Country -> Institution -> Campus -> Faculty -> Department -> Programme -> Academic Batch`) with search/country filtering and `institutionAdditionRequests/{id}` submission—never auto-creating verified institutions or claiming real university partnerships. | P0 | `Implemented & Emulator Verified` (Device pending) |
| **FR-CAMPUS-002** | Submit institutional verification requests (`verificationRequests/{id}`) via institutional email domain check (`verifyInstitutionalEmail`) or private document review (`verification/{uid}/{requestId}/{mediaId}`); approved membership writes `institutions/{id}/members/{uid}` and revokes stale tokens on suspension/revocation (`institutionAdminReviewMember`). Selecting an institution is never proof of membership. | P0 | `Implemented & Emulator Verified` (Blaze Functions/Storage deploy & device pending) |
| **FR-CAMPUS-003** | Read institutional `officialAnnouncements/{id}` strictly separated from Social Feed with priority, audience, pin, expiry, share, and save support; publishing restricted strictly to verified official publishers/institution admins for that exact institution. | P0 | `Implemented & Emulator Verified` (Device pending) |
| **FR-CAMPUS-004** | Create, discover, join/request/manage `communities/{id}` (reusing Phase 3 `conversations/{id}` — zero second chat system), `clubs/{id}` (approval, leaders, members, applications, announcements), `events/{id}` (real `registrations/{uid}`, organizer check-in attendance, zero fabricated counts), and `academicResources/{id}` (all 6 academic types + private Storage `academicResources/{instId}/{resourceId}/{mediaId}`). | P1 | `Implemented & Emulator Verified` (Blaze Storage deploy & device pending) |
| **FR-CAMPUS-005** | Support Accountable Anonymous Help (`anonymousQuestions/{id}` + `answers/{answerId}` with zero public `authorUid`/`authorName` fields enforced in rules + PII/harassment guard) backed by locked `anonymousQuestionAuthors/{questionId}` readable strictly by authorized moderators/admins for abuse enforcement. | P2 | `Implemented & Emulator Verified` (Blaze Functions deploy & device pending) |
| **FR-CAMPUS-006** | Provide real Verified Faculty Directory querying verified faculty members of the user's institution with View Profile, Message, and Request Guidance actions (zero unverified or fabricated faculty rows). | P1 | `Implemented & Emulator Verified` (Device pending) |
| **FR-CAMPUS-007** | Keep **School Bridge** locked in v1.0 (`FeatureFlags.schoolBridgeEnabled = false`, 18+ release policy screen only) and provide a permission-controlled Institution Administration Console (`InstitutionAdminScreen`) strictly gated in both UI and Firestore Rules / Cloud Functions to scoped institution administrators. | P0 | `Implemented & Emulator Verified` (Blaze Functions deploy & device pending) |

### 3.7 Career Hub & Collaboration (`FR-CAREER`)
| ID | Requirement | Priority | Baseline Status |
|---|---|---|---|
| **FR-CAREER-001** | Browse, filter, recommend (honest eligibility check), save, and apply (internal `Draft -> Submitted -> Under Review -> Shortlisted / Rejected / Accepted / Withdrawn` with private resume upload or external HTTPS source URL) across all 9 canonical `opportunities/{id}` types and institution-scoped `placementDrives/{id}` (`applications/{appId}`). | P1 | `Implemented & Emulator Verified` (Blaze Functions/Storage deploy & physical-device testing pending) |
| **FR-CAREER-002** | Create real collaborative `projects/{id}` with linked Phase 3 `conversations/{id}` team chat, review `applications/{appId}` atomically granting `members/{uid}` + group chat membership, and collaborate on `milestones`, private `resources`, and `updates`. | P1 | `Implemented & Emulator Verified` (Blaze Functions/Storage deploy & physical-device testing pending) |
| **FR-CAREER-003** | Discover verified alumni & available mentors, send anti-bulk-messaging-capped `alumniNetworkingRequests/{id}` (5/24h), and complete participant-approved `mentorshipRequests/{id}` & `mentorshipSessions/{id}` with completion & follow-up resources. | P2 | `Implemented & Emulator Verified` (Blaze Functions/Storage deploy & physical-device testing pending) |
| **FR-CAREER-004** | Browse verified `sponsors/{id}`, submit authorized club `sponsorshipProposals/{id}`, review partnership status (`submitted -> reviewing -> approved -> partnered`), and communicate via Phase 3 messaging with zero in-app payment processing. | P2 | `Implemented & Emulator Verified` (Blaze Functions/Storage deploy & physical-device testing pending) |

### 3.8 Notifications, Moderation & AI (`FR-OPS`)
| ID | Requirement | Priority | Baseline Status |
|---|---|---|---|
| **FR-OPS-001** | Persist and deliver trusted backend notifications under `users/{uid}/notifications/{id}` + FCM push with retryable lease state machine, mute enforcement, and preview privacy. | P0 | `Backend-Only (Undeployed)` |
| **FR-OPS-002** | Report users, messages, posts, stories, or communities (`reports/{id}`); moderators resolve via audited `moderationActions/{id}`, `accountRestrictions/{id}`, and `auditLogs/{id}` without exposing reporter identity. | P0 | `Partial` (Report submission & moderator callable built; Functions undeployed) |
| **FR-OPS-003** | Preserve Firebase AI Logic academic study assistant (`AiAssistantScreen`) using Firebase App Check attestation with zero hardcoded API keys. | P1 | `Implemented` (App Check Console enforcement pending) |

---

## 4. Fresh User Experience Contract (Zero Demo Data Policy)

Every newly registered account MUST initialize with genuine zero-state user records:
- Personal conversations: `0` | Messages: `0` | Authored posts: `0` | Projects: `0` | Contributions: `0` | Connections: `0` | Follows: `0` | Saved content: `0` | Unread notifications: `0` (except genuine backend onboarding notices) | Reputation badges: `none` | Verification status: `Unverified`.

Mandatory empty states when genuine records are empty:
- **Chats:** `"No conversations yet. Find people or start a new chat."`
- **Explore:** `"No posts available yet. Create your first post or discover people."`
- **Campus:** `"Select and verify your institution to discover your campus."`
- **Career Hub:** `"No matching opportunities yet. Explore available listings."`
- **Profile:** `"Build your academic profile by adding skills, projects and achievements."`

---

## 5. Non-Functional Requirements (`NFR`)

| ID | Category | Specification | Verification Method |
|---|---|---|---|
| **NFR-PERF-001** | Performance | Paginated Firestore queries (`limit(20..50)` + cursors) and Compose lazy lists across Chats, Messages, Explore, Campus, Career. | Code audit + profiler |
| **NFR-PERF-002** | Performance | Define and measure cold/warm startup time on representative mid-range Android hardware (never claim unmeasured numbers). | Physical-device benchmark |
| **NFR-PERF-003** | Performance | Responsive local UI interaction and timely real-time cross-device delivery measured under Wi-Fi and cellular test conditions. | Two-device network test |
| **NFR-REL-001** | Reliability | Prevent duplicate messages across retries using `clientMessageId` idempotency keys. | Unit + Firestore emulator + offline test |
| **NFR-REL-002** | Reliability | Preserve locally composed drafts and queued outbox mutations across temporary network loss and process death. | Airplane-mode & process-death test |
| **NFR-REL-003** | Reliability | Recover safely from interrupted media uploads via `media/{mediaId}` state transitions (`uploading` → `failed` / retryable). | Interrupted-upload test |
| **NFR-SEC-001** | Security | Enforce all authorization in Firestore Rules, Storage Rules, and trusted Cloud Functions—never rely on client-side UI hiding. | Automated emulator rules suites |
| **NFR-SEC-002** | Security | Prevent cross-account, cross-conversation, and cross-institution data leakage, including immediate revocation of stale JWT claims. | Negative regression tests (`N1–N17`, `R1–R14`, `S1–S4`) |
| **NFR-SEC-003** | Security | Zero service-account private keys, upload keystores, or private AI secrets in Android APK or Git repository. | CI secret scan + code audit |
| **NFR-PRIV-001** | Privacy | Data minimization: collect only fields needed for enabled features; exclude email/phone/evidence from `publicProfiles`. | Schema audit + Play Data Safety |
| **NFR-PRIV-002** | Privacy | Explicit runtime consent & permission flows for Contacts, Camera, Microphone, Notifications, and zero-permission Photo Picker for gallery media. | Android Manifest + device test |
| **NFR-UX-001** | UX / Theme | Consistent `System Default`, `Light Mode`, and `Dark Mode` persisted via DataStore across all screens, sheets, dialogs, and system bars. | Unit test + physical-device visual audit |
| **NFR-UX-002** | UX Integrity | Every interactive UI control performs its real backend action or explicitly states unavailability—zero silent no-ops or simulated success. | Feature Registry audit |
| **NFR-ACC-001** | Accessibility | Minimum 48dp touch targets, WCAG contrast in Light & Dark modes, TalkBack `contentDescription`, scalable `sp` typography. | Lint + TalkBack audit |
| **NFR-MAINT-001** | Maintainability | Clean layered modular source files (<500 lines target per new/refactored module) and complete requirements traceability. | `docs/REQUIREMENTS_TRACEABILITY.md` |
| **NFR-SCALE-001** | Scalability | No unbounded arrays (messages, followers, comments, large member lists) inside single Firestore docs; lifecycle-bound listeners removed on dispose. | Schema + listener audit |
| **NFR-OPS-001** | Operations | Structured logging, budget/billing alerts, Cloud Functions error budgets, Firestore PITR/export backup and restore runbooks. | `docs/DEPLOYMENT_GUIDE.md` |
| **NFR-TEST-001** | Verification | Every critical release requirement must pass automated tests (JVM + Emulator + Functions + Config) AND physical-device acceptance tests. | `docs/TEST_PLAN.md` + `DEVICE_TEST_REPORT.md` |

---

## 6. Common Error Handling Contract

All data/domain operations MUST map backend/network failures into a sealed `CollTalkError` hierarchy (never leaking raw stack traces or silently falling back to `DemoDataAdapter`):

`AUTH_REQUIRED`, `PERMISSION_DENIED`, `USER_NOT_FOUND`, `INVALID_INPUT`, `USER_BLOCKED`, `RESOURCE_NOT_FOUND`, `ALREADY_EXISTS`, `RATE_LIMITED`, `NETWORK_UNAVAILABLE`, `UPLOAD_FAILED`, `MEDIA_PROCESSING_FAILED`, `SESSION_EXPIRED`, `ACCOUNT_RESTRICTED`, `FEATURE_UNAVAILABLE`, `INTERNAL_ERROR`.

---

## 7. Mandatory Phase Completion Gates (`Gates A–I`)

No sequential implementation phase may be declared complete until all applicable gates pass:
- **Gate A:** Requirements approved and documented in `docs/SRS.md`.
- **Gate B:** Data schema (`docs/DATABASE_SCHEMA.md`) and API contract (`docs/API_CONTRACTS.md`) established.
- **Gate C:** Backend Cloud Functions / triggers implemented.
- **Gate D:** Firestore & Storage security rules implemented and tested.
- **Gate E:** Android screens connected strictly to real backend state (no demo fallback).
- **Gate F:** Automated tests executed and passing (JVM + Firestore/Storage Emulators + Functions + Config).
- **Gate G:** Cloud APK build green on GitHub Actions with downloadable verified artifact.
- **Gate H:** Physical-device acceptance tests executed and marked `PASS` on real Android hardware.
- **Gate I:** Documentation, Traceability Matrix, and `PRODUCTION_READINESS.md` updated with factual evidence.
