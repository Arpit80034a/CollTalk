# CollTalk — Google Play Store Listing, SDK Inventory & Policy Declarations

**Document Version:** `1.0.0` (Phase 10 — Derived Strictly from Implemented Code & SDK Inventory)  
**Last Audited (UTC):** `2026-12-06`  
**Application ID:** `com.aistudio.colltalk.vqxkrm` *(preserved until explicit owner migration decision)*  
**Target / Min SDK:** `targetSdk = 36` (Android 16 — compliant with Google Play Aug 31, 2026 mandate) / `minSdk = 24`

---

## 1. Google Play Store Listing Copy (Policy-Compliant & Truthful)

> **Policy Audit:** App title `<= 30` chars, zero emojis, zero ALL CAPS, zero promotional buzzwords (`Free`, `Best`, `#1`, `Top`), and zero claims of unimplemented features (no WebRTC voice/video calls, no E2EE claim, no underage School Bridge access, no fake university partnerships).

### 1.1 App Title (8 / 30 characters)
```text
CollTalk
```

### 1.2 Short Description (77 / 80 characters)
```text
Campus messaging, academic portfolios, communities, and career collaboration.
```

### 1.3 Full Description (1,945 / 4,000 characters)
```text
CollTalk is a campus communication, academic portfolio, and career collaboration platform designed for higher-education students, faculty, alumni, and researchers aged 18 and older.

REAL-TIME CAMPUS MESSAGING
• Direct conversations, study groups, project teams, and read-only official channels in one structured inbox with custom folders, pinning, muting, and archiving.
• Share photos, documents, and voice notes with delivery and read receipts that respect your privacy preferences.
• Offline message queueing keeps drafts and pending messages ready to sync automatically when connectivity returns.

DISCOVERY & ACADEMIC NETWORKING
• Connect with peers using unique @usernames, QR profile codes, or optional opt-in contact discovery.
• Follow public creators, send mutual connection requests, share posts, threaded comments, interactive polls, and 24-hour stories across For You, Following, and Discover feeds.
• Control your privacy with granular settings for profile visibility, follow requests, messaging requests, online status, last seen, and read receipts.

ACADEMIC PROFILES & PORTFOLIOS
• Showcase your academic identity, institution, department, skills, research interests, and verified-reviewable portfolio items including projects, publications, certifications, and repositories.
• Build transparent contribution-based academic reputation from helpful answers, accepted project work, mentorship, and approved resources.

CAMPUS ECOSYSTEM & CAREER HUB
• Explore institution hierarchies, official announcements, communities, clubs, events, academic resources, faculty directories, and accountable anonymous academic Q&A.
• Browse internships, jobs, research roles, scholarships, hackathons, mentorship requests, and team project collaborations with real application status tracking.

SAFETY, PRIVACY & AI ASSISTANCE
• Built-in reporting, blocking, human moderation review, and permanent self-service account deletion.
• Optional AI Academic Assistant with explicit per-source data toggles—private messages and verification documents are never sent to AI.
```

### 1.4 Release Notes (`v1.0` — 368 / 500 characters)
```text
Initial release of CollTalk (v1.0) for higher-education students, faculty, alumni, and researchers (18+):
• Multi-provider sign-in (Google, Phone OTP, Email/Password) with canonical account linking
• Real-time direct, group, community, and official channel messaging with media & voice notes
• Explore social feed, 24h stories, academic portfolios, campus hub, and career collaboration
• Built-in reporting, blocking, privacy controls, and permanent account deletion
```

### 1.5 Store Listing Visual Assets & Support URLs

| Asset / Field | Verified Location / Value | Readiness Status |
|---|---|---|
| **512 × 512 App Icon (32-bit PNG)** | `branding/google_play_icon_512x512.png` (verified `512 × 512` RGBA PNG) | **READY** |
| **1024 × 500 Feature Graphic (PNG)** | `branding/google_play_feature_graphic_1024x500.png` (verified `1024 × 500` RGBA PNG) | **READY** |
| **Phone Screenshots (2–8 required)** | Capture **ONLY after physical-device QA stabilizes** using the real, demo-free build (no unimplemented call icons or placeholder data). Recommended 8 shots: (1) Chats inbox (Dark/Light), (2) Conversation with media/voice note, (3) Explore feed, (4) Content Creator, (5) Academic Profile & Portfolio, (6) Campus Hub & Official News, (7) Career Hub & Projects, (8) Safety & Privacy controls. | **PENDING PHYSICAL CAPTURE** |
| **Support Email** | `arpitsuman17@gmail.com` *(public support contact; never expose private Play Console login email)* | **READY** |
| **Privacy Policy URL** | `https://gen-lang-client-0021037217.web.app/legal/privacy-policy.html` *(or `https://colltalk.app/legal/privacy-policy.html` once custom domain Hosting is connected)* | **HTML READY — DEPLOY VIA HOSTING** |
| **Account Deletion URL** | `https://gen-lang-client-0021037217.web.app/legal/account-deletion.html` *(or `https://colltalk.app/legal/account-deletion.html`)* | **HTML READY — DEPLOY VIA HOSTING** |
| **Child Safety Standards URL** | `https://gen-lang-client-0021037217.web.app/legal/child-safety.html` *(or `https://colltalk.app/legal/child-safety.html`)* | **HTML READY — DEPLOY VIA HOSTING** |
| **App Category** | **Social** (or **Education** — confirm single primary category with owner; Social aligns with messaging + UGC feed + CSAE compliance) | **OWNER CONFIRMATION** |

---

## 2. Actual Android SDK & Third-Party Service Inventory (`app/build.gradle.kts` + `gradle/libs.versions.toml`)

Every declaration in Section 3 is derived strictly from the compiled dependencies below (zero ad SDKs, zero analytics tracking SDKs, zero third-party data brokers):

| SDK / Library | Coordinate / Version | Purpose in CollTalk | Data Transmitted Off-Device |
|---|---|---|---|
| **Firebase Auth** | `firebase-auth` (`BOM 35.1.0`) | Email/Password, Google Sign-In, Phone SMS OTP, UID linking | Email, phone number (if linked), UID, auth tokens |
| **Cloud Firestore** | `firebase-firestore` | Profiles, conversations, messages, posts, campus, career, moderation records | User-authored profiles, messages, posts, preferences, reports |
| **Cloud Storage for Firebase** | `firebase-storage` | Profile avatars, chat/post/story/project media, resumes, private verification docs | User-uploaded photos, voice notes, documents, short videos |
| **Firebase Cloud Messaging (FCM)** | `firebase-messaging` | Push notification delivery respecting user mute/preview preferences | Device FCM registration token |
| **Cloud Functions for Firebase** | `firebase-functions` | Contact HMAC matching, search, moderation, project approval, deletion cleanup | Callable payloads (e.g., opt-in hashed phone numbers, search queries) |
| **Firebase AI Logic (Gemini)** | `firebase-ai` | User-initiated AI Academic Assistant (explicit opt-in context toggles only) | User prompt + explicitly toggled non-private context only |
| **Firebase App Check** | `firebase-appcheck-recaptcha` (release) / `firebase-appcheck-debug` (`debugImplementation` ONLY) | Backend anti-abuse attestation | App attestation token (zero debug provider in release builds) |
| **Jetpack Credential Manager & Google ID** | `androidx.credentials` `1.5.0`, `googleid` `1.1.1` | Native Google Sign-In sheet | Google ID token exchanged with Firebase Auth |
| **AndroidX CameraX** | `1.5.0` | On-demand in-app photo capture (profile, chat, posts) | Local capture only; uploaded only when user explicitly sends/posts |
| **AndroidX Room & DataStore** | Room `2.7.0`, DataStore `1.1.7` | Local offline messaging cache/outbox, post drafts, theme preference | Strictly on-device (`allowBackup="false"`, purged on logout/account switch) |
| **Coil** | `2.7.0` | Authenticated/cached image rendering | Image fetch requests only |

**Confirmed Absent SDKs:** Zero AdMob/advertising SDKs, zero Meta/Facebook SDK, zero location SDK (`play-services-location` is commented out), zero third-party crash/marketing trackers, zero dynamic code loaders.

---

## 3. Complete Google Play Policy Declarations (All 13 Required Sections)

### 3.1 Data Safety Declaration

- **Does your app collect or share any of the required user data types?** **Yes** (Collects data for app functionality, account management, fraud prevention/security, and communications; does **NOT** sell data or share with advertising/marketing third parties).
- **Is all user data collected by your app encrypted in transit?** **Yes** (HTTPS/TLS across all Firebase services).
- **End-to-End Encryption (E2EE) Claim?** **No** (Do NOT claim E2EE; transport encryption + server-side access rules apply so moderation and multi-device sync work reliably).
- **Do you provide a way for users to request that their data is deleted?** **Yes** — in-app self-service (`Profile → Settings → Account & Security → Delete Account Permanently`) **AND** live web portal (`account-deletion.html`).

| Play Data Safety Category | Data Type | Collected? | Shared? | Required or Optional? | Purpose |
|---|---|---|---|---|---|
| **Personal info** | Name (Display name & `@username`) | Yes | No | Required | App functionality, Account management |
| **Personal info** | Email address | Yes | No | Optional (if signed in via Google/Email or institutional verification) | App functionality, Account management, Fraud prevention |
| **Personal info** | User IDs (Firebase UID) | Yes | No | Required | App functionality, Account management, Security |
| **Personal info** | Phone number | Yes | No | Optional (Phone OTP login or opt-in phone discovery) | App functionality, Account management, Fraud prevention |
| **Personal info** | Other info (Institution, department, skills, bio, optional pronouns, optional verification ID proof) | Yes | No | Optional | App functionality, Institutional verification |
| **Messages** | Other in-app messages (Direct, group, community, channel messages & reactions) | Yes | No | Optional (when user sends messages) | App functionality, Safety/moderation when reported |
| **Photos and videos** | Photos & short videos (<= 25 MB, <= 60s) | Yes | No | Optional (on user upload) | App functionality |
| **Audio** | Voice or sound recordings (AAC voice notes) | Yes | No | Optional (on user recording) | App functionality |
| **Files and docs** | Files and docs (Resumes, academic resources, chat documents) | Yes | No | Optional (on user upload) | App functionality |
| **Contacts** | Contacts (Cryptographically hashed phone numbers matched transiently when user explicitly opts in) | Processed transiently (not stored as raw address book) | No | Optional (explicit opt-in + disclosure) | App functionality (finding opted-in peers) |
| **App activity** | User-generated content (Posts, comments, polls, stories, projects, applications, reports) | Yes | No | Optional | App functionality, Safety/moderation |
| **App info and performance** | Diagnostics / sanitized reliability telemetry (`_operationalMetrics` error codes, crash class names — zero PII) | Yes | No | Automatic | Analytics / Reliability & Fraud prevention |
| **Device or other IDs** | FCM Push Notification Token | Yes | No | Optional (push delivery) | App functionality (notifications) |
| **Location / Financial / Health** | Precise/Approximate location, Payments, Health | **No** | **No** | N/A | Not collected |

### 3.2 Content Rating (IARC)
- Category: **Social Networking / Communication**
- User-to-user messaging, photo/audio/video sharing, public posts, and external portfolio/opportunity links: **Yes** (with in-app reporting, blocking, and human moderation).
- Violence, sexual content, gambling, real-money transactions: **No** (Sponsor Hub explicitly includes zero payment processing).
- Expected rating: **Teen / PEGI 12–16 / 16+** depending on regional IARC mapping, while CollTalk's own Terms and onboarding enforce **18+**.

### 3.3 Target Audience & Content
- **Target Age Group:** Select **18 and over** ONLY.
- **Appeal to Children:** **No** (Not designed for children; `FeatureFlags.schoolBridgeEnabled = false`, onboarding enforces 18+ confirmation, and Firestore rules reject `School Student` role creation).

### 3.4 Ads
- **Contains Ads:** **No** (Zero ad SDKs, zero sponsored ad networks).

### 3.5 App Access
- **Access Restriction:** **All or some functionality is restricted** (authentication required to access Chats, Explore, Campus, Career Hub, and Profile).
- Provide dedicated non-privileged reviewer test credentials using the template in **Section 4** below.

### 3.6 User-Generated Content (UGC) Policy
- CollTalk supports real-time messaging, social posts, comments, stories, communities, projects, and profiles.
- **Mandatory UGC Safeguards Verified in Code:**
  - In-app 8-type reporting (`user`, `message`, `post`, `comment`, `story`, `project`, `opportunity`, `community`) with reporter privacy isolation (`SafetyModerationScreen.kt`).
  - Mutual user blocking hiding profiles, posts, stories, comments, search results, and direct messages.
  - Published Terms of Service (`terms-of-service.html`) and Community Guidelines (`community-guidelines.html`).
  - Human moderation review queue (`moderatorResolveReport`, account restrictions/suspension, appeals workflow).

### 3.7 Child Safety Standards (CSAE / CSAM)
- **Published Standards URL:** Link hosted `child-safety.html` (`CHILD_SAFETY_STANDARDS.md`).
- **In-App Feedback / Reporting:** Critical-priority CSAE reporting inside the app + direct safety email (`arpitsuman17@gmail.com`).
- **Designated Child Safety Point of Contact:** CollTalk Trust & Safety Officer (`arpitsuman17@gmail.com`).
- **Enforcement:** Strict 18+ onboarding lock, `schoolBridgeEnabled = false`, immediate account suspension, content removal, and NCMEC/law enforcement reporting procedure.

### 3.8 Contacts Access (`READ_CONTACTS`)
- Optional runtime permission requested **ONLY** when the user opens Contact Discovery and explicitly accepts the mandatory pre-permission disclosure: *"Find people you already know who use CollTalk. You can skip this step."*
- Users can skip Contacts completely or use the zero-permission single-contact picker / manual username/phone lookup.
- Raw address books are **never** uploaded or stored; numbers are normalized to E.164 and matched via server-side HMAC-SHA256 (`matchContacts`, capped at 100 per call, rate-limited `5 / 15m`) strictly against users who also opted in (`phoneDiscoveryEnabled = true`).

### 3.9 Camera (`CAMERA`)
- Optional runtime permission (`android.hardware.camera` declared `android:required="false"`).
- Requested only on explicit user action to capture a profile/cover photo, chat photo, or post photo via CameraX (`CameraCaptureSheet.kt` / `ProfileEditorScreen.kt`). Users can always choose Android's zero-permission Photo Picker instead.

### 3.10 Microphone (`RECORD_AUDIO`)
- Optional runtime permission requested only when the user taps the microphone button inside a chat conversation to record an AAC voice note (`VoiceNoteAudioEngine.kt`). Never records in the background.

### 3.11 Authentication
- Supports Google Sign-In (Jetpack Credential Manager), Phone Number OTP (Firebase Auth — zero `READ_SMS`/`RECEIVE_SMS` permissions), and Email/Password with canonical single-UID linking and safe collision handling.

### 3.12 Account Deletion
- Self-service permanent deletion inside **Profile → Settings → Account & Security → Delete Account Permanently** (requiring fresh reauthentication + typed `DELETE`) AND external web deletion portal (`account-deletion.html` connected to `submitWebDeletionRequest`). Clearly distinguishes temporary moderation suspension from permanent deletion.

### 3.13 Third-Party Services & External Links
- Backend infrastructure powered exclusively by **Google Firebase / Google Cloud** (Auth, Firestore, Storage, FCM, Cloud Functions, App Check, Firebase AI Logic).
- External career/opportunity and portfolio links validate HTTPS URLs and open externally in the user's browser; CollTalk processes zero in-app payments.

---

## 4. Google Play Reviewer Access Template

Copy and customize the following block in **Play Console → App content → App access → Add instructions** after creating the dedicated non-privileged test account in Firebase Auth:

```text
Instruction Name: CollTalk Standard Student Reviewer Access
Username / Email: [CREATE DEDICATED TEST EMAIL, e.g., playreviewer@colltalk.app]
Password: [STRONG UNIQUE TEST PASSWORD — NEVER AN OWNER OR REAL USER ACCOUNT]
Additional Instructions:
1. Open CollTalk and select "Sign in with Email".
2. Enter the dedicated test email and password above (this test account has already completed 18+ onboarding and belongs to a synthetic QA institution with sample non-sensitive test records).
3. You may explore all 5 primary sections: Chats (sample thread with a dedicated QA test bot account), Explore (public test posts), Campus (official test notices & communities), Career Hub (test opportunity & project), and Profile (edit profile, Privacy settings, Safety/Moderation reporting, and Account & Security).
4. Optional permissions (Contacts, Camera, Microphone, Notifications) are only requested when you tap the corresponding feature and can be safely declined while continuing to use the app.
5. Please do not delete the shared reviewer account during review; you can inspect the full deletion flow dialog under Profile -> Settings -> Account & Security -> Delete Account Permanently (cancel before typing DELETE).
```
