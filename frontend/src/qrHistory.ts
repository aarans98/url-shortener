import type { QrHistoryEntry } from "./types";
import { shortCodeFrom } from "./qr";
import { parseQrDesign, type QrDesign } from "./qrDesign";
import { isHttpUrl } from "./url";

export const QR_HISTORY_KEY = "snip.qrHistory.v1";
export const QR_HISTORY_MAX = 20;

export function loadQrHistory(): QrHistoryEntry[] {
  try {
    const raw = localStorage.getItem(QR_HISTORY_KEY);
    if (!raw) return [];
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((item): item is QrHistoryEntry => {
        if (typeof item !== "object" || item === null) return false;
        const candidate = item as QrHistoryEntry;
        return (
          typeof candidate.shortUrl === "string" &&
          isHttpUrl(candidate.shortUrl) &&
          typeof candidate.shortCode === "string" &&
          typeof candidate.actualUrl === "string" &&
          typeof candidate.createdAt === "string"
        );
      })
      .map((item) => ({ ...item, design: parseQrDesign(item.design) }))
      .slice(0, QR_HISTORY_MAX);
  } catch {
    return [];
  }
}

export function saveQrHistory(entries: QrHistoryEntry[]): boolean {
  try {
    localStorage.setItem(QR_HISTORY_KEY, JSON.stringify(entries));
    return true;
  } catch {
    return false;
  }
}

export function toQrHistoryEntry(
  link: {
    shortUrl: string;
    actualUrl: string;
    createdAt: string;
    expiresAt?: string;
  },
  design: QrDesign,
): QrHistoryEntry {
  return {
    shortUrl: link.shortUrl,
    shortCode: shortCodeFrom(link.shortUrl),
    actualUrl: link.actualUrl,
    createdAt: link.createdAt,
    expiresAt: link.expiresAt,
    design,
  };
}

export function mergeQrHistory(
  current: QrHistoryEntry[],
  entry: QrHistoryEntry,
): QrHistoryEntry[] {
  const without = current.filter((item) => item.shortUrl !== entry.shortUrl);
  return [entry, ...without].slice(0, QR_HISTORY_MAX);
}

export function isQrExpired(entry: QrHistoryEntry, now: Date = new Date()): boolean {
  if (!entry.expiresAt) return false;
  const expiry = new Date(entry.expiresAt);
  return Number.isFinite(expiry.getTime()) && expiry.getTime() < now.getTime();
}
