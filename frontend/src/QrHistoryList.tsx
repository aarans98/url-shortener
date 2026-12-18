import { useEffect, useRef } from "react";
import { formatExpiry, linkExpiry } from "./generator";
import type { Copy, Language } from "./i18n";
import { IconCheck, IconCopy, IconExternal, IconTrash } from "./icons";
import { createQrCode } from "./qr";
import { isQrExpired } from "./qrHistory";
import type { QrHistoryEntry } from "./types";

const THUMB_SIZE = 56;

type QrHistoryListProps = {
  entries: QrHistoryEntry[];
  copy: Copy;
  language: Language;
  copiedUrl: string | null;
  onReopen: (entry: QrHistoryEntry) => void;
  onRemove: (shortUrl: string) => void;
  onClear: () => void;
  onCopy: (shortUrl: string) => void;
};

function QrThumb({ shortUrl, label }: { shortUrl: string; label: string }) {
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    container.replaceChildren();
    try {
      createQrCode(shortUrl, THUMB_SIZE).append(container);
    } catch {
      // Thumbnail failures are silent; the row still shows link info.
    }
  }, [shortUrl]);

  return (
    <div
      ref={containerRef}
      className="qr-thumb"
      role="img"
      aria-label={label}
    />
  );
}

export function QrHistoryList({
  entries,
  copy,
  language,
  copiedUrl,
  onReopen,
  onRemove,
  onClear,
  onCopy,
}: QrHistoryListProps) {
  if (entries.length === 0) return null;

  function handleClear() {
    const confirmed = window.confirm(copy.qrHistory.clearConfirm);
    if (confirmed) onClear();
  }

  return (
    <section className="qr-history" aria-label={copy.qrHistory.title}>
      <div className="qr-history-head">
        <div>
          <p className="section-kicker">{copy.qrHistory.kicker}</p>
          <h2>{copy.qrHistory.title}</h2>
        </div>
        <button className="text-button" type="button" onClick={handleClear}>
          {copy.qrHistory.clear}
        </button>
      </div>

      <ul className="qr-history-list">
        {entries.map((entry) => {
          const expired = isQrExpired(entry);
          return (
            <li className="qr-history-row" key={entry.shortUrl}>
              <button
                className="qr-history-main"
                type="button"
                onClick={() => onReopen(entry)}
                aria-label={copy.qrHistory.aria.reopen(entry.shortUrl)}
              >
                <QrThumb
                  shortUrl={entry.shortUrl}
                  label={copy.qr.label(entry.shortUrl)}
                />
                <span className="qr-history-text">
                  <span className="qr-history-short">
                    {entry.shortUrl.replace(/^https?:\/\//, "")}
                  </span>
                  <span className="qr-history-destination" title={entry.actualUrl}>
                    {entry.actualUrl}
                  </span>
                  <span className="qr-history-meta">
                    {expired ? (
                      <span className="qr-history-expired">
                        {copy.qrHistory.expired}
                      </span>
                    ) : (
                      copy.result.expires(formatExpiry(linkExpiry(entry), language))
                    )}
                  </span>
                </span>
              </button>
              <div className="qr-history-actions">
                <button
                  type="button"
                  onClick={() => onCopy(entry.shortUrl)}
                  aria-label={copy.aria.copy(entry.shortUrl)}
                >
                  {copiedUrl === entry.shortUrl ? (
                    <IconCheck size={16} />
                  ) : (
                    <IconCopy size={16} />
                  )}
                </button>
                <a
                  href={entry.shortUrl}
                  target="_blank"
                  rel="noreferrer"
                  aria-label={copy.aria.open(entry.shortUrl)}
                >
                  <IconExternal size={16} />
                </a>
                <button
                  type="button"
                  onClick={() => onRemove(entry.shortUrl)}
                  aria-label={copy.qrHistory.aria.remove(entry.shortUrl)}
                >
                  <IconTrash size={16} />
                </button>
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
