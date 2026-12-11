import { useEffect, useState, type FormEvent } from "react";
import { ApiError, apiBaseUrl, fetchHealth, generateShortUrl } from "./api";
import {
  dateLocale,
  detectLanguage,
  isLanguage,
  messages,
  type HealthState,
  type Language,
} from "./i18n";
import {
  IconAlert,
  IconArrowRight,
  IconCheck,
  IconChevron,
  IconClock,
  IconCopy,
  IconExternal,
  IconGlobe,
  IconLink,
  IconLock,
  IconMoon,
  IconSun,
  IconTrash,
} from "./icons";
import type { Health, ShortLink } from "./types";

const RECENT_KEY = "snip.recent.v1";
const AUTH_USER_KEY = "snip.auth.username";
const AUTH_PASS_KEY = "snip.auth.password";
const THEME_KEY = "snip.theme";
const LANGUAGE_KEY = "snip.lang";
const DEFAULT_USERNAME = import.meta.env.VITE_DEFAULT_AUTH_USERNAME ?? "admin";
const DEFAULT_PASSWORD = import.meta.env.VITE_DEFAULT_AUTH_PASSWORD ?? "admin";
const URL_TTL_DAYS = (() => {
  const parsed = Number(import.meta.env.VITE_URL_TTL_DAYS);
  return Number.isFinite(parsed) && parsed >= 1 ? Math.floor(parsed) : 30;
})();

type Theme = "light" | "dark";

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

function readLocal(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function writeLocal(key: string, value: string) {
  try {
    localStorage.setItem(key, value);
  } catch {
    // Preferences are a convenience; the UI still works without storage.
  }
}

function initialTheme(): Theme {
  // index.html sets data-theme before paint to avoid a flash of the wrong theme.
  const fromDocument = document.documentElement.dataset.theme;
  if (fromDocument === "light" || fromDocument === "dark") {
    return fromDocument;
  }
  const stored = readLocal(THEME_KEY);
  if (stored === "light" || stored === "dark") {
    return stored;
  }
  return window.matchMedia("(prefers-color-scheme: light)").matches
    ? "light"
    : "dark";
}

function initialLanguage(): Language {
  const stored = readLocal(LANGUAGE_KEY);
  return isLanguage(stored) ? stored : detectLanguage();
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

function expiryDate(createdAt: string, locale: string): string {
  const expiresAt = new Date(
    new Date(createdAt).getTime() + URL_TTL_DAYS * 24 * 60 * 60 * 1000,
  );
  return expiresAt.toLocaleDateString(locale, {
    month: "short",
    day: "numeric",
    year: "numeric",
  });
}

export default function App() {
  const [theme, setTheme] = useState<Theme>(initialTheme);
  const [language, setLanguage] = useState<Language>(initialLanguage);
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

  const copy = messages[language];
  const ttlLabel = copy.ttl(URL_TTL_DAYS);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    document.documentElement.style.colorScheme = theme;
    const themeColor = document.querySelector('meta[name="theme-color"]');
    themeColor?.setAttribute(
      "content",
      theme === "light" ? "#f4f5fb" : "#080b14",
    );
  }, [theme]);

  useEffect(() => {
    document.documentElement.lang = language;
    document.title = copy.meta.title;
    const description = document.querySelector('meta[name="description"]');
    description?.setAttribute("content", copy.meta.description);
  }, [language, copy]);

  function chooseTheme(next: Theme) {
    setTheme(next);
    writeLocal(THEME_KEY, next);
  }

  function chooseLanguage(next: Language) {
    setLanguage(next);
    writeLocal(LANGUAGE_KEY, next);
  }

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

  async function copyShortLink(value: string) {
    try {
      await navigator.clipboard.writeText(value);
      setCopiedUrl(value);
      window.setTimeout(() => {
        setCopiedUrl((current) => (current === value ? null : current));
      }, 1_800);
    } catch {
      window.prompt(copy.errors.copy, value);
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const destination = normalizeInput(url);

    if (!destination) {
      setError(copy.errors.empty);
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
          setError(copy.errors.unauthorized);
        } else {
          setError(caught.errors[0]?.cause ?? caught.message);
        }
      } else {
        setError(copy.errors.unreachable(apiBaseUrl()));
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
        <a className="brand" href="/" aria-label={copy.brandHome}>
          <span className="brand-mark">
            <IconLink size={18} />
          </span>
          <span className="brand-name">
            snip<span>.</span>
          </span>
        </a>
        <div className="topbar-actions">
          <div
            className="segmented"
            role="group"
            aria-label={copy.controls.theme}
          >
            <button
              className="segmented-button"
              type="button"
              aria-pressed={theme === "light"}
              aria-label={copy.controls.light}
              title={copy.controls.light}
              onClick={() => chooseTheme("light")}
            >
              <IconSun size={16} />
            </button>
            <button
              className="segmented-button"
              type="button"
              aria-pressed={theme === "dark"}
              aria-label={copy.controls.dark}
              title={copy.controls.dark}
              onClick={() => chooseTheme("dark")}
            >
              <IconMoon size={16} />
            </button>
          </div>
          <label className="language-control">
            <IconGlobe size={15} />
            <span className="visually-hidden">{copy.controls.language}</span>
            <select
              value={language}
              onChange={(event) =>
                chooseLanguage(event.target.value === "id" ? "id" : "en")
              }
            >
              <option value="en">English</option>
              <option value="id">Bahasa Indonesia</option>
            </select>
            <IconChevron size={14} className="language-chevron" />
          </label>
          <div className={`status status-${healthState}`} role="status">
            <span className="status-dot" />
            {copy.health[healthState]}
          </div>
        </div>
      </header>

      <main className="main">
        <section className="hero">
          <p className="eyebrow">
            <span className="eyebrow-dot" />
            {copy.hero.eyebrow}
          </p>
          <h1>
            {copy.hero.line1}
            <br />
            <span>{copy.hero.highlight}</span>
          </h1>
          <p className="lede">{copy.hero.lede(ttlLabel)}</p>
        </section>

        <section className="panel">
          <form className="shorten-form" onSubmit={handleSubmit}>
            <div className="field-head">
              <label htmlFor="destination">{copy.form.destination}</label>
              <span className="field-meta">{copy.form.meta}</span>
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
                    {copy.form.shortening}
                  </>
                ) : (
                  <>
                    {copy.form.submit}
                    <IconArrowRight size={18} />
                  </>
                )}
              </button>
            </div>
            <p id="url-hint" className="hint">
              {copy.form.hint(ttlLabel)}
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
                  {copy.result.ready}
                </span>
                <span className="result-expiry">
                  <IconClock size={14} />
                  {copy.result.expires(
                    expiryDate(result.createdAt, dateLocale(language)),
                  )}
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
                  onClick={() => void copyShortLink(result.shortUrl)}
                >
                  {copiedUrl === result.shortUrl ? (
                    <IconCheck size={17} />
                  ) : (
                    <IconCopy size={17} />
                  )}
                  {copiedUrl === result.shortUrl
                    ? copy.result.copied
                    : copy.result.copy}
                </button>
                <a
                  className="ghost-button"
                  href={result.shortUrl}
                  target="_blank"
                  rel="noreferrer"
                >
                  {copy.result.open}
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
                <span>{copy.auth.title}</span>
                <span className="auth-sub">{copy.auth.sub}</span>
              </span>
              <span className="auth-user">{username || copy.auth.notSet}</span>
              <IconChevron
                size={17}
                className={`chevron ${showAuth ? "chevron-open" : ""}`}
              />
            </button>

            {showAuth && (
              <div className="auth-panel">
                <div className="auth-fields">
                  <div className="field">
                    <label htmlFor="username">{copy.auth.username}</label>
                    <input
                      id="username"
                      value={username}
                      onChange={(event) => setUsername(event.target.value)}
                      autoComplete="username"
                    />
                  </div>
                  <div className="field">
                    <label htmlFor="password">{copy.auth.password}</label>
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
                  {copy.auth.note}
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
                <p className="section-kicker">{copy.recent.kicker}</p>
                <h2>{copy.recent.title}</h2>
              </div>
              <button className="text-button" type="button" onClick={clearRecent}>
                {copy.recent.clear}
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
                      onClick={() => void copyShortLink(link.shortUrl)}
                      aria-label={copy.aria.copy(link.shortUrl)}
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
                      aria-label={copy.aria.open(link.shortUrl)}
                    >
                      <IconExternal size={16} />
                    </a>
                    <button
                      type="button"
                      onClick={() => removeRecent(link.shortUrl)}
                      aria-label={copy.aria.remove(link.shortUrl)}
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
        <span>{copy.footer.local}</span>
        <span className="footer-dot" />
        <span>{copy.footer.retention(URL_TTL_DAYS)}</span>
      </footer>
    </div>
  );
}
