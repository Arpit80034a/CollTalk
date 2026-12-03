# CollTalk — Child Safety Standards & School Bridge Readiness Policy

**Contact Point for Child Safety Inquiries:** `[REPLACE: safety@colltalk.app]`

1. **Zero Tolerance for CSAE / CSAM:** CollTalk strictly prohibits any Child Sexual Abuse Material (CSAM) or Child Sexual Exploitation and Abuse (CSAE). Suspected violations result in immediate account termination, evidence preservation, and reporting to NCMEC and relevant law enforcement authorities.
2. **Initial Release Age Scope (18+):** To protect minors, CollTalk v1.0 is scoped strictly to higher-education adults (18+). The **School Bridge** module is **disabled in all production release builds** via `FeatureFlags.schoolBridgeEnabled = BuildConfig.DEBUG`.
3. **Prerequisites Before Enabling School Bridge:**
   - Verified age-gating during onboarding and parental/guardian consent compliance (COPPA / GDPR-K / DPDP Act).
   - Server-enforced prohibition of unsolicited adult-to-minor direct messaging.
   - Dedicated child-safety moderation queue, automated CSAM hash scanning, and independent legal sign-off.
4. **In-App Safety Tools:** Users can report abuse, scams, impersonation, or safety concerns in-app (`reports/` moderator queue) and immediately block users at the backend Firestore layer.
