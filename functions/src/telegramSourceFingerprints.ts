import { hasCherkasyQueueLine } from "./parsers/cherkasyTelegramParser";
import { parseAllKharkivQueues } from "./parsers/kharkivTelegramParser";
import { extractTelegramPosts, shortSha256 } from "./parsers/telegramHtml";

const CHERKASY_CHANNEL = "pat_cherkasyoblenergo";
const KHARKIV_CHANNEL = "kharkivenergy";

function latestMatchingPostFingerprint(
  html: string,
  channel: string,
  predicate: (text: string) => boolean,
): string | null {
  const posts = extractTelegramPosts(html, channel);
  let last: string | null = null;
  for (const post of posts) {
    if (predicate(post.text)) {
      last = `${channel}/${post.postId}#${shortSha256(post.text)}`;
    }
  }
  return last;
}

export function kharkivSchedulePostFingerprint(html: string): string | null {
  return latestMatchingPostFingerprint(
    html,
    KHARKIV_CHANNEL,
    (text) => parseAllKharkivQueues(text).size > 0,
  );
}

export function cherkasySchedulePostFingerprint(html: string): string | null {
  return latestMatchingPostFingerprint(
    html,
    CHERKASY_CHANNEL,
    hasCherkasyQueueLine,
  );
}
