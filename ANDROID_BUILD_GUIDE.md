# CollTalk Android Build & Verification Guide (Windows 11, macOS, Linux)

This guide explains how to build, lint, test, sign, and verify the CollTalk Android APK/AAB locally on Windows 11, macOS, or Linux while preserving AI Studio container compatibility.

---

## 1. Required Toolchain
- **JDK:** OpenJDK 17 or 21 (Temurin recommended; `JAVA_HOME` configured).
- **Android SDK:** Compile SDK **36** (Android 16), Target SDK **36**, Min SDK **24**.
- **Gradle Wrapper:** Gradle **9.3.1** (`gradlew` for macOS/Linux, `gradlew.bat` for Windows 11).
- **Android Studio:** Ladybug / Meerkat or newer with Android SDK Build-Tools 36.

---

## 2. Building on Windows 11 (PowerShell / Command Prompt)

1. Clone or pull the repository:
   ```powershell
   git clone https://github.com/Arpit80034a/CollTalk.git
   cd CollTalk
   ```
2. Verify `gradlew.bat` and JDK:
   ```powershell
   java -version
   .\gradlew.bat --version
   ```
3. Ensure `debug.keystore` exists in the project root (required for signing the debug APK):
   ```powershell
   if (!(Test-Path debug.keystore)) {
     keytool -genkey -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
   }
   ```
4. Build the Debug APK:
   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```
5. Run JVM Unit Tests and Android Lint:
   ```powershell
   .\gradlew.bat :app:testDebugUnitTest --tests "com.example.CollTalkProductionModelsTest" --tests "com.example.ExampleUnitTest"
   .\gradlew.bat :app:lintDebug
   ```
6. Verify the generated APK path, size, and SHA-256 checksum on Windows 11:
   ```powershell
   Get-Item app\build\outputs\apk\debug\app-debug.apk | Select-Object Name, Length, FullName
   Get-FileHash app\build\outputs\apk\debug\app-debug.apk -Algorithm SHA256
   ```

---

## 3. Building on macOS / Linux

```bash
chmod +x gradlew
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
./gradlew :app:testDebugUnitTest --tests "com.example.CollTalkProductionModelsTest" --tests "com.example.ExampleUnitTest"
ls -lh app/build/outputs/apk/debug/app-debug.apk
sha256sum app/build/outputs/apk/debug/app-debug.apk
```

> **AI Studio Container Note:** Inside the AI Studio cloud environment, always run `gradle <task>` directly (not `./gradlew`). Both workflows remain supported without modifying `build.gradle.kts` signing configs.

---

## 4. Latest Verified Debug Build Record

| Field | Verified Value |
|---|---|
| **APK Filename** | `app-debug.apk` |
| **Relative Path** | `app/build/outputs/apk/debug/app-debug.apk` |
| **File Size** | `33,155,998` bytes (`31.62 MiB` / `32M`) |
| **Application ID** | `com.aistudio.colltalk.vqxkrm` *(pending owner approval to change to `com.colltalk.app`)* |
| **Version** | `versionName = "1.0"`, `versionCode = 1` |
| **Compile / Target / Min SDK** | `36` / `36` / `24` |
| **SHA-256 Checksum** | `73a12de66c9246b9a96544a3979ccc98843ddef6a96addaa12644b5f146ad07c` |
| **Lint Result** | `:app:lintDebug` — `BUILD SUCCESSFUL` |
| **JVM Unit Tests** | `4/4 passed` (`CollTalkProductionModelsTest` + `ExampleUnitTest`) |
| **GitHub Actions Download** | Push to `main` or trigger `CollTalk Android CI & Security Verification` to download `CollTalk-debug-apk` (`app-debug.apk` + `.sha256`). |

---

## 5. Installing on Physical Android Devices (Two-Phone Testing)

1. Enable **Developer options** and **USB debugging** on Phone A and Phone B.
2. Install via ADB:
   ```powershell
   adb devices
   adb -s <PHONE_A_SERIAL> install -r app\build\outputs\apk\debug\app-debug.apk
   adb -s <PHONE_B_SERIAL> install -r app\build\outputs\apk\debug\app-debug.apk
   ```
3. Or transfer `app-debug.apk` securely to each test device, confirm its SHA-256 hash matches, and install with *Install unknown apps* enabled.

---

## 6. Building a Signed Release AAB for Google Play

1. Generate a private upload keystore (keep it **outside** Git and back it up securely):
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Export environment variables and build:
   ```powershell
   $env:KEYSTORE_PATH="C:\secure\my-upload-key.jks"
   $env:STORE_PASSWORD="<your-store-password>"
   $env:KEY_PASSWORD="<your-key-password>"
   .\gradlew.bat :app:bundleRelease
   ```
3. Upload `app/build/outputs/bundle/release/app-release.aab` to the Google Play Console **Internal testing** or **Closed testing** track (never distribute unsigned release builds).
