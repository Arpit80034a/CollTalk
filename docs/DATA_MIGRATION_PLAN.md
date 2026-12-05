# CollTalk — Phase 0 Data Migration & Legacy Cleanup Plan

**Document Version:** `1.0.0`  
**Date (UTC):** `2026-12-05`  
**Firebase Project:** `gen-lang-client-0021037217`  
**Primary Firestore Database:** `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`

---

## 1. Exact Locations Where Demonstration Data Existed

### A. Android Application Source Code (100% Purged from Runtime in Phase 0)
- `app/src/main/java/com/example/data/demo/DemoDataAdapter.kt` — Retained strictly isolated as a static non-runtime fixture; zero runtime references remain.
- `app/src/main/java/com/example/data/FeatureFlags.kt` — `includeDemoDataFallback` changed from `BuildConfig.DEBUG` to `false`.
- `app/src/main/java/com/example/data/model/FirestoreModels.kt` — Purged hardcoded `"Student Researcher"`, `"University of Delhi"`, `"inst_du"`, `"North Campus"`, `"Faculty of Technology"`, `"Computer Science & Engineering"`, `"B.Tech CSE"`, `"2028"`, default bio, GitHub URL, skills, and interests from `UserProfileDoc` and `SharedPostDoc`.
- `app/src/main/java/com/example/data/repository/CollTalkRepository.kt` — Purged hardcoded `"Student Researcher"` and `"University of Delhi"` fallbacks from `ensureProfileExists()`, `syncPublicProfileFromMap()`, `updateProfile()`, and `createSharedPost()`.
- Runtime UI & ViewModels — Removed all `DemoDataAdapter` reads and hardcoded demo copy from `CollTalkViewModel.kt`, `CollTalkApp.kt`, `ChatsScreen.kt`, `ConversationScreen.kt`, `ExploreScreen.kt`, `CampusScreen.kt`, `CampusModulesSheet.kt`, `CareerHubScreen.kt`, `CareerModulesSheet.kt`, `ProfileScreen.kt`, `UniversalSearchAndNotifications.kt`, `AppearanceSettingsScreen.kt`, `AuthAndOnboardingScreen.kt`, `AiAssistantViewModel.kt`, and `AiAssistantRepository.kt`.

### B. Cloud Firestore Database (`ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`)
- **No seeded demo collections exist in production Firestore** (`scripts/colltalk-admin.js` does not seed fake content).
- **Potential Legacy Test User Artifacts:** Any test account that signed into CollTalk *prior to Phase 0* may have automatically written old default strings into its own `users/{uid}` and `publicProfiles/{uid}` documents:
  - `fullName == "Student Researcher"`
  - `institution == "University of Delhi"` / `institutionId == "inst_du"`
  - `campus == "North Campus"`, `faculty == "Faculty of Technology"`, `programme == "B.Tech CSE"`, `graduationYear == "2028"`
  - `bio == "AI & Computer Vision undergraduate building autonomous robotics and 3D reconstruction pipelines."`
  - `githubUrl == "github.com/student-researcher"`
- **Missing Structured Settings Docs:** Accounts created before Phase 0 will not yet have `users/{uid}/settings/{privacy,notifications,preferences}`.

---

## 2. Mandatory Pre-Migration Backup Procedure (Before Any Operator Cleanup)

Before executing any manual or scripted cleanup against live Firestore, take an authoritative point-in-time export to a versioned Cloud Storage backup bucket:

```bash
# 1. Verify active project
gcloud config set project gen-lang-client-0021037217

# 2. Export the primary CollTalk named Firestore database
gcloud firestore export \
  gs://gen-lang-client-0021037217-firestore-backups/pre-phase0-cleanup-$(date -u +%Y%m%dT%H%M%SZ) \
  --database=ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6

# 3. Verify export operation status
gcloud firestore operations list \
  --database=ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6
```

- **Rollback Guarantee:** If any unexpected mutation occurs, restore directly via `gcloud firestore import <EXPORT_URI> --database=ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`.

---

## 3. Safe Non-Destructive Rollout & Legacy Cleanup Steps

### Step 1 — Zero-Downtime Client Backfill for `users/{uid}/settings/*` (Automatic)
- Implemented directly in `CollTalkRepository.ensureProfileExists()` (Phase 0).
- On next sign-in or launch, every existing authenticated user automatically receives missing `users/{uid}/settings/{privacy,notifications,preferences}` documents **without modifying** any existing `users/{uid}` or `publicProfiles/{uid}` fields.

### Step 2 — Targeted Inspection of Pre-Phase-0 Test Accounts (Read-Only Dry Run)
An operator with Admin SDK credentials can audit whether any pre-Phase-0 test account inherited the legacy boilerplate defaults:

- Inspect `users/{uid}` where `githubUrl == "github.com/student-researcher"` OR `bio == "AI & Computer Vision undergraduate building autonomous robotics and 3D reconstruction pipelines."`.
- **Rule:** NEVER delete real user accounts, user-authored conversations, messages, or usernames.
- For confirmed internal test accounts that only contain untouched legacy boilerplate defaults, reset **only** the untouched boilerplate fields back to `""` / `[]` and set `onboardingCompleted: false` so the user can enter their genuine details cleanly on next sign-in.

### Step 3 — Zero Disruption to Real User Data
- Existing real `conversations`, `messages`, `posts`, `usernames`, `usernameOwners`, `blocks`, and `records` are **100% preserved**.
- `firestore.rules` changes in Phase 0 are strictly additive/backward-compatible:
  - Existing populated `users/{uid}` and `publicProfiles/{uid}` documents continue to pass validation.
  - Newly created clean profiles with empty `fullName`/`institution` prior to onboarding are now validly accepted.
  - New owner-only `users/{uid}/settings/{privacy,notifications,preferences}` rules are enforced with strict field allowlists.

### Step 4 — Verification After Deployment
1. Sign in with a **brand-new Google account** on the Phase 0 APK.
2. Confirm `Chats`, `Explore`, `Campus`, `Career`, `Profile`, and `Notifications` display clean SRS empty states with zero demo items and `0 / 0 / 0` counters.
3. Open `Profile → Settings → Development Diagnostics` (debug APK) and run **Test Firestore Connection** -> confirm green connected latency, `users/{uid}` present, and `users/{uid}/settings/privacy` present.
4. Confirm an **existing account** keeps its real conversations, messages, and profile data intact.
