# CollTalk — Production Operations, Institutional Admin & Incident Guide

**Scope:** Day-2 operator workflows for CollTalk (`gen-lang-client-0021037217`, primary DB `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`).  
**Privacy Golden Rule:** **NEVER log, export, or inspect private conversation message bodies or student verification documents in application logs, crash reports, or routine operator consoles.**

---

## 1. Operator-Only Institutional Administration (`scripts/colltalk-admin.js`)

CollTalk intentionally ships with **zero fake seeded official notices, clubs, events, or internships** in production, and never exposes institutional admin controls to ordinary students. Authorized operators manage institutions using the Firebase Admin SDK CLI at `scripts/colltalk-admin.js`.

### Prerequisites
1. Generate a least-privilege service account JSON in Google Cloud Console (store securely outside git; never commit it).
2. Export credentials and run from the repository root:
   ```bash
   export GOOGLE_APPLICATION_CREDENTIALS="/secure/path/colltalk-admin-sa.json"
   node scripts/colltalk-admin.js <command> [flags]
   ```

### Supported Commands

| Task | Command Example |
|---|---|
| Grant scoped operator roles (never grant blanket `admin` unnecessarily) | `node scripts/colltalk-admin.js grant-operator --uid <UID> --role verificationReviewer` (or `--role moderator`, `--role officialPublisher --institutionId <INST_ID>`) |
| Register a real university/college | `node scripts/colltalk-admin.js create-institution --id du-fot --name "University of Delhi" --domain "du.ac.in"` |
| Add a department | `node scripts/colltalk-admin.js create-department --institutionId du-fot --id cse --name "Computer Science & Engineering"` |
| Approve or reject student verification (also updates `(default)` mirror & revokes stale refresh tokens on reject/revoke) | `node scripts/colltalk-admin.js review-verification --requestId <REQ_ID> --decision approved` (or `rejected`) |
| Publish an official campus notice | `node scripts/colltalk-admin.js publish-notice --institutionId du-fot --title "Semester Schedule" --body "..." --department "CSE"` |
| Create verified campus community / club / event / career opportunity | `create-community`, `publish-club`, `publish-event`, `publish-opportunity` |
| Review open abuse/safety reports | `node scripts/colltalk-admin.js list-reports --status open` |
| Resolve a report & log audit trail | `node scripts/colltalk-admin.js resolve-report --reportId <ID> --action dismissed\|content_removed\|user_suspended --notes "..."` |
| Suspend or restrict an abusive user | `node scripts/colltalk-admin.js restrict-user --uid <UID> --status suspended --reason "..."` |
| Inspect pending web account deletion requests (`DEL-...`) | `node scripts/colltalk-admin.js list-deletion-requests --status pending` |

---

## 2. Monitoring & Alerting Checklist

| Subsystem | Where to Monitor | Alert Threshold / Action |
|---|---|---|
| **Android Crashes & ANRs** | Google Play Console → Android Vitals (and Firebase Crashlytics if added post-beta) | Investigate any crash-free session rate < 99.0% or ANR rate > 0.47% before increasing rollout %. |
| **Cloud Functions Reliability** | Firebase Console → Functions → Logs & Metrics | Alert on 5xx spikes, `retryable_failed` notification backlog, or `_deletionJobs` entries in `status: "failed"`. |
| **Authentication & Abuse** | Firebase Console → Authentication & App Check Metrics | Watch for unverified App Check requests, rapid signup spikes, or repeated failed verification attempts. |
| **Push Notifications (FCM)** | Cloud Functions `onNewMessageNotify` structured logs (metadata only — never log message text) | Monitor `permanent_failed` vs `retryable_failed` counts and invalid-token pruning rate. |
| **Storage & Mirror Health** | Cloud Storage Usage + `mirror*Auth` Function logs | Verify `(default)` mirror stays in sync with named DB; alert on any mirror function error so revoked members never retain stale Storage access. |
| **Firestore & Billing Cost** | Google Cloud Billing Budgets + Firestore Usage | Set budget email alerts at 50% / 90% / 100%; remember **billing alerts do NOT cap spend** — tune `checkRateLimit` limits in `functions/handlers.js` and `maxInstances` in `functions/index.js`. |
| **Gemini AI Logic Usage** | Firebase Console → AI Logic Quotas | Monitor daily request volume and per-user throttling; keep App Check enforced to block scripted quota exhaustion. |

---

## 3. Moderation & Safety Operations

1. **Triage Queue:** Review `list-reports --status open` daily (or within 24 hours for urgent harassment/CSAE reports).
2. **Escalated Media Inspection (Audited Only):** Operators **cannot** browse private chat attachments directly via `storage.rules`. If a serious safety report requires inspecting reported media, an authorized moderator invokes the audited callable **`requestModeratedMediaAccess`** with an active `open`/`reviewing` `reportId`. Every call writes an immutable entry to `auditLogs` and returns a short-lived signed URL (never a persistent token).
3. **Account Deletion SLA:** In-app deletions execute immediately via `deleteAccountCompletely` (checkpointed in `_deletionJobs/{uid}`). Web requests from `public/legal/account-deletion.html` land in `deletionRequests` with a `DEL-...` tracking ID; verify ownership and process within 7 days (well inside the 30-day policy window).
4. **Feature Flags (v1.0 Defaults):**
   - `schoolBridgeEnabled = false` — **MUST remain disabled in v1.0** (18+ university/college audience only).

---

## 4. Firestore Backups & Disaster Recovery

1. Enable **scheduled Firestore backups** in Google Cloud Console (`Firestore → Backups`) for primary database `ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6` (daily retention: 7 days; weekly: 4 weeks) once on Blaze.
2. Note: Because `(default)` only holds derived authorization mirror documents, you can rebuild `(default)` mirror docs from the primary database if ever needed.
3. **Recovery Drill:** Before public launch, test exporting and restoring a backup into a separate staging project (never overwrite production directly).

---

## 5. Incident Response Runbook

1. **Containment (0–15 min):**
   - Abuse/spam wave: tighten `checkRateLimit` or lower Cloud Functions `maxInstances`, enforce App Check, suspend offending UIDs via `colltalk-admin.js restrict-user`.
   - Security rule regression: roll back `firestore.rules` or `storage.rules` in Firebase Console → Rules → Version History immediately.
   - Bad APK release: halt staged rollout in Google Play Console immediately.
2. **Investigation (15–60 min):**
   - Inspect `auditLogs`, `_deletionJobs`, and Cloud Functions error traces (redacting all PII).
3. **Remediation & Postmortem:**
   - Add a regression test to `firestore.test.js`, `storage.test.js`, `phase8.security.test.js`, or `functions.test.js`, verify 100% pass in CI, deploy fix, and document root cause in `CHANGELOG.md`.

---

## 6. Phase 8 Production Telemetry, Hosting & App Check Verification

- **Client Privacy-Safe Telemetry (`ReliabilityMonitor.kt` + `FirestoreErrorHandler.kt`):** Tracks crash class names, failed message sends, failed media uploads, push failures, permission-denied counts, and ANR warnings without logging emails, phone numbers, or private message bodies.
- **Backend Operational Metrics (`_operationalMetrics`):** Strictly admin-read, backend-written via `reportOperationalHealthEvent` with SHA-256 truncated actor hash and sanitized error codes.
- **App Check Release Separation:** `firebase-appcheck-debug` is scoped to `debugImplementation` and `AppCheckHelper.kt` is split into `app/src/debug/` (debug token + `DebugAppCheckProviderFactory`) and `app/src/release/` (`RecaptchaAppCheckProviderFactory` only, zero debug references).
- **Legal Documentation Hosting:** Deploy static legal & account-deletion pages (`public/legal/`) with `firebase deploy --only hosting` (or `.github/workflows/firebase-deploy.yml` with `hosting_only` / `all_including_functions_and_hosting`) using the `hosting` config in `firebase.json`.

---

## 7. Phase 10 Post-Launch Play Operations, Update Releases & Pre-Marketing Gate

### 7.1 Post-Launch Operational Cadence

| Domain | Operational Owner & Tool | Target SLA / Trigger |
|---|---|---|
| **Crash & ANR Monitoring** | Google Play Console → **Android Vitals** + `_operationalMetrics` | Crash-free session rate `>= 99.5%`, ANR rate `< 0.47%`; halt staged rollout immediately on any spike. |
| **UGC Moderation Operations** | `SafetyModerationScreen` (scoped moderator claims) + `scripts/colltalk-admin.js list-reports` | Critical CSAE/CSAM reports `< 1 hour` (immediate suspension + NCMEC escalation); standard harassment/spam reports `< 24 hours`. |
| **User Support Process** | Public support inbox (`arpitsuman17@gmail.com`) + `public/legal/support.html` | First response within `2–3 business days`; moderation appeal review within `5 business days`. |
| **Security Incident Handling** | Section 5 Incident Response Runbook + Firebase Console Rules History | Containment `< 15 min`; PII-redacted investigation `< 60 min`; regression test added before hotfix deploy. |
| **Data Deletion Processing** | Self-service `deleteAccountCompletely` + `scripts/colltalk-admin.js list-deletion-requests` | In-app deletion immediate; web portal (`DEL-...`) verified and completed within `7 business days`. |
| **Database Backups** | Google Cloud Console → Firestore Backups (`ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6`) | Daily retention `7 days`, weekly retention `4 weeks`; quarterly staging restore drill. |
| **Cost & Abuse Monitoring** | Google Cloud Billing Budgets + Firebase Console Usage (Auth SMS, Firestore, Storage, Functions, AI Logic) | Budget alerts at `50% / 90% / 100%`; pair with `ABUSE_RATE_LIMITS`, `maxInstances`, and Play Integrity App Check enforcement (alerts alone do not cap spend). |

### 7.2 Standard Update Release Process

1. Increment `versionCode` (monotonically) and `versionName` in `app/build.gradle.kts` and document changes in `CHANGELOG.md`.
2. Push to `main` and confirm all 5 jobs in `.github/workflows/android-ci.yml` pass green (`179 / 179` automated tests + `0` Lint errors).
3. Trigger `.github/workflows/play-release.yml` manually (owner approval required in `production` environment) to generate verified **`CollTalk-release.aab`** and **`CollTalk-release.apk`**.
4. Upload `CollTalk-release.aab` manually to **Internal testing** first, verify on physical devices, then promote to **Production** via staged rollout (**5% → 20% → 50% → 100%**). Never enable automatic publishing.

### 7.3 Hard Pre-Marketing Engineering Release Gate

Large-scale marketing and campus launch campaigns **MUST NOT** start until the application owner confirms every gate below:
- [ ] Production Firebase backend deployed (`firestore.rules`, `firestore.indexes.json`, `storage.rules`, `functions/`, `hosting`) with Blaze billing budgets and scheduled Firestore backups enabled.
- [ ] Google Play App Signing SHA-1 & SHA-256 registered in Firebase Console (Auth + Play Integrity App Check) and `public/.well-known/assetlinks.json`.
- [ ] Internal & Closed Testing completed on physical devices with zero open P0/P1 defects and Android Vitals within healthy thresholds.
- [ ] Support (`arpitsuman17@gmail.com`), moderation triage, and 7-day web deletion operations active.
- [ ] Application owner explicitly approves release candidate readiness before starting marketing.


