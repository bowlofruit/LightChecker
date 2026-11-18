/**
 * Populate Firestore with real schedule data from Telegram channels.
 *
 * Works in two modes:
 *   1. GitHub Actions: uses GOOGLE_APPLICATION_CREDENTIALS env var (Service Account)
 *   2. Local: uses Firebase CLI credentials or Application Default Credentials
 *
 * Usage:
 *   node functions/scripts/populate-firestore.cjs
 */

const admin = require("firebase-admin");
const { kyivTodayYyyymmdd } = require("../lib/kyivDate");
const { updateAllCities } = require("../lib/scheduleUpdateAll");

if (process.env.GOOGLE_APPLICATION_CREDENTIALS) {
  admin.initializeApp();
} else {
  admin.initializeApp({ projectId: "lightchecker-ebe94" });
}
const db = admin.firestore();

async function main() {
  const day = kyivTodayYyyymmdd();
  console.log("Date:", day, "(Kyiv time)");
  console.log("Project: lightchecker-ebe94");

  const results = await updateAllCities(db, admin.messaging());
  for (const r of results) {
    if (r.error) {
      console.error(`  ${r.regionId}: ERROR ${r.error}`);
    } else if (r.skippedByFingerprint) {
      console.log(`  ${r.regionId}: skipped (same Telegram post)`);
    } else {
      console.log(
        `  ${r.regionId}: updated=${r.queuesUpdated}, skipped=${r.queuesSkipped}`,
      );
    }
  }

  console.log(
    "\nDone! Check Firestore: https://console.firebase.google.com/project/lightchecker-ebe94/firestore",
  );
  process.exit(0);
}

main().catch((e) => {
  console.error("Fatal:", e);
  process.exit(1);
});