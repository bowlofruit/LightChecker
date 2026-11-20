const fs = require("node:fs");
const path = require("node:path");
const { firestoreDocumentId } = require("../lib/documentId");

function formatMin(m) {
  const hh = String(Math.floor(m / 60)).padStart(2, "0");
  const mm = String(m % 60).padStart(2, "0");
  return `${hh}:${mm}`;
}

function toIsoDate(yyyymmdd) {
  const s = String(yyyymmdd);
  return `${s.slice(0, 4)}-${s.slice(4, 6)}-${s.slice(6, 8)}`;
}

function escapeHtml(str) {
  return String(str)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function formatDayEntry(dayKey, entry) {
  const flat = Array.isArray(entry.s) ? entry.s : [];
  const slotsMinutes = [];
  const formatted = [];
  for (let i = 0; i + 1 < flat.length; i += 2) {
    const start = Number(flat[i]);
    const end = Number(flat[i + 1]);
    slotsMinutes.push([start, end]);
    formatted.push(`${formatMin(start)}-${formatMin(end)}`);
  }
  return {
    dateYyyymmdd: Number(dayKey),
    version: Number(entry.v ?? 1),
    updatedAtEpochSec: Number(entry.g ?? 0),
    slotsMinutes,
    formatted,
  };
}

async function exportStaticApi(db) {
  const catalogPath = path.resolve(
    __dirname,
    "../../android/app/src/main/assets/cities_queues.json",
  );
  const catalog = JSON.parse(fs.readFileSync(catalogPath, "utf8"));
  const snap = await db.collection("schedules").get();
  const docsById = new Map(snap.docs.map((d) => [d.id, d.data()]));

  const outRoot = path.resolve(__dirname, "../../hosting");
  const apiDir = path.join(outRoot, "api", "v1");
  fs.mkdirSync(apiDir, { recursive: true });

  const generatedAt = new Date().toISOString();
  const allRegions = {};
  const citiesIndex = [];

  for (const city of catalog.cities) {
    const regionId = city.queues[0]?.regionId ?? city.cityId;
    const queuesOut = {};

    for (const q of city.queues) {
      const docId = firestoreDocumentId(q.regionId, q.queueId);
      const raw = docsById.get(docId);
      const rawDays = raw && raw.f === 2 && raw.days ? raw.days : {};
      const daysOut = {};

      for (const dayKey of Object.keys(rawDays).sort()) {
        daysOut[toIsoDate(dayKey)] = formatDayEntry(dayKey, rawDays[dayKey]);
      }

      queuesOut[q.queueId] = {
        displayName: q.displayName,
        days: daysOut,
      };
    }

    const regionPayload = {
      regionId,
      cityId: city.cityId,
      cityName: city.displayName,
      timezone: "Europe/Kyiv",
      generatedAt,
      queues: queuesOut,
    };

    fs.writeFileSync(
      path.join(apiDir, `${regionId}.json`),
      JSON.stringify(regionPayload, null, 2),
      "utf8",
    );

    allRegions[regionId] = regionPayload;
    citiesIndex.push({
      cityId: city.cityId,
      regionId,
      displayName: city.displayName,
      endpoint: `/api/v1/${regionId}.json`,
      queues: city.queues.map((q) => q.queueId),
    });
  }

  fs.writeFileSync(
    path.join(apiDir, "cities_queues.json"),
    JSON.stringify(catalog, null, 2),
    "utf8",
  );

  fs.writeFileSync(
    path.join(apiDir, "cities.json"),
    JSON.stringify({ generatedAt, cities: citiesIndex }, null, 2),
    "utf8",
  );

  fs.writeFileSync(
    path.join(apiDir, "all.json"),
    JSON.stringify(
      { generatedAt, timezone: "Europe/Kyiv", regions: allRegions },
      null,
      2,
    ),
    "utf8",
  );

  const cityLinksHtml = citiesIndex
    .map(
      (c) =>
        `<li><a href="${escapeHtml(c.endpoint)}">${escapeHtml(c.displayName)}</a> — <code>${escapeHtml(c.endpoint)}</code></li>`,
    )
    .join("\n      ");

  fs.writeFileSync(
    path.join(outRoot, "index.html"),
    `<!doctype html>
<html lang="uk">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>LightChecker API</title>
</head>
<body>
  <h1>LightChecker Static JSON API</h1>
  <h2>Загальні</h2>
  <ul>
    <li><a href="/api/v1/cities_queues.json">/api/v1/cities_queues.json</a></li>
    <li><a href="/api/v1/cities.json">/api/v1/cities.json</a></li>
    <li><a href="/api/v1/all.json">/api/v1/all.json</a></li>
  </ul>
  <h2>По містах</h2>
  <ul>
      ${cityLinksHtml}
  </ul>
</body>
</html>\n`,
    "utf8",
  );

  return { apiDir, regionsCount: citiesIndex.length };
}

module.exports = { exportStaticApi };