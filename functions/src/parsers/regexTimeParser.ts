import { extractDashTimeRanges } from "./timeRangeUtils";
import { ScheduleParser } from "./types";

/**
 * Regex-based parser for HH:mm-HH:mm time intervals.
 * Supports en-dash (\u2013), minus sign (\u2212), and regular hyphen (-) as separators.
 */
export class RegexTimeParser implements ScheduleParser {
  parse(data: string | Buffer): [number, number][] {
    const text = typeof data === "string" ? data : data.toString("utf-8");
    return extractDashTimeRanges(text);
  }
}
