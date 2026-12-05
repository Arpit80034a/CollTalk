# CollTalk — Media, Camera & Voice Architecture Specification

**Document Version:** `1.0.0`  
**Status:** Authoritative Media Contract (Gate A/B)

---

## 1. Authoritative Media Record Lifecycle (`media/{mediaId}`)

Selecting a local `Uri` on Android NEVER marks media as ready or published. Every media asset progresses through a strict state machine in Firestore `media/{mediaId}`:

```text
[Local File Picked / Captured / Recorded]
      |
      v
1. pending      — Client calls initializeMediaUpload (validates MIME, size, parent access).
                  Creates media/{mediaId} with uploadStatus = "pending".
      |
      v
2. uploading    — WorkManager / StorageRepository uploads bytes to Cloud Storage path
                  with resumable session URI saved locally (Room UploadDraftEntity in Phase 5).
      |
      +---> [Network drop / Cancel] -> failed (retryable) or deleted (cancelUpload).
      |
      v
3. uploaded     — Upload bytes complete in Cloud Storage; metadata recorded.
      |
      v
4. processing   — finalizeMediaUpload / Cloud Storage trigger verifies object exists,
                  checks real content-type & byte size, records width/height/durationMillis,
                  generates thumbnail if image/video.
      |
      +---> [Validation / Corrupt File] -> failed (quarantined, not attachable).
      |
      v
5. ready        — Media record is now attachable to messages, posts, stories, or profiles.
      |
      v
6. deleted      — Soft-marked deleted; Cloud Function removes Storage object + thumbnail.
```

---

## 2. Cloud Storage Path Hierarchy & Enforcement (`storage.rules`)

| Path Pattern | Owner & Read Access | Allowed MIME Types | Max Size | Download URL Policy |
|---|---|---|---|---|
| `profileImages/{ownerUid}/{fileName}` | Owner write; authenticated non-blocked read | `image/jpeg`, `image/png`, `image/webp` | 5 MB | Authenticated SDK / public avatar URL allowed |
| `posts/{postId}/{ownerUid}/{fileName}` | Post author write; read enforces post `visibility`, `moderationStatus == active`, mutual block & institution check via `(default)` mirror | `image/jpeg`, `image/png`, `image/webp`, `video/mp4` | 25 MB | Public posts may cache URL; restricted posts use authenticated SDK read |
| `conversations/{conversationId}/attachments/{ownerUid}/{fileName}` | Active member write; **ONLY active members of `conversationId`** may read (blanket admin denied — `R13`) | `image/jpeg`, `image/png`, `image/webp`, `application/pdf`, `video/mp4`, `audio/mp4`, `audio/mpeg` | 20 MB | **NO persistent download token URLs (`exposeDownloadUrl = false`).** Read strictly via `StorageRepository.downloadAuthenticatedBytes` |
| `projects/{projectId}/{ownerUid}/{fileName}` | Project member write; visibility-scoped read | Images, PDFs, videos | 20 MB | Visibility-scoped |
| `events/{eventId}/{ownerUid}/{fileName}` | Event organizer write; authenticated read | Images, PDFs | 20 MB | Authenticated read |
| `institutions/{institutionId}/resources/{ownerUid}/{fileName}` | Verified publisher write; **authoritative verified members of `institutionId` only** (`R4-Storage`) | Images, PDFs | 20 MB | Authenticated SDK read |
| `verificationDocuments/{ownerUid}/{fileName}` | Owner write; **ONLY owner or scoped `verificationReviewer`** (`S4`, `R5-Storage`) | `image/jpeg`, `image/png`, `image/webp`, `application/pdf` | 10 MB | **Strictly private (`downloadUrl = null`).** Never exposed publicly |

---

## 3. Android Capture, Selection & Playback Architecture

### 3.1 Zero-Permission Gallery & Document Picking (`Implemented`)
- **Images & Videos:** Android Photo Picker (`ActivityResultContracts.PickVisualMedia`) — requires **zero** `READ_EXTERNAL_STORAGE` / `READ_MEDIA_*` permissions (Google Play compliant).
- **Documents (PDF):** Storage Access Framework (`ActivityResultContracts.OpenDocument`) — zero broad storage permissions.

### 3.2 Camera Integration (`FR-MEDIA-002` — Planned Phase 5)
- Enable CameraX dependencies already catalogued in `gradle/libs.versions.toml` (`androidx-camera-core`, `camera2`, `lifecycle`, `view`).
- Declare `<uses-permission android:name="android.permission.CAMERA" />` and `<uses-feature android:name="android.hardware.camera" android:required="false" />`.
- Request `CAMERA` at runtime via `ActivityResultContracts.RequestPermission()` with explicit rationale and graceful fallback to Photo Picker if denied.
- Compress captured JPEG to <= 2048px long edge (85% quality) and strip sensitive GPS EXIF tags before upload (`NFR-PRIV-001`).

### 3.3 Voice Message Recording & Playback (`FR-MEDIA-003` — Planned Phase 5)
- Declare `<uses-permission android:name="android.permission.RECORD_AUDIO" />` and request at runtime before starting capture.
- Record AAC-LC in MP4 container (`audio/mp4`, `.m4a`, 44.1kHz mono, 64 kbps, max 5 minutes / <= 5 MB) using `MediaRecorder` scoped cleanly to app cache dir (`context.cacheDir`).
- Capture waveform amplitude samples during recording for crisp playback visualization; clean up temporary cache file after upload or cancel.
- Stream/play received voice notes using authenticated local cache (`downloadAuthenticatedBytes` → private cache file) and `MediaPlayer` / ExoPlayer with play/pause, scrub, duration, and single-active-player audio focus handling.

### 3.4 Resumable Uploads & Interrupted Recovery (`NFR-REL-003`)
- Phase 5 stores upload intent and Firebase Storage resumable `uploadSessionUri` in `UploadDraftEntity` (Room) and executes via `WorkManager` with `NetworkType.CONNECTED` constraint so switching networks or backgrounding the app never silently drops an attachment.
