# CollTalk — Phone APK Download & Installation Guide

You do **not** need Android Studio, a USB cable, or a developer setup to install CollTalk on your Android smartphone.

---

## Option A — Download Directly From GitHub Actions (Every Build)

1. Open **`https://github.com/Arpit80034a/CollTalk/actions`** in Chrome on your Android phone (sign in to GitHub if prompted).
2. Tap the latest green run of **CollTalk Cloud APK Build & Verification**.
3. Scroll down to the **Artifacts** section and tap **`CollTalk-Android-Debug`** to download the ZIP file.
4. Open your phone's **Files** app → **Downloads** → tap **`CollTalk-Android-Debug.zip`** → **Extract**.
5. Inside the extracted folder you will see:
   - `CollTalk-debug.apk` — the installable Android application
   - `SHA256SUMS.txt` — cryptographic integrity hash matching the **CollTalk Build Summary** on GitHub
   - `build-info.txt` — exact commit, timestamp, file size, and signing certificate SHA-1
6. Tap **`CollTalk-debug.apk`**.
7. If Android prompts *"For your security, your phone currently isn't allowed to install unknown apps from this source"*:
   - Tap **Settings** → toggle **Allow from this source** ON → press Back.
8. Tap **Install**, then **Open** to launch CollTalk.

---

## Option B — Direct One-Tap APK From GitHub Prereleases (No Unzip Needed)

1. In GitHub Actions, run **Publish CollTalk Testing Prerelease (Manual)** (enter a tag like `v1.0.0-rc3`).
2. Once green, open **`https://github.com/Arpit80034a/CollTalk/releases`** on your Android phone.
3. Under **Assets**, tap **`CollTalk-v1.0.0-rc3-debug.apk`** to download the APK directly, then tap it to install.

---

## Updating CollTalk Later

When a newer build uses the same persistent signing certificate (repository `debug.keystore.base64` or your `TEST_KEYSTORE_BASE64` secret), Android updates CollTalk **in place** while preserving your local theme preference (`System Default` / `Light` / `Dark`) and session.

---

## Troubleshooting Common Installation Errors

| Symptom | Cause | Solution |
|---|---|---|
| **"Blocked by Play Protect" / "Unsafe app blocked"** | Debug APK is not distributed through Google Play yet. | Tap **More details** → **Install anyway** (only for APKs you built from your own `Arpit80034a/CollTalk` repo and verified via `SHA256SUMS.txt`). |
| **"App not installed — package conflicts with an existing package"** | Existing CollTalk on the phone was signed with a different certificate. | Uninstall the old CollTalk app from **Settings → Apps → CollTalk → Uninstall**, then install the new `CollTalk-debug.apk`. |
| **Google Sign-In fails immediately after opening** | Active APK signing certificate SHA-1 is not registered in Firebase Console. | Check **Cert SHA-1** in `build-info.txt` (or the GitHub Actions Build Summary) and add it under **Firebase Console → Project Settings → Android App (`com.aistudio.colltalk.vqxkrm`) → Add fingerprint**. |
| **"There was a problem parsing the package"** | Incomplete download or Android version below Android 7.0 (API 24). | Re-download the artifact ZIP, re-extract `CollTalk-debug.apk`, and confirm the phone runs Android 7.0+. |
