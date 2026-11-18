import { extractCherkasyScheduleDayYyyymmdd } from "./cherkasyPostDate";
import { kyivTodayYyyymmdd, kyivTomorrowYyyymmdd } from "./kyivDate";
import { parseAllKharkivQueues } from "./parsers/kharkivTelegramParser";

export function extractKharkivScheduleDayYyyymmdd(
  text: string,
  now: Date = new Date(),
): number | null {
  return extractCherkasyScheduleDayYyyymmdd(text, now);
}

export function pickKharkivScheduleMessage(
  messages: string[],
  now: Date = new Date(),
): { text: string; dayYyyymmdd: number } | null {
  const candidates = messages.filter(
    (msg) => parseAllKharkivQueues(msg).size > 0,
  );
  if (candidates.length === 0) return null;

  const today = kyivTodayYyyymmdd(now);
  const tomorrow = kyivTomorrowYyyymmdd(now);
  const allowed = new Set([String(today), String(tomorrow)]);

  const newestFirst = [...candidates].reverse();
  for (const text of newestFirst) {
    const parsed = extractKharkivScheduleDayYyyymmdd(text, now);
    const dayForWindow = parsed ?? today;
    if (allowed.has(String(dayForWindow))) {
      return { text, dayYyyymmdd: parsed ?? today };
    }
  }

  const fallback = newestFirst[0]!;
  const d = extractKharkivScheduleDayYyyymmdd(fallback, now) ?? today;
  return { text: fallback, dayYyyymmdd: d };
}
