import type { Firestore } from "firebase-admin/firestore";
import type { Messaging } from "firebase-admin/messaging";
import * as logger from "firebase-functions/logger";
import { pickCherkasyScheduleMessages } from "./cherkasyPostDate";
import { kyivTodayYyyymmdd } from "./kyivDate";
import { lvivCandidatesFingerprint } from "./lvivTelegramCandidates";
import {
  extractCherkasyMessagesFromHtml,
  fetchCherkasyChannelHtml,
  parseAllQueues as cherkasyParseAll,
} from "./parsers/cherkasyTelegramParser";
import {
  DtekTelegramParser,
  fetchDtekChannelHtml,
  fingerprintDtekForRegion,
  parseDtekChannelPosts,
  type ChannelPost,
} from "./parsers/dtekTelegramParser";
import {
  fetchLvivChannelHtml,
  LvivTelegramParser,
} from "./parsers/lvivTelegramParser";
import { withOcrWorker, type OcrRecognizeFn } from "./parsers/ocrImage";
import { applyScheduleUpdate } from "./schedulePipeline";
import { pickKharkivScheduleMessages } from "./kharkivPostDate";
import {
  extractKharkivMessagesFromHtml,
  fetchKharkivChannelHtml,
  parseAllKharkivQueues,
} from "./parsers/kharkivTelegramParser";
import {
  cherkasySchedulePostFingerprint,
  kharkivSchedulePostFingerprint,
} from "./telegramSourceFingerprints";

export const META_COLLECTION = "populate_meta";
export const META_DOC_ID = "telegram_sources";

const ALL_STANDARD_QUEUES = [
  "1.1", "1.2",
  "2.1", "2.2",
  "3.1", "3.2",
  "4.1", "4.2",
  "5.1", "5.2",
  "6.1", "6.2",
] as const;

export interface CityResult {
  regionId: string;
  queuesUpdated: number;
  queuesSkipped: number;
  skippedByFingerprint?: boolean;
  error?: string;
}

async function loadSourceFingerprints(
  db: Firestore,
): Promise<Record<string, unknown>> {
  const snap = await db.collection(META_COLLECTION).doc(META_DOC_ID).get();
  return snap.exists ? ((snap.data() as Record<string, unknown>) ?? {}) : {};
}

async function saveSourceFingerprints(
  db: Firestore,
  updates: Record<string, string>,
): Promise<void> {
  if (Object.keys(updates).length === 0) return;
  await db
    .collection(META_COLLECTION)
    .doc(META_DOC_ID)
    .set(updates, { merge: true });
}

type DayQueuesEntry = {
  dayYyyymmdd: number;
  queues: Map<string, [number, number][]>;
};

async function writeCityQueues(
  db: Firestore,
  messaging: Messaging,
  regionId: string,
  day: number,
  queues: Map<string, [number, number][]>,
  now: Date,
): Promise<{ updated: number; skipped: number }> {
  const results = await Promise.all(
    [...queues.entries()].map(([queueId, intervals]) =>
      applyScheduleUpdate(db, messaging, regionId, queueId, day, intervals, now),
    ),
  );
  let updated = 0;
  let skipped = 0;
  for (const r of results) {
    if (r.skipped) skipped++;
    else updated++;
  }
  return { updated, skipped };
}

async function writeParsedDays(
  db: Firestore,
  messaging: Messaging,
  regionId: string,
  entries: DayQueuesEntry[],
  now: Date,
): Promise<{ updated: number; skipped: number }> {
  let updated = 0;
  let skipped = 0;
  for (const entry of entries) {
    const res = await writeCityQueues(
      db,
      messaging,
      regionId,
      entry.dayYyyymmdd,
      entry.queues,
      now,
    );
    updated += res.updated;
    skipped += res.skipped;
  }
  return { updated, skipped };
}

export async function updateAllCities(
  db: Firestore,
  messaging: Messaging,
): Promise<CityResult[]> {
  const now = new Date();
  const day = kyivTodayYyyymmdd(now);
  const prevFp = await loadSourceFingerprints(db);
  const newFingerprints: Record<string, string> = {};

  const [cherkasyFetch, dtekFetch, lvivFetch, kharkivFetch] =
      await Promise.allSettled([
        fetchCherkasyChannelHtml(),
        fetchDtekChannelHtml(),
        fetchLvivChannelHtml(),
        fetchKharkivChannelHtml(),
      ]);

  const dtekCities = [
    { regionId: "kyiv", label: "Kyiv" },
    { regionId: "odesa", label: "Odesa" },
    { regionId: "dnipro", label: "Dnipro" },
  ] as const;

  const results = await withOcrWorker(async (ocr) => {
    const tasks: Promise<CityResult>[] = [];

    if (cherkasyFetch.status === "fulfilled") {
      tasks.push(
        processCherkasyFromHtml(
          db,
          messaging,
          day,
          now,
          cherkasyFetch.value,
          prevFp,
          newFingerprints,
        ),
      );
    } else {
      logger.error("cherkasy_fetch_error", cherkasyFetch.reason);
      tasks.push(
        Promise.resolve({
          regionId: "cherkasy",
          queuesUpdated: 0,
          queuesSkipped: 0,
          error: String(cherkasyFetch.reason),
        }),
      );
    }

    if (dtekFetch.status === "fulfilled") {
      const posts = parseDtekChannelPosts(dtekFetch.value);
      for (const city of dtekCities) {
        tasks.push(
          processDtekCityFromPosts(
            db,
            messaging,
            now,
            posts,
            city.regionId,
            city.label,
            prevFp,
            newFingerprints,
            ocr,
          ),
        );
      }
    } else {
      logger.error("dtek_fetch_error", dtekFetch.reason);
      for (const city of dtekCities) {
        tasks.push(
          Promise.resolve({
            regionId: city.regionId,
            queuesUpdated: 0,
            queuesSkipped: 0,
            error: String(dtekFetch.reason),
          }),
        );
      }
    }

    if (lvivFetch.status === "fulfilled") {
      tasks.push(
        processLvivFromHtml(
          db,
          messaging,
          now,
          lvivFetch.value,
          prevFp,
          newFingerprints,
          ocr,
        ),
      );
    } else {
      logger.error("lviv_fetch_error", lvivFetch.reason);
      tasks.push(
        Promise.resolve({
          regionId: "lviv",
          queuesUpdated: 0,
          queuesSkipped: 0,
          error: String(lvivFetch.reason),
        }),
      );
    }
    if (kharkivFetch.status === "fulfilled") {
      tasks.push(
        processKharkivFromHtml(
          db,
          messaging,
          now,
          kharkivFetch.value,
          prevFp,
          newFingerprints,
        ),
      );
    } else {
      logger.error("kharkiv_fetch_error", kharkivFetch.reason);
      tasks.push(
        Promise.resolve({
          regionId: "kharkiv",
          queuesUpdated: 0,
          queuesSkipped: 0,
          error: String(kharkivFetch.reason),
        }),
      );
    }

    return Promise.all(tasks);
  });

  await saveSourceFingerprints(db, newFingerprints);
  return results;
}

async function processCherkasyFromHtml(
  db: Firestore,
  messaging: Messaging,
  day: number,
  now: Date,
  html: string,
  prevFp: Record<string, unknown>,
  newFingerprints: Record<string, string>,
): Promise<CityResult> {
  try {
    const fp = cherkasySchedulePostFingerprint(html);
    if (fp && prevFp.cherkasy === fp) {
      logger.info("cherkasy_fingerprint_skip", { fp });
      return {
        regionId: "cherkasy",
        queuesUpdated: 0,
        queuesSkipped: 0,
        skippedByFingerprint: true,
      };
    }

    const messages = extractCherkasyMessagesFromHtml(html);
    const pickedPosts = pickCherkasyScheduleMessages(messages, now);
    if (pickedPosts.length === 0) {
      return {
        regionId: "cherkasy",
        queuesUpdated: 0,
        queuesSkipped: 0,
        error: "no schedule found",
      };
    }

    const entries: DayQueuesEntry[] = [];
    for (const { text: scheduleMsg, dayYyyymmdd: dayForCherkasy } of pickedPosts) {
      if (dayForCherkasy !== day) {
        logger.info("cherkasy_schedule_day_from_post", {
          postDay: dayForCherkasy,
          kyivToday: day,
        });
      }

      const allQueues = cherkasyParseAll(scheduleMsg);
      if (allQueues.size === 0) continue;

      if (allQueues.size >= 4) {
        for (const q of ALL_STANDARD_QUEUES) {
          if (!allQueues.has(q)) {
            allQueues.set(q, []);
          }
        }
      }
      entries.push({ dayYyyymmdd: dayForCherkasy, queues: allQueues });
    }

    if (entries.length === 0) {
      return { regionId: "cherkasy", queuesUpdated: 0, queuesSkipped: 0 };
    }

    const { updated, skipped } = await writeParsedDays(
      db,
      messaging,
      "cherkasy",
      entries,
      now,
    );

    if (fp) newFingerprints.cherkasy = fp;
    logger.info("cherkasy_done", {
      days: entries.map((e) => e.dayYyyymmdd),
      updated,
      skipped,
    });
    return {
      regionId: "cherkasy",
      queuesUpdated: updated,
      queuesSkipped: skipped,
    };
  } catch (e) {
    logger.error("cherkasy_error", e);
    return {
      regionId: "cherkasy",
      queuesUpdated: 0,
      queuesSkipped: 0,
      error: String(e),
    };
  }
}

async function processDtekCityFromPosts(
  db: Firestore,
  messaging: Messaging,
  now: Date,
  posts: ChannelPost[],
  regionId: string,
  label: string,
  prevFp: Record<string, unknown>,
  newFingerprints: Record<string, string>,
  ocr: OcrRecognizeFn,
): Promise<CityResult> {
  try {
    const metaKey = `dtek_${regionId}`;
    const fp = fingerprintDtekForRegion(posts, regionId);
    if (fp && prevFp[metaKey] === fp) {
      logger.info(`${label}_fingerprint_skip`, { fp });
      return {
        regionId,
        queuesUpdated: 0,
        queuesSkipped: 0,
        skippedByFingerprint: true,
      };
    }

    const parser = new DtekTelegramParser(regionId);
    const parsedDays = await parser.parseDaysFromPosts(posts, ocr, now);
    const entries: DayQueuesEntry[] = parsedDays
      .filter((d) => d.scheduleDayYyyymmdd != null && d.queues.size > 0)
      .map((d) => ({
        dayYyyymmdd: d.scheduleDayYyyymmdd!,
        queues: d.queues,
      }));
    if (entries.length === 0) {
      return { regionId, queuesUpdated: 0, queuesSkipped: 0 };
    }

    const { updated, skipped } = await writeParsedDays(
      db,
      messaging,
      regionId,
      entries,
      now,
    );

    if (fp) newFingerprints[metaKey] = fp;
    logger.info(`${label}_done`, {
      days: entries.map((e) => e.dayYyyymmdd),
      updated,
      skipped,
    });
    return { regionId, queuesUpdated: updated, queuesSkipped: skipped };
  } catch (e) {
    logger.error(`${label}_error`, e);
    return {
      regionId,
      queuesUpdated: 0,
      queuesSkipped: 0,
      error: String(e),
    };
  }
}

async function processLvivFromHtml(
  db: Firestore,
  messaging: Messaging,
  now: Date,
  html: string,
  prevFp: Record<string, unknown>,
  newFingerprints: Record<string, string>,
  ocr: OcrRecognizeFn,
): Promise<CityResult> {
  try {
    const fp = lvivCandidatesFingerprint(html);
    if (fp && prevFp.lviv === fp) {
      logger.info("lviv_fingerprint_skip", { fp });
      return {
        regionId: "lviv",
        queuesUpdated: 0,
        queuesSkipped: 0,
        skippedByFingerprint: true,
      };
    }

    const parser = new LvivTelegramParser();
    const parsedDays = await parser.parseDaysFromHtml(html, now, ocr);
    const entries: DayQueuesEntry[] = [];
    for (const d of parsedDays) {
      if (d.scheduleDayYyyymmdd == null || d.queues.size === 0) continue;
      if (d.usedPostId) {
        logger.info("lviv_accepted_post", {
          usedPostId: d.usedPostId,
          day: d.scheduleDayYyyymmdd,
        });
      }
      entries.push({ dayYyyymmdd: d.scheduleDayYyyymmdd, queues: d.queues });
    }
    if (entries.length === 0) {
      return { regionId: "lviv", queuesUpdated: 0, queuesSkipped: 0 };
    }

    const { updated, skipped } = await writeParsedDays(
      db,
      messaging,
      "lviv",
      entries,
      now,
    );

    if (fp) newFingerprints.lviv = fp;
    logger.info("lviv_done", {
      days: entries.map((e) => e.dayYyyymmdd),
      updated,
      skipped,
    });
    return { regionId: "lviv", queuesUpdated: updated, queuesSkipped: skipped };
  } catch (e) {
    logger.error("lviv_error", e);
    return {
      regionId: "lviv",
      queuesUpdated: 0,
      queuesSkipped: 0,
      error: String(e),
    };
  }
}

async function processKharkivFromHtml(
  db: Firestore,
  messaging: Messaging,
  now: Date,
  html: string,
  prevFp: Record<string, unknown>,
  newFingerprints: Record<string, string>,
): Promise<CityResult> {
  try {
    const fp = kharkivSchedulePostFingerprint(html);
    if (fp && prevFp.kharkiv === fp) {
      logger.info("kharkiv_fingerprint_skip", { fp });
      return {
        regionId: "kharkiv",
        queuesUpdated: 0,
        queuesSkipped: 0,
        skippedByFingerprint: true,
      };
    }

    const messages = extractKharkivMessagesFromHtml(html);
    const pickedPosts = pickKharkivScheduleMessages(messages, now);
    if (pickedPosts.length === 0) {
      return {
        regionId: "kharkiv",
        queuesUpdated: 0,
        queuesSkipped: 0,
        error: "no schedule found",
      };
    }

    const entries: DayQueuesEntry[] = [];
    for (const { text: scheduleMsg, dayYyyymmdd: dayForKharkiv } of pickedPosts) {
      const allQueues = parseAllKharkivQueues(scheduleMsg);
      if (allQueues.size === 0) continue;
      entries.push({ dayYyyymmdd: dayForKharkiv, queues: allQueues });
    }
    if (entries.length === 0) {
      return { regionId: "kharkiv", queuesUpdated: 0, queuesSkipped: 0 };
    }

    const { updated, skipped } = await writeParsedDays(
      db,
      messaging,
      "kharkiv",
      entries,
      now,
    );

    if (fp) newFingerprints.kharkiv = fp;
    logger.info("kharkiv_done", {
      days: entries.map((e) => e.dayYyyymmdd),
      updated,
      skipped,
    });
    return {
      regionId: "kharkiv",
      queuesUpdated: updated,
      queuesSkipped: skipped,
    };
  } catch (e) {
    logger.error("kharkiv_error", e);
    return {
      regionId: "kharkiv",
      queuesUpdated: 0,
      queuesSkipped: 0,
      error: String(e),
    };
  }
}
