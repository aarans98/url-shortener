import { useEffect, useRef, useState } from "react";
import type { Copy } from "./i18n";
import { IconDownload } from "./icons";
import { createQrCode, saveQrFile, type QrFormat } from "./qr";

type QrPreviewProps = {
  shortUrl: string;
  copy: Copy["qr"];
};

export function QrPreview({ shortUrl, copy }: QrPreviewProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const [failed, setFailed] = useState(false);
  const [busy, setBusy] = useState<QrFormat | null>(null);
  const [saveFailed, setSaveFailed] = useState(false);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    container.replaceChildren();
    try {
      createQrCode(shortUrl).append(container);
      setFailed(false);
    } catch {
      setFailed(true);
    }
  }, [shortUrl]);

  async function download(format: QrFormat) {
    if (busy) return;
    setBusy(format);
    setSaveFailed(false);
    try {
      await saveQrFile(shortUrl, format);
    } catch {
      setSaveFailed(true);
    } finally {
      setBusy(null);
    }
  }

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
            aria-disabled={busy !== null}
            onClick={() => download("png")}
          >
            <IconDownload size={17} />
            {busy === "png" ? copy.preparing : copy.downloadPng}
          </button>
          <button
            className="secondary-button"
            type="button"
            aria-disabled={busy !== null}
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
