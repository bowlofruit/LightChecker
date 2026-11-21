import {
  extractTelegramPosts,
  fetchTelegramChannelHtml,
} from "./telegramHtml";
import {
  extractDashTimeRanges,
  extractWordTimeRanges,
} from "./timeRangeUtils";
import { ScheduleParser } from "./types";

const KHARKIV_CHANNEL = "kharkivenergy";
const KHARKIV_LINE_RE =
  /^([1-6]\.[12](?:\s*(?:,|;|та|і)\s*[1-6]\.[12])*)(?:\s*(?:черга|черги|підчерга|підчерги))?(?:\s+|[:\-–—]\s*)(.*)$/iu;
const NO_OUTAGES_RE =
  /не\s+застосовується|вимкнень\s+не\s+буде|відключень\s+не\s+буде|не\s+вимикатимуть/iu;

export async function fetchKharkivChannelHtml(): Promise<string> {
  return fetchTelegramChannelHtml(KHARKIV_CHANNEL);
}

export function extractKharkivMessagesFromHtml(html: string): string[] {
  return extractTelegramPosts(html, KHARKIV_CHANNEL).map((p) => p.text);
}

export function parseAllKharkivQueues(
  text: string,
): Map<string, [number, number][]> {
  const result = new Map<string, [number, number][]>();
  for (const rawLine of text.split(/\n|;;/)) {
    const line = rawLine.replace(/\u00a0/g, " ").trim();
    if (!line) continue;
    const match = line.match(KHARKIV_LINE_RE);
    if (!match) continue;

    const rest = match[2]!;
    const intervals = [
      ...extractDashTimeRanges(rest),
      ...extractWordTimeRanges(rest),
    ];
    if (intervals.length === 0 && !NO_OUTAGES_RE.test(rest)) {
      continue;
    }

    const queueIds = match[1]!.match(/[1-6]\.[12]/g) ?? [];
    for (const queueId of queueIds) {
      const list = result.get(queueId) ?? [];
      list.push(...intervals);
      result.set(queueId, list);
    }
  }
  return result;
}

/**
 * Parser for АТ "Харківобленерго" Telegram channel (t.me/kharkivenergy).
 */
export class KharkivTelegramParser implements ScheduleParser {
  constructor(private readonly targetQueueId?: string) {}

  parse(data: string | Buffer): [number, number][] {
    const text = typeof data === "string" ? data : data.toString("utf-8");
    const queues = parseAllKharkivQueues(text);
    if (this.targetQueueId) {
      return queues.get(this.targetQueueId) ?? [];
    }
    return [...queues.values()].flat();
  }
}
