# CollTalk — Physical-Device Acceptance Test Report

> **Environment Note:** Cloud build environments do not have physical Android smartphones or ADB access. All physical-device tests below are **Pending** and must be executed by the developer using two real smartphones and two independent Google accounts after installing `app-debug.apk`.

| Test ID | Test Description | Expected Result | Observed Result | Status | Issue | Resolution |
|---|---|---|---|---|---|---|
| T-01 | Install `app-debug.apk` on Device A & Device B | CollTalk installs cleanly with custom icon and launches without crash | Not yet executed | **Pending** | — | — |
| T-02 | Sign in Account A on Device A (Google Sign-In) | Auth succeeds; onboarding completes; lands on Chats tab | Not yet executed | **Pending** | — | — |
| T-03 | Sign in Account B on Device B (Google Sign-In) | Auth succeeds; unique username reserved; lands on Chats tab | Not yet executed | **Pending** | — | — |
| T-04 | Edit profiles on Account A & B (bio, skills, theme) | Changes persist across app restart and sync to `publicProfiles` | Not yet executed | **Pending** | — | — |
| T-05 | Account A searches for Account B (Find People / Universal Search) | Account B's public profile appears (no private email leaked) | Not yet executed | **Pending** | — | — |
| T-06 | Account A opens direct conversation with Account B and sends message | Message persists in `conversations/dm_.../messages/` | Not yet executed | **Pending** | — | — |
| T-07 | Account B receives Account A's message in real time & replies | Account B sees message; reply appears on Device A in real time | Not yet executed | **Pending** | — | — |
| T-08 | Account C (outsider) attempts access / isolation check | Outsider cannot see Account A–B conversation | Verified in emulator rules test; physical test pending | **Pending** | — | — |
| T-09 | Account A uploads & sends a photograph (Android Photo Picker) | Image uploads to Cloud Storage and message arrives on Device B | Requires Cloud Storage bucket enabled | **Pending** | — | — |
| T-10 | Account A shares a PDF document | Document uploads cleanly via SAF picker and appears in thread | Requires Cloud Storage bucket enabled | **Pending** | — | — |
| T-11 | Push notification delivery (Device B backgrounded) | FCM notification arrives and deep-links to conversation | Requires Cloud Functions deployed | **Pending** | — | — |
| T-12 | Create a shared group and exchange messages | Group visible to all invited members | Not yet executed | **Pending** | — | — |
| T-13 | Account A publishes a public post in Explore | Post appears in Account B's Explore feed on Device B | Not yet executed | **Pending** | — | — |
| T-14 | Account B reacts & comments on Account A's post | Reaction & comment persist in `posts/{id}/reactions` and `comments` | Not yet executed | **Pending** | — | — |
| T-15 | Join a campus community & register for an event | Membership & registration persist to Firestore | Not yet executed | **Pending** | — | — |
| T-16 | Submit a project application & verify project owner sees it | Application recorded as `pending`; applicant cannot self-approve | Not yet executed | **Pending** | — | — |
| T-17 | Account A blocks Account B | Account B loses visibility into Account A's profile & DM initiation | Verified in emulator rules test; physical test pending | **Pending** | — | — |
| T-18 | Report content from Explore or Campus | Report written to moderator-only `reports/` collection | Not yet executed | **Pending** | — | — |
| T-19 | Sign out & sign back in (session restoration) | FCM token removed on sign-out; data restores cleanly on sign-in | Not yet executed | **Pending** | — | — |
| T-20 | Toggle Airplane Mode (network loss & reconnect) | App handles offline state gracefully without crashing; syncs on reconnect | Not yet executed | **Pending** | — | — |
| T-21 | Delete a test account permanently from Settings | Auth account, `users/{uid}`, `publicProfiles/{uid}`, and `usernames` deleted | Verified in emulator rules test; physical test pending | **Pending** | — | — |
