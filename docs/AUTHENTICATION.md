# CollTalk — Authentication, Identity & Contact Discovery Specification

**Document Version:** `1.0.0`  
**Status:** Authoritative Identity Contract (Gate A/B)

---

## 1. Canonical Identity Model

- **Single Canonical User ID:** `FirebaseAuth.currentUser.uid` (`uid`).
- **Prohibited Identity Keys:** Email addresses, E.164 phone numbers, usernames, display names, and device IDs MUST NEVER be used as primary user identifiers or foreign keys in shared collections.
- **Multi-Provider Account Linking:** A user may sign in with Google (`google.com`) and/or Phone (`phone`), and link the second provider onto the same Firebase Auth account via `currentUser.linkWithCredential(...)`. Collisions (`FirebaseAuthUserCollisionException`) MUST be surfaced cleanly as `ALREADY_EXISTS` with account-recovery guidance—never creating a duplicate user profile.

---

## 2. Supported Authentication Flows

### 2.1 Google Sign-In (`FR-AUTH-002` — Implemented, Device Test Pending)
- Implemented in `app/src/main/java/com/example/data/firebase/GoogleAuthHelper.kt` using Jetpack `CredentialManager` (`GetSignInWithGoogleOption` + `GetGoogleIdOption` auto-select) exchanging the Google ID token via `GoogleAuthProvider.getCredential(token, null)`.
- **Anonymous Auth Strictly Prohibited:** `signInAnonymously()` is unprovisioned and banned across the entire codebase.
- **SHA-1 Fingerprint Requirement:** The active APK signing certificate SHA-1 MUST be registered in Firebase Console (`app/google-services.json`). Current debug keystore SHA-1: `2A:A5:2B:CC:36:A8:D3:B6:64:DC:9F:E2:12:BE:85:06:3D:C2:28:E8`.

### 2.2 Phone Number Authentication (`FR-AUTH-001`, `FR-AUTH-003` — Planned Phase 2)
- Uses Firebase Phone Auth (`PhoneAuthProvider.verifyPhoneNumber`) with:
  1. Strict E.164 phone normalization (e.g., `+919876543210`) before submission.
  2. Play Integrity / reCAPTCHA Enterprise attestation automatically managed by Firebase Auth SDK (configured with SHA-256 in Firebase Console).
  3. 60-second resend cooldown, clear SMS timeout / invalid OTP / quota-exceeded (`RATE_LIMITED`) error mapping via `CollTalkError`.
  4. On verification success:
     - Updates `users/{uid}.phoneNumber` (private only, NEVER copied to `publicProfiles/{uid}`) and `users/{uid}.phoneVerified = true`.
     - Calls backend trigger/callable to update the private HMAC entry in `_phoneLookupIndex/{hmac}` if `users/{uid}/settings/privacy.phoneDiscovery == true`.

### 2.3 Onboarding & Eligibility Gate (`FR-AUTH-004`, `FR-AUTH-005`)
Every newly authenticated user with `onboardingCompleted == false` MUST complete:
1. **18+ Age Eligibility Confirmation** (`ageEligibilityStatus = "verified_18_plus"`, `ageConfirmed18Plus = true`). School Bridge (minors) stays disabled in v1.0.
2. **Terms of Service & Privacy Policy Consent** (`tosAccepted = true`).
3. **Display Name & Unique Username Reservation** (`reserveUsername` atomic transaction on `usernames/{normalizedUsername}` + `usernameOwners/{uid}`).
4. **Zero Fabricated Defaults:** Account initializes with empty bio, empty skills/interests until entered by the user, `approvedVerificationStatus = "Unverified"`, and zero conversations/posts/connections.

---

## 3. Privacy-Preserving Contact Discovery (`FR-AUTH-008` — Planned Phase 2)

Plain SHA-256 hashes of phone numbers are **explicitly prohibited** because the 10-digit national phone number space can be brute-forced offline in seconds.

CollTalk's contact matching architecture enforces five mandatory safeguards:
1. **Explicit Consent & Permission:** Request Android `READ_CONTACTS` runtime permission ONLY when the user taps *"Find friends from contacts"* and accepts an in-app privacy disclosure explaining that contacts are never stored.
2. **Client-Side E.164 Normalization:** Normalize selected phone numbers to E.164 in memory on-device; discard malformed entries.
3. **Server-Keyed HMAC Lookup (`matchContacts` Callable):**
   - Client sends normalized E.164 numbers over TLS in bounded batches (<= 200 per request) to the authenticated `matchContacts` Cloud Function.
   - Cloud Function computes `HMAC-SHA256(SERVER_PHONE_PEPPER_SECRET, e164)` using a secret stored strictly in Google Cloud Secret Manager (NEVER bundled in the APK or client code).
   - Looks up `_phoneLookupIndex/{hmac}` (inaccessible to client Firestore rules: `allow read, write: if false`).
   - Returns ONLY matched `publicProfiles` where `discoverable == true`, `settings/privacy.contactDiscovery == true`, `accountStatus == "active"`, and no mutual block exists.
4. **Zero Address-Book Retention:** Cloud Function MUST NOT persist, log, or cache the caller's uploaded phone list.
5. **Anti-Enumeration Rate Limiting:** Strict per-UID sliding window in `_rateLimits` (e.g., max 5 batches / 24h) returning `RATE_LIMITED` on abuse.

---

## 4. Session Lifecycle, App Check & Token Revocation

- **App Check:** `AppCheckHelper.kt` installs `DebugAppCheckProviderFactory` in debug builds and `PlayIntegrityAppCheckProviderFactory` (planned upgrade from reCAPTCHA where appropriate) in release builds. Enforcement in Firebase Console must be enabled prior to public launch.
- **Immediate Revocation (`R4`):** Whenever an account is suspended, deleted, or has institutional verification revoked (`reviewVerificationRequest` / `purgeUserData`), the backend calls `admin.auth().revokeRefreshTokens(uid)` AND updates authoritative `users/{uid}` (checked directly by `firestore.rules` and mirrored to `(default)` for `storage.rules`).
- **Device Registration (`FR-AUTH-009`):** `CollTalkMessagingService` stores per-device FCM tokens in `users/{uid}/devices/{deviceId}` and deletes the current `deviceId` record on sign-out (`revokeDevice`).
- **Account Deletion (`FR-AUTH-011`):** In-app deletion requires fresh re-authentication (<= 5 minutes) before invoking `purgeUserData`; uninstalled users submit tracked requests via `public/legal/account-deletion.html` → `submitWebDeletionRequest`.
