# CollTalk — Browser-Based Firebase Console & GitHub Actions Deployment Guide

**Document Version:** `2.0.0` (Phase 1 Authoritative Backend)  
**Status:** Authoritative Deployment Runbook  
**Zero Local Android Studio or Android SDK Required:** Every APK build, security suite, and backend deployment executes strictly in GitHub Actions cloud runners or via your web browser in Firebase Console.

---

## 1. Environment Separation Matrix

| Resource | Staging (Active Development) | Production (Pre-Launch Isolation) |
|---|---|---|
| **Firebase Project ID** | `gen-lang-client-0021037217` (Project #`143742368347`) | Dedicated production Firebase project (created separately before Play launch) |
| **Primary Firestore DB** | `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` | Dedicated production Firestore DB |
| **Storage Auth Mirror DB** | `(default)` (non-PII authorization mirror required by Storage Rules v2) | `(default)` (non-PII authorization mirror) |
| **Cloud Storage Bucket** | `gen-lang-client-0021037217.firebasestorage.app` | Dedicated production bucket |
| **Cloud Functions Region** | `us-central1` | `us-central1` (or chosen primary region) |
| **Android `applicationId`** | `com.aistudio.colltalk.vqxkrm` | `com.colltalk.app` *(pending explicit developer approval prior to Play upload)* |
| **GitHub Environment** | `staging` | `production` *(protected with Required Reviewers approval gate)* |

---

## 2. Spark vs. Blaze Plan — Read Before Activating Paid Services

Firebase offers two billing tiers. **No paid service is activated automatically; you decide in Firebase Console:**

| Feature | Spark Plan (Free, No Card Required) | Blaze Plan (Pay-As-You-Go + Free Quota) |
|---|---|---|
| **Cloud Firestore (`firestore.rules` + `firestore.indexes.json`)** | Included (free daily quota) | Included + scales beyond free tier |
| **Firebase Authentication (Google Sign-In)** | Included | Included |
| **Firebase App Check** | Included | Included |
| **Cloud Storage for Firebase (`storage.rules`)** | Not available on new projects without Blaze | Required — includes generous monthly no-cost quota |
| **Cloud Functions Gen 2 (`functions/`)** | **Not available on Spark** (Cloud Build + Artifact Registry require Blaze) | **Required** for `mirror*Auth`, `onNewMessageNotify`, `getAuthorizedFeed`, `initializeMediaUpload`, `purgeUserData`, `adminRunBackgroundCleanup` |

> **Cost-Protection Checklist Before Upgrading to Blaze:**
> 1. Open **Google Cloud Console → Billing → Budgets & alerts** in your browser.
> 2. Create a monthly budget (for example, `$10` for Staging) with email alerts at **50%**, **80%**, and **100%**.
> 3. CollTalk's Cloud Functions include built-in application-level rate limiting (`_rateLimits`) and bounded query limits to prevent runaway costs.

---

## 3. Step-by-Step Browser-Only Firebase Console Setup

You do **not** need Android Studio, Gradle, or any local SDK on your computer. Complete these steps in your web browser at `https://console.firebase.google.com/`:

### Step A — Verify Project & Both Firestore Databases
1. Open project **`gen-lang-client-0021037217`** in Firebase Console.
2. Navigate to **Build → Firestore Database**.
3. Confirm the primary named database **`ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`** exists.
4. Click the database selector dropdown at the top of the Firestore panel and confirm **`(default)`** also exists (if not yet created, click **Create database** → Production mode → same region). The `(default)` database holds **only** minimal non-PII authorization mirrors required by Cloud Storage Rules v2.
5. Verify **Rules** tab shows the latest deployed `firestore.rules` (deployed directly via AI Studio / GitHub Actions).

### Step B — Verify Authentication Providers & Android Signing Fingerprints (Phase 2)
1. Navigate to **Build → Authentication → Sign-in method** in Firebase Console (`gen-lang-client-0021037217`):
   - **Google:** Confirm **Enabled**.
     - Audited `app/google-services.json` Android OAuth client (`client_type: 1`): `143742368347-6l3uc1uevd3nlcvi4l51pmk677i6k6gj.apps.googleusercontent.com`
     - Audited `app/google-services.json` Web OAuth client (`client_type: 3`, used by Jetpack Credential Manager `default_web_client_id`): `143742368347-u4lgvcbt6eimdoqbfhqvgbr1lc2i359o.apps.googleusercontent.com`
   - **Phone:** Click **Add new provider → Phone → Enable**.
     - Review **SMS Region Policy** (**Authentication → Settings → SMS region policy**) to allow target countries (e.g., India `+91`, US `+1`) and block unwanted high-fraud regions.
     - Review Firebase Authentication SMS daily quotas (Blaze plan provides a free daily SMS tier in supported regions and scales with Google Cloud Identity Platform billing — set billing budget alerts first).
     - **Development-Only Test Phone Numbers:** In **Authentication → Sign-in method → Phone → Phone numbers for testing**, you may configure synthetic test numbers + 6-digit codes strictly inside Firebase Console for staging QA. **Never** hardcode test OTPs or local bypasses in Android client code.
   - **Email/Password:** Click **Add new provider → Email/Password → Enable** (leave Email link optional).
2. Navigate to **Project Settings (gear icon) → General → Your apps → `com.aistudio.colltalk.vqxkrm`** and verify signing certificates:
   - **Active Debug Keystore (verified against `app/google-services.json` `certificate_hash`):**
     - **SHA-1:** `2A:A5:2B:CC:36:A8:D3:B6:64:DC:9F:E2:12:BE:85:06:3D:C2:28:E8`
     - **SHA-256:** `75:CB:98:F9:5B:86:9E:1F:52:6F:D2:14:F5:C9:77:F6:50:97:2D:1B:B2:EF:BE:30:84:9F:30:9C:F3:66:50:F6`
   - **Production Release & Google Play App Signing (Required Before Play Launch):**
     - Register BOTH your **Upload Key** SHA-1/SHA-256 and **Google Play App Signing** SHA-1/SHA-256 (found in Google Play Console → **Setup → App signing**) in Firebase Project Settings so Google Sign-In and Play Integrity Phone Auth verification succeed on Play-distributed APKs/AABs, then download the refreshed `google-services.json`.

### Step C — Enable Cloud Storage, Functions Pepper Secret & Blaze Plan (When Ready for Live Media & Functions)
1. In the bottom-left sidebar of Firebase Console, review your current plan (**Spark** vs **Blaze**).
2. Set your Google Cloud billing budget alert first (Section 2).
3. Upgrade the project to **Blaze** when ready to deploy `storage.rules` and `functions/`.
4. Navigate to **Build → Storage** and click **Get Started** to initialize bucket `gen-lang-client-0021037217.firebasestorage.app`.
5. **Configure Server-Side Contact Matching Pepper Secret (`SERVER_PHONE_PEPPER_SECRET`):**
   - In Google Cloud Console → **Security → Secret Manager** (or via Firebase CLI `firebase functions:secrets:set SERVER_PHONE_PEPPER_SECRET`), configure a cryptographically random 32+ byte secret string for `registerPhoneDiscovery` and `matchContacts`. This ensures `_phoneLookupIndex/{hmac}` digests use a server-managed HMAC-SHA256 pepper that never ships in the APK.

### Step D — Configure App Check (Browser Only)
1. Navigate to **Build → App Check → Apps**.
2. Register `com.aistudio.colltalk.vqxkrm` with:
   - **Play Integrity** (for release / Play-signed builds — also required for seamless Phone OTP verification without reCAPTCHA fallback).
   - **Debug token** (for staging debug smartphones — copy the debug token printed by your device's Android logs or add via **Manage debug tokens**).
3. Keep enforcement in **Unenforced (Metrics)** during initial staging device verification, then switch to **Enforced** before public launch.

---

## 4. Protected GitHub Actions Backend Deployment (`firebase-deploy.yml`)

Never commit service account keys to Git. Instead, deploy directly from GitHub Actions in your browser:

1. **Create a Least-Privilege Service Account in Google Cloud Console (Browser Only):**
   - Open `https://console.cloud.google.com/iam-admin/serviceaccounts?project=gen-lang-client-0021037217`.
   - Create a service account (e.g., `colltalk-github-deployer`) with roles:
     - `Firebase Rules Admin`
     - `Cloud Datastore Index Admin`
     - `Cloud Functions Admin`
     - `Service Account User`
     - `Storage Admin` (only if deploying `storage.rules`)
   - Create a JSON key and download it temporarily (delete the local file after pasting into GitHub Secrets).
2. **Add Protected GitHub Environments & Secrets (Browser Only):**
   - Open your repository on GitHub → **Settings → Environments**.
   - Create environment **`staging`** → add secret **`FIREBASE_SERVICE_ACCOUNT_STAGING`** (paste JSON key).
   - Create environment **`production`** → enable **Required reviewers** (add your own GitHub username so every production deploy requires manual approval!) → add secrets **`FIREBASE_SERVICE_ACCOUNT_PRODUCTION`** and **`FIREBASE_PROJECT_PRODUCTION`**.
3. **Run Deployment from GitHub Actions Tab:**
   - Open **Actions → CollTalk Protected Firebase Backend Deployment (Manual) → Run workflow**.
   - Choose **`staging`** and either **`rules_and_indexes`** (works on Spark/Blaze) or **`all_including_functions`** (requires Blaze).
   - The workflow **automatically runs all security, functions, config, and 3-user Phase 1 integration tests** and aborts deployment if any test fails.

---

## 5. GitHub Actions Cloud APK Workflows

1. **`.github/workflows/android-ci.yml`** (Automatic on push/PR to `main` + manual `workflow_dispatch`):
   - Runs 5 parallel jobs: `build-debug-apk`, `android-unit-tests`, `android-lint`, `firebase-security-tests` (including `phase1.integration.test.js`), and `cloud-functions-tests`.
   - Produces downloadable **`CollTalk-Android-Debug`** artifact (`CollTalk-debug.apk`, `SHA256SUMS.txt`, `build-info.txt`).
2. **`.github/workflows/github-prerelease.yml`** (Manual only):
   - Security-gated; publishes versioned debug APK to GitHub Releases for direct phone download.
3. **`.github/workflows/play-release.yml`** (Manual only, protected `production` environment):
   - Builds signed `.aab` & `.apk` for manual Google Play Console upload; **never auto-publishes**.

---

## 6. Monitoring & Rollback Runbook

- **Rules Rollback:** Firebase Console retains full Rules History for 1-click rollback on both `firestore.rules` and `storage.rules`.
- **Backend Health:** Monitor Cloud Functions execution logs, `_systemEvents` (`retryable_failed` / `permanent_failed`), `_deletionJobs`, `backgroundJobs`, and `schemaMigrations`.
- **Operator Admin Script:** `scripts/colltalk-admin.js` (run with external credentials, never stored in Git) handles institution bootstrapping, verification review, official publishing, moderation resolution, and web deletion intake processing.
