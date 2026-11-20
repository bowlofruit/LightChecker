/**
 * Cloud Functions: health, cron pipeline (multi-source fetch → parser registry → Firestore → FCM),
 * optional HTTP trigger.
 */
import { createHash, timingSafeEqual } from "node:crypto";
import { getApps, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import * as logger from "firebase-functions/logger";
import { setGlobalOptions } from "firebase-functions/v2";
import { onRequest } from "firebase-functions/v2/https";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { kyivTodayYyyymmdd, kyivTomorrowYyyymmdd } from "./kyivDate";
import { httpScheduleKey } from "./params";
import { updateAllCities } from "./scheduleUpdateAll";

if (!getApps().length) {
  initializeApp();
}

setGlobalOptions({ region: "europe-west1" });

/** Constant-time API-key check (avoids leaking length/prefix via `!==` short-circuit). */
function httpKeyMatches(provided: unknown, expected: string): boolean {
  if (!expected || typeof provided !== "string") return false;
  const a = createHash("sha256").update(provided).digest();
  const b = createHash("sha256").update(expected).digest();
  return timingSafeEqual(a, b);
}

export const healthCheck = onRequest((req, res) => {
  logger.info("healthCheck");
  res.status(200).json({
    ok: true,
    kyivToday: kyivTodayYyyymmdd(),
    kyivTomorrow: kyivTomorrowYyyymmdd(),
  });
});

/** Multi-city pipeline: fetch all Telegram channels → parse → Firestore → FCM. */
export const scheduleUpdateAllCities = onSchedule(
  {
    schedule: "every 60 minutes",
    timeZone: "Europe/Kyiv",
    memory: "1GiB",
    timeoutSeconds: 300,
  },
  async () => {
    try {
      const db = getFirestore();
      const messaging = getMessaging();
      const results = await updateAllCities(db, messaging);
      logger.info("all_cities_done", { results });
    } catch (e) {
      logger.error("all_cities_failed", e);
      throw e;
    }
  },
);

/** HTTP trigger for multi-city pipeline: `?key=` must match `HTTP_SCHEDULE_KEY`. */
export const runAllCitiesHttp = onRequest(
  { memory: "1GiB", timeoutSeconds: 300 },
  async (req, res) => {
    const expected = httpScheduleKey.value();
    if (!httpKeyMatches(req.query.key, expected)) {
      res.status(403).send("forbidden");
      return;
    }
    try {
      const db = getFirestore();
      const messaging = getMessaging();
      const results = await updateAllCities(db, messaging);
      res.status(200).json({ ok: true, results });
    } catch (e) {
      logger.error("runAllCitiesHttp", e);
      res.status(500).json({ ok: false, error: String(e) });
    }
  },
);