import { filterCherkasyOblastLines } from "./parsers/cherkasyTelegramParser";
import { parseAllKharkivQueues } from "./parsers/kharkivTelegramParser";

const CHERKASY_CHANNEL = "pat_cherkasyoblenergo";
const KHARKIV_CHANNEL = "kharkiv_oblenergo";

function stripTgMessageText(htmlFragment: string): string {
  return htmlFragment
    .replace(/<br\s*\/?>/gi, "\n")
    .replace(/<[^>]+>/g, "")
    .replace(/&amp;/g, "&")
    .trim();
}

export function kharkivSchedulePostFingerprint(html: string): string | null {
  const blocks = html.split("tgme_widget_message_wrap");
  let last: string | null = null;
  for (const block of blocks) {
    const pm = block.match(
      new RegExp(`data-post="${KHARKIV_CHANNEL}/(\\d+)"`),
    );
    if (!pm) continue;
    const textMatch = block.match(
      /tgme_widget_message_text[^>]*>([\s\S]*?)<\/div>/,
    );
    const text = textMatch ? stripTgMessageText(textMatch[1]) : "";
    if (parseAllKharkivQueues(text).size > 0) {
      last = `${KHARKIV_CHANNEL}/${pm[1]}`;
    }
  }
  return last;
}

export function cherkasySchedulePostFingerprint(html: string): string | null {
  const blocks = html.split("tgme_widget_message_wrap");
  let last: string | null = null;
  for (const block of blocks) {
    const pm = block.match(
      new RegExp(`data-post="${CHERKASY_CHANNEL}/(\\d+)"`),
    );
    if (!pm) continue;
    const textMatch = block.match(
      /tgme_widget_message_text[^>]*>([\s\S]*?)<\/div>/,
    );
    const text = textMatch ? stripTgMessageText(textMatch[1]) : "";
    const hasOblastQueues = filterCherkasyOblastLines(text).some((line) =>
      /^\d+\.\d+\s+\d{1,2}:\d{2}/.test(line),
    );
    if (hasOblastQueues) {
      last = `${CHERKASY_CHANNEL}/${pm[1]}`;
    }
  }
  return last;
}
