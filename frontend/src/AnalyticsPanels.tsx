import { useRef, useState, type MouseEvent, type ReactNode } from "react";
import { ApiError } from "./api";
import { dateLocale, type Copy, type Language } from "./i18n";
import type {
  AnalyticsBreakdownData,
  AnalyticsHeatmapData,
  AnalyticsLinksData,
  AnalyticsOverviewData,
} from "./types";

export type PanelState<T> =
  | { status: "loading" }
  | { status: "ready"; data: T }
  | { status: "error"; error: unknown };

export function formatCount(value: number, language: Language): string {
  return value.toLocaleString(dateLocale(language));
}

function formatDay(date: string, language: Language): string {
  return new Intl.DateTimeFormat(dateLocale(language), {
    month: "short",
    day: "numeric",
    timeZone: "UTC",
  }).format(new Date(`${date}T00:00:00Z`));
}

function formatDateTime(iso: string, language: Language): string {
  return new Intl.DateTimeFormat(dateLocale(language), {
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    timeZone: "UTC",
    timeZoneName: "short",
  }).format(new Date(iso));
}

function errorText(error: unknown, copy: Copy, notFound: boolean): string {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      return copy.analytics.errors.unauthorized;
    }
    if (error.status === 404 && notFound) {
      return copy.analytics.errors.notFound;
    }
    if (error.status === 400) {
      return copy.analytics.errors.invalidRange;
    }
  }
  return copy.analytics.errors.generic;
}

export function PanelBody<T>({
  state,
  copy,
  onRetry,
  notFound = false,
  render,
}: {
  state: PanelState<T>;
  copy: Copy;
  onRetry: () => void;
  notFound?: boolean;
  render: (data: T) => ReactNode;
}) {
  if (state.status === "loading") {
    return (
      <p className="panel-state" role="status">
        {copy.analytics.states.loading}
      </p>
    );
  }
  if (state.status === "error") {
    return (
      <div className="panel-state panel-state-error" role="alert">
        <p>{errorText(state.error, copy, notFound)}</p>
        <button type="button" className="secondary-button panel-retry" onClick={onRetry}>
          {copy.analytics.states.retry}
        </button>
      </div>
    );
  }
  return <>{render(state.data)}</>;
}

export function KpiCards({
  overview,
  copy,
  language,
}: {
  overview: AnalyticsOverviewData;
  copy: Copy;
  language: Language;
}) {
  const { clicks, links_created, active_links } = overview.kpis;
  const noActivity = clicks === 0 && links_created === 0 && active_links === 0;
  const cards: { label: string; value: number }[] = [
    { label: copy.analytics.kpi.clicks, value: clicks },
    { label: copy.analytics.kpi.linksCreated, value: links_created },
    { label: copy.analytics.kpi.activeLinks, value: active_links },
  ];
  return (
    <>
      <ul className="kpi-grid">
        {cards.map((card) => (
          <li className="kpi-card" key={card.label}>
            <span className="kpi-label">{card.label}</span>
            <span className="kpi-value">{formatCount(card.value, language)}</span>
          </li>
        ))}
      </ul>
      {noActivity && <p className="panel-empty">{copy.analytics.states.noActivity}</p>}
    </>
  );
}

const CHART_W = 640;
const CHART_H = 220;
const CHART_L = 44;
const CHART_R = 12;
const CHART_T = 14;
const CHART_B = 30;

export function TrendChart({
  overview,
  copy,
  language,
}: {
  overview: AnalyticsOverviewData;
  copy: Copy;
  language: Language;
}) {
  const trend = overview.trend;
  if (trend.every((point) => point.clicks === 0)) {
    return <p className="panel-empty">{copy.analytics.trend.empty}</p>;
  }

  const innerW = CHART_W - CHART_L - CHART_R;
  const innerH = CHART_H - CHART_T - CHART_B;
  const maxY = Math.max(1, ...trend.map((point) => point.clicks));
  const x = (index: number) =>
    CHART_L + (trend.length <= 1 ? innerW / 2 : (index * innerW) / (trend.length - 1));
  const y = (value: number) => CHART_T + innerH - (value / maxY) * innerH;
  const path = trend
    .map((point, index) => `${index === 0 ? "M" : "L"}${x(index).toFixed(1)} ${y(point.clicks).toFixed(1)}`)
    .join(" ");

  const first = trend[0];
  const last = trend[trend.length - 1];

  return (
    <figure className="trend-figure">
      <div className="table-scroll">
        <svg
          className="trend-svg"
          viewBox={`0 0 ${CHART_W} ${CHART_H}`}
          role="img"
          aria-label={copy.analytics.trend.aria(first.date, last.date)}
        >
          <line x1={CHART_L} x2={CHART_W - CHART_R} y1={y(0)} y2={y(0)} className="chart-axis" />
          <line x1={CHART_L} x2={CHART_W - CHART_R} y1={y(maxY)} y2={y(maxY)} className="chart-grid" />
          <text x={CHART_L - 8} y={y(maxY) + 4} className="chart-label" textAnchor="end">
            {formatCount(maxY, language)}
          </text>
          <text x={CHART_L - 8} y={y(0) + 4} className="chart-label" textAnchor="end">
            0
          </text>
          <text x={x(0)} y={CHART_H - 8} className="chart-label" textAnchor="start">
            {formatDay(first.date, language)}
          </text>
          <text x={x(trend.length - 1)} y={CHART_H - 8} className="chart-label" textAnchor="end">
            {formatDay(last.date, language)}
          </text>
          <path d={path} className="chart-line chart-line-clicks" />
          {trend.map((point, index) => (
            <circle key={point.date} cx={x(index)} cy={y(point.clicks)} r={3} className="chart-dot">
              <title>
                {`${formatDay(point.date, language)}: ${formatCount(point.clicks, language)} ${copy.analytics.trend.clicks}`}
              </title>
            </circle>
          ))}
        </svg>
      </div>
      <figcaption className="chart-legend">
        <span>
          <span className="legend-swatch legend-swatch-clicks" aria-hidden="true" />
          {copy.analytics.trend.clicks}
        </span>
      </figcaption>
    </figure>
  );
}

export function LinksTable({
  links,
  copy,
  language,
}: {
  links: AnalyticsLinksData;
  copy: Copy;
  language: Language;
}) {
  if (links.items.length === 0) {
    return <p className="panel-empty">{copy.analytics.links.empty}</p>;
  }
  return (
    <div className="table-scroll">
      <table className="analytics-table">
        <thead>
          <tr>
            <th scope="col">{copy.analytics.links.code}</th>
            <th scope="col" className="num">
              {copy.analytics.links.clicks}
            </th>
            <th scope="col">{copy.analytics.links.lastClicked}</th>
          </tr>
        </thead>
        <tbody>
          {links.items.map((item) => (
            <tr key={item.short_code}>
              <td>
                <code className="code-chip">{item.short_code}</code>
              </td>
              <td className="num">{formatCount(item.clicks, language)}</td>
              <td>
                {item.last_clicked_at
                  ? formatDateTime(item.last_clicked_at, language)
                  : copy.analytics.links.never}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export function BreakdownList({
  breakdown,
  copy,
  language,
}: {
  breakdown: AnalyticsBreakdownData;
  copy: Copy;
  language: Language;
}) {
  if (breakdown.items.length === 0) {
    return <p className="panel-empty">{copy.analytics.breakdown.empty}</p>;
  }
  const max = Math.max(1, ...breakdown.items.map((item) => item.clicks));
  return (
    <div className="bar-list-wrap">
      <div className="bar-head" aria-hidden="true">
        <span>{copy.analytics.breakdown.value}</span>
        <span>{copy.analytics.breakdown.clicks}</span>
      </div>
      <ul className="bar-list">
        {breakdown.items.map((item) => (
          <li className="bar-row" key={item.value}>
            <span className="bar-label">{item.value}</span>
            <span className="bar-track">
              <span className="bar-fill" style={{ width: `${(item.clicks / max) * 100}%` }} />
            </span>
            <span className="bar-value">{formatCount(item.clicks, language)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

export function Heatmap({
  heatmap,
  copy,
  language,
}: {
  heatmap: AnalyticsHeatmapData;
  copy: Copy;
  language: Language;
}) {
  const figureRef = useRef<HTMLElement>(null);
  const [tip, setTip] = useState<{ text: string; x: number; y: number } | null>(null);

  if (heatmap.cells.length === 0) {
    return <p className="panel-empty">{copy.analytics.heatmap.empty}</p>;
  }
  const clicksAt = new Map(
    heatmap.cells.map((cell) => [`${cell.days_of_week}-${cell.hour}`, cell.clicks]),
  );
  const max = Math.max(1, ...heatmap.cells.map((cell) => cell.clicks));
  const dayFormat = new Intl.DateTimeFormat(dateLocale(language), {
    weekday: "short",
    timeZone: "UTC",
  });
  // 2024-01-07 is a Sunday, so daysOfWeek 0 = Sunday matches the API contract.
  const dayName = (daysOfWeek: number) =>
    dayFormat.format(new Date(Date.UTC(2024, 0, 7 + daysOfWeek)));
  const hours = Array.from({ length: 24 }, (_, hour) => hour);

  const showTip = (event: MouseEvent<HTMLSpanElement>, text: string) => {
    const figure = figureRef.current;
    if (!figure) {
      return;
    }
    const cell = event.currentTarget.getBoundingClientRect();
    const box = figure.getBoundingClientRect();
    setTip({ text, x: cell.left - box.left + cell.width / 2, y: cell.top - box.top });
  };

  return (
    <figure className="heat-figure" ref={figureRef}>
      <div className="heat-scroll">
        <div className="heat-grid">
          <span className="heat-corner" aria-hidden="true" />
          {hours.map((hour) => (
            <span className="heat-hour" key={`h-${hour}`} aria-hidden="true">
              {hour % 3 === 0 ? hour : ""}
            </span>
          ))}
          {[0, 1, 2, 3, 4, 5, 6].map((daysOfWeek) => {
            const day = dayName(daysOfWeek);
            return (
              <div className="heat-row" key={`d-${daysOfWeek}`}>
                <span className="heat-day" aria-hidden="true">
                  {day}
                </span>
                {hours.map((hour) => {
                  const clicks = clicksAt.get(`${daysOfWeek}-${hour}`) ?? 0;
                  const level = clicks === 0 ? 0 : Math.min(4, Math.ceil((clicks / max) * 4));
                  const label = copy.analytics.heatmap.cell(day, hour, clicks);
                  return (
                    <span
                      key={`c-${daysOfWeek}-${hour}`}
                      className={`heat-cell heat-level-${level}`}
                      role="img"
                      aria-label={label}
                      onMouseEnter={(event) => showTip(event, label)}
                      onMouseLeave={() => setTip(null)}
                    />
                  );
                })}
              </div>
            );
          })}
        </div>
      </div>
      {tip && (
        <div className="heat-tooltip" aria-hidden="true" style={{ left: tip.x, top: tip.y }}>
          {tip.text}
        </div>
      )}
      <figcaption className="heat-caption heat-footer">
        <span>{copy.analytics.heatmap.caption}</span>
        <span className="heat-legend" aria-hidden="true">
          <span>{copy.analytics.heatmap.less}</span>
          {[0, 1, 2, 3, 4].map((level) => (
            <span key={level} className={`heat-cell heat-swatch heat-level-${level}`} />
          ))}
          <span>{copy.analytics.heatmap.more}</span>
        </span>
      </figcaption>
    </figure>
  );
}
