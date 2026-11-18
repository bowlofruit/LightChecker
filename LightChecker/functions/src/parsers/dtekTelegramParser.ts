import { extractDtekScheduleDayYyyymmdd } from "../dtekPostDate";
import { fetchImage } from "./imageFetch";
import { ocrImage, type OcrRecognizeFn } from "./ocrImage";
import { ScheduleParser } from "./types";

export type DtekScheduleParseResult = {
  scheduleDayYyyymmdd: number | null;
  queues: Map<string, [number, number][]>;
};

export { extractDtekScheduleDayYyyymmdd, sliceDtekTextForRegion } from "../dtekPostDate";

const REGION_KEYWORDS: Record<string, string> = {
  "Київщин": "kyiv",
  "Одещин": "odesa",
  "Дніпропетровщин": "dnipro",
};

export interface ChannelPost {
  postId: string;
  text: string;
  imageUrls: string[];
}

const DTEK_CHANNEL = "dtek_ua";

export function fingerprintDtekForRegion(
  posts: ChannelPost[],
  targetRegionId: string,
): string | null {
  const targetPosts = posts.filter((p) => {
    if (!/графік|відключен/i.test(p.text)) return false;
    const regionId = detectRegionFromText(p.text);
    return regionId === targetRegionId;
  });
  if (targetPosts.length === 0) return null;
  const latest = targetPosts[targetPosts.length - 1];
  return `${DTEK_CHANNEL}/${latest.postId}`;
}

export class DtekTelegramParser implements ScheduleParser {
  constructor(private readonly targetRegionId: string) {}

  parse(_data: string | Buffer): [number, number][] {
    return [];
  }

  async parseChannelAsync(
    ocrFn: OcrRecognizeFn = ocrImage,
  ): Promise<DtekScheduleParseResult> {
    const html = await fetchDtekChannelHtml();
    const posts = parseDtekChannelPosts(html);
    return this.parseFromPosts(posts, ocrFn);
  }

  /** Reuse already-fetched channel HTML (e.g. one fetch for Kyiv/Odesa/Dnipro). */
  async parseFromPosts(
    posts: ChannelPost[],
    ocrFn: OcrRecognizeFn = ocrImage,
  ): Promise<DtekScheduleParseResult> {
    const result = new Map<string, [number, number][]>();

    const targetPosts = posts.filter((p) => {
      if (!/графік|відключен/i.test(p.text)) return false;
      const regionId = detectRegionFromText(p.text);
      return regionId === this.targetRegionId;
    });

    if (targetPosts.length === 0) {
      return { scheduleDayYyyymmdd: null, queues: result };
    }

    const latest = targetPosts[targetPosts.length - 1];
    const scheduleDayYyyymmdd = extractDtekScheduleDayYyyymmdd(
      latest.text,
      this.targetRegionId,
    );

    const scheduleImages = latest.imageUrls.filter(
      (url) => !url.includes("user_photo"),
    );
    const imagesToOcr =
      scheduleImages.length > 2 ? scheduleImages.slice(1) : scheduleImages;

    const imageResults = await Promise.allSettled(
      imagesToOcr.map(async (url) => {
        const raw = await fetchImage(url);
        if (raw.length < 15000) return null;
        const text = await ocrFn(raw);
        return parseDtekScheduleText(text);
      }),
    );

    for (const r of imageResults) {
      if (r.status !== "fulfilled" || !r.value) continue;
      for (const [queueId, intervals] of r.value) {
        const list = result.get(queueId) ?? [];
        list.push(...intervals);
        result.set(queueId, list);
      }
    }

    return { scheduleDayYyyymmdd, queues: result };
  }
}

/** Fetch t.me/s/dtek_ua public preview page. */
export async function fetchDtekChannelHtml(): Promise<string> {
  const res = await fetch("https://t.me/s/dtek_ua", {
    headers: { "User-Agent": "LightChecker-Functions/1.0" },
    signal: AbortSignal.timeout(15000),
  });
  return res.text();
}

/** Parse channel HTML into structured posts. */
export function parseDtekChannelPosts(html: string): ChannelPost[] {
  const posts: ChannelPost[] = [];
  const blocks = html.split("tgme_widget_message_wrap");

  for (const block of blocks) {
    const postMatch = block.match(/data-post="dtek_ua\/(\d+)"/);
    if (!postMatch) continue;

    const textMatch = block.match(
      /tgme_widget_message_text[^>]*>([\s\S]*?)<\/div>/,
    );
    const text = textMatch
      ? textMatch[1]
          .replace(/<br\s*\/?>/gi, " ")
          .replace(/<[^>]+>/g, "")
          .trim()
      : "";

    const imageUrls: string[] = [];
    const imgRe = /https:\/\/cdn[^"'\s)]+\.(?:jpg|jpeg|png|webp)/gi;
    let im: RegExpExecArray | null;
    while ((im = imgRe.exec(block)) !== null) {
      if (!im[0].includes("emoji")) {
        imageUrls.push(im[0]);
      }
    }

    posts.push({ postId: postMatch[1], text, imageUrls });
  }

  return posts;
}

/** Detect region from post text (not OCR). */
function detectRegionFromText(text: string): string | null {
  for (const [keyword, regionId] of Object.entries(REGION_KEYWORDS)) {
    if (text.includes(keyword)) return regionId;
  }
  return null;
}

function parseDtekScheduleText(
  text: string,
): Map<string, [number, number][]> {
  const result = new Map<string, [number, number][]>();
  const lines = text
    .split(/\n/)
    .map((l) => l.trim())
    .filter(Boolean);

  for (let i = 0; i < lines.length; i++) {
    const queueIds = extractQueueIds(lines[i]);
    if (queueIds.length === 0) continue;

    const timeLine = findTimeLine(lines, i + 1, 3);
    if (!timeLine) continue;

    assignByPosition(timeLine, queueIds, result);
  }

  return result;
}

function extractQueueIds(line: string): string[] {
  const re = /(\d)[.,\s]*(\d)\s*Черг/gi;
  const ids: string[] = [];
  let m: RegExpExecArray | null;
  while ((m = re.exec(line)) !== null) {
    let minor = m[2];
    if (parseInt(minor, 10) > 2) minor = "1";
    ids.push(`${m[1]}.${minor}`);
  }
  return ids;
}

function findTimeLine(
  lines: string[],
  startIdx: number,
  maxLookahead: number,
): string | null {
  for (
    let i = startIdx;
    i < Math.min(lines.length, startIdx + maxLookahead);
    i++
  ) {
    if (/\d{1,2}[:.]\d{2}/.test(lines[i]) || /3\d{4,5}/.test(lines[i])) return lines[i];
  }
  return null;
}

function assignByPosition(
  timeLine: string,
  queueIds: string[],
  result: Map<string, [number, number][]>,
): void {
  if (queueIds.length === 0) return;

  const normalized = timeLine
    .replace(/\u041E\u041E/g, "00")
    .replace(/\u041E(?=\d|:)/g, "0")
    .replace(/3(\d{2})(\d{2})/g, "3 $1:$2")
    .replace(/3(\d{2})\.(\d{2})/g, "3 $1:$2")
    .replace(/(\d{2})\.(\d{2})/g, "$1:$2")
    .replace(/\bpo\b/gi, "до")
    .replace(/\bno\b/gi, "до")
    .replace(/\bgo\b/gi, "до")
    .replace(/з\s+(\d{1,2})\s+(до|по)/g, "з $1:00 $2");

  const segmentWidth = normalized.length / queueIds.length;
  const re =
    /(\d{1,2})[:.:](\d{2})\s*(?:до|по)\s*(\d{1,2})[:.:](\d{2})/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(normalized)) !== null) {
    const startMin = parseInt(m[1], 10) * 60 + parseInt(m[2], 10);
    let endMin = parseInt(m[3], 10) * 60 + parseInt(m[4], 10);
    if (endMin < startMin && endMin < 360) {
      endMin = parseInt(m[3] + "1", 10) * 60 + parseInt(m[4], 10);
    }
    if (startMin >= endMin || endMin > 1440) continue;

    const segmentIdx = Math.min(
      Math.floor(m.index / segmentWidth),
      queueIds.length - 1,
    );
    const queueId = queueIds[segmentIdx];
    const list = result.get(queueId) ?? [];
    list.push([startMin, endMin]);
    result.set(queueId, list);
  }
}
