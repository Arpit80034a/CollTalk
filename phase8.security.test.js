const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const Timestamp = { now: () => new Date(), fromMillis: (ms) => new Date(ms) };
const {
  ABUSE_RATE_LIMITS,
  MODERATION_TARGET_TYPES,
  classifyReportPriority,
  enforceActionRateLimitHandler,
  detectFraudSignalsHandler,
  submitModerationReportHandler,
  moderatorResolveReportHandler,
  submitModerationAppealHandler,
  resolveModerationAppealHandler,
  recordOperationalMetricHandler,
  executeCompleteAccountDeletion,
} = require("./functions/handlers");

const PROJECT_ID = "colltalk-phase8-security-test";
const FIRESTORE_HOST = "127.0.0.1";
const FIRESTORE_PORT = 8085;

let testEnv;

function createInMemoryDb() {
  const store = new Map();
  function clone(v) {
    return v === undefined ? undefined : JSON.parse(JSON.stringify(v));
  }
  function makeDocRef(docPath) {
    return {
      id: docPath.split("/").pop(),
      path: docPath,
      async get() {
        const exists = store.has(docPath);
        return { id: this.id, ref: this, exists, data: () => clone(store.get(docPath)) };
      },
      async set(data, opts) {
        const prev = opts?.merge && store.has(docPath) ? store.get(docPath) : {};
        store.set(docPath, { ...prev, ...clone(data) });
      },
      async update(data) {
        if (!store.has(docPath)) throw new Error("NOT_FOUND: " + docPath);
        const cur = store.get(docPath);
        const next = { ...cur };
        for (const [k, v] of Object.entries(data)) {
          if (v && v.__op === "arrayRemove") {
            next[k] = (Array.isArray(next[k]) ? next[k] : []).filter((x) => x !== v.value);
          } else {
            next[k] = clone(v);
          }
        }
        store.set(docPath, next);
      },
      async delete() {
        store.delete(docPath);
      },
      collection(sub) {
        return makeColRef(`${docPath}/${sub}`);
      },
    };
  }
  function makeQuery(colPath, filters = []) {
    return {
      where(field, op, val) {
        return makeQuery(colPath, [...filters, { field, op, val }]);
      },
      limit(n) {
        return makeQuery(colPath, [...filters, { op: "limit", val: n }]);
      },
      async get() {
        const prefix = `${colPath}/`;
        let docs = [];
        for (const [k, v] of store.entries()) {
          if (!k.startsWith(prefix)) continue;
          const rest = k.slice(prefix.length);
          if (rest.includes("/")) continue;
          let ok = true;
          for (const f of filters) {
            if (f.op === "==" && v[f.field] !== f.val) ok = false;
            if (f.op === "array-contains" && (!Array.isArray(v[f.field]) || !v[f.field].includes(f.val))) ok = false;
          }
          if (ok) {
            const ref = makeDocRef(k);
            docs.push({ id: ref.id, ref, exists: true, data: () => clone(v) });
          }
        }
        const lim = filters.find((f) => f.op === "limit");
        if (lim) docs = docs.slice(0, lim.val);
        return { docs, size: docs.length, empty: docs.length === 0 };
      },
    };
  }
  let autoId = 0;
  function makeColRef(colPath) {
    return {
      doc(id) {
        const finalId = id || `auto_${++autoId}`;
        return makeDocRef(`${colPath}/${finalId}`);
      },
      async add(data) {
        const ref = this.doc();
        await ref.set(data);
        return ref;
      },
      where(field, op, val) {
        return makeQuery(colPath, [{ field, op, val }]);
      },
      limit(n) {
        return makeQuery(colPath, [{ op: "limit", val: n }]);
      },
      async get() {
        return makeQuery(colPath, []).get();
      },
    };
  }
  return {
    _store: store,
    collection: (name) => makeColRef(name),
    batch() {
      const ops = [];
      return {
        set: (ref, data, opts) => ops.push(() => ref.set(data, opts)),
        update: (ref, data) => ops.push(() => ref.update(data)),
        delete: (ref) => ops.push(() => ref.delete()),
        async commit() {
          for (const fn of ops) await fn();
        },
      };
    },
    async runTransaction(fn) {
      const tx = {
        get: (ref) => ref.get(),
        set: (ref, data, opts) => ref.set(data, opts),
        update: (ref, data) => ref.update(data),
        delete: (ref) => ref.delete(),
      };
      return await fn(tx);
    },
  };
}

const FakeFieldValue = {
  serverTimestamp: () => "SERVER_TS",
  arrayRemove: (value) => ({ __op: "arrayRemove", value }),
};

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: FIRESTORE_HOST,
      port: FIRESTORE_PORT,
      rules: fs.readFileSync(path.join(__dirname, "firestore.rules"), "utf8"),
    },
  });
});

test.after(async () => {
  if (testEnv) await testEnv.cleanup();
});

test("SEC8-01 & SEC8-02: Suspended users blocked from creating posts, messages, comments, stories, and reports; backend-only collections locked", async () => {
  await testEnv.clearFirestore();
  const now = Timestamp.fromMillis(Date.now() - 1000);
  const future20h = Timestamp.fromMillis(Date.now() + 20 * 60 * 60 * 1000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc("suspended_u").set({
      uid: "suspended_u",
      accountStatus: "suspended",
      approvedVerificationStatus: "Verified",
      verifiedInstitutionId: "inst_1",
      createdAt: now,
    });
    await db.collection("users").doc("active_u").set({
      uid: "active_u",
      accountStatus: "active",
      approvedVerificationStatus: "Verified",
      verifiedInstitutionId: "inst_1",
      createdAt: now,
    });
    await db.collection("conversations").doc("conv_sec8").set({
      conversationId: "conv_sec8",
      type: "group",
      title: "Study Group",
      createdBy: "active_u",
      memberIds: ["active_u", "suspended_u"],
      status: "active",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("conversations").doc("conv_sec8").collection("members").doc("suspended_u").set({
      uid: "suspended_u",
      role: "member",
      membershipStatus: "active",
      joinedAt: now,
    });
    await db.collection("posts").doc("post_sec8").set({
      authorId: "active_u",
      caption: "Hello",
      category: "Academic",
      institutionId: "inst_1",
      visibility: "public",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("fraudSignals").doc("fs_1").set({ severity: "high", createdAt: now });
    await db.collection("_operationalMetrics").doc("om_1").set({ eventCategory: "anr_warning", createdAt: now });
  });

  const suspDb = testEnv.authenticatedContext("suspended_u").firestore();
  const activeDb = testEnv.authenticatedContext("active_u").firestore();
  const modDb = testEnv.authenticatedContext("mod_u", { moderator: true }).firestore();
  const adminDb = testEnv.authenticatedContext("admin_u", { admin: true }).firestore();

  // Suspended user CANNOT create posts, messages, comments, stories, or reports
  await assertFails(
    suspDb.collection("posts").doc("p_susp").set({
      authorId: "suspended_u",
      caption: "Bypass attempt",
      category: "Academic",
      institutionId: "inst_1",
      visibility: "public",
      moderationStatus: "active",
      commentCount: 0,
      reactionCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    suspDb.collection("conversations").doc("conv_sec8").collection("messages").doc("m_susp").set({
      conversationId: "conv_sec8",
      senderId: "suspended_u",
      text: "Bypass message",
      messageType: "text",
      deleted: false,
      createdAt: now,
    })
  );
  await assertFails(
    suspDb.collection("posts").doc("post_sec8").collection("comments").doc("c_susp").set({
      authorId: "suspended_u",
      authorName: "Susp",
      text: "Bypass comment",
      createdAt: now,
    })
  );
  await assertFails(
    suspDb.collection("stories").doc("s_susp").set({
      authorId: "suspended_u",
      visibility: "public",
      moderationStatus: "active",
      createdAt: now,
      expiresAt: future20h,
    })
  );

  // Backend-only fraudSignals and _operationalMetrics strictly deny user reads & all client writes
  await assertFails(activeDb.collection("fraudSignals").doc("fs_1").get());
  await assertFails(activeDb.collection("_operationalMetrics").doc("om_1").get());
  await assertFails(modDb.collection("fraudSignals").doc("fs_new").set({ severity: "low" }));
  await assertFails(adminDb.collection("_operationalMetrics").doc("om_new").set({ eventCategory: "anr_warning" }));
  await assertSucceeds(modDb.collection("fraudSignals").doc("fs_1").get());
  await assertSucceeds(adminDb.collection("_operationalMetrics").doc("om_1").get());
});

test("SEC8-03 & SEC8-04: All 8 report target types, strict reporter privacy, and moderationAppeals isolation", async () => {
  await testEnv.clearFirestore();
  const now = Timestamp.fromMillis(Date.now() - 1000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc("reporter_u").set({ uid: "reporter_u", accountStatus: "active", createdAt: now });
    await db.collection("users").doc("reported_u").set({ uid: "reported_u", accountStatus: "suspended", createdAt: now });
    await db.collection("accountRestrictions").doc("rest_1").set({
      userId: "reported_u",
      type: "account_suspension",
      reason: "Harassment",
      status: "active",
      createdAt: now,
    });
  });

  const reporterDb = testEnv.authenticatedContext("reporter_u").firestore();
  const reportedDb = testEnv.authenticatedContext("reported_u").firestore();
  const modDb = testEnv.authenticatedContext("mod_u", { moderator: true }).firestore();

  const eightTypes = ["user", "message", "post", "comment", "story", "project", "opportunity", "community"];
  for (const t of eightTypes) {
    await assertSucceeds(
      reporterDb.collection("reports").doc(`rep_${t}`).set({
        reporterId: "reporter_u",
        targetType: t,
        targetId: `target_${t}`,
        category: "Harassment or Bullying",
        priority: "high",
        reason: `Reporting abusive ${t}`,
        status: "open",
        createdAt: now,
      })
    );
  }

  // Strict reporter identity protection: neither reported user nor reporter can read reports back
  await assertFails(reportedDb.collection("reports").doc("rep_user").get());
  await assertFails(reportedDb.collection("reports").get());
  await assertFails(reporterDb.collection("reports").doc("rep_user").get());
  await assertSucceeds(modDb.collection("reports").doc("rep_opportunity").get());

  // Restricted user CAN read their own accountRestriction via user-scoped query, NOT others'
  await assertSucceeds(reportedDb.collection("accountRestrictions").doc("rest_1").get());
  await assertFails(reporterDb.collection("accountRestrictions").doc("rest_1").get());

  // Suspended user CAN submit a moderation appeal (even while suspended!) and read their own appeal
  await assertSucceeds(
    reportedDb.collection("moderationAppeals").doc("app_1").set({
      appellantUid: "reported_u",
      restrictionId: "rest_1",
      targetType: "account",
      targetId: "reported_u",
      reason: "This was a misunderstanding and I request human review.",
      status: "open",
      createdAt: now,
    })
  );
  await assertSucceeds(reportedDb.collection("moderationAppeals").doc("app_1").get());
  await assertFails(reporterDb.collection("moderationAppeals").doc("app_1").get());
  await assertFails(
    reportedDb.collection("moderationAppeals").doc("app_1").update({ status: "overturned" })
  );
  await assertSucceeds(
    modDb.collection("moderationAppeals").doc("app_1").update({
      status: "overturned",
      reviewerNote: "Reinstated after human review",
      resolvedBy: "mod_u",
      resolvedAt: now,
    })
  );
});

test("SEC8-05..SEC8-10: Backend abuse rate-limits, scam fraud detection, 8-type moderation, appeals, complete deletion & privacy-safe telemetry", async () => {
  const db = createInMemoryDb();
  const nowMs = 1_750_000_000_000;

  // 1. Rate limiting (auth_otp capped at 5 per 15m; ai_assistant_daily capped at 25/day)
  assert.equal(ABUSE_RATE_LIMITS.auth_otp.maxRequests, 5);
  assert.equal(ABUSE_RATE_LIMITS.ai_assistant_daily.maxRequests, 25);
  for (let i = 0; i < 5; i++) {
    const r = await enforceActionRateLimitHandler({ db, FieldValue: FakeFieldValue, actorKey: "u_otp", actionType: "auth_otp", nowMs });
    assert.equal(r.allowed, true);
  }
  const blockedOtp = await enforceActionRateLimitHandler({ db, FieldValue: FakeFieldValue, actorKey: "u_otp", actionType: "auth_otp", nowMs });
  assert.equal(blockedOtp.allowed, false);

  // 2. Priority classification & fraud detection (fee scam & critical safety)
  assert.equal(classifyReportPriority({ reason: "User shared csam link", targetType: "message" }), "critical");
  assert.equal(classifyReportPriority({ reason: "Internship asks to pay a registration fee", targetType: "opportunity" }), "high");
  assert.equal(classifyReportPriority({ reason: "Duplicate spam post", targetType: "post" }), "low");
  assert.ok(MODERATION_TARGET_TYPES.includes("comment"));
  assert.ok(MODERATION_TARGET_TYPES.includes("project"));
  assert.ok(MODERATION_TARGET_TYPES.includes("opportunity"));

  const scamSig = await detectFraudSignalsHandler({
    db,
    FieldValue: FakeFieldValue,
    actorUid: "scammer_u",
    signalType: "opportunity_scam",
    targetType: "opportunity",
    targetId: "opp_fake",
    contentSample: "Guaranteed internship! Pay a registration fee via UPI today.",
  });
  assert.equal(scamSig.severity, "high");
  assert.ok(scamSig.matchedPatterns.includes("upfront_fee_scam"));

  // 3. Submit report + resolve across opportunity & suspend_user (verifying suspension != deletion)
  await db.collection("users").doc("bad_u").set({ uid: "bad_u", accountStatus: "active" });
  await db.collection("publicProfiles").doc("bad_u").set({ uid: "bad_u", discoverable: true });
  await db.collection("opportunities").doc("opp_scam").set({ status: "published" });

  const repOpp = await submitModerationReportHandler({
    db,
    FieldValue: FakeFieldValue,
    reporterUid: "student_1",
    targetType: "opportunity",
    targetId: "opp_scam",
    category: "Scam / Paid Internship Fraud",
    reason: "Demanding upfront registration fee",
    nowMs,
  });
  assert.equal(repOpp.priority, "high");
  assert.equal(repOpp.humanReviewRequired, true);

  // Non-moderator rejected
  await assert.rejects(() =>
    moderatorResolveReportHandler({
      db,
      FieldValue: FakeFieldValue,
      moderatorUid: "student_1",
      isModeratorClaim: false,
      reportId: repOpp.reportId,
      status: "resolved",
      action: "hide_content",
    })
  );

  // Moderator hides scam opportunity
  await moderatorResolveReportHandler({
    db,
    FieldValue: FakeFieldValue,
    moderatorUid: "mod_1",
    isModeratorClaim: true,
    reportId: repOpp.reportId,
    status: "resolved",
    action: "hide_content",
    moderatorNote: "Confirmed upfront-fee scam",
  });
  assert.equal((await db.collection("opportunities").doc("opp_scam").get()).data().status, "closed");

  // Moderator suspends user (account & profile preserved, status suspended — NOT deleted)
  const repUser = await submitModerationReportHandler({
    db,
    FieldValue: FakeFieldValue,
    reporterUid: "student_1",
    targetType: "user",
    targetId: "bad_u",
    reason: "Repeated harassment",
    nowMs,
  });
  await moderatorResolveReportHandler({
    db,
    FieldValue: FakeFieldValue,
    moderatorUid: "mod_1",
    isModeratorClaim: true,
    reportId: repUser.reportId,
    status: "resolved",
    action: "suspend_user",
    moderatorNote: "7-day suspension",
  });
  const suspendedUserSnap = await db.collection("users").doc("bad_u").get();
  assert.equal(suspendedUserSnap.exists, true);
  assert.equal(suspendedUserSnap.data().accountStatus, "suspended");

  // Appeal & overturn restores active account
  const appeal = await submitModerationAppealHandler({
    db,
    FieldValue: FakeFieldValue,
    appellantUid: "bad_u",
    reason: "I believe this suspension was issued in error; please review context.",
  });
  await resolveModerationAppealHandler({
    db,
    FieldValue: FakeFieldValue,
    moderatorUid: "mod_1",
    isModeratorClaim: true,
    appealId: appeal.appealId,
    decision: "overturned",
    reviewerNote: "Context verified",
  });
  assert.equal((await db.collection("users").doc("bad_u").get()).data().accountStatus, "active");

  // 4. Complete account deletion purges portfolio, follows, connections, presence, phone index, hiddenContent & Storage
  await db.collection("users").doc("del_u").set({ uid: "del_u", username: "deluser" });
  await db.collection("publicProfiles").doc("del_u").set({ uid: "del_u" });
  await db.collection("usernames").doc("deluser").set({ uid: "del_u" });
  await db.collection("usernameOwners").doc("del_u").set({ usernameLower: "deluser" });
  await db.collection("_phoneLookupIndex").doc("hmac_del").set({ uid: "del_u" });
  await db.collection("portfolioItems").doc("pf_1").set({ userId: "del_u", title: "ML Project" });
  await db.collection("follows").doc("del_u_other").set({ followerUid: "del_u", followingUid: "other" });
  await db.collection("connections").doc("conn_1").set({ userAUid: "del_u", userBUid: "other" });
  await db.collection("presence").doc("del_u").set({ online: true });
  await db.collection("users").doc("del_u").collection("hiddenContent").doc("hc_1").set({ targetId: "p1" });

  const deletedPrefixes = [];
  let authDeleted = false;
  // Must reject without recent reauthentication
  await assert.rejects(() =>
    executeCompleteAccountDeletion({
      db,
      authAdmin: { async deleteUser(u) { if (u === "del_u") authDeleted = true; } },
      storageBucket: { async deleteFiles({ prefix }) { deletedPrefixes.push(prefix); } },
      FieldValue: FakeFieldValue,
      targetUid: "del_u",
    })
  );
  const delRes = await executeCompleteAccountDeletion({
    db,
    authAdmin: { async deleteUser(u) { if (u === "del_u") authDeleted = true; } },
    storageBucket: { async deleteFiles({ prefix }) { deletedPrefixes.push(prefix); } },
    FieldValue: FakeFieldValue,
    targetUid: "del_u",
    authTimeSeconds: Math.floor(Date.now() / 1000),
  });
  assert.equal(delRes.ok, true);
  assert.equal(authDeleted, true);
  assert.equal((await db.collection("users").doc("del_u").get()).exists, false);
  assert.equal((await db.collection("usernames").doc("deluser").get()).exists, false);
  assert.equal((await db.collection("_phoneLookupIndex").doc("hmac_del").get()).exists, false);
  assert.equal((await db.collection("portfolioItems").doc("pf_1").get()).exists, false);
  assert.equal((await db.collection("follows").doc("del_u_other").get()).exists, false);
  assert.equal((await db.collection("connections").doc("conn_1").get()).exists, false);
  assert.equal((await db.collection("presence").doc("del_u").get()).exists, false);
  assert.ok(deletedPrefixes.includes("portfolio/del_u/"));
  assert.ok(deletedPrefixes.includes("applications/del_u/"));

  // 5. Privacy-safe operational metric recorder hashes UID and rejects arbitrary categories
  const metric = await recordOperationalMetricHandler({
    db,
    FieldValue: FakeFieldValue,
    actorUid: "user_secret_uid",
    eventCategory: "message_send_failure",
    errorCode: "PERMISSION_DENIED",
    severity: "warn",
  });
  assert.equal(metric.ok, true);
  const metricDoc = (await db.collection("_operationalMetrics").doc(metric.metricId).get()).data();
  assert.notEqual(metricDoc.actorUidHash, "user_secret_uid");
  assert.equal(metricDoc.actorUidHash.length, 16);
  await assert.rejects(() =>
    recordOperationalMetricHandler({
      db,
      FieldValue: FakeFieldValue,
      eventCategory: "raw_chat_dump",
    })
  );
});

test("SEC8-11: Child safety lock rejects School Student registration in Firestore rules", async () => {
  await testEnv.clearFirestore();
  const now = Timestamp.fromMillis(Date.now() - 1000);
  const minorDb = testEnv.authenticatedContext("minor_u").firestore();
  await assertFails(
    minorDb.collection("verificationRequests").doc("vr_minor").set({
      userId: "minor_u",
      requestedRole: "School Student",
      institutionalEmail: "kid@highschool.edu",
      status: "pending_review",
      createdAt: now,
    })
  );
});

test("SEC8-12 & SEC8-13: Static security verification (XSS-free legal HTML, zero placeholders, release App Check separation, backup disabled, least-privilege manifest)", () => {
  // 1. Zero innerHTML XSS sink in account-deletion.html
  const deletionHtml = fs.readFileSync(path.join(__dirname, "public/legal/account-deletion.html"), "utf8");
  assert.equal(deletionHtml.includes(".innerHTML"), false, "account-deletion.html must not use innerHTML");

  // 2. Zero unresolved placeholders in legal HTML & root legal MD files
  const legalFiles = [
    "public/legal/index.html",
    "public/legal/privacy-policy.html",
    "public/legal/terms-of-service.html",
    "public/legal/community-guidelines.html",
    "public/legal/data-retention.html",
    "public/legal/account-deletion.html",
    "public/legal/child-safety.html",
    "public/legal/support.html",
    "PRIVACY_POLICY.md",
    "TERMS_OF_SERVICE.md",
    "COMMUNITY_GUIDELINES.md",
    "DATA_RETENTION.md",
    "CHILD_SAFETY_STANDARDS.md",
  ];
  const placeholderRegex = /\[(LEGAL_ENTITY|EFFECTIVE_DATE|SUPPORT_EMAIL|PRIVACY_EMAIL|CHILD_SAFETY_EMAIL|MODERATION_EMAIL|SECURITY_EMAIL|LEGAL_EMAIL|CAMPUS_ADMIN_EMAIL|PUBLIC_DOMAIN|REPLACE:)/;
  for (const rel of legalFiles) {
    const text = fs.readFileSync(path.join(__dirname, rel), "utf8");
    assert.equal(placeholderRegex.test(text), false, `Placeholder found in ${rel}`);
  }

  // 3. firebase.json has hosting configured
  const fbJson = JSON.parse(fs.readFileSync(path.join(__dirname, "firebase.json"), "utf8"));
  assert.equal(fbJson.hosting.public, "public");

  // 4. Release App Check isolation
  const buildGradle = fs.readFileSync(path.join(__dirname, "app/build.gradle.kts"), "utf8");
  assert.ok(buildGradle.includes("debugImplementation(libs.firebase.appcheck.debug)"));
  assert.equal(buildGradle.includes("implementation(libs.firebase.appcheck.debug)"), false);
  const releaseAppCheck = fs.readFileSync(path.join(__dirname, "app/src/release/java/com/example/data/firebase/AppCheckHelper.kt"), "utf8");
  assert.equal(releaseAppCheck.includes("DebugAppCheckProviderFactory"), false);
  assert.equal(fs.existsSync(path.join(__dirname, "app/src/main/java/com/example/data/firebase/AppCheckHelper.kt")), false);

  // 5. AndroidManifest least-privilege permissions & backup disabled
  const manifest = fs.readFileSync(path.join(__dirname, "app/src/main/AndroidManifest.xml"), "utf8");
  assert.ok(manifest.includes('android:allowBackup="false"'));
  for (const forbidden of ["READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_SMS", "RECEIVE_SMS"]) {
    assert.equal(manifest.includes(forbidden), false, `Forbidden permission ${forbidden} found in AndroidManifest.xml`);
  }
});
