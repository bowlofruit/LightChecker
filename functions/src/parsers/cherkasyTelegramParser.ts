import {
  extractTelegramPosts,
  fetchTelegramChannelHtml,
} from "./telegramHtml";
import {
  extractDashTimeRanges,
  extractWordTimeRanges,
} from "./timeRangeUtils";
import { ScheduleParser } from "./types";

const CHERKASY_CHANNEL = "pat_cherkasyoblenergo";
const INDIVIDUAL_SECTION_HEADER_RE =
  /^(?:🔹\s*)?(?:Тимчасові\s+)?індивідуальні\s+графіки/iu;
const OBLAST_SECTION_HEADER_RE =
  /^(?:🔹\s*)?Години\s+відсутності.*по\s+області/iu;
const CHERKASY_QUEUE_LINE_RE = /^(\d+\.\d+)(?:\s+|[:\-–—]\s*)(.+)/;

export async function fetchCherkasyChannelHtml(): Promise<string> {
  return fetchTelegramChannelHtml(CHERKASY_CHANNEL);
}

export function extractCherkasyMessagesFromHtml(html: string): string[] {
  return extractTelegramPosts(html, CHERKASY_CHANNEL).map((p) => p.text);
}

export function filterCherkasyOblastLines(text: string): string[] {
  const kept: string[] = [];
  let inIndividualSection = false;

  for (const rawLine of text.split(/\n/)) {
    const line = rawLine.replace(/\u00a0/g, " ").trim();
    if (!line) continue;

    if (INDIVIDUAL_SECTION_HEADER_RE.test(line)) {
      inIndividualSection = true;
      continue;
    }
    if (OBLAST_SECTION_HEADER_RE.test(line)) {
      inIndividualSection = false;
      continue;
    }
    if (!inIndividualSection) {
      kept.push(line);
    }
  }

  return kept;
}

export function hasCherkasyQueueLine(text: string): boolean {
  return filterCherkasyOblastLines(text).some((line) =>
    /^\d+\.\d+(?:\s+|[:\-–—]\s*).*\d{1,2}:\d{2}/.test(line),
  );
}

export class CherkasyTelegramParser implements ScheduleParser {
  constructor(private readonly targetQueueId?: string) {}

  parse(data: string | Buffer): [number, number][] {
    const text = typeof data === "string" ? data : data.toString("utf-8");
    const lines = filterCherkasyOblastLines(text);
    const pairs: [number, number][] = [];

    let foundQueueLines = false;
    for (const line of lines) {
      const lineMatch = line.match(CHERKASY_QUEUE_LINE_RE);
      if (!lineMatch) continue;
      foundQueueLines = true;
      if (this.targetQueueId && lineMatch[1] !== this.targetQueueId) continue;
      pairs.push(...extractDashTimeRanges(lineMatch[2]!));
    }

    if (foundQueueLines) return pairs;
    return extractWordTimeRanges(lines.join("\n"));
  }
}

export function parseAllQueues(
  text: string,
): Map<string, [number, number][]> {
  const result = new Map<string, [number, number][]>();
  for (const line of filterCherkasyOblastLines(text)) {
    const lineMatch = line.match(CHERKASY_QUEUE_LINE_RE);
    if (!lineMatch) continue;
    const queueId = lineMatch[1]!;
    const list = result.get(queueId) ?? [];
    list.push(...extractDashTimeRanges(lineMatch[2]!));
    result.set(queueId, list);
  }
  return result;
}
