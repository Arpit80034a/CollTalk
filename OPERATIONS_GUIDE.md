# CollTalk Operations, Administration & Moderation Guide

This runbook covers ongoing institutional administration, verification reviews, official publishing, moderation workflows, and incident handling using CollTalk's hardened Cloud Functions (`functions/index.js`).

---

## 1. Admin & Moderator Role Architecture

| Role / Custom Claim | Scope & Capabilities | Assignment Method |
|---|---|---|
| `admin: true` | Full institutional management, verification review, role/claim revocation, official content publishing, report resolution | Bootstrapped via Firebase Admin SDK (`FIREBASE_SETUP.md` Step H) |
| `role: "moderator"` | Resolve abuse reports, hide violating posts/comments/anonymous questions (`moderatorResolveReport`) | Granted by admin via `reviewVerificationRequest` |
| `role: "official_publisher"` + `verifiedInstitutionId` | Publish Official News, institutional events, clubs, and resources scoped strictly to their verified institution | Granted by admin via `reviewVerificationRequest` |
| `role: "student" \| "faculty" \| "alumni" \| "researcher"` + `verifiedInstitutionId` | Verified higher-education member accessing institution-only communities, posts, and resources | Granted by admin via `reviewVerificationRequest` |

> **Security Rule:** Never edit `verifiedInstitutionId`, `verificationStatus`, or `role` directly from client apps; all role promotions and revocations must run through trusted Cloud Functions so Firestore documents and Firebase Auth custom claims stay synchronized.

---

## 2. Institutional Onboarding & Management (`adminManageInstitution`)

1. **Create or Update an Institution:**
   - Invoke callable `adminManageInstitution` with `action: "upsert_institution"`, `institutionId`, `name`, `domains`, `location`, and `verified: true`.
2. **Add Departments / Faculties:**
   - Invoke `adminManageInstitution` with `action: "upsert_department"`, `institutionId`, `departmentId`, and `name`.
3. **Verify Storage Resources Access:**
   - Official publishers upload syllabus PDFs, circulars, and notices under `institutions/{institutionId}/resources/...`.
   - `storage.rules` verifies that only verified members of `institutionId` can read those resources and only scoped official publishers for `institutionId` can upload them.

---

## 3. Reviewing Student, Faculty & Official Publisher Verifications (`reviewVerificationRequest`)

1. Inspect pending documents in `verificationRequests` (status `pending`) and review any uploaded ID in `verificationDocuments/{uid}/...` (accessible strictly to the submitting user and admins).
2. Confirm institutional affiliation and 18+ eligibility (reject any under-18 or unapproved school roles).
3. Invoke `reviewVerificationRequest`:
   - **Approve:** Sets `decision: "approved"`, `approvedRole` (strictly validated against allowlist), and `verifiedInstitutionId`. Updates `users/{uid}`, `publicProfiles/{uid}`, and Firebase Auth custom claims atomically, with `claimSyncPending` recovery tracking if Auth claim sync temporarily fails.
   - **Reject or Revoke:** Sets `decision: "rejected"` or `"revoked"`, clears `verifiedInstitutionId`, downgrades verification status, and **removes stale custom claims** immediately so revoked users lose privileged access.

---

## 4. Publishing Official Announcements, Clubs, Events & Opportunities (`adminPublishOfficialContent`)

1. Verified admins or scoped official publishers invoke `adminPublishOfficialContent` with `collection` (`officialNotices`, `events`, `clubs`, or `opportunities`), `institutionId`, and structured payload.
2. Backend verifies that non-admin publishers only publish for their exact `verifiedInstitutionId`.
3. Published Official News appears separately from the user Social Feed in the **Campus -> Official News** section with a verified publisher badge.

---

## 5. Content Moderation & Abuse Report Resolution (`moderatorResolveReport`)

1. Review open documents in `reports` (`status: "open"`).
2. Priority SLA:
   - **Child Safety (CSAE/CSAM):** Immediate emergency action — disable account, quarantine content, preserve evidence, and escalate to NCMEC / law enforcement per `public/legal/child-safety.html`.
   - **Harassment, Impersonation, Doxxing, Spam:** Review within 24 hours.
3. Invoke `moderatorResolveReport` with `reportId`, `resolution` (`dismissed`, `content_removed`, `user_warned`, or `user_suspended`), and optional `targetCollection` + `targetId` to flip `moderationStatus: "removed"` on violating posts, comments, or anonymous questions.
4. Every moderation action appends an immutable audit record to `moderationLogs`.

---

## 6. Handling Web-Submitted Account Deletion Requests

When a user emails `[PRIVACY_EMAIL]` per `public/legal/account-deletion.html`:
1. Verify email ownership matches the Firebase Auth user email and `@username`.
2. Execute complete cleanup via the same fail-closed paginated deletion pipeline (`executeCompleteAccountDeletion` in `functions/handlers.js`), removing `users/{uid}` subcollections, `publicProfiles/{uid}`, `usernames/{handle}`, conversation memberships, Cloud Storage files, and Firebase Auth credentials.
3. Confirm completion to the user within 7 business days and retain only the non-identifying deletion audit record.

---

## 7. Routine Operational Monitoring
- Review Firebase Billing & Budget Alerts weekly once Blaze is enabled.
- Inspect `_systemEvents` TTL / cleanup and Cloud Functions error logs in Google Cloud Logging.
- Verify App Check metrics before tightening enforcement on new app versions.
