import { ScheduleParser } from "./types";

const INDIVIDUAL_SECTION_HEADER_RE =
  /^(?:🔹\s*)?(?:Тимчасові\s+)?індивідуальні\s+графіки/iu;
const OBLAST_SECTION_HEADER_RE =
  /^(?:🔹\s*)?Години\s+відсутності.*по\s+області/iu;

export async function fetchCherkasyChannelHtml(): Promise<string> {
  const res = await fetch("https://t.me/s/pat_cherkasyoblenergo", {
    headers: { "User-Agent": "LightChecker-Functions/1.0" },
    signal: AbortSignal.timeout(15000),
  });
  return res.text();
}

export function extractCherkasyMessagesFromHtml(html: string): string[] {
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
  return messages;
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

export class CherkasyTelegramParser implements ScheduleParser {
  constructor(private readonly targetQueueId?: string) {}

  parse(data: string | Buffer): [number, number][] {
    const text = typeof data === "string" ? data : data.toString("utf-8");
    const lines = filterCherkasyOblastLines(text);
    const pairs: [number, number][] = [];

    let foundQueueLines = false;
    for (const line of lines) {
      const lineMatch = line.match(/^(\d+\.\d+)\s+(.+)/);
      if (!lineMatch) continue;
      foundQueueLines = true;
      const queueId = lineMatch[1];
      if (this.targetQueueId && queueId !== this.targetQueueId) continue;
      pairs.push(...extractTimeRanges(lineMatch[2]));
    }

    if (foundQueueLines) return pairs;

    const oblastText = lines.join("\n");
    const gopRe = /з\s+(\d{1,2}):(\d{2})\s+до\s+(\d{1,2}):(\d{2})/g;
    let gopMatch: RegExpExecArray | null;
    while ((gopMatch = gopRe.exec(oblastText)) !== null) {
      const startMin = parseInt(gopMatch[1], 10) * 60 + parseInt(gopMatch[2], 10);
      const endMin = parseInt(gopMatch[3], 10) * 60 + parseInt(gopMatch[4], 10);
      if (startMin <= endMin && endMin <= 1440) {
        pairs.push([startMin, endMin]);
      }
    }

    return pairs;
  }
}

/** Extract all "HH:MM - HH:MM" ranges from a string fragment. */
function extractTimeRanges(fragment: string): [number, number][] {
  const re = /(\d{1,2}):(\d{2})\s*[-–—]\s*(\d{1,2}):(\d{2})/g;
  const results: [number, number][] = [];
  let m: RegExpExecArray | null;
  while ((m = re.exec(fragment)) !== null) {
    const startMin = parseInt(m[1], 10) * 60 + parseInt(m[2], 10);
    const endMin = parseInt(m[3], 10) * 60 + parseInt(m[4], 10);
    if (startMin <= endMin && endMin <= 1440) {
      results.push([startMin, endMin]);
    }
  }
  return results;
}

export function parseAllQueues(
  text: string,
): Map<string, [number, number][]> {
  const result = new Map<string, [number, number][]>();
  for (const line of filterCherkasyOblastLines(text)) {
    const lineMatch = line.match(/^(\d+\.\d+)\s+(.+)/);
    if (!lineMatch) continue;
    const queueId = lineMatch[1];
    const intervals = extractTimeRanges(lineMatch[2]);
    const list = result.get(queueId) ?? [];
    list.push(...intervals);
    result.set(queueId, list);
  }

  return result;
}