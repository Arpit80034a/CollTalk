#!/usr/bin/env node
/**
 * CollTalk Authorized Institutional Administration & Moderation CLI
 *
 * Secure operator tool for initial pilot administration (NEVER exposed to ordinary students
 * and NEVER ships fake/seed notices, organizations, or internships into production).
 *
 * Prerequisites:
 *   export GOOGLE_APPLICATION_CREDENTIALS="/secure/path/to/service-account.json"
 *   export COLLTALK_FIRESTORE_DATABASE_ID="ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6"
 *   npm install --prefix functions
 *
 * Commands:
 *   node scripts/colltalk-admin.js grant-operator --uid <UID> --role <admin|moderator|verificationReviewer>
 *   node scripts/colltalk-admin.js create-institution --id <ID> --name "<NAME>" --code <CODE> --domain <DOMAIN>
 *   node scripts/colltalk-admin.js create-department --institutionId <ID> --deptId <DEPT_ID> --name "<NAME>"
 *   node scripts/colltalk-admin.js review-verification --uid <UID> --decision <approved|rejected|revoked> --role "<ROLE>" --institutionId <ID> --reason "<REASON>"
 *   node scripts/colltalk-admin.js publish-notice --institutionId <ID> --headline "<TITLE>" --body "<BODY>" --visibility <public|institution>
 *   node scripts/colltalk-admin.js create-community --id <ID> --name "<NAME>" --policy <open|institution_only|private> --institutionId <ID>
 *   node scripts/colltalk-admin.js publish-club --id <ID> --name "<NAME>" --institutionId <ID> --category "<CAT>"
 *   node scripts/colltalk-admin.js publish-event --id <ID> --title "<TITLE>" --institutionId <ID> --category "<CAT>"
 *   node scripts/colltalk-admin.js publish-opportunity --id <ID> --title "<TITLE>" --org "<ORG>" --institutionId <ID>
 *   node scripts/colltalk-admin.js list-reports
 *   node scripts/colltalk-admin.js resolve-report --reportId <ID> --status <reviewing|resolved|dismissed> --action <none|hide_content|suspend_user> --note "<NOTE>"
 *   node scripts/colltalk-admin.js restrict-user --uid <UID> --status <suspended|active> --reason "<REASON>"
 *   node scripts/colltalk-admin.js list-deletion-requests
 */

const path = require("path");
const admin = require(path.join(__dirname, "../functions/node_modules/firebase-admin"));
const { getFirestore, FieldValue } = require(
  path.join(__dirname, "../functions/node_modules/firebase-admin/firestore")
);
const { executeVerificationDecision } = require("../functions/handlers");

function parseArgs(argv) {
  const cmd = argv[2];
  const flags = {};
  for (let i = 3; i < argv.length; i += 1) {
    if (argv[i].startsWith("--")) {
      const key = argv[i].slice(2);
      const val = argv[i + 1] && !argv[i + 1].startsWith("--") ? argv[i + 1] : "true";
      flags[key] = val;
      if (val !== "true") i += 1;
    }
  }
  return { cmd, flags };
}

function requireFlag(flags, name) {
  if (!flags[name] || String(flags[name]).trim() === "") {
    throw new Error(`Missing required flag: --${name}`);
  }
  return String(flags[name]).trim();
}

async function main() {
  const { cmd, flags } = parseArgs(process.argv);
  if (!cmd || cmd === "--help" || cmd === "-h") {
    console.log("Usage: node scripts/colltalk-admin.js <command> [--flags...]");
    console.log("See file header or OPERATIONS_GUIDE.md for all supported commands.");
    process.exit(0);
  }

  if (!process.env.GOOGLE_APPLICATION_CREDENTIALS) {
    console.error("ERROR: Set GOOGLE_APPLICATION_CREDENTIALS to your Firebase service account JSON path.");
    process.exit(1);
  }

  admin.initializeApp();
  const databaseId =
    process.env.COLLTALK_FIRESTORE_DATABASE_ID ||
    "ai-studio-android-colltalk-efa98a9e-d1fb-4603-94c4-f77b5f8e0ac6";
  const db = getFirestore(admin.app(), databaseId);
  const mirrorDb = databaseId !== "(default)" ? getFirestore(admin.app(), "(default)") : null;
  const now = FieldValue.serverTimestamp();
  const actorUid = process.env.COLLTALK_OPERATOR_UID || "cli_operator";

  switch (cmd) {
    case "grant-operator": {
      const uid = requireFlag(flags, "uid");
      const role = requireFlag(flags, "role");
      if (!["admin", "moderator", "verificationReviewer"].includes(role)) {
        throw new Error("role must be admin, moderator, or verificationReviewer");
      }
      const user = await admin.auth().getUser(uid);
      const nextClaims = { ...(user.customClaims || {}), [role]: true };
      await admin.auth().setCustomUserClaims(uid, nextClaims);
      await db.collection("auditLogs").add({
        action: "operator_claim_granted",
        actorUid,
        targetUid: uid,
        claim: role,
        createdAt: now,
      });
      console.log(`Granted ${role}=true to ${uid}. User must refresh ID token.`);
      break;
    }

    case "create-institution": {
      const id = requireFlag(flags, "id");
      const name = requireFlag(flags, "name");
      const shortCode = flags.code || "";
      const verifiedDomain = flags.domain || "";
      await db.collection("institutions").doc(id).set(
        { institutionId: id, name, shortCode, verifiedDomain, status: "verified", updatedAt: now },
        { merge: true }
      );
      await db.collection("auditLogs").add({ action: "institution_created", actorUid, institutionId: id, createdAt: now });
      console.log(`Upserted institution ${id} (${name}).`);
      break;
    }

    case "create-department": {
      const institutionId = requireFlag(flags, "institutionId");
      const deptId = requireFlag(flags, "deptId");
      const name = requireFlag(flags, "name");
      await db.collection("institutions").doc(institutionId).collection("departments").doc(deptId).set(
        { departmentId: deptId, institutionId, name, updatedAt: now },
        { merge: true }
      );
      console.log(`Upserted department ${deptId} under ${institutionId}.`);
      break;
    }

    case "review-verification": {
      const uid = requireFlag(flags, "uid");
      const decision = requireFlag(flags, "decision");
      const result = await executeVerificationDecision({
        db,
        mirrorDb,
        authAdmin: admin.auth(),
        FieldValue,
        actorUid,
        requestId: flags.requestId || null,
        targetUidOverride: uid,
        decision,
        approvedRole: flags.role || "College Student",
        verifiedInstitutionId: flags.institutionId || "",
        reason: flags.reason || "Reviewed via CollTalk Admin CLI",
      });
      console.log("Verification updated:", JSON.stringify(result, null, 2));
      break;
    }

    case "publish-notice": {
      const institutionId = requireFlag(flags, "institutionId");
      const headline = requireFlag(flags, "headline");
      const body = requireFlag(flags, "body");
      const visibility = flags.visibility === "institution" ? "institution" : "public";
      const ref = db.collection("officialAnnouncements").doc();
      await ref.set({
        institutionId,
        publisherUid: actorUid,
        headline,
        body,
        visibility,
        createdAt: now,
        updatedAt: now,
      });
      console.log(`Published official announcement ${ref.id} for ${institutionId}.`);
      break;
    }

    case "create-community": {
      const id = requireFlag(flags, "id");
      const name = requireFlag(flags, "name");
      const joinPolicy = flags.policy || "open";
      const institutionId = flags.institutionId || "";
      await db.collection("communities").doc(id).set(
        { name, joinPolicy, institutionId, createdBy: actorUid, status: "active", createdAt: now, updatedAt: now },
        { merge: true }
      );
      console.log(`Created community ${id} (${joinPolicy}).`);
      break;
    }

    case "publish-club": {
      const id = requireFlag(flags, "id");
      const name = requireFlag(flags, "name");
      const institutionId = requireFlag(flags, "institutionId");
      await db.collection("clubs").doc(id).set(
        { name, institutionId, category: flags.category || "Academic", createdBy: actorUid, status: "approved", createdAt: now },
        { merge: true }
      );
      console.log(`Approved club ${id} under ${institutionId}.`);
      break;
    }

    case "publish-event": {
      const id = requireFlag(flags, "id");
      const title = requireFlag(flags, "title");
      const institutionId = requireFlag(flags, "institutionId");
      await db.collection("events").doc(id).set(
        { title, institutionId, category: flags.category || "Campus", organizerUid: actorUid, status: "active", createdAt: now, updatedAt: now },
        { merge: true }
      );
      console.log(`Published event ${id}.`);
      break;
    }

    case "publish-opportunity": {
      const id = requireFlag(flags, "id");
      const title = requireFlag(flags, "title");
      const organization = requireFlag(flags, "org");
      const institutionId = requireFlag(flags, "institutionId");
      await db.collection("opportunities").doc(id).set(
        { title, organization, institutionId, publisherUid: actorUid, status: "open", createdAt: now, updatedAt: now },
        { merge: true }
      );
      console.log(`Published verified opportunity ${id}.`);
      break;
    }

    case "list-reports": {
      const snap = await db.collection("reports").where("status", "in", ["open", "reviewing"]).limit(50).get();
      console.log(`Open/reviewing reports (${snap.size}):`);
      snap.docs.forEach((d) => {
        const data = d.data();
        console.log(`- ${d.id} | ${data.status} | ${data.targetType}:${data.targetId} | reason: ${data.reason}`);
      });
      break;
    }

    case "resolve-report": {
      const reportId = requireFlag(flags, "reportId");
      const status = requireFlag(flags, "status");
      const action = flags.action || "none";
      const reportRef = db.collection("reports").doc(reportId);
      const snap = await reportRef.get();
      if (!snap.exists) throw new Error(`Report ${reportId} not found.`);
      const report = snap.data();
      const batch = db.batch();
      batch.update(reportRef, { status, moderatorNote: flags.note || "", resolvedBy: actorUid, resolvedAt: now });
      if (action === "hide_content" && report.targetType === "post") {
        batch.update(db.collection("posts").doc(report.targetId), { moderationStatus: "hidden", updatedAt: now });
      } else if (action === "hide_content" && report.targetType === "story") {
        batch.update(db.collection("stories").doc(report.targetId), { moderationStatus: "hidden" });
      } else if (action === "suspend_user" && report.targetType === "user") {
        batch.set(db.collection("users").doc(report.targetId), { accountStatus: "suspended", updatedAt: now }, { merge: true });
        batch.set(db.collection("publicProfiles").doc(report.targetId), { accountStatus: "suspended", discoverable: false, updatedAt: now }, { merge: true });
      }
      batch.set(db.collection("auditLogs").doc(), { action: "report_resolved_cli", actorUid, reportId, status, moderationAction: action, createdAt: now });
      await batch.commit();
      console.log(`Resolved report ${reportId} -> ${status} (action=${action}).`);
      break;
    }

    case "restrict-user": {
      const uid = requireFlag(flags, "uid");
      const status = requireFlag(flags, "status");
      if (!["suspended", "active"].includes(status)) throw new Error("status must be suspended or active");
      await db.collection("users").doc(uid).set({ accountStatus: status, updatedAt: now }, { merge: true });
      await db.collection("publicProfiles").doc(uid).set(
        { accountStatus: status, discoverable: status === "active", updatedAt: now },
        { merge: true }
      );
      if (mirrorDb) {
        await mirrorDb.collection("users").doc(uid).set({ accountStatus: status, updatedAt: now }, { merge: true });
      }
      if (status === "suspended") {
        await admin.auth().revokeRefreshTokens(uid);
      }
      await db.collection("auditLogs").add({ action: `user_${status}`, actorUid, targetUid: uid, reason: flags.reason || "", createdAt: now });
      console.log(`User ${uid} accountStatus set to ${status}.`);
      break;
    }

    case "list-deletion-requests": {
      const snap = await db.collection("deletionRequests").where("status", "==", "pending_email_verification").limit(50).get();
      console.log(`Pending web deletion requests (${snap.size}):`);
      snap.docs.forEach((d) => {
        const data = d.data();
        console.log(`- ${d.id} | @${data.usernameLower} | status=${data.status}`);
      });
      break;
    }

    default:
      throw new Error(`Unknown command: ${cmd}`);
  }
}

main().catch((err) => {
  console.error("Admin CLI error:", err.message || err);
  process.exit(1);
});
