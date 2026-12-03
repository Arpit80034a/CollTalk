# CollTalk — Android Build & Installation Guide (Windows 11, macOS & Linux)

## 1. Prerequisites
- **Android Studio:** Ladybug / Meerkat (2024.2+) or newer supporting AGP 9.1.1.
- **JDK:** **JDK 17** or **JDK 21** (required for AGP 9.x; set `JAVA_HOME` and select it under *Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK*).
- **Android SDK:** Compile SDK 36 (Android 16) + Build Tools 36.x + Android Platform Tools (`adb`).
- **Firebase Configuration:** `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml` must be present (already generated in this workspace; for a new Firebase project, download your new `google-services.json` and place it in `app/`).

## 2. Local Debug Keystore Setup (Outside AI Studio)
`app/build.gradle.kts` preserves the AI Studio `debugConfig` pointing to `${rootDir}/debug.keystore`.
If you export this repository to a fresh Windows 11 laptop and `debug.keystore` is absent, generate it once in the repository root:

```powershell
keytool -genkey -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

Then extract its SHA-1 and SHA-256 and register both in **Firebase Console → Project Settings → Your Android App → Add Fingerprint** (required for Google Sign-In on your phone!):

```powershell
keytool -list -v -keystore debug.keystore -alias androiddebugkey -storepass android -keypass android
```

## 3. Build Commands

### Windows 11 (PowerShell / Command Prompt)
```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:lintDebug
.\gradlew.bat :app:assembleDebug
```

### Linux / macOS
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```
*(In AI Studio cloud containers, run `gradle :app:assembleDebug` without `./gradlew`.)*

### Output Artifact Locations
- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`
- **Release APK (signed):** `app/build/outputs/apk/release/app-release.apk`
- **Release App Bundle (Google Play):** `app/build/outputs/bundle/release/app-release.aab`

## 4. Installing CollTalk on Physical Android Smartphones

### Option A: Android Studio (USB or Wireless Debugging)
1. Open the repository root in Android Studio and wait for Gradle Sync to finish.
2. On your Android phone: **Settings → About phone → tap Build number 7 times** to enable Developer Options.
3. Enable **Developer Options → USB Debugging** (or **Wireless Debugging** on Android 11+ and pair via QR code in Android Studio's Device Manager).
4. Select your device in the toolbar and click **Run ▶**.

### Option B: Direct APK Installation (Transfer to Phone)
1. Copy `app/build/outputs/apk/debug/app-debug.apk` to your smartphone (USB transfer, Google Drive, or local share).
2. Tap the APK file in Android's **Files** app.
3. If prompted, tap **Settings → Allow from this source** for your file manager.
4. Tap **Install**, then **Open CollTalk**.

### Option C: ADB Command-Line Installation
```powershell
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 5. Troubleshooting Common Installation Issues
- **`adb` is not recognized:** Add `%LOCALAPPDATA%\Android\Sdk\platform-tools` to your Windows `PATH` environment variable and reopen PowerShell.
- **Device shows `unauthorized`:** Unlock your smartphone and tap **Always allow from this computer** on the RSA fingerprint popup.
- **USB debugging disabled:** Re-toggle **USB Debugging** and switch USB mode from *Charging only* to *File Transfer (MTP)*.
- **APK install fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`:** Uninstall the older build (`adb uninstall com.aistudio.colltalk.vqxkrm`) because the debug signing certificate differs, then reinstall.
- **Google Sign-In fails on physical phone (`ApiException: 10` or `NoCredentialException`):** Verify the SHA-1 and SHA-256 of the keystore that signed the APK are registered in Firebase Console → Android App Settings, and ensure a Google account is logged in on the phone.

## 6. Production Release Signing (Never Commit Keys!)
Generate your private upload keystore outside the repository (e.g., `C:\Users\<you>\keys\colltalk-upload.jks`):
```powershell
keytool -genkey -v -keystore C:\keys\colltalk-upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
```
Set environment variables and build the signed Play bundle:
```powershell
$env:KEYSTORE_PATH="C:\keys\colltalk-upload.jks"
$env:STORE_PASSWORD="<your-store-password>"
$env:KEY_PASSWORD="<your-key-password>"
.\gradlew.bat :app:assembleRelease
.\gradlew.bat :app:bundleRelease
```
**Upload Key vs. App Signing Key:** You sign `.aab` uploads with your **Upload Key**. Google Play App Signing re-signs the final APK delivered to users using Google's managed **App Signing Key**. Always copy the **App Signing Key SHA-1 & SHA-256** from *Play Console → Setup → App signing* into Firebase Console!
