import { useEffect, useRef, useState } from "react";
import type { Copy } from "./i18n";
import { IconDownload } from "./icons";
import { createQrCode, QR_SIZE, saveQrFile, type QrFormat } from "./qr";
import type { QrDesign } from "./qrDesign";

const RENDER_PAUSE_MS = 200;

type QrPreviewProps = {
  shortUrl: string;
  design: QrDesign;
  blocked: boolean;
  copy: Copy["qr"];
};

export function QrPreview({ shortUrl, design, blocked, copy }: QrPreviewProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const [failed, setFailed] = useState(false);
  const [busy, setBusy] = useState<QrFormat | null>(null);
  const [saveFailed, setSaveFailed] = useState(false);

  useEffect(() => {
    if (blocked) return;
    const timer = window.setTimeout(() => {
      const container = containerRef.current;
      if (!container) return;
      container.replaceChildren();
      try {
        createQrCode(shortUrl, QR_SIZE, design).append(container);
        setFailed(false);
      } catch {
        setFailed(true);
      }
    }, RENDER_PAUSE_MS);
    return () => window.clearTimeout(timer);
  }, [shortUrl, design, blocked]);

  async function download(format: QrFormat) {
    if (busy || blocked) return;
    setBusy(format);
    setSaveFailed(false);
    try {
      await saveQrFile(shortUrl, format, design);
    } catch {
      setSaveFailed(true);
    } finally {
      setBusy(null);
    }
  }

  const actionsDisabled = blocked || busy !== null;

  return (
    <div className="qr-preview">
      <div
        ref={containerRef}
        className="qr-canvas"
        role="img"
        aria-label={copy.label(shortUrl)}
        hidden={failed}
      />
      {failed && (
        <p className="field-error" role="alert">
          {copy.renderFailed}
        </p>
      )}
      {!failed && (
        <div className="qr-actions">
          <button
            className="secondary-button"
            type="button"
            aria-disabled={actionsDisabled}
            onClick={() => download("png")}
          >
            <IconDownload size={17} />
            {busy === "png" ? copy.preparing : copy.downloadPng}
          </button>
          <button
            className="secondary-button"
            type="button"
            aria-disabled={actionsDisabled}
            onClick={() => download("svg")}
          >
            <IconDownload size={17} />
            {busy === "svg" ? copy.preparing : copy.downloadSvg}
          </button>
        </div>
      )}
      {saveFailed && (
        <p className="field-error" role="alert">
          {copy.downloadFailed}
        </p>
      )}
    </div>
  );
}
