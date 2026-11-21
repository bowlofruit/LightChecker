import { hasCherkasyQueueLine } from "./parsers/cherkasyTelegramParser";
import {
  extractUaDayMonthYyyymmdd,
  pickLatestSchedulePost,
} from "./uaPostDate";

export function extractCherkasyScheduleDayYyyymmdd(
  text: string,
  now: Date = new Date(),
): number | null {
  return extractUaDayMonthYyyymmdd(text, now);
}

export function pickCherkasyScheduleMessage(
  messages: string[],
  now: Date = new Date(),
): { text: string; dayYyyymmdd: number } | null {
  return pickLatestSchedulePost(messages, hasCherkasyQueueLine, now);
}
