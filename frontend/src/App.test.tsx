import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import App from "./App";

const ANALYTICS_PREFIX = "/v1/analytics";
const NO_CREDENTIALS = `Basic ${btoa(":")}`;

const fetchMock = vi.fn<(input: string | URL | Request, init?: RequestInit) => Promise<Response>>();

function reply(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    statusText: status === 401 ? "Unauthorized" : "OK",
    json: async () => body,
  } as unknown as Response;
}

function unauthorized(): Response {
  return reply(401, {
    success: false,
    errors: [{ code: "900401", entity: "auth", cause: "Unauthorized" }],
  });
}

function analyticsRequestHeaders(): Record<string, string>[] {
  return fetchMock.mock.calls
    .filter(([input]) => new URL(String(input)).pathname.startsWith(ANALYTICS_PREFIX))
    .map(([, init]) => (init?.headers ?? {}) as Record<string, string>);
}

beforeEach(() => {
  Object.defineProperty(window, "matchMedia", {
    configurable: true,
    writable: true,
    value: vi.fn().mockImplementation(() => ({
      matches: false,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    })),
  });
  fetchMock.mockReset();
  fetchMock.mockImplementation(async (input) => {
    const url = new URL(String(input));
    if (url.pathname === "/health") {
      return reply(200, { status: "UP" });
    }
    if (url.pathname.startsWith(ANALYTICS_PREFIX)) {
      return unauthorized();
    }
    throw new Error(`unexpected request to ${url.pathname}`);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  window.history.replaceState({}, "", "/");
  window.sessionStorage.clear();
  vi.unstubAllGlobals();
});

describe("App routes", () => {
  it("shows only the generator credentials on the shortener route", () => {
    window.history.replaceState({}, "", "/");
    render(<App />);

    expect(screen.getByRole("button", { name: /API credentials/ })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Admin credentials/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Analytics" })).not.toBeInTheDocument();
  });

  it("shows only the admin panel on /analytics and opens its credentials on 401", async () => {
    window.history.replaceState({}, "", "/analytics");
    render(<App />);

    expect(screen.getByRole("heading", { name: "Analytics" })).toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: "Short link" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /API credentials/ })).not.toBeInTheDocument();

    await waitFor(() =>
      expect(screen.getByRole("button", { name: /Admin credentials/ })).toHaveAttribute(
        "aria-expanded",
        "true",
      ),
    );
    const headers = analyticsRequestHeaders();
    expect(headers.length).toBeGreaterThan(0);
    for (const header of headers) {
      expect(header.Authorization).toBe(NO_CREDENTIALS);
    }
  });

  it("stores admin credentials under their own session key", async () => {
    window.history.replaceState({}, "", "/analytics");
    render(<App />);
    await waitFor(() =>
      expect(screen.getByRole("button", { name: /Admin credentials/ })).toHaveAttribute(
        "aria-expanded",
        "true",
      ),
    );

    fireEvent.change(screen.getByLabelText("Username"), { target: { value: "analyst" } });

    expect(window.sessionStorage.getItem("snip.analytics.username")).toBe("analyst");
    expect(window.sessionStorage.getItem("snip.auth.username")).toBe("admin");
  });
});
