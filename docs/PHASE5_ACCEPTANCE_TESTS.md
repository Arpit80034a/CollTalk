# CollTalk Phase 5 — Advanced Social & Academic Profiles Acceptance Matrix

This document maps every Phase 5 requirement to its implemented Android/Firebase components, automated verification tests, and physical-device verification checklist.

## Automated Acceptance Criteria (PROF-01 – PROF-10)

| ID | Acceptance Criterion | Implementation | Automated Verification |
|---|---|---|---|
| **PROF-01** | Real profile information & Edit Profile (avatar, optional cover, display name, atomic username, pronouns, bio, institution/department/degree/grad year, skills, academic & research interests, HTTPS portfolio links, zero demo data) | `ProfileEditorScreen.kt`, `ProfileImageCropper.kt`, `CollTalkRepository.kt`, `StorageRepository.kt`, `FirestoreModels.kt` | `Phase5ProfileAndReputationTest.freshAccount_hasZeroAuthoritativeMetricsAndZeroAutomaticBadges`, `profileValidation_enforcesDisplayNameUsernameBioGradYearAndHttpsOnlyUrls`; `phase5.profile.test.js` (`PROF-01`) |
| **PROF-02** | Profile visibility (`public`, `institution`, `connections`, `private`) enforced in Firestore Rules, Storage Rules & backend discovery | `firestore.rules`, `storage.rules`, `functions/handlers.js`, `ProfilePrivacySettingsScreen.kt` | `Phase5ProfileAndReputationTest.privacyEvaluator_enforcesAllProfileSectionsSharingAndPresencePolicies`; `phase5.profile.test.js` (`PROF-02`, `PROF-10`) |
| **PROF-03** | Follow request approval policy (`everyone` vs `approval_required`) enforced in Firestore Rules | `firestore.rules` (`follows/{edgeId}`), `CollTalkViewModel.kt`, `OtherUserProfileScreen.kt` | `phase5.profile.test.js` (`PROF-03`) |
| **PROF-04** | Direct messaging availability (`everyone`, `institution`, `connections`, `none`) enforced on canonical direct chat creation | `firestore.rules` (`conversations/{convId}`), `ProfilePrivacySettingsScreen.kt` | `phase5.profile.test.js` (`PROF-04`) |
| **PROF-05** | Online status & last seen privacy (`onlineStatusVisible`, `lastSeenVisibility`: `everyone`/`connections`/`nobody`) enforced in `presence/{uid}` rules and client writes | `firestore.rules` (`presence/{uid}`), `CollTalkViewModel.kt`, `ProfilePrivacySettingsScreen.kt` | `phase5.profile.test.js` (`PROF-05`) |
| **PROF-06** | Academic Portfolio CRUD across all 10 types, HTTPS links, Storage evidence upload, visibility enforcement, and strict anti-self-verification (`self_reported` / `pending_verification` only from client; `verified` server-only) | `PortfolioItemEditorSheet.kt`, `ProfilePortfolioRepository.kt`, `firestore.rules`, `storage.rules`, `functions/index.js` | `Phase5ProfileAndReputationTest.portfolioItemTypes_coverAllTenTypesAndTabCategorization`; `phase5.profile.test.js` (`PROF-06`) |
| **PROF-07** | Academic Reputation collections (`reputationEvents`, `reputationSummary`) locked against all client writes | `firestore.rules` (`allow write: if false`) | `phase5.profile.test.js` (`PROF-07`) |
| **PROF-08** | Contribution-based Academic Reputation engine: 6 contribution types only, rejects likes/followers, anti-self-endorsement, idempotency, 150pt/24h cap, transparent audit history, clean revocation recalculation, zero starter badges | `functions/handlers.js`, `functions/index.js`, `ProfileDomainEngine.kt`, `ProfilePortfolioComponents.kt` | `Phase5ProfileAndReputationTest.reputationPolicy_countsOnlySixContributionTypesAndExcludesLikesFollowersAndRevoked`; `phase5.profile.test.js` (`PROF-08`) |
| **PROF-09** | Authoritative profile bundle (`getAuthorizedProfileBundle`) enforces mutual blocks, `profileVisibility`, `portfolioVisibility`, `connectionsVisibility`, and computes real metrics (`0` on fresh accounts) | `functions/handlers.js`, `functions/index.js`, `ProfilePortfolioRepository.kt`, `OtherUserProfileScreen.kt` | `phase5.profile.test.js` (`PROF-09`) |
| **PROF-10** | Peer profile actions (Follow, Connect, Message, Request Guidance, Request Mentorship, Share, Report, Block), 5 non-wrapping tabs (`Posts`, `Portfolio`, `Achievements`, `Contributions`, `About`), and privacy-respecting `https://colltalk.app/@<username>` QR + App Links | `OtherUserProfileScreen.kt`, `ProfileScreen.kt`, `ProfilePortfolioComponents.kt`, `ProfileQrCode.kt`, `AndroidManifest.xml`, `public/.well-known/assetlinks.json` | `Phase5ProfileAndReputationTest.profileSharing_parsesCanonicalLinksAndGeneratesValidVersion3QrMatrix`; `phase5.profile.test.js` (`PROF-10`) |

## Physical-Device Verification Checklist (Pending)

Physical-device verification cannot be executed in the cloud build container and remains **0/21 pending** until installed on physical Android hardware:

- [ ] Install debug/staging APK on physical Android device A and device B.
- [ ] Capture new profile avatar via camera (`TakePicture`), crop 1:1 circular, upload, and verify device B observes the updated photo in real time.
- [ ] Select cover image via Android Photo Picker (`PickVisualMedia`), crop 16:7 wide, upload, and verify persistence across restart.
- [ ] Add Academic Portfolio items across multiple types (e.g., Research Project, Certification with verification request) and confirm clean separation between `Self-reported`, `Pending verification`, and `Verified`.
- [ ] Scan profile QR code (`https://colltalk.app/@<username>`) from device B and verify App Link opens the target profile (or respects `private` / non-discoverable restriction).
- [ ] Toggle each of the 10 Privacy controls on device A and confirm enforcement on device B (profile visibility, follow approval, connections-only messaging, hidden connections count, hidden online status/last seen, read receipts).
- [ ] Verify Light, Dark, and System Default adaptive themes render cleanly across Profile, Edit Profile, Cropper, Portfolio Editor, Privacy Settings, and Peer Profile screens.
