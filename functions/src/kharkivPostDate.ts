import { parseAllKharkivQueues } from "./parsers/kharkivTelegramParser";
import {
  extractUaDayMonthYyyymmdd,
  pickLatestSchedulePost,
} from "./uaPostDate";

export function extractKharkivScheduleDayYyyymmdd(
  text: string,
  now: Date = new Date(),
): number | null {
  return extractUaDayMonthYyyymmdd(text, now);
}

export function pickKharkivScheduleMessage(
  messages: string[],
  now: Date = new Date(),
): { text: string; dayYyyymmdd: number } | null {
  return pickLatestSchedulePost(
    messages,
    (msg) => parseAllKharkivQueues(msg).size > 0,
    now,
  );
}
