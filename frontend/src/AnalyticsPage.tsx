import { useEffect, useRef, useState } from "react";
import {
  addUtcDays,
  buildLinksCsv,
  csvFileName,
  DEFAULT_PRESET_DAYS,
  EXPORT_PAGE_SIZE,
  HEATMAP_MAX_DAYS,
  isHeatmapAllowed,
  isRealDate,
  LINKS_PAGE_SIZE,
  MAX_RANGE_DAYS,
  PRESET_DAYS,
  presetRange,
  validateRange,
  type DateRange,
  type RangeIssue,
} from "./analytics";
import { ApiError } from "./api";
import {
  fetchBreakdown,
  fetchHeatmap,
  fetchLinksPage,
  fetchOverview,
} from "./analyticsApi";
import {
  BreakdownList,
  Heatmap,
  KpiCards,
  LinksTable,
  PanelBody,
  TrendChart,
  type PanelState,
} from "./AnalyticsPanels";
import type { Copy, Language } from "./i18n";
import type { AnalyticsLinkItem, BreakdownDim, Credentials } from "./types";

const DIMS: BreakdownDim[] = ["device_type", "os_type", "browser"];

// Loads one panel's data. Re-runs when enabled or deps change, or when retry
// is called. Ignores responses from superseded requests.
function usePanel<T>(
  enabled: boolean,
  deps: unknown[],
  load: () => Promise<T>,
  onUnauthorized: () => void,
): { state: PanelState<T>; retry: () => void } {
  const [state, setState] = useState<PanelState<T>>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);
  const loadRef = useRef(load);
  const unauthorizedRef = useRef(onUnauthorized);
  loadRef.current = load;
  unauthorizedRef.current = onUnauthorized;

  useEffect(() => {
    if (!enabled) {
      return;
    }
    let active = true;
    setState({ status: "loading" });
    loadRef.current().then(
      (data) => {
        if (active) {
          setState({ status: "ready", data });
        }
      },
      (error: unknown) => {
        if (!active) {
          return;
        }
        setState({ status: "error", error });
        if (error instanceof ApiError && error.status === 401) {
          unauthorizedRef.current();
        }
      },
    );
    return () => {
      active = false;
    };
  }, [enabled, attempt, ...deps]);

  return { state, retry: () => setAttempt((count) => count + 1) };
}

function downloadCsv(content: string, fileName: string) {
  const blob = new Blob([content], { type: "text/csv;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = fileName;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 0);
}

type AnalyticsPageProps = {
  copy: Copy;
  language: Language;
  username: string;
  password: string;
  onUnauthorized: () => void;
};

export function AnalyticsPage({
  copy,
  language,
  username,
  password,
  onUnauthorized,
}: AnalyticsPageProps) {
  const credentials: Credentials = { username, password };
  const [range, setRange] = useState<DateRange>(() => presetRange(DEFAULT_PRESET_DAYS));
  const [customFrom, setCustomFrom] = useState(range.from);
  const [customTo, setCustomTo] = useState(range.to);
  const [rangeIssue, setRangeIssue] = useState<RangeIssue | null>(null);
  const [dim, setDim] = useState<BreakdownDim>("device_type");
  const [page, setPage] = useState(1);
  const [exporting, setExporting] = useState(false);
  const [exportFailed, setExportFailed] = useState(false);

  const heatmapAllowed = isHeatmapAllowed(range);
  const overview = usePanel(
    true,
    [range.from, range.to],
    () => fetchOverview(range, credentials),
    onUnauthorized,
  );
  const links = usePanel(
    true,
    [range.from, range.to, page],
    () => fetchLinksPage(range, page, LINKS_PAGE_SIZE, credentials),
    onUnauthorized,
  );
  const breakdown = usePanel(
    true,
    [range.from, range.to, dim],
    () => fetchBreakdown(range, dim, credentials),
    onUnauthorized,
  );
  const heatmap = usePanel(
    heatmapAllowed,
    [range.from, range.to],
    () => fetchHeatmap(range, credentials),
    onUnauthorized,
  );

  const activePreset = PRESET_DAYS.find((days) => {
    const preset = presetRange(days);
    return preset.from === range.from && preset.to === range.to;
  });

  function applyPreset(days: number) {
    const next = presetRange(days);
    setRange(next);
    setCustomFrom(next.from);
    setCustomTo(next.to);
    setRangeIssue(null);
    setPage(1);
  }

  function applyCustom(from: string, to: string) {
    setCustomFrom(from);
    setCustomTo(to);
    const issue = validateRange(from, to);
    setRangeIssue(issue);
    if (issue === null) {
      setRange({ from, to });
      setPage(1);
    }
  }

  function reset() {
    applyPreset(DEFAULT_PRESET_DAYS);
    setDim("device_type");
  }

  // Clamp the native pickers so the picked pair stays within the 90-day cap.
  const fromMin = isRealDate(customTo) ? addUtcDays(customTo, -(MAX_RANGE_DAYS - 1)) : undefined;
  const fromMax = isRealDate(customTo) ? customTo : undefined;
  const toMin = isRealDate(customFrom) ? customFrom : undefined;
  const toMax = isRealDate(customFrom) ? addUtcDays(customFrom, MAX_RANGE_DAYS - 1) : undefined;

  async function exportCsv() {
    const snapshot = range;
    setExporting(true);
    setExportFailed(false);
    try {
      const items: AnalyticsLinkItem[] = [];
      let total = 0;
      let current = 1;
      do {
        const data = await fetchLinksPage(snapshot, current, EXPORT_PAGE_SIZE, credentials);
        total = data.total;
        items.push(...data.items);
        if (data.items.length === 0) {
          break;
        }
        current += 1;
      } while (items.length < total);
      downloadCsv(buildLinksCsv(items), csvFileName(snapshot));
    } catch (error) {
      setExportFailed(true);
      if (error instanceof ApiError && error.status === 401) {
        onUnauthorized();
      }
    } finally {
      setExporting(false);
    }
  }

  const linksPageCount =
    links.state.status === "ready"
      ? Math.max(1, Math.ceil(links.state.data.total / LINKS_PAGE_SIZE))
      : 1;

  return (
    <div className="analytics">
      <header className="analytics-head">
        <div>
          <h1>{copy.analytics.title}</h1>
          <p className="analytics-sub">{copy.analytics.subtitle}</p>
        </div>
        <div className="analytics-actions">
          <span className="scope-chip">{copy.analytics.scope}</span>
          <button type="button" className="secondary-button analytics-button" onClick={reset}>
            {copy.analytics.reset}
          </button>
          <button
            type="button"
            className="export-button analytics-button"
            onClick={() => void exportCsv()}
            disabled={exporting}
            aria-busy={exporting}
          >
            {exporting ? copy.analytics.exporting : copy.analytics.exportCsv}
          </button>
        </div>
      </header>

      {exportFailed && (
        <p className="alert" role="alert">
          {copy.analytics.exportFailed}
        </p>
      )}

      <section className="analytics-panel filter-bar" aria-label={copy.analytics.range.label}>
        <div className="segmented" role="group" aria-label={copy.analytics.range.label}>
          {PRESET_DAYS.map((days) => (
            <button
              key={days}
              type="button"
              className="segmented-text"
              aria-pressed={activePreset === days}
              onClick={() => applyPreset(days)}
            >
              {copy.analytics.range.presets[String(days) as "7" | "30" | "90"]}
            </button>
          ))}
        </div>
        <div className="range-custom">
          <div className="field">
            <label htmlFor="analytics-from">{copy.analytics.range.from}</label>
            <input
              id="analytics-from"
              type="date"
              value={customFrom}
              min={fromMin}
              max={fromMax}
              onChange={(event) => applyCustom(event.target.value, customTo)}
            />
          </div>
          <div className="field">
            <label htmlFor="analytics-to">{copy.analytics.range.to}</label>
            <input
              id="analytics-to"
              type="date"
              value={customTo}
              min={toMin}
              max={toMax}
              onChange={(event) => applyCustom(customFrom, event.target.value)}
            />
          </div>
        </div>
        {rangeIssue && (
          <p className="field-error" role="alert">
            {copy.analytics.rangeIssues[rangeIssue]}
          </p>
        )}
      </section>

      <section className="analytics-kpis" aria-label={copy.analytics.kpi.clicks}>
        <PanelBody
          state={overview.state}
          copy={copy}
          onRetry={overview.retry}
          render={(data) => <KpiCards overview={data} copy={copy} language={language} />}
        />
      </section>

      <section className="analytics-panel">
        <div className="panel-head">
          <h2>{copy.analytics.trend.title}</h2>
        </div>
        {overview.state.status !== "error" && (
          <PanelBody
            state={overview.state}
            copy={copy}
            onRetry={overview.retry}
            render={(data) => <TrendChart overview={data} copy={copy} language={language} />}
          />
        )}
      </section>

      <div className="analytics-split">
        <section className="analytics-panel">
          <div className="panel-head">
            <h2>{copy.analytics.links.title}</h2>
          </div>
          <PanelBody
            state={links.state}
            copy={copy}
            onRetry={links.retry}
            notFound
            render={(data) => (
              <>
                <LinksTable links={data} copy={copy} language={language} />
                {data.total > LINKS_PAGE_SIZE && (
                  <nav className="pager" aria-label={copy.analytics.links.title}>
                    <button
                      type="button"
                      className="secondary-button analytics-button"
                      onClick={() => setPage((current) => Math.max(1, current - 1))}
                      disabled={page <= 1}
                    >
                      {copy.analytics.links.prev}
                    </button>
                    <span className="pager-label">
                      {copy.analytics.links.page(page, linksPageCount)}
                    </span>
                    <button
                      type="button"
                      className="secondary-button analytics-button"
                      onClick={() => setPage((current) => current + 1)}
                      disabled={page >= linksPageCount}
                    >
                      {copy.analytics.links.next}
                    </button>
                  </nav>
                )}
              </>
            )}
          />
        </section>

        <section className="analytics-panel">
          <div className="panel-head">
            <h2>{copy.analytics.breakdown.title}</h2>
            <div className="field field-inline">
              <label htmlFor="analytics-dim">{copy.analytics.dimLabel}</label>
              <select
                id="analytics-dim"
                value={dim}
                onChange={(event) => setDim(event.target.value as BreakdownDim)}
              >
                {DIMS.map((option) => (
                  <option key={option} value={option}>
                    {copy.analytics.dims[option]}
                  </option>
                ))}
              </select>
            </div>
          </div>
          <PanelBody
            state={breakdown.state}
            copy={copy}
            onRetry={breakdown.retry}
            render={(data) => <BreakdownList breakdown={data} copy={copy} language={language} />}
          />
        </section>
      </div>

      <section className="analytics-panel">
        <div className="panel-head">
          <h2>{copy.analytics.heatmap.title}</h2>
        </div>
        {heatmapAllowed ? (
          <PanelBody
            state={heatmap.state}
            copy={copy}
            onRetry={heatmap.retry}
            render={(data) => <Heatmap heatmap={data} copy={copy} language={language} />}
          />
        ) : (
          <p className="panel-state panel-state-info" role="status">
            {copy.analytics.heatmap.tooLarge(HEATMAP_MAX_DAYS)}
          </p>
        )}
      </section>
    </div>
  );
}
