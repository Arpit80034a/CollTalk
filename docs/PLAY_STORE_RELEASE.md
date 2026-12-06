# CollTalk — Phase 10 Google Play Release Engineering Runbook

**Document Version:** `2.0.0` (Phase 10 — Google Play Release Engineering)  
**Last Updated (UTC):** `2026-12-06`  
**Owner Play Console Account:** `thebrilliantidiot1817@gmail.com` *(existing developer account — NEVER create a second developer account, NEVER request or store its password/2FA codes, and NEVER expose the private Play Console login email inside public store listings or app source code)*  
**Current Package (`applicationId`):** `com.aistudio.colltalk.vqxkrm` *(preserved automatically; do NOT mutate without explicit owner migration sign-off)*  
**Current Release Status:** **RELEASE ENGINEERING PIPELINE & POLICY PACKAGE READY — BLOCKED FROM PRODUCTION PUBLISH UNTIL EXTERNAL BLAZE DEPLOY, PHYSICAL QA, PLAY SIGNING, AND OWNER APPROVAL**

---

## 1. Existing Developer Account Review (`thebrilliantidiot1817@gmail.com`)

Before uploading any bundle, the application owner must sign directly into **Google Play Console** (`https://play.google.com/console`) using the existing developer account (`thebrilliantidiot1817@gmail.com`) and verify every item below:

| Check | Where in Play Console | What to Verify | Action if Incomplete |
|---|---|---|---|
| **Account Type** | **Account details** | Confirm whether the account is a **Personal** or **Organization** developer account and note its creation date (before vs. after **November 13, 2023**). | Determines mandatory Closed Testing rules (Section 9). |
| **Developer Identity Verification** | **Account details → Verification** | Confirm developer legal identity, address, and payment profile status show **Verified / Active**. | Complete Play Console identity verification before creating production releases. |
| **Contact Verification** | **Account details → Developer contact** | Confirm contact email and phone number are verified and separate public support contact (`arpitsuman17@gmail.com`) is ready for the store listing. | Verify email/phone via Play Console confirmation prompts. |
| **Application Creation Status** | **All apps** | Check whether an existing **CollTalk** app entry already exists and record its exact package name. | If an app already exists under `com.aistudio.colltalk.vqxkrm`, preserve that package ID (Section 2). |
| **Production Access Eligibility** | **Dashboard → Production** | Check whether the Production track is immediately available or gated behind the Personal account closed testing requirement. | Follow Section 9 if gated. |
| **Outstanding Play Console Notices** | **Policy and programmes → Policy status** & **Inbox** | Confirm zero unresolved account holds, tax/D-U-N-S prompts, or policy warnings. | Resolve all console notices before uploading an AAB. |

---

## 2. Permanent Application Identity Decision (`com.aistudio.colltalk.vqxkrm` vs. `com.colltalk.app`)

Google Play locks an application's package name (`applicationId`) **permanently** the moment the first `.aab` or `.apk` is uploaded to any track (including Internal Testing). CollTalk intentionally **does NOT auto-rename** its package.

### Decision Matrix

| Scenario | Recommended Decision | Required Action |
|---|---|---|
| **A. A Play Console app already exists under `com.aistudio.colltalk.vqxkrm`** | **Preserve `com.aistudio.colltalk.vqxkrm`** | Keep `app/build.gradle.kts`, `app/google-services.json`, and `public/.well-known/assetlinks.json` as-is unless a formal multi-app migration is planned. |
| **B. No Play Console app has ever been uploaded AND owner explicitly approves permanent brand package** | **Migrate to `com.colltalk.app` BEFORE first Play upload** | Complete every coordinated step below in a single tracked PR, re-run all CI gates, and test on physical devices before uploading to Play Console. |

### Coordinated Migration Checklist (Execute ONLY if Owner Approves Scenario B)

1. **Android Gradle (`app/build.gradle.kts`):** Update `defaultConfig.applicationId` from `"com.aistudio.colltalk.vqxkrm"` to `"com.colltalk.app"` (keep `namespace = "com.example"` unchanged to preserve R-class and package directories).
2. **FileProvider & Manifest:** Confirm `AndroidManifest.xml` continues using `${applicationId}.fileprovider` (already parameterized).
3. **Firebase Project Registration:** In Firebase Console → **Project settings → Your apps → Add Android app**, register `com.colltalk.app` with:
   - Debug certificate SHA-1 & SHA-256 (for testing builds)
   - Production **Upload Key** SHA-1 & SHA-256 (Section 3)
   - Google Play **App Signing Key** SHA-1 & SHA-256 (Section 8)
4. **Replace `google-services.json`:** Download the updated `google-services.json` containing the `com.colltalk.app` Android OAuth clients and store it in the protected GitHub `production` environment secret `GOOGLE_SERVICES_JSON_PRODUCTION_BASE64` (and staging config as applicable).
5. **App Check & Play Integrity:** Link the `com.colltalk.app` Android app to **Play Integrity** in Firebase Console → **App Check**.
6. **Android App Links (`public/.well-known/assetlinks.json`):** Update `"package_name"` to `"com.colltalk.app"`, insert the Play App Signing SHA-256 fingerprint, and redeploy Firebase Hosting.
7. **Update Automated Assertions:** Update `phase10.release_readiness.test.js` and `Phase10ReleaseReadinessTest.kt` to assert `com.colltalk.app`.

---

## 3. Release Signing, Google Play App Signing & GitHub Secrets

CollTalk strictly separates ordinary debug signing (`debug.keystore`) from Google Play upload signing (`my-upload-key.jks`, alias `upload`). **Never commit upload keystores or passwords to Git, and never reuse `debug.keystore` for Google Play releases.**

### 3.1 Generate Protected Upload Keystore (Run Offline on Owner Machine)

```bash
keytool -genkeypair -v \
  -keystore colltalk-upload-key.jks \
  -storetype PKCS12 \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -alias upload \
  -dname "CN=CollTalk Release, OU=Mobile Engineering, O=CollTalk, C=IN"
```

1. Store `colltalk-upload-key.jks`, `STORE_PASSWORD`, and `KEY_PASSWORD` in at least two independent encrypted offline backups (e.g., hardware-backed password manager + encrypted offline archive).
2. Record the **Upload Certificate** SHA-1 and SHA-256:
   ```bash
   keytool -list -v -keystore colltalk-upload-key.jks -alias upload | grep -E "Alias name:|Owner:|SHA1:|SHA256:"
   ```
3. Base64-encode the keystore for GitHub Secrets (single line, no line wraps):
   ```bash
   base64 -w 0 colltalk-upload-key.jks > /tmp/upload_keystore.b64
   ```
   Copy the output into GitHub Secrets and immediately shred `/tmp/upload_keystore.b64`.

### 3.2 Configure Protected GitHub `production` Environment Secrets

In GitHub (`https://github.com/Arpit80034a/CollTalk/settings/environments`):
1. Create or open the **`production`** Environment and enable **Required reviewers** (assign the application owner so no production release workflow can run without explicit approval).
2. Add the following **Environment Secrets** inside `production`:
   - `UPLOAD_KEYSTORE_BASE64`: Base64 string of `colltalk-upload-key.jks` (must contain alias `upload`).
   - `STORE_PASSWORD`: Keystore password.
   - `KEY_PASSWORD`: Key password for alias `upload`.
   - `GOOGLE_SERVICES_JSON_PRODUCTION_BASE64` *(optional if repo already carries production config; mandatory when using a dedicated production Firebase project)*: Base64 string of the production `app/google-services.json`.
   - `FIREBASE_SERVICE_ACCOUNT_PRODUCTION` & `FIREBASE_PROJECT_PRODUCTION` *(for `.github/workflows/firebase-deploy.yml`)*.

### 3.3 Enroll in Google Play App Signing

1. In Play Console → **Create app** (or open existing CollTalk entry) → **Setup → App signing**.
2. Opt in to **Google Play App Signing** (mandatory for new apps published as `.aab`).
3. Let Google manage and protect the **App signing key**; your `colltalk-upload-key.jks` acts as the **Upload key**.
4. Immediately copy Google's generated **App signing key SHA-1 and SHA-256** and add them to:
   - Firebase Console → Project settings → Android app → **SHA certificate fingerprints** (required for Google Sign-In and Phone Auth OTP on Play-installed builds)
   - Firebase Console → **App Check → Play Integrity**
   - `public/.well-known/assetlinks.json` (SHA-256 fingerprint for `https://colltalk.app/@*` App Links)

---

## 4. Generating & Verifying `CollTalk-release.aab` via GitHub Actions

Release artifacts are built exclusively via the manual workflow **`.github/workflows/play-release.yml`** (`Build Signed Google Play Release (Manual)`). This workflow **never** runs automatically on push and **never** auto-publishes to Google Play.

### 4.1 Triggering the Manual Release Build

1. Open GitHub → **Actions → Build Signed Google Play Release (Manual) → Run workflow**.
2. Enter `release_version` (e.g., `v1.0.0`) and a concise `release_notes_summary`.
3. Approve the `production` environment deployment prompt as the application owner.
4. Confirm both jobs pass green:
   - **`Gate — Firebase Security, Phase 1–9 E2E, Functions & Release Policy Suites`** (`110 / 110` Firebase/Node tests including `phase10.release_readiness.test.js`)
   - **`Build & Verify Signed CollTalk-release.aab + APK (No Auto-Publish)`** (`69 / 69` Android JVM/Robolectric tests, `0` Lint errors, signed `.aab` + `.apk` verification)
5. Download the **`CollTalk-Signed-Release`** artifact containing:
   - **`CollTalk-release.aab`** (upload to Google Play Console)
   - **`CollTalk-release.apk`** (signed controlled-distribution verification APK)
   - **`release-checksums.sha256`**
   - **`signing-verification.txt`**
   - **`release-verification-report.txt`**

### 4.2 Automated & Manual Binary Verification Matrix

| Verification Item | Requirement | CollTalk Verified State |
|---|---|---|
| **Application ID** | Matches approved permanent identity | `com.aistudio.colltalk.vqxkrm` (verified by `aapt2` & `google-services.json` check) |
| **Version Name / Code** | Monotonically increasing per Play upload | `1.0` / `versionCode = 1` (increment `versionCode` on every subsequent Play upload) |
| **Signing Certificate** | Protected Upload Key (`alias = upload`), NEVER debug cert | Workflow hard-fails if SHA-256 matches `debug.keystore` or owner contains `Android Debug` |
| **Target SDK (Google Play Policy)** | **Android 16 (API 36)** required for new apps & updates effective **August 31, 2026** *(official Google Play Target API Level Policy)* | **`targetSdk = 36`** (`compileSdk = 36.1`) — **COMPLIANT** |
| **Minimum SDK** | Android 7.0+ | **`minSdk = 24`** |
| **Production Firebase Config** | Valid non-placeholder project & matching `package_name` | Verified by `Validate Production Firebase Configuration` step |
| **No Dev-Only Endpoints** | Zero `localhost` / `127.0.0.1` / `10.0.2.2` / `useEmulator` in release code | Enforced by `phase10.release_readiness.test.js` |
| **No Demonstration Content** | Zero demo fallback data or mock accounts | `FeatureFlags.includeDemoDataFallback = false`; zero `DemoDataAdapter` runtime references |
| **No Debug Attestation** | Zero `DebugAppCheckProviderFactory` symbols & `debuggable = false` | Enforced by `debugImplementation` split + DEX bytecode grep in `play-release.yml` |
| **No Broad/Prohibited Permissions** | Zero `READ_MEDIA_*`, `READ_EXTERNAL_STORAGE`, `READ_SMS`, `QUERY_ALL_PACKAGES` | Enforced by `Phase10ReleaseReadinessTest` & `phase10.release_readiness.test.js` |

---

## 5. Store Listing Preparation & Policy Declarations

All Play Console Store Listing copy (Title, 77-char Short Description, truthful Full Description, Release Notes), graphic asset verification (`branding/google_play_icon_512x512.png`, `branding/google_play_feature_graphic_1024x500.png`), physical screenshot capture plan (no unimplemented features), complete SDK inventory, **all 13 Play Console Policy Declarations** (Data Safety, Content Rating, Target Audience, Ads, App Access, UGC, Child Safety, Contacts, Camera, Microphone, Authentication, Account Deletion, Third-Party Services), and **Google Play Reviewer Access instructions** are maintained in:

- **`docs/PLAY_STORE_LISTING_AND_POLICY.md`**

---

## 6. Reviewer Access Protocol (Play Console → App content → App access)

1. Before submitting to Closed Testing or Production, create **one dedicated non-privileged reviewer test account** in Firebase Authentication (Email + Password) with a clean, pre-onboarded 18+ academic profile (e.g., `reviewer.qa@colltalk.app` or a dedicated owner-controlled test inbox — **never** an admin/moderator account and **never** a real student account).
2. Populate only safe, synthetic QA records linked strictly to that reviewer account (for example, one test conversation with a second QA bot/test account and one sample public community post) so Google Play reviewers can exercise Chats, Explore, Campus, Career Hub, Profile, Reporting, and Settings without accessing any real student messages or verification documents.
3. Paste the exact reviewer instructions from `docs/PLAY_STORE_LISTING_AND_POLICY.md` Section 5 into **Play Console → App content → App access**.
4. **Never** provide real student credentials, live private conversations, or student ID documents to reviewers. Disable or rotate the reviewer test account after review cycles if no longer needed for updates.

---

## 7. Internal Testing Track Checklist

1. In Play Console → **Test and release → Testing → Internal testing → Create new release**.
2. Upload the verified **`CollTalk-release.aab`** downloaded from the green `play-release.yml` artifact.
3. Add release notes (`docs/PLAY_STORE_LISTING_AND_POLICY.md` Section 1.4), save, and roll out to the Internal testing track.
4. Under the **Testers** tab, create a trusted tester email list (owner + QA devices) and copy the **Join on Android / Join on the web** opt-in link.
5. Uninstall any local debug APK from the test smartphones, open the Play opt-in link, install the **Play-distributed** version of CollTalk, and verify every item below on real hardware:

| # | Internal Play-Distributed Verification Check | Expected Result | Status |
|---|---|---|---|
| 1 | **Google Play App Signing** | Installed binary matches Play App Signing SHA-256 certificate | `PENDING` |
| 2 | **Firebase Authentication (Google + Email)** | Google Sign-In succeeds with Play App Signing SHA-1 registered in Firebase | `PENDING` |
| 3 | **Phone OTP Verification** | Real SMS OTP delivers and verifies via Play Integrity (zero reCAPTCHA fallback failure) | `PENDING` |
| 4 | **Real-Time Messaging** | Two physical devices exchange messages, delivery/read receipts, and typing updates across networks | `PENDING` |
| 5 | **Media Uploads** | Photo Picker, CameraX capture, AAC voice notes, and SAF documents upload & render via private Storage rules | `PENDING` |
| 6 | **Push Notifications (FCM)** | Background/killed-app FCM notifications arrive, respect mute/preview privacy, and deep-link to chat | `PENDING` |
| 7 | **Social Posts & Moderation** | Post creation, comments, reactions, follow/connect, block, and UGC report work end-to-end | `PENDING` |
| 8 | **Account Deletion** | Reauthenticated in-app permanent deletion purges Auth + Firestore + Storage cleanly; web deletion portal creates `DEL-...` ticket | `PENDING` |
| 9 | **Firebase App Check** | Production attestation tokens accepted with zero `401/403` errors and zero debug provider usage | `PENDING` |

---

## 8. Closed Testing Track Requirements & Execution

Per official **Google Play Console policy** for personal developer accounts created **after November 13, 2023**:
- **Minimum Testers:** At least **12 testers** must be opted in.
- **Continuous Duration:** Testers must remain continuously opted in for at least **14 consecutive days** before the developer can apply for Production access.
- **Verification Rule:** Confirm the exact requirement displayed on the Play Console **Dashboard** for `thebrilliantidiot1817@gmail.com` (Organization accounts and personal accounts created on or before November 13, 2023 may have different eligibility rules).

### Genuine Closed Testing Execution Protocol

1. Recruit **15–20 genuine testers** (buffer above 12 so occasional dropouts never reset the 14-day clock) via Google Groups or direct tester list in Play Console → **Closed testing**.
2. Share the Play Console opt-in link directly (Google does not automatically notify testers) and verify testers click **"Become a tester"** and install CollTalk from Google Play.
3. Maintain real, authentic usage across all 14 days — **never** purchase fake testers or fabricate participation.
4. Collect genuine feedback (crashes, UI polish, onboarding friction, latency, notifications), ship incremental bug-fix `.aab` updates (`versionCode` 2, 3, ...) via `play-release.yml`, and verify Android Vitals stays within production targets (`crash-free sessions >= 99.5%`, `ANR rate < 0.47%`).

---

## 9. Production Release & Staged Rollout (Owner Authorization Required)

1. **Apply for Production Access (if Personal account):** Once Play Console confirms the 14-day / 12-tester closed test requirement is satisfied, complete the Play Console Production Access questionnaire honestly referencing your actual closed-test feedback, fixes shipped, and Android Vitals metrics.
2. **Final Policy & Binary Gate:** Confirm:
   - `DEVICE_TEST_REPORT.md` has `21 / 21` physical scenarios passing + real physical benchmarks recorded.
   - `docs/RELEASE_CANDIDATE_REPORT.md` has Owner Approval Sign-Off completed.
   - Live Firebase Production backend (`firestore.rules`, `firestore.indexes.json`, `storage.rules`, `functions/`, `hosting`) is deployed and verified.
   - All hosted legal HTTPS URLs return HTTP `200 OK` without placeholders.
3. **Staged Production Rollout (Manual Only):**
   - Promote the verified `.aab` to Production at **5%** staged rollout for 48 hours.
   - Inspect Android Vitals, Cloud Functions 5xx logs, `_operationalMetrics`, and billing telemetry.
   - Expand progressively: **5% → 20% → 50% → 100%** ONLY with explicit application owner authorization at each stage.
   - **Never** enable automatic publishing or CI-driven Play uploads without owner sign-off.

---

## 10. Post-Launch Operations & Hard Pre-Marketing Gate

Complete post-launch operational runbooks (Crash/ANR monitoring, UGC Moderation SLA, Support workflow, Security Incident Response, Data Deletion SLA, Scheduled Firestore Backups, Update Release Process, and Cloud Cost Monitoring) live in **`OPERATIONS_GUIDE.md`**.

> **HARD PRE-MARKETING ENGINEERING RELEASE GATE:** Large-scale marketing, campus campaigns, or influencer promotions **MUST NOT** begin until ALL of the following are explicitly confirmed by the application owner:
> 1. Production Firebase backend deployed with Blaze billing alerts, scheduled Firestore backups, and App Check Play Integrity enforced.
> 2. Play-distributed Internal & Closed Testing verification complete with zero open P0/P1 defects and Android Vitals crash-free rate `>= 99.5%`.
> 3. Moderation queue, support inbox (`arpitsuman17@gmail.com`), and 7-day web account deletion workflow operational.
> 4. Explicit owner sign-off confirming the final release candidate satisfies all functional, privacy, safety, and operational requirements.
