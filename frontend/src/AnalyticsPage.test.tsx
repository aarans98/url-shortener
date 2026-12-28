import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { AnalyticsPage } from "./AnalyticsPage";
import { messages } from "./i18n";

const OVERVIEW = "/v1/analytics/overview";
const LINKS = "/v1/analytics/links";
const BREAKDOWN = "/v1/analytics/breakdown";
const HEATMAP = "/v1/analytics/heatmap";

const NOW = new Date("2026-03-10T12:00:00Z");
const TODAY = "2026-03-10";
const DEFAULT_FROM = "2026-02-09"; // 30 days inclusive
const WEEK_FROM = "2026-03-04"; // 7 days inclusive
const NINETY_FROM = "2025-12-11"; // 90 days inclusive

type Handler = (url: URL) => Response | Promise<Response>;
type LinkRow = { short_code: string; clicks: number; last_clicked_at: string | null };

let handlers: Record<string, Handler> = {};
const fetchMock = vi.fn<(input: string | URL | Request) => Promise<Response>>();

function reply(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    statusText: status === 200 ? "OK" : "Error",
    json: async () => body,
  } as unknown as Response;
}

function ok(data: unknown): Response {
  return reply(200, { success: true, data });
}

function fail(status: number, cause: string): Response {
  return reply(status, {
    success: false,
    errors: [{ code: String(status), entity: "api", cause }],
  });
}

function param(url: URL, key: string): string {
  return url.searchParams.get(key) ?? "";
}

function linksPage(url: URL, rows: LinkRow[]): Response {
  const page = Number(param(url, "page"));
  const size = Number(param(url, "size"));
  return ok({
    from: param(url, "from"),
    to: param(url, "to"),
    page,
    size,
    total: rows.length,
    items: rows.slice((page - 1) * size, page * size),
  });
}

const DEFAULT_LINK_ROWS: LinkRow[] = [
  { short_code: "abc123", clicks: 30, last_clicked_at: "2026-03-10T09:15:00Z" },
  { short_code: "zz999", clicks: 0, last_clicked_at: null },
];

function defaultHandlers(): Record<string, Handler> {
  return {
    [OVERVIEW]: (url) =>
      ok({
        from: param(url, "from"),
        to: param(url, "to"),
        kpis: { clicks: 42, links_created: 3, active_links: 2 },
        trend: [
          { date: "2026-03-08", clicks: 5 },
          { date: "2026-03-09", clicks: 12 },
          { date: "2026-03-10", clicks: 25 },
        ],
      }),
    [LINKS]: (url) => linksPage(url, DEFAULT_LINK_ROWS),
    [BREAKDOWN]: (url) =>
      ok({
        from: param(url, "from"),
        to: param(url, "to"),
        dim: param(url, "dim"),
        items: [
          { value: "desktop", clicks: 30 },
          { value: "mobile", clicks: 12 },
        ],
      }),
    [HEATMAP]: (url) =>
      ok({
        from: param(url, "from"),
        to: param(url, "to"),
        timezone: "UTC",
        cells: [{ days_of_week: 1, hour: 9, clicks: 4 }],
      }),
  };
}

function requestsFor(pathname: string): URL[] {
  return fetchMock.mock.calls
    .map(([input]) => new URL(String(input)))
    .filter((url) => url.pathname === pathname);
}

function hasRequest(pathname: string, params: Record<string, string>): boolean {
  return requestsFor(pathname).some((url) =>
    Object.entries(params).every(([key, value]) => url.searchParams.get(key) === value),
  );
}

function renderPage() {
  const onUnauthorized = vi.fn();
  render(
    <AnalyticsPage
      copy={messages.en}
      language="en"
      username="admin"
      password="secret"
      onUnauthorized={onUnauthorized}
    />,
  );
  return { onUnauthorized };
}

function readBlob(blob: Blob): Promise<string> {
  if (typeof blob.text === "function") {
    return blob.text();
  }
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error);
    reader.readAsText(blob);
  });
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(NOW);
  handlers = defaultHandlers();
  fetchMock.mockReset();
  fetchMock.mockImplementation(async (input) => {
    const url = new URL(String(input));
    const handler = handlers[url.pathname];
    if (!handler) {
      throw new Error(`unexpected request to ${url.pathname}`);
    }
    return handler(url);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  Reflect.deleteProperty(URL, "createObjectURL");
  Reflect.deleteProperty(URL, "revokeObjectURL");
});

describe("AnalyticsPage filters", () => {
  it("loads the default 30-day range and refetches panels when the preset changes", async () => {
    renderPage();

    await waitFor(() => expect(hasRequest(OVERVIEW, { from: DEFAULT_FROM, to: TODAY })).toBe(true));
    expect(hasRequest(LINKS, { from: DEFAULT_FROM, to: TODAY, page: "1", size: "10" })).toBe(true);
    expect(hasRequest(BREAKDOWN, { from: DEFAULT_FROM, to: TODAY, dim: "device_type" })).toBe(true);

    fireEvent.click(screen.getByRole("button", { name: "7d" }));

    await waitFor(() => expect(hasRequest(OVERVIEW, { from: WEEK_FROM, to: TODAY })).toBe(true));
    expect(hasRequest(LINKS, { from: WEEK_FROM, to: TODAY, page: "1", size: "10" })).toBe(true);
    expect(hasRequest(BREAKDOWN, { from: WEEK_FROM, to: TODAY, dim: "device_type" })).toBe(true);
    expect(screen.getByRole("button", { name: "7d" })).toHaveAttribute("aria-pressed", "true");
  });

  it("does not refetch when a reversed custom range is entered", async () => {
    renderPage();
    await waitFor(() => expect(hasRequest(OVERVIEW, { from: DEFAULT_FROM, to: TODAY })).toBe(true));
    const overviewCalls = requestsFor(OVERVIEW).length;

    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-03-11" } });

    expect(screen.getByText("From must be on or before To.")).toBeInTheDocument();
    expect(requestsFor(OVERVIEW)).toHaveLength(overviewCalls);
  });
});

describe("AnalyticsPage heatmap", () => {
  it("requests the heatmap within 30 days and blocks it beyond 30 days", async () => {
    renderPage();
    await waitFor(() => expect(hasRequest(HEATMAP, { from: DEFAULT_FROM, to: TODAY })).toBe(true));

    fireEvent.click(screen.getByRole("button", { name: "90d" }));

    await waitFor(() => expect(hasRequest(OVERVIEW, { from: NINETY_FROM, to: TODAY })).toBe(true));
    expect(requestsFor(HEATMAP).some((url) => url.searchParams.get("from") === NINETY_FROM)).toBe(
      false,
    );
    expect(screen.getByText(/covers up to 30 days/)).toBeInTheDocument();
  });

  it("shows the click count for a cell on hover and hides it on leave", async () => {
    renderPage();
    const cell = await screen.findByRole("img", { name: "Mon 9:00 UTC, 4 raw hits" });

    fireEvent.mouseEnter(cell);
    expect(screen.getByText("Mon 9:00 UTC, 4 raw hits", { selector: ".heat-tooltip" })).toBeInTheDocument();

    fireEvent.mouseLeave(cell);
    expect(screen.queryByText("Mon 9:00 UTC, 4 raw hits", { selector: ".heat-tooltip" })).toBeNull();
  });
});

describe("AnalyticsPage panel states", () => {
  it("shows loading for one panel while the others render", async () => {
    handlers[BREAKDOWN] = () => new Promise<Response>(() => {});
    renderPage();

    expect(await screen.findByText("abc123")).toBeInTheDocument();
    expect(screen.getAllByText("Loading...")).toHaveLength(1);
  });

  it("shows empty messages when the API returns no data", async () => {
    handlers[OVERVIEW] = (url) =>
      ok({
        from: param(url, "from"),
        to: param(url, "to"),
        kpis: { clicks: 0, links_created: 0, active_links: 0 },
        trend: [{ date: TODAY, clicks: 0 }],
      });
    handlers[LINKS] = (url) => linksPage(url, []);
    handlers[BREAKDOWN] = (url) =>
      ok({ from: param(url, "from"), to: param(url, "to"), dim: param(url, "dim"), items: [] });
    renderPage();

    expect(await screen.findByText("No link clicks in this range.")).toBeInTheDocument();
    expect(screen.getByText("No breakdown data in this range.")).toBeInTheDocument();
    expect(screen.getByText("No link activity in this range.")).toBeInTheDocument();
  });

  it("shows an error with retry for one panel and keeps the others", async () => {
    handlers[OVERVIEW] = () => fail(500, "boom");
    renderPage();

    const retryButtons = await screen.findAllByRole("button", { name: "Try again" });
    expect(screen.getAllByText("Could not load this panel.")).toHaveLength(1);
    expect(screen.getByText("abc123")).toBeInTheDocument();

    const before = requestsFor(OVERVIEW).length;
    fireEvent.click(retryButtons[0]);
    await waitFor(() => expect(requestsFor(OVERVIEW).length).toBeGreaterThan(before));
  });
});

describe("AnalyticsPage errors", () => {
  it("shows the credentials message and reports 401 to the parent", async () => {
    handlers[OVERVIEW] = () => fail(401, "Unauthorized");
    const { onUnauthorized } = renderPage();

    expect(
      (await screen.findAllByText("Unauthorized. Check the API credentials below.")).length,
    ).toBeGreaterThan(0);
    await waitFor(() => expect(onUnauthorized).toHaveBeenCalled());
  });

  it("shows the not-found message for the links panel on 404", async () => {
    handlers[LINKS] = () => fail(404, "Not found");
    const { onUnauthorized } = renderPage();

    expect(
      await screen.findByText("This link was not found."),
    ).toBeInTheDocument();
    expect(screen.queryByText("Could not load this panel.")).not.toBeInTheDocument();
    expect(onUnauthorized).not.toHaveBeenCalled();
  });
});

describe("AnalyticsPage CSV export", () => {
  it("pages through every link at size 100 and downloads the exact CSV", async () => {
    const rows: LinkRow[] = [
      ...Array.from({ length: 100 }, (_, index) => ({
        short_code: `code${index}`,
        clicks: index,
        last_clicked_at: null,
      })),
      { short_code: "tail", clicks: 500, last_clicked_at: "2026-03-09T10:00:00Z" },
    ];
    handlers[LINKS] = (url) => linksPage(url, rows);

    const blobs: Blob[] = [];
    const downloads: string[] = [];
    Object.assign(URL, {
      createObjectURL: vi.fn((blob: Blob) => {
        blobs.push(blob);
        return "blob:snip-test";
      }),
      revokeObjectURL: vi.fn(),
    });
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      downloads.push(this.download);
    });

    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Export CSV" }));

    await waitFor(() => expect(downloads).toHaveLength(1));
    expect(downloads[0]).toBe("snip-analytics-links-2026-02-09-2026-03-10.csv");

    const exportPages = requestsFor(LINKS)
      .filter((url) => url.searchParams.get("size") === "100")
      .map((url) => url.searchParams.get("page"));
    expect(exportPages).toEqual(["1", "2"]);

    const expected =
      [
        "short_code,clicks,last_clicked_at",
        ...rows.map((row) => `${row.short_code},${row.clicks},${row.last_clicked_at ?? ""}`),
      ].join("\r\n") + "\r\n";
    expect(await readBlob(blobs[0])).toBe(expected);
  });
});
