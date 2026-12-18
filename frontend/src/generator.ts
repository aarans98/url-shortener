import { apiBaseUrl } from "./api";
import { dateLocale, type Copy, type Language } from "./i18n";
import type { ShortLink } from "./types";

export const URL_TTL_DAYS = (() => {
  const parsed = Number(import.meta.env.VITE_URL_TTL_DAYS);
  return Number.isFinite(parsed) && parsed >= 1 ? Math.floor(parsed) : 30;
})();

export type ExpiryChoice = "1" | "7" | "30" | "custom";
export type FieldErrors = { url?: string; customCode?: string; expiry?: string };

export const DAY_MS = 24 * 60 * 60 * 1000;
export const MAX_EXPIRY_DAYS = 30;
export const CUSTOM_CODE_MAX = 64;
const CUSTOM_CODE_PATTERN = /^[A-Za-z0-9][A-Za-z0-9_-]{3,63}$/;
const RESERVED_CODES = new Set([
  "health",
  "metrics",
  "v1",
  "api",
  "assets",
  "favicon.ico",
  "robots.txt",
]);
export const DEFAULT_EXPIRY: ExpiryChoice = "30";
export const EXPIRY_CHOICES: ExpiryChoice[] = ["1", "7", "30", "custom"];
export const SHORT_PREFIX = apiBaseUrl().replace(/^https?:\/\//, "") + "/";

export function isValidDestination(value: string): boolean {
  try {
    const parsed = new URL(value);
    return (
      (parsed.protocol === "http:" || parsed.protocol === "https:") &&
      (parsed.hostname === "localhost" || parsed.hostname.includes("."))
    );
  } catch {
    return false;
  }
}

export function normalizeInput(value: string): string {
  const trimmed = value.trim();
  if (!trimmed || /^https?:\/\//i.test(trimmed)) {
    return trimmed;
  }
  // Let users paste example.com or localhost:3000 without a scheme.
  if (/^[a-zA-Z][a-zA-Z\d+.-]*:\/\//.test(trimmed)) {
    return trimmed;
  }
  return `https://${trimmed}`;
}

export function validateCustomCode(
  value: string,
  errors: Copy["errors"],
): string | undefined {
  if (!value) {
    return undefined;
  }
  if (RESERVED_CODES.has(value.toLowerCase())) {
    return errors.codeReserved;
  }
  if (value.length < 4 || value.length > CUSTOM_CODE_MAX) {
    return errors.codeLength;
  }
  if (!CUSTOM_CODE_PATTERN.test(value)) {
    return errors.codeChars;
  }
  return undefined;
}

export function expiryFromChoice(
  choice: ExpiryChoice,
  customValue: string,
  now: Date,
): Date {
  if (choice === "custom") {
    return new Date(customValue);
  }
  const days = choice === DEFAULT_EXPIRY ? URL_TTL_DAYS : Number(choice);
  return new Date(now.getTime() + days * DAY_MS);
}

export function validateExpiry(
  choice: ExpiryChoice,
  customValue: string,
  now: Date,
  errors: Copy["errors"],
): string | undefined {
  if (choice !== "custom") {
    return undefined;
  }
  const date = new Date(customValue);
  if (Number.isNaN(date.getTime())) {
    return errors.expiryInvalid;
  }
  if (date.getTime() <= now.getTime()) {
    return errors.expiryPast;
  }
  if (date.getTime() > now.getTime() + MAX_EXPIRY_DAYS * DAY_MS) {
    return errors.expiryTooLate;
  }
  return undefined;
}

export function toLocalInputValue(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function formatExpiry(date: Date, language: Language): string {
  return date.toLocaleString(dateLocale(language), {
    day: "numeric",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function linkExpiry(link: ShortLink): Date {
  return link.expiresAt
    ? new Date(link.expiresAt)
    : new Date(new Date(link.createdAt).getTime() + URL_TTL_DAYS * DAY_MS);
}

export function fieldForEntity(
  entity: string | undefined,
): keyof FieldErrors | undefined {
  if (entity === "url") {
    return "url";
  }
  if (entity === "short_code") {
    return "customCode";
  }
  if (entity === "expires_at") {
    return "expiry";
  }
  return undefined;
}
