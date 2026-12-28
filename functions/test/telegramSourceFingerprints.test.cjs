const { describe, it } = require("node:test");
const assert = require("node:assert/strict");

const {
  cherkasySchedulePostFingerprint,
  kharkivSchedulePostFingerprint,
} = require("../lib/telegramSourceFingerprints");
const {
  fingerprintDtekForRegion,
} = require("../lib/parsers/dtekTelegramParser");

function msgBlock(channel, postId, text, imgUrl = "") {
  const img = imgUrl ? `<img src="${imgUrl}" />` : "";
  return (
    ` data-post="${channel}/${postId}"` +
    `<div class="tgme_widget_message_text">${text}</div>${img}`
  );
}

describe("telegramSourceFingerprints", () => {
  it("changes cherkasy fingerprint when an older today post is edited after tomorrow exists", () => {
    const v1 = [
      msgBlock("pat_cherkasyoblenergo", "10", "на 11 квітня<br>1.1 06:00 - 08:00"),
      msgBlock("pat_cherkasyoblenergo", "11", "на 12 квітня<br>1.1 09:00 - 11:00"),
    ].join("tgme_widget_message_wrap");

    const v2 = [
      msgBlock("pat_cherkasyoblenergo", "10", "на 11 квітня<br>1.1 06:00 - 10:00"),
      msgBlock("pat_cherkasyoblenergo", "11", "на 12 квітня<br>1.1 09:00 - 11:00"),
    ].join("tgme_widget_message_wrap");

    assert.notEqual(
      cherkasySchedulePostFingerprint(v1),
      cherkasySchedulePostFingerprint(v2),
    );
  });

  it("changes kharkiv fingerprint when an older today post image or text changes with same postId", () => {
    const v1 = [
      msgBlock(
        "kharkivenergy",
        "20",
        "на 18 листопада<br>1.1 08:30-12:00",
        "https://cdn4.telegram-cdn.com/file/a.jpg",
      ),
      msgBlock("kharkivenergy", "21", "на 19 листопада<br>1.1 12:00-15:00"),
    ].join("tgme_widget_message_wrap");

    const v2 = [
      msgBlock(
        "kharkivenergy",
        "20",
        "на 18 листопада<br>1.1 08:30-12:00",
        "https://cdn4.telegram-cdn.com/file/b.jpg",
      ),
      msgBlock("kharkivenergy", "21", "на 19 листопада<br>1.1 12:00-15:00"),
    ].join("tgme_widget_message_wrap");

    assert.notEqual(
      kharkivSchedulePostFingerprint(v1),
      kharkivSchedulePostFingerprint(v2),
    );
  });
});

describe("fingerprintDtekForRegion", () => {
  it("changes when an older today post is updated after tomorrow arrives", () => {
    const postsV1 = [
      {
        postId: "100",
        text: "Київщина: графіки відключень на 11 квітня",
        imageUrls: ["https://cdn4.telegram-cdn.com/file/old.jpg"],
      },
      {
        postId: "101",
        text: "Київщина: графіки відключень на 12 квітня",
        imageUrls: ["https://cdn4.telegram-cdn.com/file/tmr.jpg"],
      },
    ];
    const postsV2 = [
      {
        postId: "100",
        text: "Київщина: оновлені графіки відключень на 11 квітня",
        imageUrls: ["https://cdn4.telegram-cdn.com/file/new.jpg"],
      },
      {
        postId: "101",
        text: "Київщина: графіки відключень на 12 квітня",
        imageUrls: ["https://cdn4.telegram-cdn.com/file/tmr.jpg"],
      },
    ];

    assert.notEqual(
      fingerprintDtekForRegion(postsV1, "kyiv"),
      fingerprintDtekForRegion(postsV2, "kyiv"),
    );
  });
});
