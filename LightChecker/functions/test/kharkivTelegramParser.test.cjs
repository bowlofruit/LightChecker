const { describe, it } = require("node:test");
const assert = require("node:assert/strict");

const {
  KharkivTelegramParser,
  parseAllKharkivQueues,
} = require("../lib/parsers/kharkivTelegramParser");
const { pickKharkivScheduleMessage } = require("../lib/kharkivPostDate");

const KYIV_2026_11_18 = new Date("2026-11-18T12:00:00+02:00");

describe("parseAllKharkivQueues", () => {
  it("parses semicolon-separated schedules and cancelled queues", () => {
    const text = [
      "в середу, 18 листопада, з 00:00 до 24:00 у Харківській області будуть діяти графіки погодинних відключень (ГПВ).",
      "1.1 08:30-12:00; 19:00-22:30",
      "2.2 00:00-01:30; 08:30-12:00; 19:00-22:30",
      "5.2 01:30-05:00; 05:00-08:30; 15:30-19:00",
      "6.1 не застосовується",
    ].join("\n");

    const queues = parseAllKharkivQueues(text);
    assert.deepStrictEqual(queues.get("1.1"), [
      [510, 720],
      [1140, 1350],
    ]);
    assert.deepStrictEqual(queues.get("2.2"), [
      [0, 90],
      [510, 720],
      [1140, 1350],
    ]);
    assert.deepStrictEqual(queues.get("6.1"), []);

    const single = new KharkivTelegramParser("1.1").parse(text);
    assert.deepStrictEqual(single, [
      [510, 720],
      [1140, 1350],
    ]);
  });
});

describe("pickKharkivScheduleMessage", () => {
  it("picks latest update for today", () => {
    const oldPost = "на 17 листопада\n1.1 00:00-03:00";
    const newPost =
      "в середу, 18 листопада, з 00:00 до 24:00 оновлений графік\n1.1 08:30-12:00";
    const picked = pickKharkivScheduleMessage(
      [oldPost, newPost],
      KYIV_2026_11_18,
    );
    assert.equal(picked.dayYyyymmdd, 20261118);
    assert.match(picked.text, /08:30-12:00/);
  });
});
