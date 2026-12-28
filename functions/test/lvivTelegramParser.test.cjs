const { describe, it } = require("node:test");
const assert = require("node:assert/strict");

const {
  LvivTelegramParser,
  parseLvivScheduleText,
} = require("../lib/parsers/lvivTelegramParser");

describe("parseLvivScheduleText", () => {
  it("puts single outage on combined status line into column 1.2, not 1.1", () => {
    const text = [
      "1.1 1.2",
      "Електроенергія є          Електроенергії немає з 06:00 по 08:00",
    ].join("\n");
    const m = parseLvivScheduleText(text);
    assert.deepEqual(m.get("1.1") ?? [], []);
    assert.deepEqual(m.get("1.2") ?? [], [[360, 480]]);
  });

  it("puts outage on separate right-column status line into 1.2", () => {
    const text = [
      "1.1 1.2",
      "Електроенергія є",
      "Електроенергії немає з 06:00 по 08:00",
    ].join("\n");
    const m = parseLvivScheduleText(text);
    assert.deepEqual(m.get("1.1") ?? [], []);
    assert.deepEqual(m.get("1.2") ?? [], [[360, 480]]);
  });

  it("splits two time ranges on one line between 1.1 and 1.2", () => {
    const text = ["1.1 1.2", "з 11:30 по 14:00      з 20:00 по 22:00"].join(
      "\n",
    );
    const m = parseLvivScheduleText(text);
    assert.deepEqual(m.get("1.1") ?? [], [[690, 840]]);
    assert.deepEqual(m.get("1.2") ?? [], [[1200, 1320]]);
  });
});

describe("LvivTelegramParser.parseDaysFromHtml", () => {
  function block(postId, imgSuffix) {
    return (
      ` data-post="lvivoblenergo/${postId}"` +
      `<div class="tgme_widget_message_text"></div>` +
      `<img src="https://cdn4.telegram-cdn.com/file/${imgSuffix}.jpg" />`
    );
  }

  it("returns both today and tomorrow when tomorrow arrives first and stops before older posts", async () => {
    const now = new Date("2026-04-11T15:00:00+03:00");
    const html = [
      block("1", "apr09"),
      block("2", "apr10"),
      block("3", "apr12"),
      block("4", "apr11"),
    ].join("tgme_widget_message_wrap");

    const ocrByUrl = new Map([
      ["https://cdn4.telegram-cdn.com/file/apr11.jpg", "11.04\n1.1\nз 08:00 по 10:00"],
      ["https://cdn4.telegram-cdn.com/file/apr12.jpg", "12.04\n1.1\nз 12:00 по 14:00"],
      ["https://cdn4.telegram-cdn.com/file/apr10.jpg", "10.04\n1.1\nз 06:00 по 08:00"],
      ["https://cdn4.telegram-cdn.com/file/apr09.jpg", "09.04\n1.1\nз 06:00 по 08:00"],
    ]);

    const origFetch = globalThis.fetch;
    globalThis.fetch = async (url) => ({
      ok: true,
      headers: new Headers({ "content-type": "image/jpeg" }),
      arrayBuffer: async () => Buffer.from(String(url)),
    });
    const ocrCalls = [];
    try {
      const parser = new LvivTelegramParser();
      const days = await parser.parseDaysFromHtml(html, now, async (buf) => {
        const url = buf.toString();
        ocrCalls.push(url);
        return ocrByUrl.get(url) ?? "";
      });

      assert.deepEqual(
        days.map((d) => d.scheduleDayYyyymmdd),
        [20260411, 20260412],
      );
      assert.deepEqual(days[0].queues.get("1.1"), [[480, 600]]);
      assert.deepEqual(days[1].queues.get("1.1"), [[720, 840]]);
      assert.equal(ocrCalls.length, 2);
    } finally {
      globalThis.fetch = origFetch;
    }
  });
});
