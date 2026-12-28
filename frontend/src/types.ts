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

export type BreakdownDim = "device_type" | "os_type" | "browser";

export type AnalyticsEnvelope<T> = {
  success: true;
  data: T;
};

export type AnalyticsOverviewData = {
  from: string;
  to: string;
  kpis: {
    clicks: number;
    links_created: number;
    active_links: number;
  };
  trend: {
    date: string;
    clicks: number;
  }[];
};

export type AnalyticsLinkItem = {
  short_code: string;
  clicks: number;
  last_clicked_at: string | null;
};

export type AnalyticsLinksData = {
  from: string;
  to: string;
  page: number;
  size: number;
  total: number;
  items: AnalyticsLinkItem[];
};

export type AnalyticsBreakdownData = {
  from: string;
  to: string;
  dim: BreakdownDim;
  items: { value: string; clicks: number }[];
};

export type AnalyticsHeatmapData = {
  from: string;
  to: string;
  timezone: "UTC";
  cells: { days_of_week: number; hour: number; clicks: number }[];
};
