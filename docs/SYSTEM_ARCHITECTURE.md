# CollTalk — System Architecture Specification

**Document Version:** `1.0.0`  
**Status:** Authoritative Architecture Contract (Gate A/B)  
**Platform:** Native Android (Kotlin, Jetpack Compose, Material 3) + Firebase Serverless Backend

---

## 1. Architectural Vision & Layered Separation

CollTalk evolves from its current MVVM prototype into a strict 9-layer modular architecture while preserving the existing Kotlin/Compose codebase, package namespace (`com.example`), branding, and Firebase stack:

```text
+--------------------------------------------------------------------------+
| 1. PRESENTATION LAYER (Jetpack Compose, Material 3, Adaptive Themes)     |
|    Chats | Explore | Campus | Career Hub | Profile | Auth | Appearance   |
+------------------------------------+-------------------------------------+
                                     | StateFlow (collectAsStateWithLifecycle)
                                     v
+--------------------------------------------------------------------------+
| 2. VIEWMODEL & DOMAIN LAYER (ViewModels + Focused Domain Use Cases)      |
|    AuthUseCases | SocialGraphUseCases | MessagingUseCases | FeedUseCases |
|    MediaUseCases | CampusUseCases | CareerUseCases | CollTalkError       |
+------------------------------------+-------------------------------------+
                                     | Repository Interfaces (Kotlin Flow)
                                     v
+------------------------------------+-------------------------------------+
| 3. DATA ACCESS LAYER               | 6. LOCAL PERSISTENCE & OFFLINE SYNC |
|    AuthRepository                  |    DataStore (ThemeMode, local UI)  |
|    ProfileAndDiscoveryRepository   |    Room DB (Planned Phase 4/5):     |
|    SocialGraphRepository           |    - OutboxMessageEntity (queue)    |
|    MessagingRepository             |    - UploadDraftEntity (resumable)  |
|    MediaRepository (Storage+Meta)  |    - CachedConversation/Message     |
|    FeedAndStoriesRepository        |    Single unified local database!   |
|    CampusRepository / CareerRepo   |                                     |
+-----------------+------------------+------------------+------------------+
                  |                                     |
                  v                                     v
+------------------------------------+  +----------------------------------+
| 4. AUTH & SESSION LAYER            |  | 8. BACKGROUND PROCESSING         |
|    Firebase Auth (Google + Phone)  |  |    WorkManager (queued sends,    |
|    Jetpack Credential Manager      |  |    resumable uploads, media      |
|    App Check (Play Integrity/Debug)|  |    cleanup) + FCM Service        |
+-----------------+------------------+  +----------------------------------+
                  |
                  v
+--------------------------------------------------------------------------+
| 5. BACKEND SERVICES & 7. SECURITY / AUTHORIZATION                        |
|    Primary Firestore DB (ai-studio-android-colltalk-...)                 |
|    (default) Firestore DB (Storage Rules v2 non-PII Auth Mirror)         |
|    Firebase Cloud Storage (authenticated SDK reads + storage.rules)      |
|    Firebase Cloud Functions v2 (Callables, Triggers, HTTP Deletion)      |
|    Firebase Cloud Messaging (FCM) + Firebase AI Logic (Gemini)           |
+------------------------------------+-------------------------------------+
                                     |
                                     v
+--------------------------------------------------------------------------+
| 9. MONITORING, AUDIT & ANALYTICS                                         |
|    auditLogs | _systemEvents | Cloud Logging | Crashlytics (Planned)     |
|    Billing Budgets & Rate Limits (_rateLimits)                           |
+--------------------------------------------------------------------------+
```

---

## 2. Current Codebase Audit vs. Target Modular Structure

### 2.1 Existing Audited Codebase (`1.0.0-rc.3`)
| Layer | Current Files | Architectural Findings to Refactor Sequentially |
|---|---|---|
| Presentation | `ui/CollTalkApp.kt`, 12 screens in `ui/screens/`, `ui/components/`, `ui/theme/` | Clean Material 3 & adaptive theme system (`ThemeMode`, `ThemePreferences`). **Gap:** `CampusScreen`, `CampusModulesSheet`, `CareerHubScreen`, `CareerModulesSheet`, `ExploreScreen`, `ProfileScreen`, `ConversationScreen`, `UniversalSearchAndNotifications` still directly import `DemoDataAdapter`. |
| State / ViewModel | `ui/viewmodel/CollTalkViewModel.kt` (~1050 lines), `AiAssistantViewModel.kt` | `CollTalkViewModel` is currently a monolithic ViewModel combining Auth, Profile, Chats, Feed, Campus, Career, and Demo fallbacks. **Target:** Split into focused domain ViewModels or inject domain repositories cleanly without breaking existing navigation. |
| Data Access | `data/repository/CollTalkRepository.kt` (~1230 lines), `StorageRepository.kt`, `AiAssistantRepository.kt` | `CollTalkRepository` currently uses direct Firestore SDK calls only; **Firebase Cloud Functions Android SDK (`firebase-functions`) is NOT yet added to `libs.versions.toml` / `app/build.gradle.kts`**, so callable functions (`getAuthorizedFeed`, `searchDiscoverableProfiles`, `purgeUserData`) are not yet invoked from Kotlin! |
| Auth & Firebase | `data/firebase/GoogleAuthHelper.kt`, `AppCheckHelper.kt`, `CollTalkMessagingService.kt`, `FirestoreErrorHandler.kt` | Google Sign-In works via Credential Manager. **Gap:** Phone Auth (`PhoneAuthProvider`), account linking, and unified `CollTalkError` mapping are missing. |
| Local Persistence | `ThemePreferences.kt` (DataStore) + Firestore SDK offline cache | DataStore cleanly handles device-local theme preferences. **Gap:** No single Room database for durable message outbox / resumable upload drafts yet (planned in Phase 4/5). |
| Backend | `firestore.rules`, `storage.rules`, `firestore.indexes.json`, `functions/index.js`, `functions/handlers.js`, `scripts/colltalk-admin.js` | Strong security foundation (34/34 tests passing locally). **Gap:** `storage.rules` and `functions/` are not yet deployed live to Firebase; social graph (`follows`, `connections`), phone HMAC lookup, `media/{mediaId}`, and delivery receipts need schema & function additions. |

---

## 3. Concurrency, Listener Lifecycle & Offline Sync Rules

1. **Structured Concurrency:** All repository and ViewModel coroutines MUST bind to `viewModelScope` or explicit coroutine scopes; never use `GlobalScope`.
2. **Lifecycle-Aware Collection:** Compose screens MUST collect `StateFlow` via `collectAsStateWithLifecycle()`.
3. **Listener Hygiene:** Every Firestore `addSnapshotListener` MUST be wrapped in `callbackFlow` with `awaitClose { registration.remove() }`, and active chat/profile listeners MUST cancel immediately when navigating away or signing out.
4. **Pagination:** Every collection query MUST include `.limit(pageSize)` (default `20`–`50`) and cursor-based pagination (`startAfter(lastDocumentSnapshot)`).
5. **Single Local Database Rule:** When durable local queues are introduced (Phase 4/5), CollTalk MUST use **one unified Room database (`CollTalkLocalDatabase`)** for message outbox, resumable upload drafts, and lightweight read-through cache—never separate ad-hoc databases per screen. Device-only UI preferences (such as `ThemeMode`) stay in DataStore.

---

## 4. Environment Isolation Strategy (Development / Staging / Production)

| Environment | Purpose | Firebase Backend | Demo Data | APK / Build Target |
|---|---|---|---|---|
| **Development** | Local automated tests, rules verification, emulator development | Firebase Emulator Suite (`firestore:8085`, `storage:9199`, `functions`) | Synthetic test fixtures inside `*.test.js` only | Local/CI unit & emulator test runs |
| **Staging** | Real cloud multi-phone testing with private tester accounts | Firebase project `gen-lang-client-0021037217` (current AI Studio provisioned project) | **Disabled (`false`)** — zero demo injection | `CollTalk-debug.apk` (`com.aistudio.colltalk.vqxkrm`) via GitHub Actions `android-ci.yml` |
| **Production** | Public Google Play launch with real university users | Dedicated production Firebase project + Play Integrity App Check + Blaze billing alerts | **Strictly Disabled (`false`)** | Signed `CollTalk-<ver>.aab` (`com.colltalk.app`, pending owner approval) via `play-release.yml` |

### 4.1 Environment Configuration Constraint Reconciliation
- **SRS Section 7 Recommendation:** Separate `devDebug`, `stagingDebug`, and `productionRelease` build variants/flavors.
- **AI Studio Container Build Constraint:** The AI Studio Android build environment explicitly prohibits adding Gradle `productFlavors` or modifying protected `signingConfigs` in `app/build.gradle.kts` during active AI Studio development.
- **Reconciled Implementation Plan:**
  1. During active AI Studio development, keep `debug` (= Staging cloud Firebase with **`includeDemoDataFallback = false`** by default, and emulator host override toggleable strictly via test instrumentation / `BuildConfig`) and `release` (= Production signed bundle).
  2. When migrating to the permanent Google Play package (`com.colltalk.app`) in the dedicated production Firebase project, isolate `google-services.json` and `firebase_applet_config.xml` via protected GitHub Actions `production` environment secrets (`GOOGLE_SERVICES_JSON_BASE64`, `UPLOAD_KEYSTORE_BASE64`) so debug/staging builds can **never** accidentally write to production Firebase data.

---

## 5. Sequential Implementation Roadmap (Following This Contract)

No uncontrolled big-bang rewrite will occur. Subsequent implementation prompts will execute strictly in order:
1. **Phase 0 (Current Turn — Completed Here):** Permanent SRS, Architecture, Schema Reconciliation, API Contracts, Security Model, Feature Registry, Traceability Matrix, Test Plan, and Release Documentation (`Gate A` + `Gate B`).
2. **Phase 1 — Demo Data Removal & Real Fresh-User Empty States:** Eliminate `DemoDataAdapter` from runtime user screens, fix `UserProfileDoc` clean defaults, add sealed `CollTalkError` handling, and verify clean fresh-user experience.
3. **Phase 2 — Authentication, Phone Auth, Account Linking & User Discovery:** Add `firebase-functions` Android SDK, wire `searchDiscoverableProfiles` / `discoverUser`, add Firebase Phone Auth + Google/Phone linking, structured `users/{uid}/settings/*`, `users/{uid}/devices/*`, and consent-gated HMAC `matchContacts`.
4. **Phase 3 — Real Social Graph & Academic Portfolio Profile:** Implement `follows/{edgeId}`, `connections/{connectionId}`, reconciled `blocks`, real avatar/cover uploads, and genuine Profile tabs (Posts, Projects, Achievements, Reputation).
5. **Phase 4 — Production Messaging Protocol & Offline Outbox:** Add `clientMessageId` idempotency, Room `OutboxMessageEntity`, recipient delivery & read acknowledgements (`deliveredAt`, `readAt`, cursors), `conversationIndex` maintenance, pagination, and cross-device verification.
6. **Phase 5 — Media Architecture, CameraX & Voice Recording:** Implement `media/{mediaId}` lifecycle, WorkManager resumable uploads, CameraX capture (`CAMERA`), AAC voice recording & playback (`RECORD_AUDIO`), and authenticated private downloads.
7. **Phase 6 — Authorized Social Feed, Stories & Universal Search:** Wire `getAuthorizedFeed`, `getAuthorizedStories`, real Story creation/viewers, post visibility enforcement, threaded comments, and real universal search.
8. **Phase 7 — Live Campus Institutional Ecosystem & Career Hub:** Connect Campus (`institutions`, `officialAnnouncements`, `communities`, `clubs`, `events`, `academicResources`) and Career Hub (`opportunities`, `placementDrives`, `projects`, `mentorship`, `sponsors`) to live Firestore + Cloud Functions.
9. **Phase 8 — Staging Cloud Deployment, Two-Phone Physical Acceptance & Play Release:** Deploy `storage.rules`, `firestore.indexes.json`, `functions/`, enable App Check, execute 21+ physical-device scenarios, migrate `applicationId` upon approval, and launch Internal → Closed → Production Play tracks.
