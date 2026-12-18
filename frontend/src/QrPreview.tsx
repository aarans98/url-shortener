import { useEffect, useRef, useState } from "react";
import { createQrCode } from "./qr";

type QrPreviewProps = {
  value: string;
  label: string;
  failedText: string;
};

export function QrPreview({ value, label, failedText }: QrPreviewProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    container.replaceChildren();
    try {
      createQrCode(value).append(container);
      setFailed(false);
    } catch {
      setFailed(true);
    }
  }, [value]);

  return (
    <div className="qr-preview">
      <div
        ref={containerRef}
        className="qr-canvas"
        role="img"
        aria-label={label}
        hidden={failed}
      />
      {failed && (
        <p className="field-error" role="alert">
          {failedText}
        </p>
      )}
    </div>
  );
}
