# CollTalk Google Play Store Release Guide

> **Current Play Release Status:** **NOT Submitted / Pending User Actions.**
> Complete every prerequisite below before uploading a release `.aab` to Google Play Console.

---

## 1. CRITICAL Decision Required Before First Upload: `applicationId`

The current Android package name in `app/build.gradle.kts` is:
- **`com.aistudio.colltalk.vqxkrm`** (temporary workspace identifier)

Google Play permanently locks an app's `applicationId` once the first `.aab` is uploaded to any track.
- **Recommended production ID:** **`com.colltalk.app`** (or your verified domain reverse-DNS).
- **Action Required:** Explicitly confirm whether to migrate `applicationId` from `com.aistudio.colltalk.vqxkrm` to `com.colltalk.app` **before** creating the Play Console app entry. *(If changed, you must also add the new Android app package name in Firebase Console and replace `app/google-services.json`.)*

---

## 2. Current Google Play Policy & Technical Requirements

| Requirement | CollTalk Status | Notes |
|---|---|---|
| **Target API Level** | **Compliant (`targetSdk = 36`)** | Meets Google Play's requirement targeting Android 16 (API 36) for new apps and updates. |
| **App Bundle Format (`.aab`)** | **Supported** | Build with `.\gradlew.bat :app:bundleRelease` (signed with private upload keystore). |
| **Play App Signing** | **Pending (Console)** | Enroll in Play App Signing; register Play's app signing SHA-1/SHA-256 in Firebase Authentication & App Check. |
| **Personal Account Closed Testing Rule** | **Required if Personal Account** | Personal Google Play developer accounts created on or after Nov 13, 2023 must run a **Closed Test** with at least **12 opted-in testers** for **14 consecutive days** before applying for Production access. (Organization accounts with D-U-N-S verification are exempt.) |
| **Photo & Media Permissions** | **Compliant** | Uses Android Photo Picker (`ActivityResultContracts.PickVisualMedia`) with zero `READ_EXTERNAL_STORAGE` / `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` permissions. |
| **Audience & Age Restriction** | **18+ Enforced** | Mandatory 18+ onboarding confirmation + backend rules rejecting underage roles; School Bridge disabled in production (`BuildConfig.DEBUG == false`). |
| **In-App & Web Account Deletion** | **Source Implemented** | In-app deletion in *Profile -> Settings -> Delete Account* + public web deletion instructions in `/public/legal/account-deletion.html`. |

---

## 3. Public Legal & Safety URLs (Required Before Submission)

Host the static pages in `/public/legal/` on a public HTTPS domain (e.g., Firebase Hosting or GitHub Pages) after replacing `[LEGAL_ENTITY_NAME]`, `[SUPPORT_EMAIL]`, `[PRIVACY_EMAIL]`, `[CHILD_SAFETY_EMAIL]`, and completing legal counsel review:
1. **Privacy Policy URL:** `https://<your-domain>/legal/privacy-policy.html`
2. **Account Deletion URL:** `https://<your-domain>/legal/account-deletion.html`
3. **Child Safety Standards URL (CSAE/CSAM):** `https://<your-domain>/legal/child-safety.html`
4. **Terms of Service URL:** `https://<your-domain>/legal/terms-of-service.html`
5. **Community Guidelines URL:** `https://<your-domain>/legal/community-guidelines.html`
6. **Support & Contact URL:** `https://<your-domain>/legal/support.html`

> **Compliance Disclaimer:** Providing static draft HTML pages does **not** by itself constitute legal compliance. Qualified legal counsel must review and approve these disclosures for your operating jurisdiction before launch.

---

## 4. Google Play Console Declarations Checklist

- [ ] **Data Safety Form:**
  - Declare collection of: Name, Email address, User IDs, Photos/Files (user-uploaded attachments/posts/verification IDs), In-app messages, Device/FCM tokens, App interactions (reports/blocks/bookmarks).
  - Declare: Encrypted in transit (HTTPS/TLS), users can request account & data deletion in-app and via web URL, data is **not** sold to third parties.
- [ ] **Child Safety Standards Declaration (Mandatory for Social/Messaging Apps):**
  - Link your hosted `child-safety.html` URL.
  - Designate an active Child Safety Point of Contact email monitored by your team.
  - Confirm in-app abuse reporting and NCMEC/law-enforcement escalation procedures.
- [ ] **Content Rating (IARC) & Target Audience:**
  - Select target age group **18 and over** (do NOT select under-18 audiences while School Bridge is disabled).
  - Accurately declare User-Generated Content (UGC), user-to-user messaging, and AI-generated content reporting controls.
- [ ] **App Access (Reviewer Credentials):**
  - Provide Play Store reviewers with test Google Sign-In instructions or a reviewer test account so they can evaluate Chats, Explore, Campus, Career Hub, and Profile without blockers.
- [ ] **Store Listing Assets:**
  - App Title (`CollTalk`, <= 30 chars, no buzzwords/emojis), short & full descriptions, 512x512 hi-res icon, 1024x500 feature graphic, and phone/tablet screenshots in light and dark mode.

---

## 5. Staged Release Workflow
1. **Internal Testing Track:** Upload signed `app-release.aab`, register Play App Signing SHA-1/SHA-256 in Firebase Console, and verify all 21 items in `DEVICE_TEST_REPORT.md` on the Play-signed build.
2. **Closed Testing Track:** Invite 12+ real university/beta testers, keep them opted in for 14+ consecutive days, monitor Crashlytics/Firebase quotas, and resolve all user feedback.
3. **Production Rollout:** Apply for production access (if personal account), start with a staged rollout (e.g., 10% -> 25% -> 50% -> 100%), and monitor error rates and moderation queue daily.
