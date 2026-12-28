import type { AnalyticsLinkItem } from "./types";

export const MAX_RANGE_DAYS = 90;
export const HEATMAP_MAX_DAYS = 30;
export const PRESET_DAYS = [7, 30, 90] as const;
export const DEFAULT_PRESET_DAYS = 30;
export const LINKS_PAGE_SIZE = 10;
export const EXPORT_PAGE_SIZE = 100;

const DAY_MS = 86_400_000;
const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

export type DateRange = {
  from: string;
  to: string;
};

export type RangeIssue = "incomplete" | "malformed" | "reversed" | "tooLong";

export function utcToday(now: Date = new Date()): string {
  return now.toISOString().slice(0, 10);
}

export function addUtcDays(date: string, delta: number): string {
  const time = Date.parse(`${date}T00:00:00Z`) + delta * DAY_MS;
  return new Date(time).toISOString().slice(0, 10);
}

export function presetRange(days: number, now: Date = new Date()): DateRange {
  const to = utcToday(now);
  return { from: addUtcDays(to, -(days - 1)), to };
}

export function isRealDate(value: string): boolean {
  if (!DATE_PATTERN.test(value)) {
    return false;
  }
  const time = Date.parse(`${value}T00:00:00Z`);
  return Number.isFinite(time) && new Date(time).toISOString().slice(0, 10) === value;
}

export function inclusiveDays(range: DateRange): number {
  const from = Date.parse(`${range.from}T00:00:00Z`);
  const to = Date.parse(`${range.to}T00:00:00Z`);
  return Math.round((to - from) / DAY_MS) + 1;
}

export function validateRange(from: string, to: string): RangeIssue | null {
  if (from === "" || to === "") {
    return "incomplete";
  }
  if (!isRealDate(from) || !isRealDate(to)) {
    return "malformed";
  }
  if (from > to) {
    return "reversed";
  }
  if (inclusiveDays({ from, to }) > MAX_RANGE_DAYS) {
    return "tooLong";
  }
  return null;
}

export function isHeatmapAllowed(range: DateRange): boolean {
  return inclusiveDays(range) <= HEATMAP_MAX_DAYS;
}

export function csvEscape(value: string): string {
  if (/[",\r\n]/.test(value)) {
    return `"${value.replace(/"/g, '""')}"`;
  }
  return value;
}

export const CSV_HEADER = ["short_code", "clicks", "last_clicked_at"] as const;

export function buildLinksCsv(items: AnalyticsLinkItem[]): string {
  const lines = [CSV_HEADER.join(",")];
  for (const item of items) {
    lines.push(
      [
        csvEscape(item.short_code),
        String(item.clicks),
        csvEscape(item.last_clicked_at ?? ""),
      ].join(","),
    );
  }
  return `${lines.join("\r\n")}\r\n`;
}

export function csvFileName(range: DateRange): string {
  return `snip-analytics-links-${range.from}-${range.to}.csv`;
}
