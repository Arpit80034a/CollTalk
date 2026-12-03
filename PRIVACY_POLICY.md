# CollTalk — Privacy Policy (Draft — Developer & Legal Review Required)

**Effective Date:** `[REPLACE: YYYY-MM-DD]`  
**Data Controller / Developer:** `[REPLACE: Developer Legal Name / Organization]`  
**Contact Email:** `[REPLACE: privacy@colltalk.app]`

> **Notice:** This document accurately reflects CollTalk's technical implementation. It must be reviewed by qualified legal counsel and published at a public HTTPS URL before Google Play submission.

## 1. Information We Collect
- **Account Information:** Name, email address, and unique user ID provided via Google Sign-In (Firebase Authentication).
- **Academic Profile Data:** Username, institution, faculty, department, programme, graduation year, bio, portfolio links, skills, interests, and optional profile photo.
- **User-Generated Content:** Messages, attachments, social posts, comments, reactions, community memberships, event registrations, and project/opportunity applications.
- **Institutional Verification Data (Optional):** Institutional email, enrollment ID reference, and uploaded proof documents stored in private Cloud Storage (`verificationDocuments/{uid}/`), accessible only to you and authorized verification administrators.
- **Device & Notification Tokens:** Firebase Cloud Messaging (FCM) device tokens for delivering push notifications (removed on sign-out).

## 2. Public vs. Private Information
- Discoverable profile information (`publicProfiles/{uid}`) includes only your chosen display name, username, institution, academic programme, bio, skills, and approved verification badge.
- Personal email addresses, private verification documents, block lists, and private bookmarks are **never** exposed to other users.

## 3. AI Academic Assistant
Prompts you intentionally send to the CollTalk AI Academic Assistant are processed via Firebase AI Logic (Google Gemini) to generate educational responses. Do not share sensitive passwords, financial credentials, or confidential government IDs in AI prompts.

## 4. Data Security, Retention & Account Deletion
All data is encrypted in transit (TLS) and protected by default-deny Firebase Security Rules. You may delete your CollTalk account permanently at any time inside the app (**Profile → Settings → Delete Account & Data Permanently**) or via our public web request page at `[REPLACE: https://colltalk.app/delete-account]`. See `DATA_RETENTION.md` for retention timelines.
