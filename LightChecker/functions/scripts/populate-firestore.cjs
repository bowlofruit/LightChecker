const fs = require("node:fs");
const admin = require("firebase-admin");
const { kyivTodayYyyymmdd } = require("../lib/kyivDate");
const { updateAllCities } = require("../lib/scheduleUpdateAll");
const { exportStaticApi } = require("./export-api.cjs");

if (process.env.GOOGLE_APPLICATION_CREDENTIALS) {
  admin.initializeApp();
} else {
  admin.initializeApp({ projectId: "lightchecker-ebe94" });
}
const db = admin.firestore();

function setGithubOutput(key, value) {
  if (process.env.GITHUB_OUTPUT) {
    fs.appendFileSync(process.env.GITHUB_OUTPUT, `${key}=${value}\n`);
  }
}

async function main() {
  const day = kyivTodayYyyymmdd();
  console.log("Date:", day, "(Kyiv time)");
  console.log("Project: lightchecker-ebe94");

  const results = await updateAllCities(db, admin.messaging());
  let anyUpdated = false;
  for (const r of results) {
    if (r.error) {
      console.error(`  ${r.regionId}: ERROR ${r.error}`);
    } else if (r.skippedByFingerprint) {
      console.log(`  ${r.regionId}: skipped (same Telegram post)`);
    } else {
      if (r.queuesUpdated > 0) anyUpdated = true;
      console.log(
        `  ${r.regionId}: updated=${r.queuesUpdated}, skipped=${r.queuesSkipped}`,
      );
    }
  }

  const shouldDeploy = anyUpdated || process.env.FORCE_API_EXPORT === "true";
  if (shouldDeploy) {
    const { regionsCount } = await exportStaticApi(db);
    console.log(`Exported static API JSON for ${regionsCount} regions.`);
  }
  setGithubOutput("deploy_hosting", shouldDeploy ? "true" : "false");

  console.log(
    "\nDone! Check Firestore: https://console.firebase.google.com/project/lightchecker-ebe94/firestore",
  );
  process.exit(0);
}

main().catch((e) => {
  console.error("Fatal:", e);
  process.exit(1);
});
