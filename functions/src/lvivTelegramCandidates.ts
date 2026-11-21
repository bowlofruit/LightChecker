import { extractTelegramPosts, shortSha256 } from "./parsers/telegramHtml";

const LVIV_CHANNEL = "lvivoblenergo";

/** Скільки останніх постів-кандидатів переглядаємо (від новішого до старішого). */
export const LVIV_MAX_SCHEDULE_CANDIDATES = 5;

export type LvivScheduleCandidate = {
  postId: string;
  imageUrl: string;
};

/**
 * Пости з коротким текстом і картинкою графіка.
 * Повертаємо від **новішого** до старішого.
 */
export function collectLvivScheduleCandidates(
  html: string,
  maxPosts = LVIV_MAX_SCHEDULE_CANDIDATES,
): LvivScheduleCandidate[] {
  const posts = extractTelegramPosts(html, LVIV_CHANNEL);
  const chronological: LvivScheduleCandidate[] = [];

  for (const post of posts) {
    if (post.text.length > 10) continue;
    const validImages = post.imageUrls.filter((u) => !u.includes("user_photo"));
    const lastImg = validImages[validImages.length - 1];
    if (!lastImg) continue;
    chronological.push({ postId: post.postId, imageUrl: lastImg });
  }

  const newestFirst = chronological.reverse();
  const seen = new Set<string>();
  const unique: LvivScheduleCandidate[] = [];
  for (const c of newestFirst) {
    if (seen.has(c.postId)) continue;
    seen.add(c.postId);
    unique.push(c);
    if (unique.length >= maxPosts) break;
  }
  return unique;
}

/** Digest верхніх кандидатів для populate_meta (враховує підміну картинки при редагуванні). */
export function lvivCandidatesFingerprint(
  html: string,
  maxPosts = LVIV_MAX_SCHEDULE_CANDIDATES,
): string | null {
  const candidates = collectLvivScheduleCandidates(html, maxPosts);
  if (candidates.length === 0) return null;
  const parts = candidates.map(
    (c) => `${c.postId}:${shortSha256(c.imageUrl, 8)}`,
  );
  return `${LVIV_CHANNEL}|${parts.join("|")}`;
}
