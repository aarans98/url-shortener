import {
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type KeyboardEvent,
} from "react";
import { apiBaseUrl, fetchHealth } from "./api";
import { AnalyticsPage } from "./AnalyticsPage";
import { CredentialsBlock } from "./CredentialsBlock";
import { GeneratorPanel } from "./GeneratorPanel";
import { formatExpiry, linkExpiry, URL_TTL_DAYS } from "./generator";
import {
  detectLanguage,
  isLanguage,
  messages,
  type Copy,
  type HealthState,
  type Language,
} from "./i18n";
import {
  IconCheck,
  IconChevron,
  IconCopy,
  IconExternal,
  IconGlobe,
  IconLink,
  IconMoon,
  IconSun,
  IconTrash,
  FlagID,
  FlagUS,
} from "./icons";
import { QrHistoryList } from "./QrHistoryList";
import {
  loadQrHistory,
  mergeQrHistory,
  saveQrHistory,
  toQrHistoryEntry,
} from "./qrHistory";
import { DEFAULT_QR_DESIGN, type QrDesign } from "./qrDesign";
import type { Health, QrHistoryEntry, ShortLink } from "./types";
import { isHttpUrl } from "./url";

const RECENT_KEY = "snip.recent.v1";
const AUTH_USER_KEY = "snip.auth.username";
const AUTH_PASS_KEY = "snip.auth.password";
const ANALYTICS_USER_KEY = "snip.analytics.username";
const ANALYTICS_PASS_KEY = "snip.analytics.password";
const THEME_KEY = "snip.theme";
const LANGUAGE_KEY = "snip.lang";
const TAB_KEY = "snip.tab.v1";
const DEFAULT_USERNAME = import.meta.env.VITE_DEFAULT_AUTH_USERNAME ?? "admin";
const DEFAULT_PASSWORD = import.meta.env.VITE_DEFAULT_AUTH_PASSWORD ?? "admin";

type Theme = "light" | "dark";
type TabId = "link" | "qr";
const TAB_IDS: TabId[] = ["link", "qr"];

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
  }
}

function initialTheme(): Theme {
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

function initialTab(): TabId {
  return readLocal(TAB_KEY) === "qr" ? "qr" : "link";
}

function isAnalyticsPath(pathname: string): boolean {
  return pathname.replace(/\/+$/, "") === "/analytics";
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
          isHttpUrl(candidate.shortUrl) &&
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
  }
}

const LANGUAGE_OPTIONS: { value: Language; label: string; Flag: typeof FlagUS }[] = [
  { value: "en", label: "English", Flag: FlagUS },
  { value: "id", label: "Bahasa Indonesia", Flag: FlagID },
];

function LanguageMenu({
  language,
  label,
  onChoose,
}: {
  language: Language;
  label: string;
  onChoose: (next: Language) => void;
}) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const optionRefs = useRef<(HTMLButtonElement | null)[]>([]);
  const focusOnOpen = useRef<number | null>(null);
  const activeIndex = Math.max(
    0,
    LANGUAGE_OPTIONS.findIndex((option) => option.value === language),
  );
  const current = LANGUAGE_OPTIONS[activeIndex];

  useEffect(() => {
    if (!open) {
      return;
    }
    function handlePointerDown(event: PointerEvent) {
      if (!rootRef.current?.contains(event.target as Node)) {
        setOpen(false);
      }
    }
    document.addEventListener("pointerdown", handlePointerDown);
    return () => document.removeEventListener("pointerdown", handlePointerDown);
  }, [open]);

  useEffect(() => {
    if (open && focusOnOpen.current !== null) {
      optionRefs.current[focusOnOpen.current]?.focus();
      focusOnOpen.current = null;
    }
  }, [open]);

  function close(returnFocus: boolean) {
    setOpen(false);
    if (returnFocus) {
      triggerRef.current?.focus();
    }
  }

  function choose(next: Language) {
    onChoose(next);
    close(true);
  }

  function handleTriggerKeyDown(event: KeyboardEvent<HTMLButtonElement>) {
    if (event.key === "Escape" && open) {
      event.preventDefault();
      close(false);
    } else if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      if (open) {
        optionRefs.current[activeIndex]?.focus();
      } else {
        focusOnOpen.current = activeIndex;
        setOpen(true);
      }
    }
  }

  function handleOptionKeyDown(
    event: KeyboardEvent<HTMLButtonElement>,
    index: number,
  ) {
    const count = LANGUAGE_OPTIONS.length;
    switch (event.key) {
      case "ArrowDown":
        event.preventDefault();
        optionRefs.current[(index + 1) % count]?.focus();
        break;
      case "ArrowUp":
        event.preventDefault();
        optionRefs.current[(index - 1 + count) % count]?.focus();
        break;
      case "Home":
        event.preventDefault();
        optionRefs.current[0]?.focus();
        break;
      case "End":
        event.preventDefault();
        optionRefs.current[count - 1]?.focus();
        break;
      case "Escape":
        event.preventDefault();
        close(true);
        break;
      case "Tab":
        setOpen(false);
        break;
    }
  }

  return (
    <div className="language-menu" ref={rootRef}>
      <button
        ref={triggerRef}
        className="language-trigger"
        type="button"
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-controls="language-listbox"
        onClick={() => setOpen((isOpen) => !isOpen)}
        onKeyDown={handleTriggerKeyDown}
      >
        <IconGlobe size={15} />
        <span className="visually-hidden">{label}</span>
        <current.Flag size={16} />
        <span className="language-current">{current.label}</span>
        <IconChevron size={14} className={`chevron ${open ? "chevron-open" : ""}`} />
      </button>
      <div
        id="language-listbox"
        className="language-list"
        role="listbox"
        aria-label={label}
        hidden={!open}
      >
        {LANGUAGE_OPTIONS.map((option, index) => (
          <button
            key={option.value}
            ref={(element) => {
              optionRefs.current[index] = element;
            }}
            className="language-option"
            type="button"
            role="option"
            aria-selected={option.value === language}
            onClick={() => choose(option.value)}
            onKeyDown={(event) => handleOptionKeyDown(event, index)}
          >
            <span className="language-option-name">
              <option.Flag size={16} />
              {option.label}
            </span>
            {option.value === language && <IconCheck size={14} />}
          </button>
        ))}
      </div>
    </div>
  );
}

export default function App() {
  const [theme, setTheme] = useState<Theme>(initialTheme);
  const [language, setLanguage] = useState<Language>(initialLanguage);
  const [tab, setTab] = useState<TabId>(initialTab);
  const [indicator, setIndicator] = useState({ x: 0, w: 0 });
  const [username, setUsername] = useState(
    () => readSession(AUTH_USER_KEY) ?? DEFAULT_USERNAME,
  );
  const [password, setPassword] = useState(
    () => readSession(AUTH_PASS_KEY) ?? DEFAULT_PASSWORD,
  );
  const [showAuth, setShowAuth] = useState(false);
  const [analyticsUsername, setAnalyticsUsername] = useState(
    () => readSession(ANALYTICS_USER_KEY) ?? "",
  );
  const [analyticsPassword, setAnalyticsPassword] = useState(
    () => readSession(ANALYTICS_PASS_KEY) ?? "",
  );
  const [showAnalyticsAuth, setShowAnalyticsAuth] = useState(false);
  const [recent, setRecent] = useState<ShortLink[]>(loadRecent);
  const [qrHistory, setQrHistory] = useState<QrHistoryEntry[]>(loadQrHistory);
  const [qrReopen, setQrReopen] = useState<ShortLink | null>(null);
  const [qrDesign, setQrDesign] = useState<QrDesign>(DEFAULT_QR_DESIGN);
  const [copiedUrl, setCopiedUrl] = useState<string | null>(null);
  const [healthState, setHealthState] = useState<HealthState>("checking");
  const tabRefs = useRef<(HTMLButtonElement | null)[]>([]);

  const analyticsRoute = isAnalyticsPath(window.location.pathname);
  const copy: Copy = messages[language];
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

  useLayoutEffect(() => {
    function measure() {
      const index = TAB_IDS.indexOf(tab);
      const element = tabRefs.current[index];
      if (element) {
        setIndicator({ x: element.offsetLeft, w: element.offsetWidth });
      }
    }
    measure();
    window.addEventListener("resize", measure);
    return () => window.removeEventListener("resize", measure);
  }, [tab, language]);

  function chooseTheme(next: Theme) {
    setTheme(next);
    writeLocal(THEME_KEY, next);
  }

  function chooseLanguage(next: Language) {
    setLanguage(next);
    writeLocal(LANGUAGE_KEY, next);
  }

  function chooseTab(next: TabId) {
    setTab(next);
    writeLocal(TAB_KEY, next);
  }

  function handleTabKeyDown(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    const count = TAB_IDS.length;
    let next: number;
    switch (event.key) {
      case "ArrowRight":
        next = (index + 1) % count;
        break;
      case "ArrowLeft":
        next = (index - 1 + count) % count;
        break;
      case "Home":
        next = 0;
        break;
      case "End":
        next = count - 1;
        break;
      default:
        return;
    }
    event.preventDefault();
    chooseTab(TAB_IDS[next]);
    tabRefs.current[next]?.focus();
  }

  useEffect(() => {
    writeSession(AUTH_USER_KEY, username);
  }, [username]);

  useEffect(() => {
    writeSession(AUTH_PASS_KEY, password);
  }, [password]);

  useEffect(() => {
    writeSession(ANALYTICS_USER_KEY, analyticsUsername);
  }, [analyticsUsername]);

  useEffect(() => {
    writeSession(ANALYTICS_PASS_KEY, analyticsPassword);
  }, [analyticsPassword]);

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

  function updateQrDesign(patch: Partial<QrDesign>) {
    setQrDesign((current) => ({ ...current, ...patch }));
  }

  function addQrHistory(link: ShortLink, design: QrDesign) {
    setQrHistory((current) => {
      const next = mergeQrHistory(current, toQrHistoryEntry(link, design));
      saveQrHistory(next);
      return next;
    });
  }

  function removeQrHistory(shortUrl: string) {
    setQrHistory((current) => {
      const next = current.filter((entry) => entry.shortUrl !== shortUrl);
      saveQrHistory(next);
      return next;
    });
  }

  function clearQrHistory() {
    setQrHistory([]);
    saveQrHistory([]);
  }

  function reopenQr(entry: QrHistoryEntry) {
    setQrReopen({
      shortUrl: entry.shortUrl,
      actualUrl: entry.actualUrl,
      createdAt: entry.createdAt,
      expiresAt: entry.expiresAt,
    });
    setQrDesign(entry.design ?? DEFAULT_QR_DESIGN);
    chooseTab("qr");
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
          <LanguageMenu
            language={language}
            label={copy.controls.language}
            onChoose={chooseLanguage}
          />
          <div className={`status status-${healthState}`} role="status">
            <span className="status-dot" />
            {copy.health[healthState]}
          </div>
        </div>
      </header>

      <main className={analyticsRoute ? "main main-wide" : "main"}>
        <section className="hero" hidden={analyticsRoute}>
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

        <section className="panel" hidden={analyticsRoute}>
          <div className="mode-tabs" role="tablist" aria-label={copy.tabs.aria}>
            <span
              className="mode-indicator"
              aria-hidden="true"
              style={{ transform: `translateX(${indicator.x}px)`, width: indicator.w }}
            />
            {TAB_IDS.map((id, index) => (
              <button
                key={id}
                ref={(element) => {
                  tabRefs.current[index] = element;
                }}
                id={`tab-${id}`}
                className="mode-tab"
                type="button"
                role="tab"
                aria-selected={tab === id}
                aria-controls={`panel-${id}`}
                tabIndex={tab === id ? 0 : -1}
                onClick={() => chooseTab(id)}
                onKeyDown={(event) => handleTabKeyDown(event, index)}
              >
                {copy.tabs[id]}
              </button>
            ))}
          </div>

          {TAB_IDS.map((id) => (
            <div
              key={id}
              id={`panel-${id}`}
              className="tab-panel"
              role="tabpanel"
              aria-labelledby={`tab-${id}`}
              hidden={tab !== id}
            >
              <GeneratorPanel
                mode={id}
                copy={copy}
                language={language}
                username={username}
                password={password}
                copiedUrl={copiedUrl}
                onCopy={(value) => void copyShortLink(value)}
                onCreated={(link, design) => {
                  addRecent(link);
                  if (id === "qr") addQrHistory(link, design);
                }}
                onUnauthorized={() => setShowAuth(true)}
                design={qrDesign}
                onDesignChange={updateQrDesign}
                pendingReopen={id === "qr" ? qrReopen : null}
                onReopenConsumed={() => setQrReopen(null)}
              />
              {id === "qr" && (
                <QrHistoryList
                  entries={qrHistory}
                  copy={copy}
                  language={language}
                  copiedUrl={copiedUrl}
                  onReopen={reopenQr}
                  onRemove={removeQrHistory}
                  onClear={clearQrHistory}
                  onCopy={(value) => void copyShortLink(value)}
                />
              )}
            </div>
          ))}

          {!analyticsRoute && (
            <CredentialsBlock
              copy={copy.auth}
              idPrefix="generator"
              apiBase={apiBaseUrl()}
              username={username}
              password={password}
              open={showAuth}
              onToggle={() => setShowAuth((current) => !current)}
              onUsernameChange={setUsername}
              onPasswordChange={setPassword}
            />
          )}
        </section>

        {recent.length > 0 && (
          <section className="recent" hidden={analyticsRoute}>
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
                    <span className="recent-expiry">
                      {copy.result.expires(
                        formatExpiry(linkExpiry(link), language),
                      )}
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
        {analyticsRoute && (
          <>
            <AnalyticsPage
              copy={copy}
              language={language}
              username={analyticsUsername}
              password={analyticsPassword}
              onUnauthorized={() => setShowAnalyticsAuth(true)}
            />
            <section className="panel">
              <CredentialsBlock
                copy={copy.adminAuth}
                idPrefix="admin"
                apiBase={apiBaseUrl()}
                username={analyticsUsername}
                password={analyticsPassword}
                open={showAnalyticsAuth}
                onToggle={() => setShowAnalyticsAuth((current) => !current)}
                onUsernameChange={setAnalyticsUsername}
                onPasswordChange={setAnalyticsPassword}
              />
            </section>
          </>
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
