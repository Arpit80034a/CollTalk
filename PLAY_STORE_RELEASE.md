# CollTalk — Google Play Store Release Guide

> **Policy Verification Note:** Always confirm the latest Google Play target API level and personal-account closed testing rules in Play Console prior to submission. As of current Play policies, new personal developer accounts require **12 continuously opted-in closed testers for 14 days** before applying for Production access.

## 1. Store Listing Copy (Draft — Developer Review Required)
- **App Title (<= 30 chars):** `CollTalk`
- **Short Description (<= 80 chars):** `Academic social network, campus messenger, project collaboration & career hub.`
- **Full Description:**
  CollTalk brings students, alumni, faculty, and verified campus organizations together in one focused native Android social and academic communication app.
  - **Real-Time Campus Messaging:** Direct messages, project teams, batch lounges, channels, and customizable chat folders.
  - **Media-First Explore:** Discover student robotics, research demos, hackathons, and campus culture — cleanly separated from official institutional notices.
  - **Institutional Campus Ecosystem:** Official news circulars, events, clubs, academic resources, faculty directory, and moderated anonymous academic help.
  - **Career Hub:** Explore research projects, internships, placements, alumni mentorship, and event sponsorships.
  - **Academic Reputation Portfolio:** Showcase verified projects and contributions instead of follower counts.
  - **AI Academic Assistant:** Built-in study and research planning powered by Firebase AI Logic.
- **Release Notes (v1.0.0):** Initial release of CollTalk featuring real-time multi-user messaging, public academic discovery, shared Explore feed, Campus ecosystem, Career Hub, Academic Reputation profiles, and full light/dark mode.
- **Developer Contact Placeholders (REPLACE BEFORE SUBMITTING):**
  - Support Email: `[REPLACE: support@colltalk.app]`
  - Privacy Policy URL: `[REPLACE: https://colltalk.app/privacy]`
  - Account Deletion Request URL: `[REPLACE: https://colltalk.app/delete-account]`

## 2. Step-by-Step Internal Testing Launch (15 Steps)
1. Access or register your **Google Play Console** developer account (`play.google.com/console`).
2. Complete Google Play developer identity & payment profile verification.
3. Click **Create app** → Name: `CollTalk`, Default language: English, Type: App, Free.
4. Confirm permanent **Application ID** (`com.colltalk.app` recommended before first upload — cannot be changed after first upload).
5. Opt into **Google Play App Signing** under *Setup → App signing*.
6. Go to *Testing → Internal testing* and create an internal test track.
7. Build signed `.aab` (`.\gradlew.bat :app:bundleRelease`) using your private upload keystore (see `ANDROID_BUILD_GUIDE.md`).
8. Upload `app/build/outputs/bundle/release/app-release.aab` to the Internal testing release.
9. Copy the **App signing key certificate SHA-1 & SHA-256** from Play Console into **Firebase Console → Project Settings → Android App** (critical so Google Sign-In works on Play-installed APKs!).
10. Add your email + trusted tester emails under *Testers*.
11. Click **Save → Review release → Start rollout to Internal testing**.
12. Copy the **Tester Opt-In Link** and open it on your Android smartphones.
13. Install CollTalk directly from Google Play on two phones.
14. Execute all 21 cases in `DEVICE_TEST_REPORT.md`.
15. Fix any discovered defects, increment `versionCode`, and upload a new `.aab` if needed.

## 3. Closed Testing (12 Testers × 14 Continuous Days)
- **Tester Invitation Message:**
  > Hi! I'm inviting you to help closed-test CollTalk, our Android academic social & campus messaging app. Please opt in via this Google Play link, install the app, keep it installed for at least 14 days, and try messaging, creating a post, and updating your profile. Reply with any bugs or suggestions!
- **Tester Scenarios:** Sign in with Google, edit academic profile, find another tester by `@username`, exchange direct messages, upload a photo, publish an Explore post, react/comment, join a community, and test Dark Mode.
- **Bug Report Template:** Device model · Android version · App version · Steps to reproduce · Expected vs. actual result · Screenshot.
- **Production Access Application:** After 14 continuous days with >= 12 opted-in active testers and genuine feedback incorporated, apply for Production Access in Play Console with accurate summaries of tester feedback and changes made.

## 4. Play Console Policy & Data Safety Declarations Checklist
- **App Access:** Provide Google Play reviewers with a safe test Google account or review instructions since core functionality sits behind sign-in.
- **Data Safety:** Accurately declare collection of Name, Email (via Firebase Auth), User IDs, User-generated messages/posts/photos, Device push tokens (FCM), encrypted in transit via HTTPS/TLS, with **in-app and web account deletion supported**.
- **Target Audience:** Set initial v1.0 target audience to **18+ (University/Higher Education)** while School Bridge remains feature-flagged off (`FeatureFlags.schoolBridgeEnabled = false` in release builds).
- **Content Rating (IARC) & UGC Policy:** Declare social networking / user-generated content; confirm in-app **blocking**, **reporting**, **Community Guidelines**, and **moderation workflow** are active.
- **Ads:** No third-party ads SDK present (`Contains Ads: No`).
- **Permissions:** Only `INTERNET`, `ACCESS_NETWORK_STATE`, and `POST_NOTIFICATIONS` (zero broad storage permissions — uses Android Photo Picker).
