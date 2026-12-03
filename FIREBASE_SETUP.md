# CollTalk — Firebase Setup & Production Configuration Guide

## 1. Current Provisioned Backend (AI Studio Environment)
- **Firebase Project ID:** `gen-lang-client-0021037217`
- **Firestore Database ID:** `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`
- **Enabled in App:** Firebase Authentication (Google Sign-In via Credential Manager), Cloud Firestore, Firebase AI Logic (`Firebase.ai`), Firebase Cloud Storage SDK, Firebase Cloud Messaging SDK, Firebase App Check.
- **No Client Gemini API Key:** CollTalk uses Firebase AI Logic (`Firebase.ai`) exclusively — never embed a Gemini API key in the APK.

## 2. Production Firebase Console Checklist (Required Before Public Release)
1. **Separate Environments:** Create a dedicated production Firebase project (e.g., `colltalk-prod`) separate from development/staging.
2. **Android App & SHA Fingerprints:**
   - Register your final package ID (`com.colltalk.app` if migrated, or `com.aistudio.colltalk.vqxkrm`).
   - Add SHA-1 & SHA-256 for: (a) local debug keystore, (b) upload keystore, and (c) **Google Play App Signing Key** (from Play Console).
   - Download fresh `google-services.json` into `app/google-services.json`.
3. **Firebase Authentication:**
   - Enable **Google Sign-In** (already active).
   - Optional: Enable **Email/Password** in Firebase Console if you want standalone email registration in addition to Google Sign-In.
4. **Cloud Firestore:**
   - Deploy `firestore.rules` and `firestore.indexes.json`:
     ```bash
     firebase deploy --only firestore:rules,firestore:indexes
     ```
5. **Firebase Cloud Storage (Billing Note):**
   - Enable **Cloud Storage** in Firebase Console (requires Blaze pay-as-you-go plan with free-tier quotas; set a monthly budget alert in Google Cloud Billing first!).
   - Deploy `storage.rules`:
     ```bash
     firebase deploy --only storage
     ```
6. **Firebase Cloud Functions (Blaze Plan Required):**
   - Install dependencies & deploy trusted backend triggers (`functions/`):
     ```bash
     cd functions && npm install && cd ..
     firebase deploy --only functions
     ```
7. **Firebase App Check (Production Security):**
   - In **Firebase Console → App Check**, register Android using **Play Integrity** for production releases (never ship debug tokens in release builds).
   - Enforce App Check on Firestore, Cloud Storage, and Firebase AI Logic once verified on Internal Testing builds.
8. **Assign Initial Admin Claim (Trusted Node Script / Admin SDK Only):**
   - Use Firebase Admin SDK from a secure operator machine to grant `{ admin: true, moderator: true }` custom claims to your founder admin UID so `reviewVerificationRequest` and `reports/` moderation work securely.

## 3. Application ID Migration Guide (`com.aistudio.colltalk.vqxkrm` → `com.colltalk.app`)
We intentionally preserved `com.aistudio.colltalk.vqxkrm` so the current AI Studio build and Firebase registration continue working uninterrupted. When migrating locally to `com.colltalk.app` for Play Store publication:
1. Update `applicationId` (and optionally `namespace` + Kotlin package declarations) in `app/build.gradle.kts`.
2. Register `com.colltalk.app` in your production Firebase project and replace `app/google-services.json`.
3. Add all debug, upload, and Play App Signing SHA-1/SHA-256 hashes for `com.colltalk.app` so Google Sign-In succeeds.
4. Note: Changing `applicationId` creates a brand-new Play Store app listing and cannot update an already-published Play Console app under the old ID.
