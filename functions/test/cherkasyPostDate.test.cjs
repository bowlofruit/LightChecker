const { describe, it } = require("node:test");
const assert = require("node:assert/strict");

const {
  extractCherkasyScheduleDayYyyymmdd,
  pickCherkasyScheduleMessage,
  pickCherkasyScheduleMessages,
} = require("../lib/cherkasyPostDate");

/** Фіксований «зараз» у зоні Kyiv (11 квітня 2026). */
const KYIV_2026_04_11 = new Date("2026-04-11T15:00:00+03:00");

describe("extractCherkasyScheduleDayYyyymmdd", () => {
  it("reads day and month from post body", () => {
    const text =
      "Оновлений графік погодинних вимкнень на 10 квітня за командою НЕК";
    assert.equal(
      extractCherkasyScheduleDayYyyymmdd(text, KYIV_2026_04_11),
      20260410,
    );
  });

  it("reads explicit year", () => {
    const text = "графік на 5 травня 2027 року";
    assert.equal(
      extractCherkasyScheduleDayYyyymmdd(text, KYIV_2026_04_11),
      20270505,
    );
  });
});

describe("pickCherkasyScheduleMessage", () => {
  it("prefers post dated today over newer post for yesterday", () => {
    const msgApr11 = [
      "Оновлений графік на 11 квітня.",
      "",
      "Години відсутності:",
      "4.2 06:00 - 08:00",
    ].join("\n");
    const msgApr10 = [
      "Оновлений графік на 10 квітня.",
      "",
      "Години відсутності:",
      "4.1 22:00 - 24:00",
      "6.1 23:00 - 24:00",
    ].join("\n");
    const messages = [msgApr11, msgApr10];
    const picked = pickCherkasyScheduleMessage(messages, KYIV_2026_04_11);
    assert.equal(picked.dayYyyymmdd, 20260411);
    assert.match(picked.text, /4\.2/);
    assert.doesNotMatch(picked.text, /4\.1 22:00/);
  });

  it("ignores Uman-only individual post and keeps oblast schedule post", () => {
    const oblastPost = [
      "Графік на 11 квітня.",
      "🔹 Години відсутності електропостачання по області:",
      "1.1 00:00 - 02:00",
    ].join("\n");
    const umanOnlyPost = [
      "🔹 Тимчасові індивідуальні графіки відключень електроенергії для споживачів ВСП «Уманські енергетичні мережі»:",
      "1.2 00:00 - 03:00",
    ].join("\n");
    const picked = pickCherkasyScheduleMessage(
      [oblastPost, umanOnlyPost],
      KYIV_2026_04_11,
    );
    assert.match(picked.text, /1\.1 00:00 - 02:00/);
  });

  it("when only yesterday in feed, returns that post and date", () => {
    const msgApr10 = "на 10 квітня\n\n4.1 22:00 - 24:00";
    const picked = pickCherkasyScheduleMessage([msgApr10], KYIV_2026_04_11);
    assert.equal(picked.dayYyyymmdd, 20260410);
  });
});

describe("pickCherkasyScheduleMessages", () => {
  it("returns both today and tomorrow when tomorrow arrives first and today updates", () => {
    const msgApr12 = "на 12 квітня\n\n1.1 09:00 - 11:00";
    const msgApr11Old = "на 11 квітня\n\n1.1 06:00 - 08:00";
    const msgApr11New = "Оновлений графік на 11 квітня\n\n1.1 10:00 - 12:00";

    const picked = pickCherkasyScheduleMessages(
      [msgApr11Old, msgApr12, msgApr11New],
      KYIV_2026_04_11,
    );

    assert.deepEqual(
      picked.map((p) => p.dayYyyymmdd),
      [20260411, 20260412],
    );
    assert.match(picked[0].text, /10:00 - 12:00/);
    assert.match(picked[1].text, /09:00 - 11:00/);
  });

  it("keeps today when tomorrow is the newest post", () => {
    const msgApr11 = "на 11 квітня\n\n1.1 06:00 - 08:00";
    const msgApr12 = "на 12 квітня\n\n1.1 09:00 - 11:00";

    const picked = pickCherkasyScheduleMessages(
      [msgApr11, msgApr12],
      KYIV_2026_04_11,
    );

    assert.deepEqual(
      picked.map((p) => p.dayYyyymmdd),
      [20260411, 20260412],
    );
  });
});
