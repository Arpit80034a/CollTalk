# CollTalk — Phase 0 Demonstration Data Inventory & Removal Ledger

**Document Version:** `1.0.0`  
**Audit Date (UTC):** `2026-12-05`  
**Phase 0 Objective:** Locate every single hardcoded, sample, fake, or simulated data artifact across the repository and eliminate 100% of runtime demonstration data from user-facing UI, ViewModels, repositories, and default account initialization.

---

## 1. Root Causes Identified in Source Audit

The audit traced every demonstration artifact visible in installed debug APK screenshots to **four distinct sources**:

1. **Debug Auto-Fallback Flag (`FeatureFlags.kt`):** `includeDemoDataFallback` was previously set to `BuildConfig.DEBUG`, causing `CollTalkViewModel` to automatically inject `DemoDataAdapter.conversations`, `DemoDataAdapter.exploreItems`, `DemoDataAdapter.notifications`, and `DemoDataAdapter.anonymousQuestions` into every debug APK.
2. **Unconditional Direct UI Reads of `DemoDataAdapter`:** Ten UI files bypassed `FeatureFlags` completely and directly rendered `DemoDataAdapter.*` lists (`ExploreScreen.kt`, `CampusScreen.kt`, `CampusModulesSheet.kt`, `CareerHubScreen.kt`, `CareerModulesSheet.kt`, `ProfileScreen.kt`, `ConversationScreen.kt`, `UniversalSearchAndNotifications.kt`, `CollTalkApp.kt`, and `CollTalkViewModel.kt`).
3. **Hardcoded Profile/UI Counters, Simulated Indicators & Preview Strings:**
   - `ProfileScreen.kt` hardcoded `6` (`projects.size + 3`), `42`, and `128` stats, plus fake reputation dimensions, badges, and achievements.
   - `ChatsScreen.kt` passed `showOnlineDot = (conversation.kind == ChatKind.PERSONAL && conversation.unreadCount > 0)` (simulated online presence).
   - `AppearanceSettingsScreen.kt` displayed `"Computer Vision Community"`, `"TerraVue Research Team"`, and `"Official Placement Cell"` inside its live theme preview card.
   - `AiAssistantViewModel.kt` and `AiAssistantRepository.kt` referenced `"TerraVue"` and `"Space Debris Detection"`.
4. **Hardcoded Account Creation Fallbacks (`FirestoreModels.kt`, `CollTalkRepository.kt`, `AuthAndOnboardingScreen.kt`):**
   - `UserProfileDoc` initialized `fullName = "Student Researcher"`, `institution = "University of Delhi"`, `institutionId = "inst_du"`, `campus = "North Campus"`, `faculty = "Faculty of Technology"`, `department = "Computer Science & Engineering"`, `programme = "B.Tech CSE"`, `graduationYear = "2028"`, `bio`, `githubUrl`, `skills`, and `interests` with fake academic data.
   - `CollTalkRepository.ensureProfileExists()`, `syncPublicProfileFromMap()`, `updateProfile()`, and `createSharedPost()` re-injected `"Student Researcher"` and `"University of Delhi"` whenever fields were blank.

---

## 2. Complete Inventory of Observed Screenshot Artifacts & Runtime Removal Status

| # | Demonstration Artifact (Observed in Screenshots / Audit) | Legacy Source Location(s) | Category | Phase 0 Action Taken | Runtime Status |
|---|---|---|---|---|---|
| 1 | **Official Placement Cell** (conversation & preview) | `DemoDataAdapter.kt`, `CollTalkViewModel.kt`, `AppearanceSettingsScreen.kt:390` | Hardcoded conversation / preview | Disabled fallback (`FeatureFlags.includeDemoDataFallback = false`); removed `DemoDataAdapter` from ViewModel; replaced preview label with neutral `"Official Announcements"`. | **Removed from Runtime** |
| 2 | **B.Tech CSE 2028** (group chat & profile default) | `DemoDataAdapter.kt`, `FirestoreModels.kt:23-24`, `AuthAndOnboardingScreen.kt` | Fake group chat & default profile field | Purged `DemoDataAdapter` from `ChatsScreen` / `CollTalkViewModel`; cleared `UserProfileDoc.programme = ""` and `graduationYear = ""`. | **Removed from Runtime** |
| 3 | **Ashi** (fake personal chat & messages) | `DemoDataAdapter.kt`, `CollTalkViewModel.kt` | Fake conversation & fake messages | Purged `DemoDataAdapter.conversations` and `DemoDataAdapter.messagesByConversation` from `CollTalkViewModel`. | **Removed from Runtime** |
| 4 | **Faculty of Technology** (campus dropdown, placement header, default faculty) | `CampusScreen.kt:129,217`, `CareerModulesSheet.kt:99`, `FirestoreModels.kt:21` | Sample institution / faculty | Removed static campus picker dropdown in `CampusScreen.kt`; cleaned `CareerModulesSheet.kt` header; cleared `UserProfileDoc.faculty = ""`. | **Removed from Runtime** |
| 5 | **TerraVue Research Team** (chat, project, attachment, AI prompt, search trend, preview) | `DemoDataAdapter.kt`, `CollTalkApp.kt:85`, `ConversationScreen.kt:494,785`, `UniversalSearchAndNotifications.kt:48,155`, `AppearanceSettingsScreen.kt:389`, `AiAssistantViewModel.kt:25,42`, `AiAssistantRepository.kt:45` | Hardcoded project, chat, attachment, prompt | Reset `splitSelectedChatId = null`; removed hardcoded project attachment & `"proj_terravue"` fallback; removed search trending & AI prompt mentions; replaced preview label with `"Project Workspace"`. | **Removed from Runtime** |
| 6 | **Robotics Society** (chat, club, search trend) | `DemoDataAdapter.kt`, `CampusModulesSheet.kt:213`, `UniversalSearchAndNotifications.kt:48,155` | Sample club & chat | Wired `uiState.clubs` with SRS empty state; removed trending/fallback search hints. | **Removed from Runtime** |
| 7 | **Computer Vision Community** (chat, community, preview) | `DemoDataAdapter.kt`, `CampusModulesSheet.kt:102`, `AppearanceSettingsScreen.kt:388` | Sample community & preview | Wired `uiState.communities` with SRS empty state; replaced preview label with `"Campus Study Group"`. | **Removed from Runtime** |
| 8 | **Alumni Connect** (chat, directory, hardcoded `conv_alumni`) | `DemoDataAdapter.kt`, `CareerModulesSheet.kt:139,162`, `UniversalSearchAndNotifications.kt:148,179` | Sample alumni & hardcoded chat ID | Wired `uiState.alumniDirectory` with SRS empty state; removed hardcoded `"conv_alumni"` navigation target. | **Removed from Runtime** |
| 9 | **Computer Vision Research Intern** (opportunity, attachment, fallback ID) | `DemoDataAdapter.kt`, `CareerHubScreen.kt:153`, `CareerModulesSheet.kt:80`, `ConversationScreen.kt:499,786` | Sample opportunity | Wired `uiState.opportunities` with SRS empty state; removed hardcoded attachment & `"opp_cv_intern"` fallback. | **Removed from Runtime** |
| 10 | **Machine Learning Intern** (opportunity) | `DemoDataAdapter.kt`, `CareerHubScreen.kt`, `CareerModulesSheet.kt` | Sample opportunity | Wired `uiState.opportunities` with SRS empty state. | **Removed from Runtime** |
| 11 | **End Semester Examination Schedule** (official notice & search trend) | `DemoDataAdapter.kt`, `CampusScreen.kt:260`, `CampusModulesSheet.kt:89`, `UniversalSearchAndNotifications.kt:48` | Sample official notice | Wired `uiState.officialNotices` with SRS empty state; removed search trend item. | **Removed from Runtime** |
| 12 | **Upcoming Internship Drive** (official notice / placement drive) | `DemoDataAdapter.kt`, `CampusScreen.kt`, `CareerModulesSheet.kt:107` | Sample placement notice | Wired `uiState.officialNotices` & `uiState.placementDrives` with SRS empty states. | **Removed from Runtime** |
| 13 | **Fake Profile Counters (`6` Projects, `42` Posts/Contributions, `128` Connections)** | `ProfileScreen.kt:95-97` | Hardcoded profile counters | Replaced with real computed `uiState.realProjectsCount`, `uiState.realContributionsCount`, and `uiState.realConnectionsCount` (all `0` for fresh accounts). | **Removed from Runtime** |
| 14 | **Default Notification Count (`3`)** | `DemoDataAdapter.notifications` via `CollTalkViewModel.kt:223` | Fake unread notification count | Removed `DemoDataAdapter.notifications`; `uiState.notifications` defaults to `emptyList()` -> badge count `0` (hidden). | **Removed from Runtime** |
| 15 | **Default Archive Count (`4`) / Fake Archived Rows** | `DemoDataAdapter.conversations` (`archived = true` entries) | Fake archived chat count | Purged `DemoDataAdapter.conversations`; archived count computes strictly from real synced conversations (`0` on fresh account). | **Removed from Runtime** |
| 16 | **Simulated Online Status Green Dots** | `ChatsScreen.kt:640` (`showOnlineDot = ...`) | Simulated presence indicator | Hard-set `showOnlineDot = false` until real server-backed presence is built in Messaging phase. | **Removed from Runtime** |
| 17 | **Simulated Stories, Badges, Achievements, Reputation Bars** | `ExploreScreen.kt:249`, `ProfileScreen.kt:338,425,469,577` | Fake social & reputation data | Wired `uiState.stories`, `uiState.reputationBadges`, `uiState.reputationDimensions`, `uiState.achievements` (all `emptyList()`) with SRS empty states. | **Removed from Runtime** |
| 18 | **Default `"Student Researcher"` & `"University of Delhi"` / `"inst_du"`** | `FirestoreModels.kt`, `CollTalkRepository.kt`, `AuthAndOnboardingScreen.kt` | Fake default user profile | Cleared all defaults to `""` / `emptyList()` / `onboardingCompleted = false`; updated `firestore.rules` to allow clean initial profiles before onboarding. | **Removed from Runtime** |

---

## 3. Verification Check on Runtime Isolation

- `app/src/main/java/com/example/data/demo/DemoDataAdapter.kt` is retained **strictly isolated** as an unused static fixture for local unit/preview reference only.
- Static verification (`grep -rn "DemoDataAdapter" app/src/main/java/`) confirms **zero imports or references** to `DemoDataAdapter` anywhere in `ui/`, `viewmodel/`, `repository/`, or `MainActivity.kt`.
- `FeatureFlags.includeDemoDataFallback` is permanently set to `false` in both debug and release builds and verified by `FreshAccountAndErrorTest.kt`.
