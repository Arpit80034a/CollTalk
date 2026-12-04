# CollTalk Physical-Device Acceptance Test Report

> **Execution Status:** **PENDING (0/21 Executed on Physical Hardware).**
> Physical-device tests cannot be executed from the cloud build container because no physical Android devices or ADB bridge are attached. Complete every row below on two physical Android phones (Phone A and Phone B) plus a 3rd unauthorized test account (Account C) before marking physical testing complete.

---

## Test Environment Metadata (Fill In During Testing)
- **APK File:** `app-debug.apk` (Expected SHA-256: `73a12de66c9246b9a96544a3979ccc98843ddef6a96addaa12644b5f146ad07c`)
- **Phone A (Model / Android OS):** _[Fill in]_
- **Phone B (Model / Android OS):** _[Fill in]_
- **Account A (Google Sign-In / `@username`):** _[Fill in]_
- **Account B (Google Sign-In / `@username`):** _[Fill in]_
- **Account C (Unauthorized / Non-member test account):** _[Fill in]_
- **Firebase Project ID:** _[Fill in]_
- **Tester & Date:** _[Fill in]_

---

## 21-Scenario Two-Phone & Security Acceptance Matrix

| # | Scenario | Expected Result | Status | Notes / Evidence |
|---|---|---|---|---|
| 1 | **Google Sign-In (Phone A & Phone B)** | Both phones sign in via Jetpack Credential Manager (`GetSignInWithGoogleOption`) with zero anonymous auth fallback. | **Pending** | |
| 2 | **18+ Onboarding & Role Restriction** | Confirm `"School Student"` is absent; completing onboarding requires checking the 18+ confirmation box and reserves a unique `@username`. | **Pending** | |
| 3 | **Default Screen After Login** | App lands directly on **Chats** with compact Telegram/WhatsApp-style list and horizontally scrollable chat folders. | **Pending** | |
| 4 | **Exact `@username` Lookup (Phone A -> Phone B)** | Tapping Compose FAB -> *Find & Message People* and entering Phone B's `@username` finds Account B and opens a deterministic direct chat. | **Pending** | |
| 5 | **Real-Time Messaging (Phone A <-> Phone B)** | Messages sent from Phone A appear on Phone B in real time with accurate timestamps, sender attribution, and bubbles. | **Pending** | |
| 6 | **Message Reactions & Read Receipts** | Reacting to a message and reading a conversation updates reactions and read checkmarks across both phones. | **Pending** | |
| 7 | **Private Chat Media Attachment (Phone A -> Phone B)** | Photo uploaded via Android Photo Picker (`PickVisualMedia`, no broad storage permission prompt) uploads via `attachmentStoragePath` and is readable by Phone B. | **Pending** | |
| 8 | **Unauthorized Media Read Check (Account C)** | Account C (not a member of the A-B chat) cannot read the conversation document, messages, or Storage attachment path. | **Pending** | |
| 9 | **Removed Member Revocation** | After removing a member from a group chat, that user immediately loses read/write access to new messages and chat Storage attachments. | **Pending** | |
| 10 | **Shared Group Chat & Channel Permissions** | Group members can exchange messages; non-owner/non-publisher members cannot post to a read-only Channel. | **Pending** | |
| 11 | **Push Notifications, Mute & Preview Privacy** | Backgrounded Phone B receives FCM push on new message; muting the chat suppresses push; enabling `hideMessagePreview` hides message body in push. | **Pending** | |
| 12 | **Blocking Enforcement (Mutual)** | Account A blocks Account B -> Account B can no longer view Account A's profile, look up `@username`, or send direct messages. | **Pending** | |
| 13 | **Shared Social Feed (`Explore`)** | Posting media/text in Explore syncs in real time to Phone B; 3-column discovery grid and Official News separation work cleanly. | **Pending** | |
| 14 | **Feed Comments, Reactions & Reporting** | Phone B likes/comments on Phone A's post; submitting an abuse report writes to `reports` and succeeds without exposing other users' reports. | **Pending** | |
| 15 | **Institutional Verification & Spoofing Rejection** | User cannot self-edit `verifiedInstitutionId` or publish Official News without admin verification; verification doc upload stays private to owner/admin. | **Pending** | |
| 16 | **Campus Ecosystem & School Bridge Gate** | Campus displays institutional modules; in release builds (`BuildConfig.DEBUG == false`), School Bridge remains disabled/unavailable. | **Pending** | |
| 17 | **Career Hub & Project Application Policy** | Applying to a project creates a pending application without self-enrolling into `memberIds`; saved items persist across restarts. | **Pending** | |
| 18 | **Profile Academic Portfolio & Dark Mode** | Profile highlights Academic Reputation, projects, and verification status; Dark Mode renders cleanly across all 5 tabs with zero clipping or contrast issues. | **Pending** | |
| 19 | **AI Academic Assistant (`Firebase.ai`)** | Sending an academic prompt returns a live Gemini response via Firebase AI Logic without any hardcoded API key. | **Pending** | |
| 20 | **Keyboard, Back Navigation & Tablet/Landscape** | IME keyboard does not obscure chat composer; system Back button closes overlays/chats predictably; landscape/tablet layout uses NavigationRail + split view cleanly. | **Pending** | |
| 21 | **Complete Account Deletion (Re-auth + Purge)** | Deleting Account B via *Profile -> Settings -> Delete Account* removes user profile, public profile, `@username` reservation, tokens, and Auth account; Account B can no longer access chats. | **Pending** | |

---

## Sign-Off Criteria
Do not promote to Google Play Closed Testing until **21/21** rows above are marked **PASS** with device/OS details and zero critical or high-severity defects.
