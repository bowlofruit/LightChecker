import { parseAllKharkivQueues } from "./parsers/kharkivTelegramParser";
import {
  extractUaDayMonthYyyymmdd,
  pickLatestSchedulePost,
  pickSchedulePostsByDay,
  type PickedSchedulePost,
} from "./uaPostDate";

export function extractKharkivScheduleDayYyyymmdd(
  text: string,
  now: Date = new Date(),
): number | null {
  return extractUaDayMonthYyyymmdd(text, now);
}

export function pickKharkivScheduleMessages(
  messages: string[],
  now: Date = new Date(),
): PickedSchedulePost[] {
  return pickSchedulePostsByDay(
    messages,
    (msg) => parseAllKharkivQueues(msg).size > 0,
    now,
  );
}

export function pickKharkivScheduleMessage(
  messages: string[],
  now: Date = new Date(),
): PickedSchedulePost | null {
  return pickLatestSchedulePost(
    messages,
    (msg) => parseAllKharkivQueues(msg).size > 0,
    now,
  );
}
