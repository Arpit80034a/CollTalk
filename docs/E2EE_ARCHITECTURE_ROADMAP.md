# CollTalk Future End-to-End Encryption (E2EE) Architecture Roadmap

**Document Status:** Architecture Roadmap (NOT Implemented in Current Release)  
**Last Updated:** 2026-12-06

---

## 1. Current Production Encryption Posture (Honest Disclosure)
CollTalk currently protects all communications using:
- **Transport Encryption:** HTTPS/TLS 1.2+ for all Firebase Authentication, Cloud Firestore, Cloud Storage, Cloud Functions, FCM, and Firebase AI Logic traffic.
- **Encryption at Rest:** Google Cloud / Firebase server-side encryption at rest.
- **Access Control:** Default-deny Firestore & Storage Security Rules enforcing active conversation membership, mutual blocking, and App Check attestation.

**CollTalk messages are NOT end-to-end encrypted (E2EE) in the current release.** No screen, privacy policy, or store listing claims E2EE.

---

## 2. Target Architecture for Future Opt-In E2EE Direct & Group Chats
When CollTalk introduces E2EE in a future major release (targeted for Secret Chats / Private 1:1 DMs first, while keeping public/campus communities & official channels server-moderated):

1. **Cryptographic Protocol:**
   - Signal Protocol (X3DH key agreement + Double Ratchet for 1:1 DMs; Sender Keys or MLS RFC 9420 for encrypted small groups).
   - Hardware-backed Android Keystore (`StrongBox` / TEE) for device identity keypairs; never exported to cloud backups (`android:allowBackup="false"` already enforced).
2. **Key Distribution & Verification:**
   - Per-device public Identity Keys, Signed Prekeys, and One-Time Prekeys stored in a new `users/{uid}/e2eeDevices/{deviceId}` collection.
   - Safety Number / QR fingerprint verification screen so participants can detect MITM key changes.
3. **Encrypted Media Attachments:**
   - Client generates a random 256-bit AES-GCM content key + IV per attachment, encrypts media locally before uploading ciphertext to `conversations/{conversationId}/...`, and sends the key + SHA-256 digest inside the E2EE message payload.
4. **Abuse Reporting Under E2EE (Message Franking):**
   - Implement cryptographic message franking (HMAC commitment verified by server without reading plaintext) so a recipient who reports an abusive E2EE message can voluntarily forward a cryptographically verifiable plaintext report to human moderators.
5. **Pre-Launch Requirements Before Shipping E2EE:**
   - Independent third-party cryptographic audit of key management, backup recovery, and multi-device linking.
   - Zero-fallback UI indicator distinguishing E2EE chats from standard TLS-protected campus/community chats.
