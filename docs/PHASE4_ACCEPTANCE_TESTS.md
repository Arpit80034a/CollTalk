# CollTalk Phase 4 — Social Network, Explore & Content Publishing Acceptance Tests

**Version:** `1.0.0-rc.4-phase4`  
**Firebase Project:** `gen-lang-client-0021037217` (`ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`)  
**Last Automated Run (UTC):** `2026-12-05`  
**Staging Debug APK:** `app/build/outputs/apk/debug/app-debug.apk` — `40,959,865` bytes  
**Staging Debug APK SHA-256:** `c57f9c62f0b10ffbcfe9ab0652e9d1a463efee9f97b42d11cb5d6a9be7b64607`  
**Automated Verification Totals:** **99 / 99 passing** (`33 / 33` Android JVM unit tests + `66 / 66` Firebase Emulator & Node tests), **0** Android Lint errors, `firestore.rules` deployed live.

> **Honesty Rule:** Automated JVM and Firebase Emulator tests verify rules, backend handlers, client state machines, and schemas locally. All multi-phone hardware/UI acceptance scenarios remain explicitly marked **`PENDING ON PHYSICAL DEVICE`** until executed on real Android smartphones.

---

## Phase 4 Acceptance Matrix (`SOCIAL-01` – `SOCIAL-20`)

| Test ID | Scenario | Automated Verification Evidence | Automated Status | Physical Device Status |
|---|---|---|---|---|
| **SOCIAL-01** | Follow, private follow request approve/decline, and unfollow with authoritative counts | `phase4.social.test.js` (`SOCIAL-01`), `Phase4SocialNetworkTest` (`canonicalRelationshipIds_areDeterministicAndSeparate`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-02** | Mutual connection request, accept, decline, remove (strictly separate from Follow) | `phase4.social.test.js` (`SOCIAL-02`), `Phase4SocialNetworkTest` (`canonicalRelationshipIds_areDeterministicAndSeparate`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-03** | Content creation supports all 10 SRS types, Room drafts, and CameraX / zero-permission Photo Picker | `Phase4SocialNetworkTest` (`contentTypesAndReactionTypes_coverAllSrsOptions`), `ContentCreatorSheet.kt`, `MessagingLocalDb.kt` (v2 `PostDraftDao`), `:app:lintDebug` (`0` errors) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-04** | 12-step media publishing pipeline (validate → init `media/{id}` → Storage upload → thumbnail → publish post; never inserts fake local post on failure) | `phase4.social.test.js` (`SOCIAL-03..05`), `SocialNetworkRepository.publishPostWithPipeline`, `StorageRepository.kt` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-05** | User B discovers User A's published post in Explore with interpretable explicit recommendation reason | `phase4.social.test.js` (`SOCIAL-03..05`), `Phase4SocialNetworkTest` (`recommendationEngine_explainsExplicitSignalsAndNeverFabricatesReasons`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-06** | Multi-reaction support (`like`, `insightful`, `celebrate`, `support`, `curious`) + invalid reaction denial | `phase4.social.test.js` (`SOCIAL-06..09`), `Phase4SocialNetworkTest` (`contentTypesAndReactionTypes_coverAllSrsOptions`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-07** | Comments and threaded replies (`parentCommentId`, `replyToAuthorName`) persisted to Firestore | `phase4.social.test.js` (`SOCIAL-06..09`), `SocialNetworkRepository.addThreadedComment`, `ExploreScreen.kt` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-08** | Interactive poll voting (`posts/{id}/pollVotes/{uid}`) enforces single-UID ownership | `phase4.social.test.js` (`SOCIAL-06..09`), `SocialNetworkRepository.voteOnPostPoll` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-09** | Social activity notifications delivered to target inbox (blocked & self-actions suppressed) | `phase4.social.test.js` (`SOCIAL-06..09`), `functions/handlers.js` (`handleSocialActivityNotification`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-10** | Save post bookmark and Share to CollTalk conversation / external Android share sheet | `phase4.social.test.js` (`SOCIAL-10..11`), `CollTalkViewModel.sharePostToConversation`, `ExploreScreen.kt` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-11** | Hide post, Not Interested, and Mute Topic persist to `users/{uid}/hiddenContent` and filter feed immediately | `phase4.social.test.js` (`SOCIAL-10..11`), `Phase4SocialNetworkTest` (`recommendationEngine_explainsExplicitSignalsAndNeverFabricatesReasons`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-12** | Restricted `connections`, `institution`, `community`, and `private` posts & Storage media denied to unauthorized users | `phase4.social.test.js` (`SOCIAL-12..13`), `firestore.test.js` (`12, 13, 15`), `storage.rules` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-13** | Mutual blocking hides posts, stories, Storage media, and Universal Search results in both directions | `phase4.social.test.js` (`SOCIAL-12..13`), `Phase4SocialNetworkTest` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-14** | 24-hour story creation with real Storage media upload and `expiresAt <= request.time + 24h` | `phase4.social.test.js` (`SOCIAL-14..16`), `Phase4SocialNetworkTest` (`storyExpiryPolicy_enforcesAuthoritative24HourLifetime`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-15** | Story viewer tracking (`stories/{id}/viewers/{uid}`) readable by story author | `phase4.social.test.js` (`SOCIAL-14..16`), `StoriesAndVideoViewer.kt` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-16** | Expired stories strictly denied by Firestore rules, Storage rules, and `getAuthorizedStoryItems` | `phase4.social.test.js` (`SOCIAL-14..16`), `Phase4SocialNetworkTest` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-17** | Author edits and deletes own post; post disappears from feed and becomes inaccessible | `phase4.social.test.js` (`SOCIAL-17..18`), `SocialNetworkRepository.editPost/deletePost` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-18** | Unauthorized non-author User B denied post edit and delete | `phase4.social.test.js` (`SOCIAL-17..18`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-19** | Short-form vertical video enforces `<= 25 MB`, `<= 60s`, MIME allowlist, and `largeScaleVideoDistributionEnabled = false` | `phase4.social.test.js` (`SOCIAL-19`), `Phase4SocialNetworkTest` (`videoUploadPolicy_enforcesStagingBandwidthAndDurationSafeguards`), `StoriesAndVideoViewer.kt` | **PASSED** | `PENDING ON PHYSICAL DEVICE` |
| **SOCIAL-20** | Fresh account Explore shows zero fake posts/stories/counts, Universal Search covers all 9 entities, and exact empty state `"Discover people and create your first update."` with 3 actions | `phase4.social.test.js` (`SOCIAL-20`), `Phase4SocialNetworkTest` (`freshAccountExploreAndSocialState_hasZeroFakeDataAndExactEmptyPrompt`) | **PASSED** | `PENDING ON PHYSICAL DEVICE` |

---

## Automated Breakdown (`99 / 99`)
- **Android JVM Unit Tests (`33 / 33`):** `CollTalkProductionModelsTest` (3), `ExampleUnitTest` (1), `ThemeModeTest` (3), `FreshAccountAndErrorTest` (4), `Phase2AuthAndDiscoveryTest` (7), `Phase3MessagingEngineTest` (9), `Phase4SocialNetworkTest` (6).
- **Firebase Emulator & Node Tests (`66 / 66`):** `firestore.test.js` (21), `storage.test.js` (4), `phase1.integration.test.js` (9), `phase2.auth_discovery.test.js` (5), `phase3.messaging.test.js` (7), `phase4.social.test.js` (10), `functions.test.js` (7), `config.test.js` (3).
- **Android Lint (`:app:lintDebug`):** `0` errors.
- **Policy Audit:** `0` prohibited storage/SMS permissions, `0` runtime `DemoDataAdapter` references.
