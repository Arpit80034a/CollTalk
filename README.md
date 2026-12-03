# CollTalk — Native Android Academic Social & Campus Communication Platform

CollTalk is a native Kotlin + Jetpack Compose + Material 3 Android application combining Telegram/WhatsApp-style campus messaging, an Instagram-inspired media-first Explore feed, an institutional Campus ecosystem, a Career Hub, Academic Reputation portfolios, and a Gemini AI Academic Assistant powered by Firebase AI Logic.

## Tech Stack
- **Android UI:** Kotlin, Jetpack Compose, Material 3 (full Light & Dark mode, adaptive phone bottom bar + tablet/desktop NavigationRail & two-pane split Chats)
- **Backend:** Firebase Authentication (Google Sign-In via Jetpack Credential Manager), Cloud Firestore (multi-user shared collections + default-deny security rules), Firebase Cloud Storage, Firebase Cloud Messaging, Firebase AI Logic (`Firebase.ai`) + App Check, and Firebase Cloud Functions (`functions/`)
- **Media & Privacy:** Zero-permission Android Photo Picker (`PickVisualMedia`), SAF Document Picker (`OpenDocument`), Coil Compose

## Quick Start
1. Review `ANDROID_BUILD_GUIDE.md` for JDK 17+, Android Studio, Windows 11, and ADB installation commands.
2. Review `FIREBASE_SETUP.md` before deploying Cloud Storage, Cloud Functions, or switching to a production Firebase project.
3. Run unit tests & build debug APK:
   - Windows: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`
   - Linux/macOS: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
4. Run the 20-case Firestore security rules test suite:
   - `npm install && npm run test:emulator`

## Project Documentation
- `PRODUCTION_READINESS.md` — Full feature-by-feature production readiness audit & checklist
- `ANDROID_BUILD_GUIDE.md` — Local build, APK install, ADB, and signed release guide
- `FIREBASE_SETUP.md` — Production Firebase Console, billing, Storage, Functions & App Check setup
- `FIRESTORE_SCHEMA.md` — Complete Firestore & Cloud Storage schema reference
- `SECURITY_AUDIT.md` — Security architecture & live Firestore emulator test results
- `DEVICE_TEST_REPORT.md` — Physical 2-device acceptance testing matrix
- `PLAY_STORE_RELEASE.md` — Store listing, Internal/Closed Testing & Play Console policy guide
- `OPERATIONS_GUIDE.md` — Production monitoring, moderation, incident response & backups
- `PRIVACY_POLICY.md`, `TERMS_OF_SERVICE.md`, `COMMUNITY_GUIDELINES.md`, `DATA_RETENTION.md`, `CHILD_SAFETY_STANDARDS.md`
