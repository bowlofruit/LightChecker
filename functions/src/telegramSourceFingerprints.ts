import { hasCherkasyQueueLine } from "./parsers/cherkasyTelegramParser";
import { parseAllKharkivQueues } from "./parsers/kharkivTelegramParser";
import { extractTelegramPosts, shortSha256 } from "./parsers/telegramHtml";

const CHERKASY_CHANNEL = "pat_cherkasyoblenergo";
const KHARKIV_CHANNEL = "kharkivenergy";

const FINGERPRINT_TAIL_POSTS = 4;

function latestMatchingPostFingerprint(
  html: string,
  channel: string,
  predicate: (text: string) => boolean,
): string | null {
  const posts = extractTelegramPosts(html, channel);
  const matched = posts.filter((post) => predicate(post.text));
  if (matched.length === 0) return null;
  const tail = matched.slice(-FINGERPRINT_TAIL_POSTS);
  const parts = tail.map((post) => {
    const content =
      post.imageUrls.length > 0
        ? `${post.text}|${post.imageUrls.join(",")}`
        : post.text;
    return `${post.postId}:${shortSha256(content)}`;
  });
  return `${channel}|${parts.join("|")}`;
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
