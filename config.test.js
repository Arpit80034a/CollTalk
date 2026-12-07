const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

test("R14a. Named Firestore database ID is strictly aligned across firebase.json, Android config, and Cloud Functions", () => {
  const firebaseJson = JSON.parse(fs.readFileSync("./firebase.json", "utf8"));
  const xml = fs.readFileSync("./app/src/main/res/values/firebase_applet_config.xml", "utf8");
  const functionsIndex = fs.readFileSync("./functions/index.js", "utf8");

  const jsonDbId = Array.isArray(firebaseJson.firestore)
    ? firebaseJson.firestore[0]?.database
    : firebaseJson.firestore?.database;

  const xmlMatch = xml.match(/name="firestore_database_id"[^>]*>([^<]+)<\/string>/);
  const xmlDbId = xmlMatch ? xmlMatch[1].trim() : "";

  assert.ok(jsonDbId && jsonDbId.length > 0, "firebase.json must define a Firestore database ID");
  assert.equal(
    xmlDbId,
    jsonDbId,
    `firebase_applet_config.xml (${xmlDbId}) must match firebase.json (${jsonDbId})`
  );
  assert.ok(
    functionsIndex.includes(`"${jsonDbId}"`),
    `functions/index.js must default DATABASE_ID to ${jsonDbId}`
  );
  assert.ok(
    functionsIndex.includes("COLLTALK_FIRESTORE_DATABASE_ID"),
    "functions/index.js must support COLLTALK_FIRESTORE_DATABASE_ID override"
  );
});

test("R14b. Storage Rules cross-service lookups target (default) AND Cloud Functions exports named-DB -> (default) authorization mirror triggers", () => {
  const storageRules = fs.readFileSync("./storage.rules", "utf8");
  const functionsIndex = fs.readFileSync("./functions/index.js", "utf8");

  // Firebase Storage Rules v2 cross-service firestore.get() ONLY supports (default)
  assert.ok(
    storageRules.includes("/databases/(default)/documents/"),
    "storage.rules must target /databases/(default)/documents/ per Firebase Storage v2 limitation"
  );
  assert.equal(
    /\/databases\/ai-studio-android-colltalk/.test(storageRules),
    false,
    "storage.rules must NOT pass a named database ID directly into firestore.get()"
  );

  // Cloud Functions must initialize mirrorDb for (default) and export all 12 mirror triggers
  assert.ok(functionsIndex.includes('getFirestore(admin.app(), "(default)")'));
  for (const trigger of [
    "exports.mirrorConversationAuth",
    "exports.mirrorConversationMemberAuth",
    "exports.mirrorPostAuth",
    "exports.mirrorUserBlockAuth",
    "exports.mirrorUserVerificationAuth",
    "exports.mirrorPublicProfileAuth",
    "exports.mirrorStoryAuth",
    "exports.mirrorProjectAuth",
    "exports.mirrorProjectMemberAuth",
    "exports.mirrorCommunityMemberAuth",
    "exports.mirrorEventAuth",
    "exports.mirrorMediaAuth",
  ]) {
    assert.ok(functionsIndex.includes(trigger), `Missing Storage auth mirror trigger: ${trigger}`);
  }
});

test("R14c. Gradle wrapper files, .firebaserc, and GitHub Actions cloud build & deploy workflows are present and properly configured", () => {
  assert.equal(fs.existsSync("./gradlew"), true, "gradlew must exist for Linux CI");
  assert.equal(fs.existsSync("./gradlew.bat"), true, "gradlew.bat must exist for Windows");
  assert.equal(fs.existsSync("./gradle/wrapper/gradle-wrapper.jar"), true, "gradle-wrapper.jar must exist");
  assert.equal(fs.existsSync("./gradle/wrapper/gradle-wrapper.properties"), true);
  assert.equal(fs.existsSync("./.firebaserc"), true, ".firebaserc must map staging/default Firebase project");

  const ci = fs.readFileSync("./.github/workflows/android-ci.yml", "utf8");
  const sdkAction = fs.readFileSync("./.github/actions/setup-android-sdk/action.yml", "utf8");
  const runnerScript = fs.readFileSync("./scripts/run-firebase-emulator-tests.js", "utf8");
  const playRelease = fs.readFileSync("./.github/workflows/play-release.yml", "utf8");
  const prerelease = fs.readFileSync("./.github/workflows/github-prerelease.yml", "utf8");

  assert.ok(ci.includes("workflow_dispatch:"), "android-ci.yml must support manual Run workflow button");
  assert.ok(ci.includes("CollTalk-Android-Debug"), "android-ci.yml must upload CollTalk-Android-Debug artifact");
  assert.ok(ci.includes("./.github/actions/setup-android-sdk"), "android-ci.yml must use reusable setup-android-sdk composite action");
  assert.equal(ci.includes("android-actions/setup-android"), false, "android-ci.yml must NOT use deprecated android-actions/setup-android");
  assert.equal(playRelease.includes("android-actions/setup-android"), false, "play-release.yml must NOT use deprecated android-actions/setup-android");
  assert.equal(prerelease.includes("android-actions/setup-android"), false, "github-prerelease.yml must NOT use deprecated android-actions/setup-android");
  assert.ok(sdkAction.includes("chmod +x ./gradlew"), "setup-android-sdk action must ensure gradlew is executable");
  assert.ok(sdkAction.includes("platforms;android-36.1"), "setup-android-sdk action must install platforms;android-36.1");
  assert.equal(/sdkmanager["']?\s+tools\b/.test(sdkAction), false, "setup-android-sdk action must NOT invoke removed legacy 'tools' package");
  assert.ok(ci.includes("config.test.js"), "android-ci.yml must run database/config consistency tests");
  assert.ok(ci.includes("scripts/run-firebase-emulator-tests.js"), "android-ci.yml must invoke the full 11-suite Firebase emulator runner");
  for (const suite of [
    "firestore.test.js",
    "storage.test.js",
    "phase1.integration.test.js",
    "phase9.e2e_integration.test.js",
  ]) {
    assert.ok(runnerScript.includes(suite), `run-firebase-emulator-tests.js must execute ${suite}`);
  }

  assert.equal(fs.existsSync("./.github/workflows/firebase-deploy.yml"), true, "firebase-deploy.yml must exist");
  assert.equal(fs.existsSync("./.github/workflows/github-prerelease.yml"), true);
  assert.equal(fs.existsSync("./.github/workflows/play-release.yml"), true);
});
