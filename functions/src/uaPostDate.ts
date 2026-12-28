import {
  kyivTodayYyyymmdd,
  kyivTomorrowYyyymmdd,
  yyyymmddFromGraphicDayMonth,
} from "./kyivDate";

const MONTH_GENITIVE: Record<string, number> = {
  січня: 1,
  лютого: 2,
  березня: 3,
  квітня: 4,
  травня: 5,
  червня: 6,
  липня: 7,
  серпня: 8,
  вересня: 9,
  жовтня: 10,
  листопада: 11,
  грудня: 12,
};

export function extractUaDayMonthYyyymmdd(
  text: string,
  now: Date = new Date(),
): number | null {
  const norm = text.replace(/\u00a0/g, " ");
  const re =
    /(\d{1,2})\s+(січня|лютого|березня|квітня|травня|червня|липня|серпня|вересня|жовтня|листопада|грудня)(?:\s+р(?:оку)?)?(?:\s+(\d{4}))?/gi;
  const m = re.exec(norm);
  if (!m) return null;
  const day = parseInt(m[1]!, 10);
  const month = MONTH_GENITIVE[m[2]!.toLowerCase()];
  if (month == null || day < 1 || day > 31) return null;
  if (m[3]) {
    const y = parseInt(m[3], 10);
    return y * 10000 + month * 100 + day;
  }
  return yyyymmddFromGraphicDayMonth(day, month, now);
}

export type PickedSchedulePost = {
  text: string;
  dayYyyymmdd: number;
};

export function pickSchedulePostsByDay(
  messages: string[],
  isCandidate: (msg: string) => boolean,
  now: Date = new Date(),
): PickedSchedulePost[] {
  const candidates = messages.filter(isCandidate);
  if (candidates.length === 0) return [];

  const today = kyivTodayYyyymmdd(now);
  const tomorrow = kyivTomorrowYyyymmdd(now);
  const allowed = new Set<number>([today, tomorrow]);
  const byDay = new Map<number, PickedSchedulePost>();

  for (const text of [...candidates].reverse()) {
    const dayYyyymmdd = extractUaDayMonthYyyymmdd(text, now) ?? today;
    if (!allowed.has(dayYyyymmdd) || byDay.has(dayYyyymmdd)) continue;
    byDay.set(dayYyyymmdd, { text, dayYyyymmdd });
    if (byDay.size === allowed.size) break;
  }

  return [...byDay.values()].sort((a, b) => a.dayYyyymmdd - b.dayYyyymmdd);
}

export function pickLatestSchedulePost(
  messages: string[],
  isCandidate: (msg: string) => boolean,
  now: Date = new Date(),
): PickedSchedulePost | null {
  const candidates = messages.filter(isCandidate);
  if (candidates.length === 0) return null;

  const today = kyivTodayYyyymmdd(now);
  const tomorrow = kyivTomorrowYyyymmdd(now);
  const allowed = new Set([String(today), String(tomorrow)]);
  const newestFirst = [...candidates].reverse();

  for (const text of newestFirst) {
    const parsed = extractUaDayMonthYyyymmdd(text, now);
    if (allowed.has(String(parsed ?? today))) {
      return { text, dayYyyymmdd: parsed ?? today };
    }
  }

  const fallback = newestFirst[0]!;
  return {
    text: fallback,
    dayYyyymmdd: extractUaDayMonthYyyymmdd(fallback, now) ?? today,
  };
}
