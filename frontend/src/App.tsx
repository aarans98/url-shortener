import { useEffect, useState, type FormEvent } from "react";
import { ApiError, apiBaseUrl, fetchHealth, generateShortUrl } from "./api";
import {
  IconAlert,
  IconArrowRight,
  IconCheck,
  IconChevron,
  IconClock,
  IconCopy,
  IconExternal,
  IconLink,
  IconLock,
  IconTrash,
} from "./icons";
import type { Health, ShortLink } from "./types";

const RECENT_KEY = "snip.recent.v1";
const AUTH_USER_KEY = "snip.auth.username";
const AUTH_PASS_KEY = "snip.auth.password";
const DEFAULT_USERNAME = import.meta.env.VITE_DEFAULT_AUTH_USERNAME ?? "admin";
const DEFAULT_PASSWORD = import.meta.env.VITE_DEFAULT_AUTH_PASSWORD ?? "admin";
const URL_TTL_DAYS = (() => {
  const parsed = Number(import.meta.env.VITE_URL_TTL_DAYS);
  return Number.isFinite(parsed) && parsed >= 1 ? Math.floor(parsed) : 30;
})();
const URL_TTL_DAYS_LABEL = `${URL_TTL_DAYS} ${URL_TTL_DAYS === 1 ? "day" : "days"}`;

type HealthState = "checking" | "online" | "degraded" | "offline";

const healthCopy: Record<HealthState, string> = {
  checking: "Checking API",
  online: "API online",
  degraded: "Cache degraded",
  offline: "API offline",
};

function readSession(key: string): string | null {
  try {
    return sessionStorage.getItem(key);
  } catch {
    return null;
  }
}

function writeSession(key: string, value: string) {
  try {
    sessionStorage.setItem(key, value);
  } catch {
    // Storage may be blocked in private browsing; the form still works.
  }
}

function loadRecent(): ShortLink[] {
  try {
    const raw = localStorage.getItem(RECENT_KEY);
    if (!raw) {
      return [];
    }
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) {
      return [];
    }
    return parsed
      .filter((item): item is ShortLink => {
        if (typeof item !== "object" || item === null) {
          return false;
        }
        const candidate = item as ShortLink;
        return (
          typeof candidate.shortUrl === "string" &&
          typeof candidate.actualUrl === "string" &&
          typeof candidate.createdAt === "string"
        );
      })
      .slice(0, 6);
  } catch {
    return [];
  }
}

function saveRecent(links: ShortLink[]) {
  try {
    localStorage.setItem(RECENT_KEY, JSON.stringify(links));
  } catch {
    // Non-critical: recent links are a convenience only.
  }
}

function normalizeInput(value: string): string {
  const trimmed = value.trim();
  if (!trimmed || /^https?:\/\//i.test(trimmed)) {
    return trimmed;
  }
  // Let users paste example.com or localhost:3000 without a scheme.
  if (/^[a-zA-Z][a-zA-Z\d+.-]*:\/\//.test(trimmed)) {
    return trimmed;
  }
  return `https://${trimmed}`;
}

function expiryDate(createdAt: string): string {
  const expiresAt = new Date(
    new Date(createdAt).getTime() + URL_TTL_DAYS * 24 * 60 * 60 * 1000,
  );
  return expiresAt.toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
    year: "numeric",
  });
}

export default function App() {
  const [url, setUrl] = useState("");
  const [username, setUsername] = useState(
    () => readSession(AUTH_USER_KEY) ?? DEFAULT_USERNAME,
  );
  const [password, setPassword] = useState(
    () => readSession(AUTH_PASS_KEY) ?? DEFAULT_PASSWORD,
  );
  const [showAuth, setShowAuth] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<ShortLink | null>(null);
  const [recent, setRecent] = useState<ShortLink[]>(loadRecent);
  const [copiedUrl, setCopiedUrl] = useState<string | null>(null);
  const [healthState, setHealthState] = useState<HealthState>("checking");

  useEffect(() => {
    writeSession(AUTH_USER_KEY, username);
  }, [username]);

  useEffect(() => {
    writeSession(AUTH_PASS_KEY, password);
  }, [password]);

  useEffect(() => {
    let active = true;

    const check = async () => {
      const health: Health | null = await fetchHealth();
      if (!active) {
        return;
      }
      if (health === null || health.status === "DOWN") {
        setHealthState("offline");
      } else if (health.status === "DEGRADED") {
        setHealthState("degraded");
      } else {
        setHealthState("online");
      }
    };

    void check();
    const interval = window.setInterval(() => {
      void check();
    }, 15_000);

    return () => {
      active = false;
      window.clearInterval(interval);
    };
  }, []);

  function addRecent(link: ShortLink) {
    setRecent((current) => {
      const next = [
        link,
        ...current.filter((entry) => entry.shortUrl !== link.shortUrl),
      ].slice(0, 6);
      saveRecent(next);
      return next;
    });
  }

  function removeRecent(shortUrl: string) {
    setRecent((current) => {
      const next = current.filter((entry) => entry.shortUrl !== shortUrl);
      saveRecent(next);
      return next;
    });
  }

  function clearRecent() {
    setRecent([]);
    saveRecent([]);
  }

  async function copy(value: string) {
    try {
      await navigator.clipboard.writeText(value);
      setCopiedUrl(value);
      window.setTimeout(() => {
        setCopiedUrl((current) => (current === value ? null : current));
      }, 1_800);
    } catch {
      window.prompt("Copy this link", value);
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const destination = normalizeInput(url);

    if (!destination) {
      setError("Paste a destination URL first.");
      return;
    }

    setLoading(true);
    setError(null);
    setCopiedUrl(null);

    try {
      const shortUrl = await generateShortUrl(destination, {
        username,
        password,
      });
      const link: ShortLink = {
        shortUrl,
        actualUrl: destination,
        createdAt: new Date().toISOString(),
      };
      setResult(link);
      addRecent(link);
      setUrl("");
    } catch (caught) {
      if (caught instanceof ApiError) {
        if (caught.status === 401) {
          setShowAuth(true);
          setError("Unauthorized. Check the API credentials below.");
        } else {
          setError(caught.errors[0]?.cause ?? caught.message);
        }
      } else {
        setError(
          `Could not reach the API at ${apiBaseUrl()}. Is the Docker stack running?`,
        );
      }
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="app">
      <div className="aurora aurora-a" aria-hidden="true" />
      <div className="aurora aurora-b" aria-hidden="true" />
      <div className="grid-overlay" aria-hidden="true" />

      <header className="topbar">
        <a className="brand" href="/" aria-label="Snip home">
          <span className="brand-mark">
            <IconLink size={18} />
          </span>
          <span className="brand-name">
            snip<span>.</span>
          </span>
        </a>
        <div className={`status status-${healthState}`} role="status">
          <span className="status-dot" />
          {healthCopy[healthState]}
        </div>
      </header>

      <main className="main">
        <section className="hero">
          <p className="eyebrow">
            <span className="eyebrow-dot" />
            Local-first URL shortener
          </p>
          <h1>
            Long links,
            <br />
            <span>beautifully short.</span>
          </h1>
          <p className="lede">
            Turn any public URL into a tidy six-character link. Every link
            expires after {URL_TTL_DAYS_LABEL}, automatically.
          </p>
        </section>

        <section className="panel">
          <form className="shorten-form" onSubmit={handleSubmit}>
            <div className="field-head">
              <label htmlFor="destination">Destination URL</label>
              <span className="field-meta">HTTP / HTTPS</span>
            </div>
            <div className={`input-row ${error ? "input-row-error" : ""}`}>
              <span className="input-icon">
                <IconLink size={19} />
              </span>
              <input
                id="destination"
                type="text"
                inputMode="url"
                autoComplete="off"
                autoCapitalize="none"
                spellCheck={false}
                placeholder="https://example.com/a/very/long/path"
                value={url}
                onChange={(event) => {
                  setUrl(event.target.value);
                  if (error) {
                    setError(null);
                  }
                }}
                aria-invalid={error ? "true" : "false"}
                aria-describedby="url-hint"
              />
              <button className="primary-button" type="submit" disabled={loading}>
                {loading ? (
                  <>
                    <span className="spinner" aria-hidden="true" />
                    Shortening
                  </>
                ) : (
                  <>
                    Shorten
                    <IconArrowRight size={18} />
                  </>
                )}
              </button>
            </div>
            <p id="url-hint" className="hint">
              Public links only. The destination is validated and the short link
              expires in {URL_TTL_DAYS_LABEL}.
            </p>
          </form>

          {error && (
            <div className="alert" role="alert">
              <IconAlert size={18} />
              <span>{error}</span>
            </div>
          )}

          {result && (
            <div className="result" aria-live="polite">
              <div className="result-top">
                <span className="result-badge">
                  <IconCheck size={14} />
                  Link ready
                </span>
                <span className="result-expiry">
                  <IconClock size={14} />
                  Expires {expiryDate(result.createdAt)}
                </span>
              </div>

              <a
                className="short-link"
                href={result.shortUrl}
                target="_blank"
                rel="noreferrer"
              >
                {result.shortUrl}
              </a>
              <p className="destination" title={result.actualUrl}>
                {result.actualUrl}
              </p>

              <div className="result-actions">
                <button
                  className="secondary-button"
                  type="button"
                  onClick={() => void copy(result.shortUrl)}
                >
                  {copiedUrl === result.shortUrl ? (
                    <IconCheck size={17} />
                  ) : (
                    <IconCopy size={17} />
                  )}
                  {copiedUrl === result.shortUrl ? "Copied" : "Copy link"}
                </button>
                <a
                  className="ghost-button"
                  href={result.shortUrl}
                  target="_blank"
                  rel="noreferrer"
                >
                  Open link
                  <IconExternal size={16} />
                </a>
              </div>
            </div>
          )}

          <div className="auth">
            <button
              className="auth-toggle"
              type="button"
              onClick={() => setShowAuth((current) => !current)}
              aria-expanded={showAuth}
            >
              <span className="auth-icon">
                <IconLock size={17} />
              </span>
              <span className="auth-copy">
                <span>API credentials</span>
                <span className="auth-sub">Basic auth for POST /v1/generate</span>
              </span>
              <span className="auth-user">{username || "not set"}</span>
              <IconChevron
                size={17}
                className={`chevron ${showAuth ? "chevron-open" : ""}`}
              />
            </button>

            {showAuth && (
              <div className="auth-panel">
                <div className="auth-fields">
                  <div className="field">
                    <label htmlFor="username">Username</label>
                    <input
                      id="username"
                      value={username}
                      onChange={(event) => setUsername(event.target.value)}
                      autoComplete="username"
                    />
                  </div>
                  <div className="field">
                    <label htmlFor="password">Password</label>
                    <input
                      id="password"
                      type="password"
                      value={password}
                      onChange={(event) => setPassword(event.target.value)}
                      autoComplete="current-password"
                    />
                  </div>
                </div>
                <p className="auth-note">
                  Kept in this browser session only. API:{" "}
                  <code>{apiBaseUrl()}</code>
                </p>
              </div>
            )}
          </div>
        </section>

        {recent.length > 0 && (
          <section className="recent">
            <div className="recent-head">
              <div>
                <p className="section-kicker">This browser</p>
                <h2>Recent links</h2>
              </div>
              <button className="text-button" type="button" onClick={clearRecent}>
                Clear all
              </button>
            </div>

            <ul className="recent-list">
              {recent.map((link) => (
                <li className="recent-row" key={link.shortUrl}>
                  <div className="recent-main">
                    <a
                      className="recent-short"
                      href={link.shortUrl}
                      target="_blank"
                      rel="noreferrer"
                    >
                      {link.shortUrl.replace(/^https?:\/\//, "")}
                    </a>
                    <span className="recent-destination" title={link.actualUrl}>
                      {link.actualUrl}
                    </span>
                  </div>
                  <div className="recent-actions">
                    <button
                      type="button"
                      onClick={() => void copy(link.shortUrl)}
                      aria-label={`Copy ${link.shortUrl}`}
                    >
                      {copiedUrl === link.shortUrl ? (
                        <IconCheck size={16} />
                      ) : (
                        <IconCopy size={16} />
                      )}
                    </button>
                    <a
                      href={link.shortUrl}
                      target="_blank"
                      rel="noreferrer"
                      aria-label={`Open ${link.shortUrl}`}
                    >
                      <IconExternal size={16} />
                    </a>
                    <button
                      type="button"
                      onClick={() => removeRecent(link.shortUrl)}
                      aria-label={`Remove ${link.shortUrl}`}
                    >
                      <IconTrash size={16} />
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          </section>
        )}
      </main>

      <footer className="footer">
        <span>Snip runs locally with Spark, PostgreSQL and Redis.</span>
        <span className="footer-dot" />
        <span>302 redirects · {URL_TTL_DAYS}-day retention</span>
      </footer>
    </div>
  );
}
