import QRCodeStyling from "qr-code-styling";

export const QR_SIZE = 200;
const QR_MARGIN = 24;

export function createQrCode(data: string): QRCodeStyling {
  return new QRCodeStyling({
    type: "svg",
    data,
    width: QR_SIZE,
    height: QR_SIZE,
    margin: QR_MARGIN,
    qrOptions: { errorCorrectionLevel: "M" },
    dotsOptions: { type: "square", color: "#0f172a" },
    backgroundOptions: { color: "#ffffff" },
  });
}
