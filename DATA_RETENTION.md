# CollTalk — Data Retention & Deletion Policy (Draft — Legal Review Required)

## 1. Account Deletion Actions
When a user triggers **Profile → Settings → Delete Account & Data Permanently** (or submits a verified web deletion request at `[REPLACE: https://colltalk.app/delete-account]`):
- **Immediately Deleted:**
  - Firebase Authentication account
  - Private profile (`users/{uid}`) and private subcollections (`deviceTokens`, `blocks`, `conversationIndex`, `savedPosts`, `records`)
  - Public discovery profile (`publicProfiles/{uid}`) and unique handle reservation (`usernames/{usernameLower}`)
  - Private verification proof documents (`verificationDocuments/{uid}/`) and profile photo (`profileImages/{uid}/`) via `purgeUserData` Cloud Function
- **Retained / Anonymized Records:**
  - Messages previously sent in multi-user conversations remain visible to other conversation participants for conversation continuity, with sender attribution anonymized to "Deleted User" once the profile document is removed.
  - Safety moderation audit records (`auditLogs/`, `reports/`) are retained for up to **180 days** (or longer where required by law) to prevent abuse and comply with legal obligations.
  - Inactive FCM device tokens are purged on sign-out or after 90 days of inactivity.
