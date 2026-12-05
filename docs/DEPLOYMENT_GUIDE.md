# CollTalk — Backend & Cloud CI/CD Deployment Guide

**Document Version:** `1.0.0`  
**Status:** Authoritative Deployment Runbook  
**Zero Local Android Studio Required:** All APK/AAB builds run in GitHub Actions cloud runners.

---

## 1. Environment Configuration Overview

| Resource | Current Staging Value | Production Target |
|---|---|---|
| Firebase Project ID | `gen-lang-client-0021037217` (Project #`143742368347`) | Dedicated production Firebase project (isolated from Staging) |
| Primary Firestore DB | `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` | Dedicated production Firestore DB |
| Storage Auth Mirror DB | `(default)` (required by Storage Rules v2) | `(default)` (required by Storage Rules v2) |
| Android `applicationId` | `com.aistudio.colltalk.vqxkrm` | `com.colltalk.app` *(pending explicit owner approval before first Play upload)* |
| Firebase Billing Plan | Upgrade to **Blaze** required for Cloud Functions & Storage mirror | **Blaze** with monthly budget cap alerts (`$10`, `$25`, `$50`) |

---

## 2. Live Firebase Deployment Runbook (Staging / Production)

Execute from Google Cloud Shell or any authenticated Firebase CLI terminal (`firebase login`):

1. **Select Firebase Project & Confirm Both Databases Exist:**
   - Ensure primary database `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` AND `(default)` database both exist in **Firebase Console → Firestore Database**.
   - Ensure **Cloud Storage** bucket (`gen-lang-client-0021037217.firebasestorage.app`) is initialized.
   - Ensure **Authentication** providers enabled: **Google** (enabled) and **Phone** (enable in Phase 2).
2. **Store Backend Secrets in Google Cloud Secret Manager (Phase 2+):**
   ```bash
   firebase functions:secrets:set SERVER_PHONE_PEPPER_SECRET
   ```
   *(Never place secrets in `.env`, `google-services.json`, or client Kotlin code.)*
3. **Verify All Automated Security Suites Pass Before Deploying:**
   ```bash
   npm install && npm install --prefix functions
   firebase emulators:exec --only firestore,storage --project demo-no-project \
     "node --test firestore.test.js && node --test storage.test.js && node --test functions.test.js && node --test config.test.js"
   ```
4. **Deploy Rules, Composite Indexes, and Cloud Functions:**
   ```bash
   firebase use gen-lang-client-0021037217
   firebase deploy --only firestore:rules,firestore:indexes,storage,functions
   ```
5. **Configure Firebase App Check:**
   - Register Android app under **Firebase Console → App Check** using **Play Integrity** (for release/Play-signed builds) and **Debug Provider** (for staging debug test devices).
   - Enable enforcement on Cloud Firestore, Cloud Storage, Cloud Functions, and Firebase AI Logic once physical test devices are registered.
6. **Host Legal & Account Deletion Pages Over HTTPS:**
   - Deploy `public/legal/` (including `account-deletion.html`) via Firebase Hosting or GitHub Pages and update `DELETION_ENDPOINT_URL` to the deployed `submitWebDeletionRequest` Cloud Function HTTPS URL.
7. **Register Signing Certificate Fingerprints:**
   - Confirm active debug SHA-1 (`2A:A5:2B:CC:36:A8:D3:B6:64:DC:9F:E2:12:BE:85:06:3D:C2:28:E8`) and SHA-256 (`75:CB:98:F9:5B:86:9E:1F:52:6F:D2:14:F5:C9:77:F6:50:97:2D:1B:B2:EF:BE:30:84:9F:30:9C:F3:66:50:F6`) are registered in **Firebase Console → Project Settings → Android App** (required for Google Sign-In, Phone Auth, and App Check).

---

## 3. GitHub Actions Cloud Build & Release Workflows

1. **`.github/workflows/android-ci.yml`** (Push/PR to `main` + manual `workflow_dispatch`):
   - 5 separate jobs: `build-debug-apk`, `android-unit-tests`, `android-lint`, `firebase-security-tests`, `cloud-functions-tests`.
   - Produces artifact **`CollTalk-Android-Debug`** (`CollTalk-debug.apk`, `SHA256SUMS.txt`, `build-info.txt`).
   - Supports optional repository secrets `TEST_KEYSTORE_BASE64`, `TEST_KEYSTORE_PASSWORD`, `TEST_KEY_ALIAS`, `TEST_KEY_PASSWORD` (falling back to repository `debug.keystore.base64`).
2. **`.github/workflows/github-prerelease.yml`** (Manual `workflow_dispatch` only):
   - Security-gated; publishes versioned `CollTalk-<tag>-debug.apk` to GitHub Releases for direct smartphone download.
3. **`.github/workflows/play-release.yml`** (Manual `workflow_dispatch` only, `environment: production`):
   - Security-gated; requires protected secrets `UPLOAD_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`.
   - Builds signed `.aab` & `.apk` and verifies signing certs via `apksigner`; **never auto-publishes to Google Play**.

---

## 4. Monitoring, Cost Controls & Rollback Runbook (`NFR-OPS-001`)

- **Budgets:** Configure Google Cloud Billing budgets with email alerts at 50%, 80%, and 100% of monthly staging/production thresholds.
- **Function Health:** Monitor Cloud Functions error rates, memory usage, and `_systemEvents` `retryable_failed` / `permanent_failed` counts.
- **Rules Rollback:** Every previous version of `firestore.rules` and `storage.rules` is retained in Firebase Console Rules History for 1-click rollback, and in Git history on `main`.
- **Operator CLI:** Use `scripts/colltalk-admin.js` (with local service account credentials outside Git) to bootstrap real institutions, review verification requests, publish verified notices, resolve reports, and process web deletion requests.
