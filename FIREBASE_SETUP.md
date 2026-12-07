# CollTalk — Firebase Console Setup, Deployment & Cost Control Guide

**Firebase Project ID:** `gen-lang-client-0021037217`  
**Project Number:** `143742368347`  
**Storage Bucket:** `gen-lang-client-0021037217.firebasestorage.app`  
**Primary Firestore Database ID:** `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`  
**Current Android Package:** `com.aistudio.colltalk.vqxkrm`  
**Debug Signing SHA-1 (already in `app/google-services.json`):** `2aa52bcc36a8d3b664dc9fe212be85063dc228e8`

---

## 1. What Is Already Configured vs. What Requires Your Action

| Item | Status | Notes |
|---|---|---|
| Firebase project & Android app registration (`com.aistudio.colltalk.vqxkrm`) | **Already configured** | Present locally in `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml`. Because AI Studio strips `app/google-services.json` during GitHub sync, store its single-line base64 string in GitHub Secret **`GOOGLE_SERVICES_JSON_BASE64`** for cloud CI builds. |
| Named Firestore database (`ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`) | **Already configured** | Aligned across `.firebaserc`, `firebase.json`, `firebase_applet_config.xml`, and `functions/index.js` (verified by `config.test.js`). |
| Updated `firestore.rules` (Phase 11 expression-budget hardened) | **Deployed via `deploy_firebase` (`2026-12-07`)** | Deployed with all Phases 0–11 security rules + CEL 1,000-expression optimization (`97/97` emulator tests, `0` expression warnings). |
| Default `(default)` Firestore database for Storage Rules v2 cross-service mirror | **Requires developer action** | Must exist in Firebase Console so Cloud Functions `mirror*Auth` can mirror non-PII authorization metadata for `storage.rules`. |
| `firestore.indexes.json` deployment | **Requires developer action** | Deploy via Firebase CLI (`firebase deploy --only firestore:indexes`) or `.github/workflows/firebase-deploy.yml`. |
| `storage.rules` deployment | **Requires developer action** | Deploy via Firebase CLI (`firebase deploy --only storage`) or `.github/workflows/firebase-deploy.yml`. |
| Cloud Functions & Legal Hosting deployment (`functions/`, `public/`) | **Requires explicit owner approval (Blaze)** | Required for push notifications, counter reconciliation, Storage auth mirror, trusted feeds/stories, moderated media access, HMAC contact matching, and web account deletion. Do **not** upgrade to Blaze without setting Cloud Billing budget alerts first. |
| Firebase App Check (Debug + Play Integrity) | **Requires developer action** | Register in Firebase Console before public rollout. |
| Release Upload Keystore SHA-1 / SHA-256 | **Requires developer action** | Add in Firebase Console → Project Settings after generating your upload keystore. |
| Cloud Billing Budget Alerts | **Requires developer action** | Set hard notifications in Google Cloud Billing before upgrading to Blaze. |

---

## 2. Architecture Note: Why Both Named DB and `(default)` DB Are Used

Firebase Cloud Storage Security Rules v2 cross-service lookups (`firestore.get()` / `firestore.exists()`) **only support the `(default)` Firestore database**. Because CollTalk's primary database is named `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`:
1. All application data lives in `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`.
2. Six Cloud Functions triggers (`mirrorConversationAuth`, `mirrorConversationMemberAuth`, `mirrorPostAuth`, `mirrorUserBlockAuth`, `mirrorUserVerificationAuth`, `mirrorPublicProfileAuth`) automatically mirror **minimal, non-PII authorization flags** (membership status, block state, verification status, post visibility/moderation) to the `(default)` database.
3. `storage.rules` reads `/databases/(default)/documents/...` to enforce membership, block, verification, and reviewer checks on every file read/upload.

---

## 3. Exact 20-Step Firebase Console & Deployment Checklist

### Phase A — Authentication & Firestore Setup (Works on Spark Free Tier)
1. Open [Firebase Console](https://console.firebase.google.com/) and select project **`gen-lang-client-0021037217`**.
2. Go to **Authentication → Sign-in method** and confirm **Google** is enabled (and **Anonymous** remains **disabled**).
3. Go to **Project Settings → General → Your apps → Android (`com.aistudio.colltalk.vqxkrm`)**.
4. Confirm debug SHA-1 `2aa52bcc36a8d3b664dc9fe212be85063dc228e8` is listed (and add its SHA-256 fingerprint too).
5. When you later generate a Play upload keystore (and Google Play App Signing key), add **both** SHA-1 and SHA-256 fingerprints here and re-download `app/google-services.json`.
6. Go to **Firestore Database** and confirm database `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` exists in Native mode.
7. Confirm the **`(default)`** Firestore database also exists in Native mode (create it in the same region if not yet present) — this receives the non-PII Storage auth mirror documents.
8. Keep `firestore.rules` synced; verify deployed rules in **Firestore Database → Rules**.

### Phase B — Cloud Storage, Cloud Functions & Billing Review (Blaze Plan Decision)
9. Review your **Spark vs. Blaze** choice:
   - **Spark (Free):** Supports Google Sign-In, Firestore real-time chat, username search, blocking, reporting, and profile/project CRUD. Does **not** deploy Cloud Functions (so FCM pushes, Storage auth mirror, trusted server feeds, and web deletion endpoint will not run).
   - **Blaze (Pay-as-you-go with free tier):** Required to deploy `functions/` (Node 20 Cloud Functions v2) and typically required to activate Cloud Storage buckets on newer projects. **Do NOT upgrade without setting budget alerts first (Steps 10–11).**
10. Open **Google Cloud Console → Billing → Budgets & alerts** for project `gen-lang-client-0021037217`.
11. Create a monthly budget alert (e.g., `$5` or `$10` with email alerts at 50%, 90%, 100%).
    > **Critical Distinction:** Google Cloud Billing **budget alerts only send emails — they do NOT automatically shut off spending**. True spend protection requires **application-level rate limits** (already implemented via `checkRateLimit` in `functions/handlers.js`), Cloud Functions `maxInstances` caps, and Firebase App Check.
12. In Firebase Console, go to **Storage** and ensure bucket `gen-lang-client-0021037217.firebasestorage.app` is initialized.
13. From any terminal with Firebase CLI logged in (`firebase login` — or Google Cloud Shell in your browser, no local Android SDK needed), deploy indexes, Storage rules, and Functions:
    ```bash
    firebase use gen-lang-client-0021037217
    firebase deploy --only firestore:rules,firestore:indexes,storage
    cd functions && npm install && cd ..
    firebase deploy --only functions
    ```
14. Copy the deployed HTTPS URL of **`submitWebDeletionRequest`** printed by `firebase deploy --only functions`.
15. Edit `public/legal/account-deletion.html` and replace `const DELETION_ENDPOINT_URL = "";` with your live `submitWebDeletionRequest` URL, then host `public/legal/` over HTTPS (e.g., `firebase deploy --only hosting` or GitHub Pages).

### Phase C — App Check, Cloud Messaging & Gemini AI Logic
16. Go to **App Check → Apps → CollTalk Android**:
    - Register **Play Integrity** for release builds.
    - During debug testing, register your test phone's **Debug Provider token** (printed in Logcat on first launch by `AppCheckHelper.kt`) under **Manage debug tokens**.
    - Monitor App Check metrics first, then turn on **Enforce** for Firestore, Cloud Storage, and Firebase AI Logic before public launch.
17. Go to **Project Settings → Cloud Messaging** and confirm **Firebase Cloud Messaging API (V1)** is enabled.
18. Go to **AI Logic (Vertex AI / Gemini Developer API)** in Firebase Console and verify Firebase AI Logic is enabled for project `gen-lang-client-0021037217` (no hardcoded `GEMINI_API_KEY` is needed in Android code).
19. Grant yourself operator custom claims using `scripts/colltalk-admin.js` (see `OPERATIONS_GUIDE.md`) so you can review verification requests and publish real institutional notices.
20. If you approve migrating `applicationId` from `com.aistudio.colltalk.vqxkrm` to `com.colltalk.app`, register the new `com.colltalk.app` Android app in Firebase Console, add SHA-1/SHA-256 fingerprints, download the updated `app/google-services.json`, and re-register App Check for `com.colltalk.app`.
