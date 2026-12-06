# CollTalk — Privacy Policy

**Effective Date:** 2026-12-06  
**Data Controller / Operator:** CollTalk  
**Contact Email:** `arpitsuman17@gmail.com`  
**Hosted Web Version:** `https://gen-lang-client-0021037217.web.app/legal/privacy-policy.html`

> **Legal Counsel Notice:** This document accurately reflects CollTalk's production Android and Firebase implementation. Review by qualified legal counsel is recommended prior to commercial distribution.

## 1. Information We Collect
- **Account Information:** Firebase UID, linked Google Sign-In, email address, and/or E.164 mobile phone number, display name, and unique `@username`.
- **Academic Profile Data:** Institution, campus, faculty, department, programme, graduation year, bio, portfolio items/links, skills, academic/research interests, and optional profile/cover photos.
- **User-Generated Content:** Messages, attachments, voice notes, social posts, comments, stories, reactions, community memberships, event registrations, and project/opportunity applications.
- **Optional Contacts Matching:** Only when you explicitly grant Android Contacts permission and opt in to phone discovery, phone numbers are cryptographically hashed via HMAC before lookup against opted-in users. Raw contact books are never stored.
- **Institutional Verification Data (Optional):** Institutional email, enrollment reference, and uploaded proof documents stored in private Cloud Storage (`verification/{uid}/`), accessible strictly to you and authorized verification reviewers.
- **Device & Notification Tokens:** Firebase Cloud Messaging (FCM) tokens for push notifications (removed on sign-out or account deletion).
- **Operational Telemetry:** Privacy-safe reliability counters (crash class names, failed operation counts, and anonymized path patterns). Private message content, emails, and phone numbers are strictly scrubbed from logs.

## 2. Public vs. Private Information
- Discoverable profile information (`publicProfiles/{uid}`) includes only your chosen display name, `@username`, institution, academic programme, bio, skills, and approved verification badge.
- Private email addresses, phone numbers, verification documents, block lists, hidden content lists, and private settings are **never** exposed to other users.

## 3. CollTalk AI Academic Assistant
- Prompts you submit to the optional AI Academic Assistant are processed via **Firebase AI Logic (Google Gemini)** under daily fair-use limits (25 prompts/day).
- You control which authorized CollTalk sources (academic profile, live opportunities, active projects, communities, verified campus notices) are shared with AI via opt-in toggles.
- **Private direct/group messages and verification documents are never sent to AI models.**

## 4. Encryption, Security, Retention & Account Deletion
- All data in transit is encrypted over **HTTPS/TLS** and encrypted at rest on Google Cloud / Firebase infrastructure, protected by default-deny Firestore and Storage Security Rules and Firebase App Check.
- **Encryption Accuracy:** Messages on CollTalk are **not** end-to-end encrypted (E2EE) in this release so moderation, abuse review, and multi-device sync operate reliably. See `docs/E2EE_ARCHITECTURE_ROADMAP.md` for future E2EE design plans.
- You may permanently delete your CollTalk account anytime inside the app (**Profile → Settings → Account & Security → Delete Account Permanently**) after fresh reauthentication, or via our public web deletion portal (`https://gen-lang-client-0021037217.web.app/legal/account-deletion.html`). See `DATA_RETENTION.md` for full retention schedules.
