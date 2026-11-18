import { ScheduleParser } from "./types";

const QUEUE_LINE_RE = /^([1-6]\.[12])(?:\s+|[:\-–—]\s*)(.*)$/;

export async function fetchKharkivChannelHtml(): Promise<string> {
  const res = await fetch("https://t.me/s/kharkiv_oblenergo", {
    headers: { "User-Agent": "LightChecker-Functions/1.0" },
    signal: AbortSignal.timeout(15000),
  });
  return res.text();
}

export function extractKharkivMessagesFromHtml(html: string): string[] {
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
      .replace(/&#0?39;/g, "'")
      .trim();
    messages.push(text);
  }
  return messages;
}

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

export function parseAllKharkivQueues(
  text: string,
): Map<string, [number, number][]> {
  const result = new Map<string, [number, number][]>();
  for (const rawLine of text.split(/\n/)) {
    const line = rawLine.replace(/\u00a0/g, " ").trim();
    if (!line) continue;
    const match = line.match(QUEUE_LINE_RE);
    if (!match) continue;
    const queueId = match[1];
    const intervals = extractTimeRanges(match[2]);
    const list = result.get(queueId) ?? [];
    list.push(...intervals);
    result.set(queueId, list);
  }
  return result;
}

/**
 * Parser for АТ "Харківобленерго" Telegram channel (t.me/kharkiv_oblenergo).
 */
export class KharkivTelegramParser implements ScheduleParser {
  constructor(private readonly targetQueueId?: string) {}

  parse(data: string | Buffer): [number, number][] {
    const text = typeof data === "string" ? data : data.toString("utf-8");
    const queues = parseAllKharkivQueues(text);
    if (this.targetQueueId) {
      return queues.get(this.targetQueueId) ?? [];
    }
    const all: [number, number][] = [];
    for (const intervals of queues.values()) {
      all.push(...intervals);
    }
    return all;
  }
}
