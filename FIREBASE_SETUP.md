# CollTalk Firebase Console Setup & Deployment Guide

> **Important:** Do **not** activate paid services until you review billing limits and set up Firebase budget alerts. All core local/emulator security tests and Spark-tier Firestore features work without upgrading to Blaze; Cloud Functions deployment requires the Firebase Blaze (pay-as-you-go) plan.

---

## 1. Prerequisites
- Firebase CLI installed (`npm install -g firebase-tools`, verified with v15.37.0).
- Logged in (`firebase login`) and targeting your CollTalk Firebase project (`firebase use <your-project-id>`).
- `app/google-services.json` downloaded from Firebase Console for your Android app package ID (currently `com.aistudio.colltalk.vqxkrm`; update only if you approve migrating to `com.colltalk.app`).

---

## 2. Step-by-Step Firebase Console Checklist

### Step A — Authentication (Google Sign-In Only)
1. Open **Firebase Console -> Authentication -> Sign-in method**.
2. Enable **Google** sign-in and enter your support email.
3. Keep **Anonymous** authentication **disabled** (CollTalk prohibits anonymous sign-in).
4. Register SHA-1 and SHA-256 fingerprints under **Project Settings -> Your apps -> Android app**:
   - **Debug keystore SHA-1/SHA-256** (for local & two-phone testing):
     ```bash
     keytool -list -v -keystore debug.keystore -alias androiddebugkey -storepass android
     ```
   - **Upload keystore SHA-1/SHA-256** (for release builds).
   - **Play App Signing SHA-1/SHA-256** (after enrolling in Google Play App Signing).
5. Re-download `app/google-services.json` after adding fingerprints.

### Step B — Cloud Firestore & Indexes
1. Open **Firebase Console -> Firestore Database**.
2. Deploy hardened rules and composite indexes:
   ```bash
   firebase deploy --only firestore:rules,firestore:indexes
   ```
3. Note on Named Databases:
   - CollTalk's Android client reads `firebase_database_id` from `app/src/main/res/values/firebase_applet_config.xml` when present, or defaults to `(default)`.
   - `functions/index.js` reads `COLLTALK_FIRESTORE_DATABASE_ID` (defaulting to `(default)`).

### Step C — Firebase Cloud Storage (Cross-Service Rules Check)
1. Open **Firebase Console -> Storage** and enable the default Storage bucket.
2. **CRITICAL — Named Database Alignment:** `storage.rules` uses Firebase Storage Rules v2 cross-service lookups (`firestore.get(/databases/(default)/documents/...)`) to validate active conversation membership, parent post visibility/moderation, and verified institutional membership.
   - If your production Firestore uses the `(default)` database, deploy directly:
     ```bash
     firebase deploy --only storage
     ```
   - If your production Firestore uses a custom named database ID, update the `/databases/(default)/documents` prefix in `storage.rules` to match your named database ID (verify Firebase Storage cross-service support for named databases in your region) before deploying.
3. Verify that private chat attachments upload to `conversations/{id}/attachments/{uid}/{fileName}` and are denied to non-members and removed members.

### Step D — Firebase App Check (Play Integrity)
1. Open **Firebase Console -> App Check**.
2. Register the CollTalk Android app with **Play Integrity** (release builds) and register your **Debug token** (from Android Logcat on debug builds) for local two-phone testing.
3. Monitor metrics in unenforced mode first, then enforce App Check on Firestore, Cloud Storage, Firebase AI Logic, and Cloud Functions (`ENFORCE_APP_CHECK=true`).

### Step E — Firebase AI Logic (Gemini)
1. Open **Firebase Console -> Build -> AI Logic**.
2. Ensure the Gemini Developer API provider is enabled for your Firebase project (no client-side `GEMINI_API_KEY` is needed or permitted).
3. Verify App Check protection on AI Logic before public launch.

### Step F — Cloud Messaging (FCM)
1. Ensure Firebase Cloud Messaging API (V1) is enabled in Google Cloud Console for your Firebase project.
2. On Android 13+, verify the runtime `POST_NOTIFICATIONS` permission prompt works on physical devices.

### Step G — Cloud Functions (Requires Blaze Plan + Budget Alerts)
1. **Before upgrading to Blaze:** In Google Cloud Billing, create monthly **Budget Alerts** (e.g., 50%, 90%, 100% of your chosen monthly cap).
2. Configure environment variables for `functions/`:
   - `COLLTALK_FIRESTORE_DATABASE_ID` (default: `(default)`)
   - `ENFORCE_APP_CHECK` (`true` for production; `false` only during initial unenforced staging)
3. Install dependencies and deploy:
   ```bash
   cd functions && npm install && cd ..
   firebase deploy --only functions
   ```
4. Verify deployed functions:
   - `onPostReactionWritten`, `onPostCommentCreated`, `onPostCommentDeleted`, `onNewMessageNotify`
   - `reviewVerificationRequest`, `searchDiscoverableProfiles`, `purgeUserData`
   - `adminManageInstitution`, `adminPublishOfficialContent`, `moderatorResolveReport`

### Step H — Bootstrap First Production Admin Account
1. Sign in once with your designated admin Google account in CollTalk.
2. Using a secure local Firebase Admin SDK script (never commit service account keys to Git), set custom claims on that admin UID:
   ```json
   { "admin": true, "role": "admin" }
   ```
3. Force ID token refresh on the client (`user.getIdToken(true)`) or sign out and sign back in.

---

## 3. Running Local Emulator Security Suites
Run all three security test suites sequentially against local Firestore and Storage emulators (no billing or cloud project required):
```bash
npm install
npm install --prefix functions
firebase emulators:exec --only firestore,storage --project demo-no-project \
  "node --test --test-reporter=spec firestore.test.js && \
   node --test --test-reporter=spec storage.test.js && \
   node --test --test-reporter=spec functions.test.js"
```
Expected result: **15/15 Firestore passed**, **4/4 Storage passed**, **4/4 Cloud Functions passed**.
