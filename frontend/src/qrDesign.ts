export type QrDotStyle = "square" | "rounded" | "dots" | "classy";
export type QrCornerSquareStyle = "square" | "extra-rounded" | "dot";
export type QrCornerDotStyle = "square" | "dot";
export type QrGradientDirection = "vertical" | "horizontal";

export type QrDesign = {
  foreground: string;
  background: string;
  dotStyle: QrDotStyle;
  cornerSquareStyle: QrCornerSquareStyle;
  cornerDotStyle: QrCornerDotStyle;
  gradient: { end: string; direction: QrGradientDirection } | null;
  logo: string | null;
};

export type QrPresetId = "clean" | "sunset" | "night" | "mint" | "bold";

export const QR_DOT_STYLES: QrDotStyle[] = ["square", "rounded", "dots", "classy"];
export const QR_CORNER_SQUARE_STYLES: QrCornerSquareStyle[] = ["square", "extra-rounded", "dot"];
export const QR_CORNER_DOT_STYLES: QrCornerDotStyle[] = ["square", "dot"];
export const QR_GRADIENT_DIRECTIONS: QrGradientDirection[] = ["vertical", "horizontal"];
export const QR_PRESET_IDS: QrPresetId[] = ["clean", "sunset", "night", "mint", "bold"];

export const MIN_CONTRAST_RATIO = 4.5;
export const LOGO_MAX_BYTES = 1024 * 1024;
export const LOGO_TYPES = ["image/png", "image/jpeg", "image/webp", "image/gif"];
export const LOGO_IMAGE_SIZE = 0.2;

export const DEFAULT_QR_DESIGN: QrDesign = {
  foreground: "#0f172a",
  background: "#ffffff",
  dotStyle: "square",
  cornerSquareStyle: "square",
  cornerDotStyle: "square",
  gradient: null,
  logo: null,
};

export const QR_PRESETS: Record<QrPresetId, QrDesign> = {
  clean: DEFAULT_QR_DESIGN,
  sunset: {
    foreground: "#7c2d12",
    background: "#fff7ed",
    dotStyle: "rounded",
    cornerSquareStyle: "extra-rounded",
    cornerDotStyle: "dot",
    gradient: { end: "#be185d", direction: "vertical" },
    logo: null,
  },
  night: {
    foreground: "#1e1b4b",
    background: "#e0e7ff",
    dotStyle: "classy",
    cornerSquareStyle: "extra-rounded",
    cornerDotStyle: "square",
    gradient: null,
    logo: null,
  },
  mint: {
    foreground: "#064e3b",
    background: "#ecfdf5",
    dotStyle: "dots",
    cornerSquareStyle: "extra-rounded",
    cornerDotStyle: "dot",
    gradient: null,
    logo: null,
  },
  bold: {
    foreground: "#111827",
    background: "#fde047",
    dotStyle: "square",
    cornerSquareStyle: "square",
    cornerDotStyle: "square",
    gradient: { end: "#1d4ed8", direction: "horizontal" },
    logo: null,
  },
};

const HEX_PATTERN = /^#[0-9a-fA-F]{6}$/;

export type QrDesignErrors = {
  foreground?: "hex";
  background?: "hex";
  gradientEnd?: "hex";
  contrast?: number;
};

function channelLuminance(value: number): number {
  const scaled = value / 255;
  return scaled <= 0.03928 ? scaled / 12.92 : ((scaled + 0.055) / 1.055) ** 2.4;
}

function luminance(hex: string): number {
  const red = parseInt(hex.slice(1, 3), 16);
  const green = parseInt(hex.slice(3, 5), 16);
  const blue = parseInt(hex.slice(5, 7), 16);
  return (
    0.2126 * channelLuminance(red) +
    0.7152 * channelLuminance(green) +
    0.0722 * channelLuminance(blue)
  );
}

export function contrastRatio(first: string, second: string): number {
  const a = luminance(first);
  const b = luminance(second);
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
}

export function checkQrDesign(design: QrDesign): QrDesignErrors {
  const errors: QrDesignErrors = {};
  if (!HEX_PATTERN.test(design.foreground)) errors.foreground = "hex";
  if (!HEX_PATTERN.test(design.background)) errors.background = "hex";
  if (design.gradient && !HEX_PATTERN.test(design.gradient.end)) errors.gradientEnd = "hex";
  if (errors.foreground || errors.background || errors.gradientEnd) return errors;

  const pairs = [design.foreground, design.gradient?.end].filter(
    (color): color is string => color !== undefined,
  );
  const lowest = Math.min(...pairs.map((color) => contrastRatio(color, design.background)));
  if (lowest < MIN_CONTRAST_RATIO) errors.contrast = lowest;
  return errors;
}

export function isQrDesignBlocked(design: QrDesign): boolean {
  return Object.keys(checkQrDesign(design)).length > 0;
}

export function parseQrDesign(value: unknown): QrDesign | undefined {
  if (typeof value !== "object" || value === null) return undefined;
  const candidate = value as Partial<QrDesign>;
  const gradient = candidate.gradient;
  const validGradient =
    gradient === null ||
    (typeof gradient === "object" &&
      typeof gradient.end === "string" &&
      QR_GRADIENT_DIRECTIONS.includes(gradient.direction));
  const valid =
    typeof candidate.foreground === "string" &&
    typeof candidate.background === "string" &&
    QR_DOT_STYLES.includes(candidate.dotStyle as QrDotStyle) &&
    QR_CORNER_SQUARE_STYLES.includes(candidate.cornerSquareStyle as QrCornerSquareStyle) &&
    QR_CORNER_DOT_STYLES.includes(candidate.cornerDotStyle as QrCornerDotStyle) &&
    validGradient &&
    (candidate.logo === null || typeof candidate.logo === "string");
  if (!valid) return undefined;
  return {
    foreground: candidate.foreground!,
    background: candidate.background!,
    dotStyle: candidate.dotStyle!,
    cornerSquareStyle: candidate.cornerSquareStyle!,
    cornerDotStyle: candidate.cornerDotStyle!,
    gradient: gradient ?? null,
    logo: candidate.logo ?? null,
  };
}
