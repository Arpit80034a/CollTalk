# CollTalk — Google Play Production Release Specification

**Document Version:** `1.0.0`  
**Status:** Pre-Release Governance Contract (Blocked Until Engineering Gates A–I & Physical Device Acceptance Pass)

---

## 1. Existing Google Play Developer Account Verification

- **Account Status:** An existing Google Play Developer account is already registered by the application owner. **Do NOT create a new developer account.**
- **Privacy Safeguard:** The owner's developer account email MUST NOT be embedded in public-facing app content, Play Store descriptions, or source configuration without explicit owner approval and a legitimate operational purpose.
- **Pre-Upload Account Checks (Play Console):**
  1. Confirm the existing developer account identity verification status is **Verified / Active**.
  2. Confirm whether CollTalk is already registered as an app entry or ready to be created under the permanent `applicationId`.
  3. Confirm whether the account is subject to the personal-account **Closed Testing requirement** (12 opted-in testers for 14 continuous days) or exempt (organization / pre-Nov 13, 2023 account).

---

## 2. Hard Pre-Release Engineering Prerequisites (Marketing & Launch Gate)

Public release and marketing MUST NOT begin until **every item below is genuinely verified**:
1. **Zero Demo Data:** `DemoDataAdapter` completely eliminated from all user-facing runtime screens (`Gate E` — Phase 1).
2. **Real Multi-User Platform Verified on Physical Phones:** Two-phone cross-network testing + unauthorized third-account isolation tests pass 100% in `DEVICE_TEST_REPORT.md` (`Gate H`).
3. **Permanent `applicationId` Approved & Migrated:** Owner explicitly approves migrating `com.aistudio.colltalk.vqxkrm` → `com.colltalk.app` **BEFORE** the first Google Play Console upload (package IDs are immutable forever once uploaded).
4. **Live Firebase Production Backend Deployed:** Dedicated production Firebase project with `firestore.rules`, `firestore.indexes.json`, `storage.rules`, `functions/`, Secret Manager HMAC pepper, Blaze billing alerts, and **App Check (Play Integrity)** enforced.
5. **Cloud Signed `.aab` Built & Verified:** Generated cleanly via `.github/workflows/play-release.yml` (`environment: production`) with verified upload keystore certificate and backed-up keystore outside Git.
6. **Hosted HTTPS Legal & Deletion URLs Active:**
   - Privacy Policy (`PRIVACY_POLICY.md`)
   - Terms of Service (`TERMS_OF_SERVICE.md`)
   - Child Safety / CSAE Standards (`CHILD_SAFETY_STANDARDS.md`)
   - Web Account Deletion Portal (`public/legal/account-deletion.html` connected to live `submitWebDeletionRequest`)

---

## 3. Store Listing Assets & Policy Compliance

### 3.1 Prepared Brand Assets (`/branding/`)
- **App Icon (512×512 PNG):** `branding/google_play_icon_512x512.png` (CT monogram, verified)
- **Feature Graphic (1024×500 PNG):** `branding/google_play_feature_graphic_1024x500.png` (CT monogram + `CollTalk` wordmark + `Connect. Collaborate. Grow.`, verified)
- **Phone & Tablet Screenshots:** Capture **only from the real, demo-free physical build** (Light + Dark mode) after Phases 1–7 complete.

### 3.2 Mandatory Google Play Console Declarations
- **App Title:** `CollTalk` (<= 30 chars, no emojis, no ALL CAPS, no promotional buzzwords).
- **Target Audience:** **18 and over** (School Bridge remains disabled in v1.0).
- **Ads Declaration:** No ads.
- **Permissions Compliance:**
  - Zero broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`) — uses Android Photo Picker & SAF.
  - Runtime-only justifications for `POST_NOTIFICATIONS`, `CAMERA` (Phase 5), `RECORD_AUDIO` (Phase 5), and optional consent-gated `READ_CONTACTS` (Phase 2, zero server retention).
- **Data Safety Form:** Accurately declare Firebase Auth identifiers, profile info, user-generated messages/posts/media, optional phone number (if linked), crash/diagnostics, **encrypted in transit**, and the live HTTPS **Account Deletion URL**.
- **Child Safety Standards (CSAE / CSAM):** Link hosted `CHILD_SAFETY_STANDARDS.md`, confirm in-app reporting + moderation workflows, and provide designated safety contact point.

---

## 4. Staged Play Track Rollout Sequence

1. **Play App Signing Enrollment:** Copy Google Play's **App signing key SHA-1 & SHA-256** into Production Firebase Console (Auth + Play Integrity App Check).
2. **Internal Testing Track:** Upload signed `CollTalk-<version>.aab` manually; install from Google Play on two physical phones and re-verify Google Sign-In, Phone Auth, App Check, FCM push, and attachments with the Play-signed binary.
3. **Closed Testing Track:** Roll out to opted-in testers (minimum 12 testers for 14 continuous days if required for the account), monitor Android Vitals crash-free rate (`>= 99.5%`) and ANR rate (`< 0.47%`), and address all tester feedback.
4. **Production Staged Rollout:** Apply for Production access (if personal account), then roll out gradually: **5% → 20% → 50% → 100%** while monitoring Cloud Functions error rates, Firestore quota, and Android Vitals.
