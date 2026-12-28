import { hasCherkasyQueueLine } from "./parsers/cherkasyTelegramParser";
import {
  extractUaDayMonthYyyymmdd,
  pickLatestSchedulePost,
  pickSchedulePostsByDay,
  type PickedSchedulePost,
} from "./uaPostDate";

export function extractCherkasyScheduleDayYyyymmdd(
  text: string,
  now: Date = new Date(),
): number | null {
  return extractUaDayMonthYyyymmdd(text, now);
}

export function pickCherkasyScheduleMessages(
  messages: string[],
  now: Date = new Date(),
): PickedSchedulePost[] {
  return pickSchedulePostsByDay(messages, hasCherkasyQueueLine, now);
}

export function pickCherkasyScheduleMessage(
  messages: string[],
  now: Date = new Date(),
): PickedSchedulePost | null {
  return pickLatestSchedulePost(messages, hasCherkasyQueueLine, now);
}
