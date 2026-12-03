# CollTalk — Production Operations & Monitoring Guide

## 1. Monitoring & Observability Setup
- **Firebase Crashlytics (Recommended before public launch):** Add `com.google.firebase:firebase-crashlytics` and Gradle plugin in production builds to monitor crashes and ANRs without logging private message bodies or verification documents.
- **Auth & Firestore Health:** Monitor Authentication sign-in error rates, Firestore read/write/rule-denial metrics, and Cloud Functions execution error logs in Firebase Console.
- **AI Logic Usage & Quotas:** Monitor Firebase AI Logic request volumes and enforce per-project rate limits + App Check Play Integrity to prevent unauthorized API abuse.
- **Cloud Billing Alerts (Mandatory on Blaze Plan):** Configure Google Cloud Billing budget alerts at **50%**, **80%**, and **100%** of monthly spend targets before enabling Storage & Cloud Functions publicly.

## 2. Moderation Operations (`reports/` Queue)
- User reports submitted via the app write to `reports/{reportId}` with `status: "open"`.
- Only accounts carrying Firebase Auth custom claims `{ moderator: true }` or `{ admin: true }` can read/resolve `reports/`.
- Triage SLA targets:
  - Child safety / CSAM / severe threats: Immediate escalation & account suspension (< 1 hour).
  - Impersonation / scam listings: Review & remove within 24 hours.
  - Harassment / spam: Review, warn, or restrict account and record decision in `auditLogs/`.

## 3. Incident Handling & Feature Flags
- **Kill Switches:** `FeatureFlags.kt` gates `schoolBridgeEnabled` off in release builds. For dynamic runtime kill switches in production, integrate Firebase Remote Config in P3.
- **Security Incident Response:** Revoke compromised user sessions via `admin.auth().revokeRefreshTokens(uid)`, inspect `auditLogs/`, rotate any affected operator credentials, and publish hotfix rules via `firebase deploy --only firestore:rules,storage`.

## 4. Backups & Disaster Recovery
- Enable **Firestore Point-in-Time Recovery (PITR)** and scheduled daily exports to a locked Cloud Storage backup bucket in Google Cloud Console.
- Never log private message content, user emails, or `verificationDocuments/` paths in plain Crashlytics/Analytics events.
