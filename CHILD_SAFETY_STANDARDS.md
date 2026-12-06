# CollTalk — Child Safety Standards & School Bridge Policy

**Effective Date:** 2026-12-06  
**Designated Child Safety Point of Contact:** CollTalk Trust & Safety Officer (`arpitsuman17@gmail.com`)  
**Hosted Web Version:** `https://gen-lang-client-0021037217.web.app/legal/child-safety.html`

1. **Zero Tolerance for CSAE / CSAM:** CollTalk strictly prohibits any Child Sexual Abuse Material (CSAM) or Child Sexual Exploitation and Abuse (CSAE). Credible reports receive **Critical** priority (< 1 hour human review SLA), immediate account suspension, evidence preservation, and mandatory reporting to NCMEC and relevant law enforcement authorities.
2. **Strict 18+ Adult Release Scope:** CollTalk is scoped exclusively to higher-education adults (18+). Onboarding requires explicit 18+ confirmation, Firestore rules reject `'School Student'` registrations, and the planned **School Bridge** module is permanently disabled across both debug and release builds (`FeatureFlags.schoolBridgeEnabled = false`).
3. **Mandatory Prerequisites Before Enabling School Bridge in a Future Release:**
   - Verified age-gating and legally compliant parental/guardian consent workflows (COPPA / GDPR-K / India DPDP Act).
   - Server-enforced prohibition of unsolicited adult-to-minor direct messaging and profile discovery.
   - Dedicated child-safety moderation operations, CSAM hash-matching pipelines, and independent legal sign-off.
4. **In-App Safety Tools:** Users can confidentially report any `user`, `message`, `post`, `comment`, `story`, `project`, `opportunity`, or `community` inside **Safety, Moderation & Legal** and immediately block users at the backend Firestore layer.
