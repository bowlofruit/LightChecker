import type { Firestore } from "firebase-admin/firestore";
import type { Messaging } from "firebase-admin/messaging";
import * as logger from "firebase-functions/logger";
import { pickCherkasyScheduleMessage } from "./cherkasyPostDate";
import { kyivTodayYyyymmdd } from "./kyivDate";
import { lvivCandidatesFingerprint } from "./lvivTelegramCandidates";
import { parseAllQueues as cherkasyParseAll } from "./parsers/cherkasyTelegramParser";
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
import { cherkasySchedulePostFingerprint } from "./telegramSourceFingerprints";

export const META_COLLECTION = "populate_meta";
export const META_DOC_ID = "telegram_sources";

export interface CityResult {
  regionId: string;
  queuesUpdated: number;
  queuesSkipped: number;
  skippedByFingerprint?: boolean;
  error?: string;
}

async function fetchCherkasyChannelHtml(): Promise<string> {
  const res = await fetch("https://t.me/s/pat_cherkasyoblenergo", {
    headers: { "User-Agent": "LightChecker-Functions/1.0" },
    signal: AbortSignal.timeout(15000),
  });
  return res.text();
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

export async function updateAllCities(
  db: Firestore,
  messaging: Messaging,
): Promise<CityResult[]> {
  const day = kyivTodayYyyymmdd();
  const prevFp = await loadSourceFingerprints(db);
  const newFingerprints: Record<string, string> = {};

  const [cherkasyFetch, dtekFetch, lvivFetch] = await Promise.allSettled([
    fetchCherkasyChannelHtml(),
    fetchDtekChannelHtml(),
    fetchLvivChannelHtml(),
  ]);

  const results: CityResult[] = [];

  if (cherkasyFetch.status === "fulfilled") {
    results.push(
      await processCherkasyFromHtml(
        db,
        messaging,
        day,
        cherkasyFetch.value,
        prevFp,
        newFingerprints,
      ),
    );
  } else {
    logger.error("cherkasy_fetch_error", cherkasyFetch.reason);
    results.push({
      regionId: "cherkasy",
      queuesUpdated: 0,
      queuesSkipped: 0,
      error: String(cherkasyFetch.reason),
    });
  }

  await withOcrWorker(async (ocr) => {
    const dtekCities = [
      { regionId: "kyiv", label: "Kyiv" },
      { regionId: "odesa", label: "Odesa" },
      { regionId: "dnipro", label: "Dnipro" },
    ] as const;

    if (dtekFetch.status === "fulfilled") {
      const posts = parseDtekChannelPosts(dtekFetch.value);
      for (const city of dtekCities) {
        results.push(
          await processDtekCityFromPosts(
            db,
            messaging,
            day,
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
        results.push({
          regionId: city.regionId,
          queuesUpdated: 0,
          queuesSkipped: 0,
          error: String(dtekFetch.reason),
        });
      }
    }

    if (lvivFetch.status === "fulfilled") {
      results.push(
        await processLvivFromHtml(
          db,
          messaging,
          day,
          lvivFetch.value,
          prevFp,
          newFingerprints,
          ocr,
        ),
      );
    } else {
      logger.error("lviv_fetch_error", lvivFetch.reason);
      results.push({
        regionId: "lviv",
        queuesUpdated: 0,
        queuesSkipped: 0,
        error: String(lvivFetch.reason),
      });
    }
  });

  await saveSourceFingerprints(db, newFingerprints);
  return results;
}

async function processCherkasyFromHtml(
  db: Firestore,
  messaging: Messaging,
  day: number,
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

    const msgRe =
      /<div class="tgme_widget_message_text[^"]*"[^>]*>([\s\S]*?)<\/div>/g;
    const messages: string[] = [];
    let m: RegExpExecArray | null;
    while ((m = msgRe.exec(html)) !== null) {
      const text = m[1]
        .replace(/<br\s*\/?>/gi, "\n")
        .replace(/<[^>]+>/g, "")
        .replace(/&nbsp;/g, " ")
        .replace(/&amp;/g, "&")
        .replace(/&lt;/g, "<")
        .replace(/&gt;/g, ">")
        .replace(/&quot;/g, '"')
        .trim();
      messages.push(text);
    }

    const picked = pickCherkasyScheduleMessage(messages);
    if (!picked) {
      return {
        regionId: "cherkasy",
        queuesUpdated: 0,
        queuesSkipped: 0,
        error: "no schedule found",
      };
    }

    const { text: scheduleMsg, dayYyyymmdd: dayForCherkasy } = picked;
    if (dayForCherkasy !== day) {
      logger.info("cherkasy_schedule_day_from_post", {
        postDay: dayForCherkasy,
        kyivToday: day,
      });
    }

    const allQueues = cherkasyParseAll(scheduleMsg);
    if (allQueues.size === 0) {
      return { regionId: "cherkasy", queuesUpdated: 0, queuesSkipped: 0 };
    }

    let updated = 0;
    let skipped = 0;
    for (const [queueId, intervals] of allQueues) {
      const result = await applyScheduleUpdate(
        db,
        messaging,
        "cherkasy",
        queueId,
        dayForCherkasy,
        intervals,
      );
      if (result.skipped) skipped++;
      else updated++;
    }

    if (fp) newFingerprints.cherkasy = fp;
    logger.info("cherkasy_done", { updated, skipped });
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
  day: number,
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
    const { scheduleDayYyyymmdd, queues } = await parser.parseFromPosts(
      posts,
      ocr,
    );
    if (queues.size === 0) {
      return { regionId, queuesUpdated: 0, queuesSkipped: 0 };
    }

    const dayForDtek = scheduleDayYyyymmdd ?? day;
    let updated = 0;
    let skipped = 0;

    for (const [queueId, intervals] of queues) {
      const result = await applyScheduleUpdate(
        db,
        messaging,
        regionId,
        queueId,
        dayForDtek,
        intervals,
      );
      if (result.skipped) skipped++;
      else updated++;
    }

    if (fp) newFingerprints[metaKey] = fp;
    logger.info(`${label}_done`, { updated, skipped });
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
  day: number,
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
    const { scheduleDayYyyymmdd, queues, usedPostId } =
      await parser.parseFromHtml(html, new Date(), ocr);
    if (queues.size === 0) {
      return { regionId: "lviv", queuesUpdated: 0, queuesSkipped: 0 };
    }

    if (usedPostId) {
      logger.info("lviv_accepted_post", { usedPostId });
    }

    const dayForLviv = scheduleDayYyyymmdd ?? day;
    let updated = 0;
    let skipped = 0;

    for (const [queueId, intervals] of queues) {
      const result = await applyScheduleUpdate(
        db,
        messaging,
        "lviv",
        queueId,
        dayForLviv,
        intervals,
      );
      if (result.skipped) skipped++;
      else updated++;
    }

    if (fp) newFingerprints.lviv = fp;
    logger.info("lviv_done", { updated, skipped });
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