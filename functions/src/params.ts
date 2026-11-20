import { defineString } from "firebase-functions/params";

/**
 * Якщо задано, HTTPS `runAllCitiesHttp` приймає `?key=...` (інакше 403).
 * Залиште порожнім у prod, якщо HTTP-тригер не потрібен.
 */
export const httpScheduleKey = defineString("HTTP_SCHEDULE_KEY", {
  default: "",
});