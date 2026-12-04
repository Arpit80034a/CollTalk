# CollTalk — Google Play Release & Store Compliance Guide

**Current Release Status:** `Requires developer action` — **Do NOT upload `com.aistudio.colltalk.vqxkrm` to Google Play Production before deciding on the permanent package name below.**

---

## 1. Permanent Package Name (`applicationId`) Approval Required

- **Current `applicationId`:** `com.aistudio.colltalk.vqxkrm`
- **Recommended Permanent Play Store `applicationId`:** `com.colltalk.app`
- **Why This Matters:** Once an app is uploaded to Google Play Console, its `applicationId` is **permanent forever** and can never be changed.
- **Status:** Per project policy, `applicationId` has **NOT** been changed automatically. Reply with explicit approval (e.g., *"Approve migrating applicationId to `com.colltalk.app`"*) when ready, and we will update `app/build.gradle.kts`, register `com.colltalk.app` in Firebase, and provide the updated `google-services.json` instructions.

---

## 2. Upload Keystore & GitHub Release Secrets (Cloud Signed Builds)

You can generate a Play upload keystore once (in Google Cloud Shell or any JDK terminal — no Android Studio required):

```bash
keytool -genkeypair -v \
  -keystore colltalk-upload.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```

1. **Back up `colltalk-upload.jks`** in a secure password manager / encrypted vault. **NEVER commit `.jks` files or passwords to GitHub.**
2. Convert to Base64:
   ```bash
   base64 -w 0 colltalk-upload.jks > colltalk-upload.b64
   ```
3. In GitHub → **Settings → Environments → `production` → Environment secrets**, add:
   - `UPLOAD_KEYSTORE_BASE64` (contents of `colltalk-upload.b64`)
   - `STORE_PASSWORD`
   - `KEY_ALIAS` (`upload`)
   - `KEY_PASSWORD`
4. Run **GitHub Actions → CollTalk Signed Release Build (Play Store)** manually (`workflow_dispatch`) to produce verified signed **`CollTalk-<version>.aab`** and **`CollTalk-release.apk`** in artifact **`CollTalk-Signed-Release`**. (The workflow **never** auto-publishes to Google Play.)

---

## 3. 14-Step Google Play Internal Testing Guide

1. Sign in to [Google Play Console](https://play.google.com/console) and click **Create app** (App name: `CollTalk`, Default language: English, Free, App).
2. Complete **App content → Privacy policy** using your hosted HTTPS URL for `PRIVACY_POLICY.md`.
3. Complete **App content → App access**: provide a reviewer test account or sign-in instructions (Google Sign-In).
4. Complete **App content → Ads**: declare **"No, my app does not contain ads"**.
5. Complete **App content → Content rating (IARC)**: answer accurately for a university/college 18+ social messaging app with user-generated content and moderation/reporting.
6. Complete **App content → Target audience and content**: select **18 and over** (CollTalk v1.0 enforces 18+ only and keeps School Bridge disabled).
7. Complete **App content → Child safety standards (CSAE / CSAM)**: link your hosted `CHILD_SAFETY_STANDARDS.md` and confirm in-app reporting + moderation workflows.
8. Complete **App content → Data safety**:
   - Declare collected data accurately: Name, Email address, User IDs, Photos/Files uploaded by user, Messages, Crash/Diagnostics (Firebase).
   - Declare **Data encrypted in transit** (HTTPS/TLS via Firebase).
   - Provide your hosted HTTPS **Account deletion URL** (`public/legal/account-deletion.html` wired to `submitWebDeletionRequest`).
9. Go to **Setup → App signing**: enroll in **Play App Signing** (required for new apps) and copy the **App signing key certificate SHA-1 & SHA-256** into **Firebase Console → Project Settings → Android App** and **Firebase App Check (Play Integrity)**.
10. Go to **Testing → Internal testing → Create new release**.
11. Upload the signed `.aab` downloaded from GitHub Actions artifact **`CollTalk-Signed-Release`**.
12. Add release notes, save, and roll out to your **Internal testing** email list (up to 100 testers).
13. Copy the **Internal testing opt-in link**, install CollTalk via Google Play on your two physical Android phones, and verify Google Sign-In + Play Integrity App Check + push notifications + attachments using the Play-signed build.
14. Fix any crashes or warnings reported in **Android Vitals** before advancing to Closed Testing.

---

## 4. Closed Testing & Production Access Requirements (Current Google Play Policy)

If you publish under a **personal Google Play Developer account created on or after November 13, 2023**:
- **Minimum Testers:** At least **12 opted-in testers** must participate in your **Closed testing** track.
- **Minimum Continuous Duration:** At least **14 consecutive days** without dropping below 12 opted-in testers.
- **Real Engagement Required:** Testers should install, open, and actively test CollTalk; Google reviews engagement, feedback incorporation, and crash-free stability before approving Production access.
- **Production Access Application:** After 14 continuous days, submit the Production Access Questionnaire in Play Console and wait for Google review before launching publicly.
- *(Organization developer accounts and personal accounts created before Nov 13, 2023 are exempt from the 12-tester / 14-day closed testing requirement, though staged rollout is still strongly recommended.)*

---

## 5. Pre-Launch Hard Checklist

- [ ] Explicit approval & migration to permanent `applicationId` (`com.colltalk.app`) + fresh `google-services.json`
- [ ] All 3 GitHub Actions CI jobs green on `main` (`CI verified`)
- [ ] Live Firebase `firestore.indexes.json`, `storage.rules`, and `functions/` deployed
- [ ] Firebase App Check (Play Integrity) registered & enforced
- [ ] Hosted HTTPS legal pages (`PRIVACY_POLICY`, `TERMS_OF_SERVICE`, `CHILD_SAFETY_STANDARDS`, `account-deletion.html` with live `DELETION_ENDPOINT_URL`)
- [ ] All 21 scenarios in `DEVICE_TEST_REPORT.md` executed & marked `PASS` on physical phones
- [ ] Signed `.aab` verified in Play Console Internal Testing → Closed Testing (12+ testers, 14 days if personal account) → Production staged rollout (5% → 20% → 50% → 100%)
