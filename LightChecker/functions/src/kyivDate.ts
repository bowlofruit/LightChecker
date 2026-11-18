const KYIV_YMD_FMT = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Europe/Kyiv",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

function formatYyyyMmDdEuropeKyiv(date: Date): number {
  const parts = KYIV_YMD_FMT.formatToParts(date);
  const y = parts.find((p) => p.type === "year")!.value;
  const m = parts.find((p) => p.type === "month")!.value;
  const d = parts.find((p) => p.type === "day")!.value;
  return Number(`${y}${m}${d}`);
}

export function kyivTodayYyyymmdd(now = new Date()): number {
  return formatYyyyMmDdEuropeKyiv(now);
}

export function kyivTomorrowYyyymmdd(now = new Date()): number {
  const today = kyivTodayYyyymmdd(now);
  const y = Math.floor(today / 10000);
  const mo = Math.floor((today % 10000) / 100);
  const da = today % 100;
  const next = new Date(Date.UTC(y, mo - 1, da + 1));
  return next.getUTCFullYear() * 10000 + (next.getUTCMonth() + 1) * 100 + next.getUTCDate();
}

function yyyymmddUtcMidnight(n: number): number {
  const y = Math.floor(n / 10000);
  const m = Math.floor((n % 10000) / 100) - 1;
  const d = n % 100;
  return Date.UTC(y, m, d);
}

export function yyyymmddFromGraphicDayMonth(
  day: number,
  month: number,
  now = new Date(),
): number {
  const todayN = kyivTodayYyyymmdd(now);
  let y = Math.floor(todayN / 10000);
  const candidate = y * 10000 + month * 100 + day;
  const tMs = yyyymmddUtcMidnight(todayN);
  const cMs = yyyymmddUtcMidnight(candidate);
  const dayDiff = (cMs - tMs) / 86400000;
  if (dayDiff > 90) y -= 1;
  else if (dayDiff < -90) y += 1;
  return y * 10000 + month * 100 + day;
}