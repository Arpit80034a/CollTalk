# CollTalk — Physical Device Test Plan & Report

**Test Status:** `0 / 21 Executed — All scenarios remain Pending — Requires physical-device execution`  
**Latest Verified Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`  
**Exact Size:** `33,157,996` bytes (`31.62 MiB`)  
**Fresh SHA-256:** `2031e49cda27667ea6823846c2f13c1c2a37753504df4baedfcba0e7b2ef6903`  
**Target Package:** `com.aistudio.colltalk.vqxkrm`  

> **Honesty Rule:** No scenario below may be marked `PASS` until you actually install the APK and execute the test on physical Android devices. This AI Studio environment has no emulator or ADB device attached.

---

## 1. How to Install CollTalk on Two Android Phones (No Android Studio Needed)

### Method A — Direct Phone Download via GitHub Actions (Recommended)
1. Push your latest code to `https://github.com/Arpit80034a/CollTalk.git` (`main`).
2. Open **GitHub → Actions → CollTalk Android CI & Cloud APK Build**, wait for all 3 jobs (`build-debug-apk`, `android-tests-and-lint`, `firebase-security-tests`) to turn green.
3. Download artifact **`CollTalk-Android-Debug`** (or run **CollTalk GitHub Prerelease** and download `CollTalk-<tag>-debug.apk` directly from the GitHub Releases page on each phone).
4. Extract `app-debug.apk` (if zipped), tap it in your phone's **Files** app, allow **Install unknown apps** if prompted, and tap **Install**.

### Method B — Optional USB / Wireless ADB (If You Have Platform-Tools Only)
- **USB Debugging:** Enable *Settings → About phone → tap Build number 7 times → Developer options → USB debugging*, connect cable, and run:
  ```bash
  adb install -r app-debug.apk
  ```
- **Wireless Debugging (Android 11+):** Enable *Developer options → Wireless debugging → Pair device with pairing code*, then:
  ```bash
  adb pair <PHONE_IP>:<PAIR_PORT>
  adb connect <PHONE_IP>:<CONNECT_PORT>
  adb install -r app-debug.apk
  ```

---

## 2. Two-Phone Account Setup & Walkthrough

Prepare **two physical Android phones** (plus a **third Google account** on a third phone or signed-in later for unauthorized isolation checks):
- **Phone A (User A):** Sign in with Google Account #1 (e.g., primary student account) and reserve username `@student_a`.
- **Phone B (User B):** Sign in with Google Account #2 (different Google account) and reserve username `@student_b`.
- **Account C (Unauthorized Third Account):** Sign in with Google Account #3 (`@student_c`), NOT added to the private chat between User A and User B.

### Core Two-Phone Real-Time Flow
1. On **Phone A**, tap the **New Chat** button on the **Chats** tab and search for `@student_b`.
2. Start a direct chat and send `"Hello from Phone A"`.
3. Confirm **Phone B** receives the message live in **Chats**, showing sender preview, timestamp, and unread badge.
4. On **Phone B**, type a reply — confirm **Phone A** shows the typing indicator, receives the reply, updates read receipts, and syncs emoji reactions.
5. Sign in as **Account C** and confirm Account C **cannot** see, search, or access the private conversation or its attachments between User A and User B.

---

## 3. 21 Physical-Device Verification Scenarios

| # | Scenario | Expected Result | Status | Device / Notes |
|---|---|---|---|---|
| 01 | Cold install & launch from GitHub Actions `app-debug.apk` | Launches cleanly without crash; adaptive CollTalk launcher icon displays correctly. | `Pending — Requires physical-device execution` | — |
| 02 | Google Sign-In via Credential Manager (Phone A & Phone B) | Real Google account picker succeeds using registered SHA-1 `2aa52bcc36a8d3b664dc9fe212be85063dc228e8`. | `Pending — Requires physical-device execution` | — |
| 03 | 18+ age gate & Terms/Privacy acceptance on first onboarding | User confirms 18+ eligibility and accepts terms; School Bridge remains disabled. | `Pending — Requires physical-device execution` | — |
| 04 | Unique username reservation & anti-hoarding check | Phone A claims `@student_a`; Phone B attempting `@student_a` is rejected; Phone A swapping username frees prior handle atomically. | `Pending — Requires physical-device execution` | — |
| 05 | Default Chats screen & horizontally scrollable chat folders | App opens to **Chats** with Telegram/WhatsApp-style compact rows and working folder filters (`All`, `Unread`, `Personal`, `Campus`, `Channels`). | `Pending — Requires physical-device execution` | — |
| 06 | Two-phone username discovery & new direct chat creation | Phone A finds `@student_b` and opens shared conversation; Phone B sees it appear immediately. | `Pending — Requires physical-device execution` | — |
| 07 | Real-time messaging, timestamps, unread badges & typing indicator | Messages sync within ~1–2s across Phone A & Phone B with live typing indicator and unread counter clearing on open. | `Pending — Requires physical-device execution` | — |
| 08 | Message reactions, read receipts & message edit/delete | Reactions and read ticks update live on both devices; invalid/cross-user edits fail. | `Pending — Requires physical-device execution` | — |
| 09 | Conversation media attachment upload & membership isolation | Phone A sends photo/PDF attachment (requires Storage rules + Blaze mirror deployed); Phone B views it; **Account C** is denied access. | `Pending — Requires physical-device execution` | — |
| 10 | Group chat creation & atomic member removal | Creator adds Phone B, then removes Phone B; removed user immediately loses conversation listing, message read/write, and attachment access. | `Pending — Requires physical-device execution` | — |
| 11 | Push notifications (foreground, background, locked screen & mute) | Phone B receives FCM notification when app is backgrounded (requires Cloud Functions deployed on Blaze); muted thread suppresses push; `hideMessagePreview` hides body text. | `Pending — Requires physical-device execution` | — |
| 12 | Mutual blocking across Chats, Explore & Profile | Phone A blocks Phone B; direct chat messaging is blocked and blocked user's posts/stories are hidden. | `Pending — Requires physical-device execution` | — |
| 13 | Content/user reporting & moderation audit | Phone A submits a report against content/user; report appears in operator CLI (`scripts/colltalk-admin.js list-reports`). | `Pending — Requires physical-device execution` | — |
| 14 | Explore media-first 3-column grid & post creation | Explore displays media-first grid cleanly without overlap; user creates a post and sees it reflected cleanly. | `Pending — Requires physical-device execution` | — |
| 15 | Campus institutional hub (Official News vs Social Feed separation) | Campus shows institutional structure cleanly; ordinary student cannot publish Official News or spoof verified badges. | `Pending — Requires physical-device execution` | — |
| 16 | Institutional verification request & operator approval/revocation | Student submits verification request; operator approves via `colltalk-admin.js`; then revokes — stale access is rejected immediately without waiting 1 hour. | `Pending — Requires physical-device execution` | — |
| 17 | Career Hub (Opportunity Engine, Placements, Alumni, Mentorship, Projects, Sponsors) | All Career Hub tiles, filters, and detail flows navigate cleanly with zero dead-end buttons. | `Pending — Requires physical-device execution` | — |
| 18 | Profile & Academic Portfolio + Dark Mode + Keyboard/Insets | Profile highlights Academic Reputation; toggling Light/Dark mode applies full palette cleanly; soft keyboard does not cover chat input or forms. | `Pending — Requires physical-device execution` | — |
| 19 | Firebase AI Logic (Gemini) feature verification | In-app AI feature responds cleanly via Firebase AI Logic with no hardcoded key errors. | `Pending — Requires physical-device execution` | — |
| 20 | Offline resilience, background/resume & process death | Toggle Airplane Mode, queue/retry gracefully without crash, and restore cleanly on reconnect. | `Pending — Requires physical-device execution` | — |
| 21 | Complete in-app Account Deletion + Web Deletion Portal | Phone B deletes account via Settings (re-auth confirmed); auth account, private profile, username reservation (`usernames` + `usernameOwners`), and profile media are cleaned up; `public/legal/account-deletion.html` submits a tracked `DEL-...` request. | `Pending — Requires physical-device execution` | — |
