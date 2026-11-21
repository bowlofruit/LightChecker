const GITHUB_DISPATCH_URL =
  "https://api.github.com/repos/bowlofruit/LightChecker/actions/workflows/update-schedules.yml/dispatches";

const COOLDOWN_MS = 25 * 60 * 1000;
const MAX_DAILY_TRIGGERS = 24;

export default {
  async fetch(request, env) {
    const secret = request.headers.get("X-Trigger-Secret") || "";
    if (!env.TRIGGER_SECRET || secret !== env.TRIGGER_SECRET) {
      return new Response("Forbidden", { status: 403 });
    }

    const signatures = await collectChannelSignatures();
    const digest = await sha256Hex(JSON.stringify(signatures));
    const prevDigest = await env.SCHEDULES_KV.get("last_digest");

    if (prevDigest === digest) {
      return json({ ok: true, triggered: false, reason: "unchanged" });
    }

    const now = Date.now();
    const lastTriggerAt = Number((await env.SCHEDULES_KV.get("last_trigger_at")) || "0");
    if (now - lastTriggerAt < COOLDOWN_MS) {
      return json({ ok: true, triggered: false, reason: "cooldown" });
    }

    const todayKey = `count_${new Date(now).toISOString().slice(0, 10)}`;
    const dailyCount = Number((await env.SCHEDULES_KV.get(todayKey)) || "0");
    if (dailyCount >= MAX_DAILY_TRIGGERS) {
      return json({ ok: true, triggered: false, reason: "daily_cap" });
    }

    const ghRes = await fetch(GITHUB_DISPATCH_URL, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${env.GITHUB_TOKEN}`,
        Accept: "application/vnd.github+json",
        "User-Agent": "LightChecker-Watcher/1.0",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ ref: "main" }),
    });

    if (!ghRes.ok) {
      const errText = await ghRes.text();
      return json({ ok: false, status: ghRes.status, error: errText }, 502);
    }

    await Promise.all([
      env.SCHEDULES_KV.put("last_digest", digest),
      env.SCHEDULES_KV.put("last_trigger_at", String(now)),
      env.SCHEDULES_KV.put(todayKey, String(dailyCount + 1), { expirationTtl: 172800 }),
    ]);

    return json({ ok: true, triggered: true, dailyCount: dailyCount + 1 });
  },
};

async function collectChannelSignatures() {
  const [cherkasy, dtek, lviv, kharkiv] = await Promise.all([
    fetchHtml("https://t.me/s/pat_cherkasyoblenergo"),
    fetchHtml("https://t.me/s/dtek_ua"),
    fetchHtml("https://t.me/s/lvivoblenergo"),
    fetchHtml("https://t.me/s/kharkivenergy"),
  ]);

  return {
    cherkasy: extractTailSignature(cherkasy, /data-post="pat_cherkasyoblenergo\/(\d+)"/, (text) =>
      /\d+\.\d+(?:\s+|[:\-–—]\s*).*\d{1,2}:\d{2}/.test(text),
    ),
    dtek: extractTailSignature(
      dtek,
      /data-post="dtek_ua\/(\d+)"/,
      (text, block) => /графік/i.test(text) && /https:\/\/cdn[^"'\s)]+\.(?:jpg|jpeg|png|webp)/i.test(block),
    ),
    lviv: extractTailSignature(
      lviv,
      /data-post="lvivoblenergo\/(\d+)"/,
      (text, block) =>
        text.length <= 10 && /https:\/\/cdn[^"'\s)]+\.(?:jpg|jpeg|png|webp)/i.test(block),
    ),
    kharkiv: extractTailSignature(kharkiv, /data-post="kharkivenergy\/(\d+)"/, (text) =>
      /[1-6]\.[12]/.test(text) && /\d{1,2}:\d{2}|не буде|не застосовується/i.test(text),
    ),
  };
}

async function fetchHtml(url) {
  try {
    const res = await fetch(url, {
      headers: { "User-Agent": "LightChecker-Watcher/1.0" },
      signal: AbortSignal.timeout(8000),
    });
    if (!res.ok) return "";
    const full = await res.text();
    // Обмежуємо хвіст останніх ~60 КБ, щоб CPU на парсинг завжди був < 2 мс
    return full.length > 60000 ? full.slice(-60000) : full;
  } catch {
    return "";
  }
}

function extractTailSignature(html, postIdRe, predicate) {
  if (!html) return "fetch_empty";
  const blocks = html.split("tgme_widget_message_wrap");
  const matched = [];
  for (const block of blocks) {
    const pm = block.match(postIdRe);
    if (!pm) continue;
    const textMatch = block.match(/tgme_widget_message_text[^>]*>([\s\S]*?)<\/div>/);
    const text = textMatch
      ? textMatch[1].replace(/<br\s*\/?>/gi, "\n").replace(/<[^>]+>/g, "").replace(/&nbsp;/g, " ").trim()
      : "";
    if (!predicate(text, block)) continue;
    const imgMatch = block.match(/https:\/\/cdn[^"'\s)]+\.(?:jpg|jpeg|png|webp)/gi) || [];
    matched.push(`${pm[1]}:${text}:${imgMatch.join(",")}`);
  }
  return matched.slice(-4).join("|");
}

async function sha256Hex(input) {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(input));
  return [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8" },
  });
}