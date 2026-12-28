import { describe, expect, it } from "vitest";
import {
  addUtcDays,
  buildLinksCsv,
  csvEscape,
  csvFileName,
  isHeatmapAllowed,
  presetRange,
  validateRange,
} from "./analytics";

const NOW = new Date("2026-03-10T23:59:00Z");

describe("presetRange", () => {
  it("anchors presets to today in UTC", () => {
    expect(presetRange(7, NOW)).toEqual({ from: "2026-03-04", to: "2026-03-10" });
    expect(presetRange(30, NOW)).toEqual({ from: "2026-02-09", to: "2026-03-10" });
    expect(presetRange(90, NOW)).toEqual({ from: "2025-12-11", to: "2026-03-10" });
  });
});

describe("addUtcDays", () => {
  it("crosses month boundaries", () => {
    expect(addUtcDays("2026-03-01", -1)).toBe("2026-02-28");
  });
});

describe("validateRange", () => {
  it("flags incomplete, malformed, and reversed ranges", () => {
    expect(validateRange("", "2026-03-10")).toBe("incomplete");
    expect(validateRange("2026-02-30", "2026-03-10")).toBe("malformed");
    expect(validateRange("2026-03-10", "2026-03-01")).toBe("reversed");
  });

  it("accepts exactly 90 inclusive days and rejects 91", () => {
    expect(validateRange("2025-12-11", "2026-03-10")).toBeNull();
    expect(validateRange("2025-12-10", "2026-03-10")).toBe("tooLong");
  });
});

describe("isHeatmapAllowed", () => {
  it("allows up to 30 inclusive days only", () => {
    expect(isHeatmapAllowed({ from: "2026-02-09", to: "2026-03-10" })).toBe(true);
    expect(isHeatmapAllowed({ from: "2026-02-08", to: "2026-03-10" })).toBe(false);
  });
});

describe("csvEscape", () => {
  it("leaves plain values untouched", () => {
    expect(csvEscape("abc123")).toBe("abc123");
  });

  it("quotes values containing commas, quotes, or line breaks", () => {
    expect(csvEscape("a,b")).toBe('"a,b"');
    expect(csvEscape('say "hi"')).toBe('"say ""hi"""');
    expect(csvEscape("line\nbreak")).toBe('"line\nbreak"');
    expect(csvEscape("cr\rlf")).toBe('"cr\rlf"');
  });
});

describe("buildLinksCsv", () => {
  it("writes header only when there are no rows", () => {
    expect(buildLinksCsv([])).toBe("short_code,clicks,last_clicked_at\r\n");
  });

  it("uses CRLF, escapes fields, and leaves null timestamps empty", () => {
    const csv = buildLinksCsv([
      { short_code: "ab,c", clicks: 3, last_clicked_at: null },
      { short_code: "x", clicks: 0, last_clicked_at: "2026-03-09T10:00:00Z" },
    ]);
    expect(csv).toBe(
      'short_code,clicks,last_clicked_at\r\n"ab,c",3,\r\nx,0,2026-03-09T10:00:00Z\r\n',
    );
  });
});

describe("csvFileName", () => {
  it("embeds the snapshot range", () => {
    expect(csvFileName({ from: "2026-02-09", to: "2026-03-10" })).toBe(
      "snip-analytics-links-2026-02-09-2026-03-10.csv",
    );
  });
});
