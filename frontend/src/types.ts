import type { QrDesign } from "./qrDesign";

export type Credentials = {
  username: string;
  password: string;
};

export type ShortLink = {
  shortUrl: string;
  actualUrl: string;
  createdAt: string;
  expiresAt?: string;
};

export type QrHistoryEntry = {
  shortUrl: string;
  shortCode: string;
  actualUrl: string;
  createdAt: string;
  expiresAt?: string;
  design?: QrDesign;
};

export type ApiErrorItem = {
  code: string;
  entity: string;
  cause: string;
};

export type Health = {
  status: "UP" | "DEGRADED" | "DOWN";
  database: string;
  cache: string;
};
