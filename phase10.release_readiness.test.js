const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

function readPngDimensions(filePath) {
  const buf = fs.readFileSync(filePath);
  const pngMagic = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  assert.ok(buf.subarray(0, 8).equals(pngMagic), `${filePath} must be a valid PNG file`);
  const width = buf.readUInt32BE(16);
  const height = buf.readUInt32BE(20);
  return { width, height };
}

test("P10-01. Permanent application identity, target API 36, minSdk 24, and debug/release App Check isolation", () => {
  const gradle = fs.readFileSync("./app/build.gradle.kts", "utf8");
  const googleServices = JSON.parse(fs.readFileSync("./app/google-services.json", "utf8"));

  // Preserve established applicationId unless an explicit owner migration decision is made
  assert.match(
    gradle,
    /applicationId\s*=\s*"com\.aistudio\.colltalk\.vqxkrm"/,
    "applicationId must remain stable until owner explicitly authorizes migration"
  );
  assert.equal(
    googleServices.client?.[0]?.client_info?.android_client_info?.package_name,
    "com.aistudio.colltalk.vqxkrm",
    "google-services.json package_name must match app/build.gradle.kts applicationId"
  );

  // Google Play Android 16 (API 36) target API compliance (effective Aug 31, 2026)
  const targetMatch = gradle.match(/targetSdk\s*=\s*(\d+)/);
  assert.ok(targetMatch && Number(targetMatch[1]) >= 36, "targetSdk must be >= 36 for Google Play compliance");
  assert.match(gradle, /minSdk\s*=\s*24/, "minSdk must remain 24");

  // Debug App Check provider must be strictly debugImplementation
  assert.match(gradle, /debugImplementation\(libs\.firebase\.appcheck\.debug\)/);
  assert.doesNotMatch(gradle, /^\s*implementation\(libs\.firebase\.appcheck\.debug\)/m);

  // Release source set must contain zero debug App Check or localhost/emulator dev endpoints
  const releaseAppCheck = fs.readFileSync("./app/src/release/java/com/example/data/firebase/AppCheckHelper.kt", "utf8");
  assert.doesNotMatch(releaseAppCheck, /DebugAppCheckProviderFactory|DEBUG_SECRET/);
  assert.doesNotMatch(releaseAppCheck, /10\.0\.2\.2|127\.0\.0\.1|localhost|useEmulator/);

  // Feature flags must disable demo fallback, School Bridge, and unverified WebRTC calls
  const flags = fs.readFileSync("./app/src/main/java/com/example/data/FeatureFlags.kt", "utf8");
  assert.match(flags, /includeDemoDataFallback:\s*Boolean\s*=\s*false/);
  assert.match(flags, /schoolBridgeEnabled:\s*Boolean\s*=\s*false/);
  assert.match(flags, /webrtcCallsEnabled:\s*Boolean\s*=\s*false/);
});

test("P10-02. Google Play Policy compliance: manifest permissions, backup rules, app title, and no DCL", () => {
  const manifest = fs.readFileSync("./app/src/main/AndroidManifest.xml", "utf8");
  const stringsXml = fs.readFileSync("./app/src/main/res/values/strings.xml", "utf8");
  const metadata = JSON.parse(fs.readFileSync("./metadata.json", "utf8"));

  // Prohibited broad storage, SMS, package-query, overlay, install, and background location permissions
  for (const forbidden of [
    "READ_EXTERNAL_STORAGE",
    "WRITE_EXTERNAL_STORAGE",
    "READ_MEDIA_IMAGES",
    "READ_MEDIA_VIDEO",
    "READ_SMS",
    "RECEIVE_SMS",
    "QUERY_ALL_PACKAGES",
    "REQUEST_INSTALL_PACKAGES",
    "SYSTEM_ALERT_WINDOW",
    "ACCESS_BACKGROUND_LOCATION",
  ]) {
    assert.equal(
      manifest.includes(forbidden),
      false,
      `AndroidManifest.xml must NOT declare prohibited permission ${forbidden}`
    );
  }

  assert.match(manifest, /android:allowBackup="false"/, "allowBackup must remain false");

  // App title compliance: <= 30 chars, no emojis, no ALL CAPS, no buzzwords, synced with metadata.json
  const titleMatch = stringsXml.match(/name="app_name">([^<]+)<\/string>/);
  assert.ok(titleMatch, "strings.xml must define app_name");
  const appTitle = titleMatch[1].trim();
  assert.equal(appTitle, "CollTalk");
  assert.equal(metadata.name, appTitle, "metadata.json name must match res/values/strings.xml app_name");
  assert.ok(appTitle.length <= 30, "App title must be <= 30 characters");
  assert.doesNotMatch(appTitle, /\b(free|best|#1|top|new|download)\b/i);
});

test("P10-03. Store listing graphics (512x512 icon & 1024x500 feature graphic) and zero-placeholder legal web pages", () => {
  const iconDims = readPngDimensions("./branding/google_play_icon_512x512.png");
  assert.deepEqual(iconDims, { width: 512, height: 512 }, "Google Play icon must be exactly 512x512 PNG");

  const featureDims = readPngDimensions("./branding/google_play_feature_graphic_1024x500.png");
  assert.deepEqual(
    featureDims,
    { width: 1024, height: 500 },
    "Google Play feature graphic must be exactly 1024x500 PNG"
  );

  for (const page of [
    "index.html",
    "privacy-policy.html",
    "terms-of-service.html",
    "community-guidelines.html",
    "data-retention.html",
    "account-deletion.html",
    "child-safety.html",
    "support.html",
  ]) {
    const html = fs.readFileSync(path.join("./public/legal", page), "utf8");
    assert.doesNotMatch(html, /\[PLACEHOLDER|TODO|TBD\]/i, `${page} must contain no unresolved placeholders`);
    assert.ok(html.length > 500, `${page} must contain complete policy text`);
  }
});

test("P10-04. Manual Play release workflow enforces security gates, rejects debug cert, outputs CollTalk-release.aab, and never auto-publishes", () => {
  const workflow = fs.readFileSync("./.github/workflows/play-release.yml", "utf8");

  assert.match(workflow, /^\s*workflow_dispatch:/m, "play-release.yml must be manual workflow_dispatch only");
  assert.doesNotMatch(workflow, /^\s*push:/m, "play-release.yml must NOT auto-run on push");
  assert.ok(workflow.includes("environment: production"), "play-release.yml must require protected production environment");
  assert.ok(workflow.includes("CollTalk-release.aab"), "play-release.yml must generate CollTalk-release.aab");
  assert.ok(workflow.includes("CollTalk-release.apk"), "play-release.yml must generate CollTalk-release.apk");
  assert.ok(workflow.includes("phase9.e2e_integration.test.js"), "play-release.yml must run Phase 9 E2E gate");
  assert.ok(workflow.includes("phase10.release_readiness.test.js"), "play-release.yml must run Phase 10 policy gate");
  assert.ok(workflow.includes("DebugAppCheckProviderFactory"), "play-release.yml must audit release DEX for debug App Check");
  assert.ok(workflow.includes("KNOWN_DEBUG_SHA256"), "play-release.yml must reject ordinary debug signing certificates");
  assert.ok(workflow.includes("rm -f my-upload-key.jks"), "play-release.yml must shred upload keystore after signing");
  assert.doesNotMatch(
    workflow,
    /upload-google-play|play-publisher|r0adkll\/upload-google-play/i,
    "play-release.yml must NEVER auto-publish to Google Play"
  );

  // Ensure no production upload keystore is committed to repository root
  assert.equal(fs.existsSync("./my-upload-key.jks"), false, "Production upload keystore must NEVER be committed to Git");
});
