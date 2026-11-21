import { createHash } from "node:crypto";

export interface TelegramChannelPost {
  postId: string;
  text: string;
  imageUrls: string[];
}

export async function fetchTelegramChannelHtml(channel: string): Promise<string> {
  const res = await fetch(`https://t.me/s/${channel}`, {
    headers: { "User-Agent": "LightChecker-Functions/1.0" },
    signal: AbortSignal.timeout(15000),
  });
  return res.text();
}

export function decodeTelegramHtmlText(
  htmlFragment: string,
  newlineReplacement = "\n",
): string {
  return htmlFragment
    .replace(/<br\s*\/?>/gi, newlineReplacement)
    .replace(/<[^>]+>/g, "")
    .replace(/&nbsp;/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#0?39;/g, "'")
    .replace(/\u00a0/g, " ")
    .trim();
}

export function extractTelegramPosts(
  html: string,
  channel: string,
  newlineReplacement = "\n",
): TelegramChannelPost[] {
  const posts: TelegramChannelPost[] = [];
  const postRe = new RegExp(`data-post="${channel}/(\\d+)"`);
  const blocks = html.split("tgme_widget_message_wrap");

  for (const block of blocks) {
    const postMatch = block.match(postRe);
    if (!postMatch) continue;

    const textMatch = block.match(
      /tgme_widget_message_text[^>]*>([\s\S]*?)<\/div>/,
    );
    const text = textMatch
      ? decodeTelegramHtmlText(textMatch[1]!, newlineReplacement)
      : "";

    const imageUrls: string[] = [];
    const imgRe = /https:\/\/cdn[^"'\s)]+\.(?:jpg|jpeg|png|webp)/gi;
    let im: RegExpExecArray | null;
    while ((im = imgRe.exec(block)) !== null) {
      if (!im[0].includes("emoji")) {
        imageUrls.push(im[0]);
      }
    }

    posts.push({ postId: postMatch[1]!, text, imageUrls });
  }

  return posts;
}

export function shortSha256(value: string, length = 12): string {
  return createHash("sha256").update(value).digest("hex").slice(0, length);
}
