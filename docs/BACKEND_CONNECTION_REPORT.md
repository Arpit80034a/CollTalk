# CollTalk — Phase 0 Backend Connection Report

**Document Version:** `1.0.0`  
**Audit Date (UTC):** `2026-12-05`  
**Configuration Sources Audited:** `app/google-services.json`, `app/src/main/res/values/firebase_applet_config.xml`, `app/build.gradle.kts`, `firebase.json`, `firestore.rules`, `storage.rules`, `functions/index.js`, `AppCheckHelper.kt`, `CollTalkRepository.kt`, and `DevelopmentDiagnosticsScreen.kt`.

---

## 1. Active Runtime Backend Configuration Matrix

| Parameter | Audited Value | Verification Source | Notes / Security Posture |
|---|---|---|---|
| **Firebase Project ID** | `gen-lang-client-0021037217` | `app/google-services.json`, `firebase_applet_config.xml` | Real provisioned Firebase project (not placeholder). |
| **Firebase Project Number** | `143742368347` | `app/google-services.json` | Matches OAuth & FCM sender configuration. |
| **Android `applicationId`** | `com.aistudio.colltalk.vqxkrm` | `app/build.gradle.kts`, `app/google-services.json` | Matches registered Android OAuth client & SHA-1 certificate (`2aa52bcc36a8d3b664dc9fe212be85063dc228e8`). Permanent rename to `com.colltalk.app` deferred to Phase 8. |
| **Android `namespace`** | `com.example` | `app/build.gradle.kts` | Preserved unchanged to maintain `R` class & package paths. |
| **Authentication Provider(s)** | **Google Sign-In** (Jetpack `CredentialManager` -> `FirebaseAuth`) | `GoogleAuthHelper.kt`, `AuthAndOnboardingScreen.kt` | Anonymous sign-in is strictly prohibited and absent. Phone Auth (OTP) & Provider Linking scheduled for Phase 1/2. |
| **Primary Cloud Firestore Database ID** | `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` | `.firebaserc`, `firebase.json`, `firebase_applet_config.xml`, `functions/index.js`, `CollTalkRepository.kt` | Named database strictly aligned across Android, Cloud Functions, and Firebase config (enforced by `config.test.js`). |
| **Secondary `(default)` Firestore DB** | `(default)` (non-PII authorization mirror only) | `storage.rules`, `functions/index.js` | Required by Firebase Storage Rules v2 cross-service `firestore.get()`; kept in sync by 12 `mirror*Auth` Cloud Functions triggers. |
| **Cloud Storage Bucket & Paths** | `gen-lang-client-0021037217.firebasestorage.app` | `app/google-services.json`, `storage.rules`, `StorageRepository.kt` | Canonical Phase 1 paths (`profiles/`, `conversations/`, `posts/`, `stories/`, `projects/`, `institutions/.../resources/`, `verification/`) with zero permanent public download tokens on private chats, stories, institution resources, or verification proofs. Live `storage.rules` deploy requires Blaze + `firebase-deploy.yml`. |
| **Cloud Functions Region & APIs** | `us-central1` | `functions/index.js`, `functions/handlers.js`, `DevelopmentDiagnosticsScreen.kt` | Separated into User-Accessible Callables (`getAuthorizedFeed`, `getAuthorizedStories`, `searchDiscoverableProfiles`, `initializeMediaUpload`, `finalizeMediaUpload`, `purgeUserData`) and Privileged Admin/Reviewer/Moderator Callables (`reviewVerificationRequest`, `requestModeratedMediaAccess`, `adminManageInstitution`, `adminPublishOfficialContent`, `moderatorResolveReport`, `adminRunBackgroundCleanup`). Live deploy requires Blaze + `firebase-deploy.yml`. |
| **Firebase AI Logic** | `Firebase.ai` (`gemini-2.5-flash` with fallback) | `AiAssistantRepository.kt` | Zero hardcoded API key in code or `.env`. |
| **Firebase App Check** | `DebugAppCheckProviderFactory` (DEBUG builds) / `PlayIntegrityAppCheckProviderFactory` (RELEASE builds) | `AppCheckHelper.kt`, `functions/index.js` (`ENFORCE_APP_CHECK`) | Initialized in `CollTalkApplication.onCreate()`. Play Integrity enforcement in Firebase Console scheduled prior to public launch. |
| **Environment** | `DEBUG` (`BuildConfig.DEBUG == true`) / `RELEASE` (`BuildConfig.DEBUG == false`) | `app/build.gradle.kts`, `FeatureFlags.kt`, `.firebaserc` | Demo data fallback is `false` in **both** environments (`FeatureFlags.includeDemoDataFallback = false`). |
| **Firestore Security Rules & Indexes** | Phase 1 canonical rules (`schemaVersion: 2`, 21 composite indexes) | `firestore.rules`, `firestore.indexes.json`, `firestore.test.js`, `phase1.integration.test.js` | Verified against Firebase Local Emulator Suite (including 3-user User A / User B / User C suite) & `firestore.rules` deployed live to `gen-lang-client-0021037217`. |

---

## 2. Fresh Account Cloud Initialization Contract (Phase 0)

When a new user completes Google Sign-In, `CollTalkRepository.ensureProfileExists()` executes an idempotent initialization sequence:

1. Checks `users/{uid}` in Firestore database `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`:
   - If the document already exists, **never overwrites** user-entered fields.
   - If absent, creates a clean `users/{uid}` document with `fullName` from Firebase Auth displayName (or `""`), `username = ""`, `institution = ""`, `institutionId = ""`, `campus = ""`, `faculty = ""`, `department = ""`, `programme = ""`, `graduationYear = ""`, `bio = ""`, `githubUrl = ""`, `skills = []`, `interests = []`, `role = "student"`, `verificationStatus = "unverified"`, `onboardingCompleted = false`, and `discoverable = true`.
2. Checks `publicProfiles/{uid}`:
   - If absent, mirrors clean non-PII fields without fabricating `"Student Researcher"` or `"University of Delhi"`.
3. Initializes owner-only structured settings under `users/{uid}/settings/` **only when each document does not already exist**:
   - `users/{uid}/settings/privacy` (`profileVisibility`, `allowDirectMessagesFrom`, `showReadReceipts`, `showTypingIndicators`, `discoverableByUsername`, `discoverableByContacts`)
   - `users/{uid}/settings/notifications` (`pushEnabled`, `directMessagesEnabled`, `groupMessagesEnabled`, `mentionsEnabled`, `officialNewsEnabled`, `careerAlertsEnabled`, `showMessagePreview`)
   - `users/{uid}/settings/preferences` (`themeMode = "system"`, `compactChatDensity = false`, `autoDownloadMediaOnWifi = true`)

---

## 3. DEBUG-Only Development Diagnostics Screen

**Location:** `app/src/main/java/com/example/ui/screens/DevelopmentDiagnosticsScreen.kt`  
**Access Path:** `Profile → Settings → Development Diagnostics`  
**Build Gate:** Strictly gated by `FeatureFlags.diagnosticsEnabled` (`BuildConfig.DEBUG`). Completely omitted from release APKs.

### Displayed Fields (100% Non-Sensitive)
- Build Environment (`DEBUG`), Version Name/Code, and `applicationId`
- Firebase Project ID (`gen-lang-client-0021037217`)
- Auth State (`Signed In` / `Signed Out`), Signed-In Provider IDs (e.g., `google.com`), and redacted UID preview
- Firestore Database ID (`ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`)
- Storage Bucket (`gen-lang-client-0021037217.firebasestorage.app`)
- Cloud Functions Region (`us-central1`)
- App Check Mode (`DebugAppCheckProviderFactory` vs `PlayIntegrityAppCheckProviderFactory`)
- Demo Fallback Flag (`DISABLED`)
- **Live Connection Test Button (`Test Firestore Connection`):** Executes `CollTalkRepository.verifyBackendConnection()`, performing an authenticated owner-scoped read on `users/{uid}` and `users/{uid}/settings/privacy` and reporting round-trip latency in milliseconds or a standardized `CollTalkError` code.

### Security Guarantee
- **Zero secrets exposed:** Never reads or displays API keys, OAuth client secrets, Firebase ID tokens, FCM registration tokens, or App Check debug tokens.
