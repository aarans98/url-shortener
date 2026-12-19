import QRCodeStyling from "qr-code-styling";
import {
  DEFAULT_QR_DESIGN,
  LOGO_IMAGE_SIZE,
  type QrDesign,
} from "./qrDesign";

export const QR_SIZE = 200;
export const QR_EXPORT_SIZE = 1024;
const QR_MARGIN = 24;

export type QrFormat = "png" | "svg";

type SaveFilePickerOptions = {
  suggestedName: string;
  types: { description: string; accept: Record<string, string[]> }[];
};

type WritableFileHandle = {
  createWritable: () => Promise<{
    write: (data: Blob) => Promise<void>;
    close: () => Promise<void>;
  }>;
};

type SaveFileWindow = Window & {
  showSaveFilePicker?: (options: SaveFilePickerOptions) => Promise<WritableFileHandle>;
};

const FORMAT_MIME: Record<QrFormat, string> = {
  png: "image/png",
  svg: "image/svg+xml",
};

export function createQrCode(
  data: string,
  size = QR_SIZE,
  design: QrDesign = DEFAULT_QR_DESIGN,
): QRCodeStyling {
  const gradient = design.gradient
    ? {
        type: "linear" as const,
        rotation: design.gradient.direction === "vertical" ? Math.PI / 2 : 0,
        colorStops: [
          { offset: 0, color: design.foreground },
          { offset: 1, color: design.gradient.end },
        ],
      }
    : undefined;

  return new QRCodeStyling({
    type: "svg",
    data,
    width: size,
    height: size,
    margin: Math.round((QR_MARGIN * size) / QR_SIZE),
    image: design.logo ?? undefined,
    qrOptions: { errorCorrectionLevel: design.logo ? "H" : "M" },
    imageOptions: {
      hideBackgroundDots: true,
      imageSize: LOGO_IMAGE_SIZE,
      margin: 4,
    },
    dotsOptions: { type: design.dotStyle, color: design.foreground, gradient },
    cornersSquareOptions: {
      type: design.cornerSquareStyle,
      color: design.foreground,
      gradient,
    },
    cornersDotOptions: { type: design.cornerDotStyle, color: design.foreground, gradient },
    backgroundOptions: { color: design.background },
  });
}

export function shortCodeFrom(shortUrl: string): string {
  return new URL(shortUrl).pathname.split("/").filter(Boolean).pop() ?? "qr";
}

async function renderQrBlob(
  shortUrl: string,
  format: QrFormat,
  design: QrDesign,
): Promise<Blob> {
  const blob = await createQrCode(shortUrl, QR_EXPORT_SIZE, design).getRawData(format);
  if (!(blob instanceof Blob)) throw new Error("QR export returned no data");
  return blob;
}

function downloadBlob(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  link.click();
  URL.revokeObjectURL(url);
}

// Returns false when the user cancels the save dialog.
export async function saveQrFile(
  shortUrl: string,
  format: QrFormat,
  design: QrDesign,
): Promise<boolean> {
  const suggestedName = `qr-${shortCodeFrom(shortUrl)}.${format}`;
  const picker = (window as SaveFileWindow).showSaveFilePicker;

  if (!picker) {
    downloadBlob(await renderQrBlob(shortUrl, format, design), suggestedName);
    return true;
  }

  let handle: WritableFileHandle;
  try {
    handle = await picker({
      suggestedName,
      types: [
        {
          description: format === "png" ? "PNG image" : "SVG image",
          accept: { [FORMAT_MIME[format]]: [`.${format}`] },
        },
      ],
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === "AbortError") return false;
    throw error;
  }

  const blob = await renderQrBlob(shortUrl, format, design);
  const writable = await handle.createWritable();
  await writable.write(blob);
  await writable.close();
  return true;
}
