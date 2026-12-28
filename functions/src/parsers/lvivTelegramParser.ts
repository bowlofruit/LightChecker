import { kyivTodayYyyymmdd, kyivTomorrowYyyymmdd } from "../kyivDate";
import { extractLvivScheduleDayYyyymmdd } from "../lvivGraphicDate";
import { collectLvivScheduleCandidates } from "../lvivTelegramCandidates";
import { fetchImage } from "./imageFetch";
import { ocrImage, type OcrRecognizeFn } from "./ocrImage";
import { ScheduleParser } from "./types";

export type LvivScheduleParseResult = {
  scheduleDayYyyymmdd: number | null;
  queues: Map<string, [number, number][]>;
  usedPostId?: string;
};

export { extractLvivScheduleDayYyyymmdd } from "../lvivGraphicDate";
export {
  collectLvivScheduleCandidates,
  lvivCandidatesFingerprint,
  LVIV_MAX_SCHEDULE_CANDIDATES,
} from "../lvivTelegramCandidates";
export type { LvivScheduleCandidate } from "../lvivTelegramCandidates";

export class LvivTelegramParser implements ScheduleParser {
  parse(_data: string | Buffer): [number, number][] {
    return [];
  }

  async parseChannelAsync(
    ocrFn: OcrRecognizeFn = ocrImage,
  ): Promise<LvivScheduleParseResult> {
    const html = await fetchLvivChannelHtml();
    return this.parseFromHtml(html, new Date(), ocrFn);
  }

  async parseFromHtml(
    html: string,
    now: Date = new Date(),
    ocrFn: OcrRecognizeFn = ocrImage,
  ): Promise<LvivScheduleParseResult> {
    const days = await this.parseDaysFromHtml(html, now, ocrFn);
    if (days.length === 0) {
      return { scheduleDayYyyymmdd: null, queues: new Map() };
    }
    return days[days.length - 1]!;
  }

  /**
   * Parse latest schedule image per day in [today, tomorrow] (Europe/Kyiv),
   * capped to LVIV_MAX_SCHEDULE_CANDIDATES and stopping once older than today.
   */
  async parseDaysFromHtml(
    html: string,
    now: Date = new Date(),
    ocrFn: OcrRecognizeFn = ocrImage,
  ): Promise<LvivScheduleParseResult[]> {
    const todayN = kyivTodayYyyymmdd(now);
    const tomorrowN = kyivTomorrowYyyymmdd(now);
    const allowed = new Set<number>([todayN, tomorrowN]);

    const candidates = collectLvivScheduleCandidates(html);
    if (candidates.length === 0) return [];

    const byDay = new Map<number, LvivScheduleParseResult>();
    for (const { postId, imageUrl } of candidates) {
      try {
        const raw = await fetchImage(imageUrl);
        const text = await ocrFn(raw);
        const scheduleDayYyyymmdd = extractLvivScheduleDayYyyymmdd(text, now);
        if (scheduleDayYyyymmdd == null) continue;
        if (scheduleDayYyyymmdd < todayN) break;
        if (!allowed.has(scheduleDayYyyymmdd)) continue;
        if (byDay.has(scheduleDayYyyymmdd)) continue;

        const queues = parseLvivScheduleText(text);
        if (queues.size === 0) continue;

        byDay.set(scheduleDayYyyymmdd, {
          scheduleDayYyyymmdd,
          queues,
          usedPostId: postId,
        });
        if (byDay.size === allowed.size) break;
      } catch {
        continue;
      }
    }

    return [...byDay.values()].sort(
      (a, b) => (a.scheduleDayYyyymmdd ?? 0) - (b.scheduleDayYyyymmdd ?? 0),
    );
  }
}

export async function fetchLvivChannelHtml(): Promise<string> {
  const res = await fetch("https://t.me/s/lvivoblenergo", {
    headers: { "User-Agent": "LightChecker-Functions/1.0" },
    signal: AbortSignal.timeout(15000),
  });
  return res.text();
}

export function parseLvivScheduleText(
  text: string,
): Map<string, [number, number][]> {
  const result = new Map<string, [number, number][]>();
  const lines = text
    .split(/\n/)
    .map((l) => l.trim())
    .filter(Boolean);

  let currentQueues: string[] = [];

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];

    const queueIds = extractQueueIds(line);
    if (queueIds.length > 0) {
      currentQueues = queueIds;
      for (const q of queueIds) {
        if (!result.has(q)) result.set(q, []);
      }
      continue;
    }

    const timeRanges = extractTimeRanges(line);
    if (timeRanges.length === 0) continue;

    if (currentQueues.length > 0) {
      if (currentQueues.length >= 2 && timeRanges.length >= 2) {
        assignByPosition(line, currentQueues, result);
      } else if (timeRanges.length === 1 && currentQueues.length >= 2) {
        assignByPosition(line, currentQueues, result);
      } else {
        const q = currentQueues[0];
        result.get(q)?.push(...timeRanges);
      }
    }
  }

  return result;
}

function extractQueueIds(line: string): string[] {
  if (/\d{1,2}:\d{2}/.test(line)) return [];
  if (/електроенерг/i.test(line)) return [];

  const normalized = line
    .replace(/а(?=[.,\s]*\d)/g, "4")
    .replace(/б(?=[.,\s]*\d)/g, "6");

  const re = /(\d+)[.,\s]+(\d+)/g;
  const ids: string[] = [];
  let m: RegExpExecArray | null;
  while ((m = re.exec(normalized)) !== null) {
    const major = parseInt(m[1], 10);
    const minor = parseInt(m[2], 10);
    if (major >= 1 && major <= 6 && minor >= 1 && minor <= 2) {
      ids.push(`${major}.${minor}`);
    }
  }
  return ids;
}

function extractTimeRanges(text: string): [number, number][] {
  const results: [number, number][] = [];
  const normalized = text
    .replace(/\bno\b/gi, "до")
    .replace(/\bpo\b/gi, "до")
    .replace(/\b3\s+(\d)/g, "з $1");

  const re =
    /з\s*(\d{1,2})[:.:](\d{2})\s*(?:по|до)\s*(\d{1,2})[:.:](\d{2})/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(normalized)) !== null) {
    const startMin = parseInt(m[1], 10) * 60 + parseInt(m[2], 10);
    const endMin = parseInt(m[3], 10) * 60 + parseInt(m[4], 10);
    if (startMin < endMin && endMin <= 1440) {
      results.push([startMin, endMin]);
    }
  }
  return results;
}

function assignByPosition(
  timeLine: string,
  queueIds: string[],
  result: Map<string, [number, number][]>,
): void {
  if (queueIds.length === 0) return;
  const normalized = timeLine
    .replace(/\bno\b/gi, "до")
    .replace(/\bpo\b/gi, "до")
    .replace(/\b3\s+(\d)/g, "з $1");

  const segmentWidth = normalized.length / queueIds.length;
  const re =
    /з\s*(\d{1,2})[:.:](\d{2})\s*(?:по|до)\s*(\d{1,2})[:.:](\d{2})/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(normalized)) !== null) {
    const startMin = parseInt(m[1], 10) * 60 + parseInt(m[2], 10);
    const endMin = parseInt(m[3], 10) * 60 + parseInt(m[4], 10);
    if (startMin >= endMin || endMin > 1440) continue;

    const matchCenter = m.index + m[0].length / 2;
    const segmentIdx = Math.min(
      Math.floor(matchCenter / segmentWidth),
      queueIds.length - 1,
    );
    const queueId = queueIds[segmentIdx];
    result.get(queueId)?.push([startMin, endMin]);
  }
}
