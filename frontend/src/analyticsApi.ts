import { apiGetAuthorized, ApiError } from "./api";
import type { DateRange } from "./analytics";
import type {
  AnalyticsBreakdownData,
  AnalyticsEnvelope,
  AnalyticsHeatmapData,
  AnalyticsLinksData,
  AnalyticsOverviewData,
  BreakdownDim,
  Credentials,
} from "./types";

function unwrap<T>(body: AnalyticsEnvelope<T> | null | undefined): T {
  if (!body || body.success !== true || typeof body.data !== "object" || body.data === null) {
    throw new ApiError(500, [
      {
        code: "900500",
        entity: "api",
        cause: "The API returned an unexpected response",
      },
    ]);
  }
  return body.data;
}

export async function fetchOverview(
  range: DateRange,
  credentials: Credentials,
): Promise<AnalyticsOverviewData> {
  const body = await apiGetAuthorized<AnalyticsEnvelope<AnalyticsOverviewData>>(
    "/v1/analytics/overview",
    { from: range.from, to: range.to },
    credentials,
  );
  return unwrap(body);
}

export async function fetchLinksPage(
  range: DateRange,
  page: number,
  size: number,
  credentials: Credentials,
): Promise<AnalyticsLinksData> {
  const body = await apiGetAuthorized<AnalyticsEnvelope<AnalyticsLinksData>>(
    "/v1/analytics/links",
    { from: range.from, to: range.to, page, size },
    credentials,
  );
  return unwrap(body);
}

export async function fetchBreakdown(
  range: DateRange,
  dim: BreakdownDim,
  credentials: Credentials,
): Promise<AnalyticsBreakdownData> {
  const body = await apiGetAuthorized<AnalyticsEnvelope<AnalyticsBreakdownData>>(
    "/v1/analytics/breakdown",
    { from: range.from, to: range.to, dim },
    credentials,
  );
  return unwrap(body);
}

export async function fetchHeatmap(
  range: DateRange,
  credentials: Credentials,
): Promise<AnalyticsHeatmapData> {
  const body = await apiGetAuthorized<AnalyticsEnvelope<AnalyticsHeatmapData>>(
    "/v1/analytics/heatmap",
    { from: range.from, to: range.to },
    credentials,
  );
  return unwrap(body);
}
