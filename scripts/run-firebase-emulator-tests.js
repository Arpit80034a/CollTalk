#!/usr/bin/env node
/**
 * CollTalk Full Firebase Emulator Test Orchestrator
 *
 * Runs all 11 Firestore, Cloud Storage, and Phase 1–9 security/integration test suites
 * sequentially inside a single `firebase emulators:exec` session.
 *
 * Unlike a chained `&&` shell command, this orchestrator:
 *   1. Executes every independent suite so failures in an early file never blind diagnostics
 *      for subsequent suites.
 *   2. Streams complete `--test-reporter=spec` output for each suite.
 *   3. Prints an authoritative per-suite Pass/Fail summary table at the end.
 *   4. Exits with non-zero status (1) whenever ANY mandatory suite fails.
 */

const { spawnSync } = require("node:child_process");

const SUITES = [
  "firestore.test.js",
  "storage.test.js",
  "phase1.integration.test.js",
  "phase2.auth_discovery.test.js",
  "phase3.messaging.test.js",
  "phase4.social.test.js",
  "phase5.profile.test.js",
  "phase6.campus.test.js",
  "phase7.career.test.js",
  "phase8.security.test.js",
  "phase9.e2e_integration.test.js",
];

const results = [];
let hasFailure = false;

for (const suite of SUITES) {
  console.log(`\n========================================================================`);
  console.log(`Running Firebase emulator suite: ${suite}`);
  console.log(`========================================================================`);
  const start = Date.now();
  const proc = spawnSync(
    process.execPath,
    ["--test", "--test-reporter=spec", suite],
    {
      stdio: "inherit",
      env: process.env,
    }
  );
  const durationMs = Date.now() - start;
  const passed = proc.status === 0 && !proc.error;
  if (!passed) {
    hasFailure = true;
  }
  results.push({
    suite,
    passed,
    exitCode: proc.status ?? 1,
    durationSec: (durationMs / 1000).toFixed(2),
  });
}

console.log(`\n========================================================================`);
console.log(`CollTalk Firebase Emulator Suite Summary (${results.filter((r) => r.passed).length}/${results.length} suites passed)`);
console.log(`========================================================================`);
for (const r of results) {
  const badge = r.passed ? "PASS" : "FAIL";
  console.log(`  [${badge}] ${r.suite.padEnd(32)} exit=${r.exitCode} (${r.durationSec}s)`);
}

if (hasFailure) {
  console.error(`\nERROR: One or more mandatory Firebase security/integration suites failed.`);
  process.exit(1);
}
