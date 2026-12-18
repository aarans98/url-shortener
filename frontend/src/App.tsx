import {
  useEffect,
  useRef,
  useState,
  type FormEvent,
  type KeyboardEvent,
} from "react";
import { ApiError, apiBaseUrl, fetchHealth, generateShortUrl } from "./api";
import {
  dateLocale,
  detectLanguage,
  isLanguage,
  messages,
  type Copy,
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
  FlagID,
  FlagUS,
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

function isValidDestination(value: string): boolean {
  try {
    const parsed = new URL(value);
    return (
      (parsed.protocol === "http:" || parsed.protocol === "https:") &&
      (parsed.hostname === "localhost" || parsed.hostname.includes("."))
    );
  } catch {
    return false;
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

type ExpiryChoice = "1" | "7" | "30" | "custom";
type FieldErrors = { url?: string; customCode?: string; expiry?: string };

const DAY_MS = 24 * 60 * 60 * 1000;
const MAX_EXPIRY_DAYS = 30;
const CUSTOM_CODE_MAX = 64;
const CUSTOM_CODE_PATTERN = /^[A-Za-z0-9][A-Za-z0-9_-]{3,63}$/;
const RESERVED_CODES = new Set([
  "health",
  "metrics",
  "v1",
  "api",
  "assets",
  "favicon.ico",
  "robots.txt",
]);
const DEFAULT_EXPIRY: ExpiryChoice = "30";
const EXPIRY_CHOICES: ExpiryChoice[] = ["1", "7", "30", "custom"];
const SHORT_PREFIX = apiBaseUrl().replace(/^https?:\/\//, "") + "/";

function validateCustomCode(
  value: string,
  errors: Copy["errors"],
): string | undefined {
  if (!value) {
    return undefined;
  }
  if (RESERVED_CODES.has(value.toLowerCase())) {
    return errors.codeReserved;
  }
  if (value.length < 4 || value.length > CUSTOM_CODE_MAX) {
    return errors.codeLength;
  }
  if (!CUSTOM_CODE_PATTERN.test(value)) {
    return errors.codeChars;
  }
  return undefined;
}

function expiryFromChoice(
  choice: ExpiryChoice,
  customValue: string,
  now: Date,
): Date {
  if (choice === "custom") {
    return new Date(customValue);
  }
  const days = choice === DEFAULT_EXPIRY ? URL_TTL_DAYS : Number(choice);
  return new Date(now.getTime() + days * DAY_MS);
}

function validateExpiry(
  choice: ExpiryChoice,
  customValue: string,
  now: Date,
  errors: Copy["errors"],
): string | undefined {
  if (choice !== "custom") {
    return undefined;
  }
  const date = new Date(customValue);
  if (Number.isNaN(date.getTime())) {
    return errors.expiryInvalid;
  }
  if (date.getTime() <= now.getTime()) {
    return errors.expiryPast;
  }
  if (date.getTime() > now.getTime() + MAX_EXPIRY_DAYS * DAY_MS) {
    return errors.expiryTooLate;
  }
  return undefined;
}

function toLocalInputValue(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function formatExpiry(date: Date, language: Language): string {
  return date.toLocaleString(dateLocale(language), {
    day: "numeric",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function linkExpiry(link: ShortLink): Date {
  return link.expiresAt
    ? new Date(link.expiresAt)
    : new Date(new Date(link.createdAt).getTime() + URL_TTL_DAYS * DAY_MS);
}

function fieldForEntity(entity: string | undefined): keyof FieldErrors | undefined {
  if (entity === "url") {
    return "url";
  }
  if (entity === "short_code") {
    return "customCode";
  }
  if (entity === "expires_at") {
    return "expiry";
  }
  return undefined;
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
  const [url, setUrl] = useState("");
  const [username, setUsername] = useState(
    () => readSession(AUTH_USER_KEY) ?? DEFAULT_USERNAME,
  );
  const [password, setPassword] = useState(
    () => readSession(AUTH_PASS_KEY) ?? DEFAULT_PASSWORD,
  );
  const [showAuth, setShowAuth] = useState(false);
  const [loading, setLoading] = useState(false);
  const [customCode, setCustomCode] = useState("");
  const [expiryChoice, setExpiryChoice] = useState<ExpiryChoice>(DEFAULT_EXPIRY);
  const [customExpiry, setCustomExpiry] = useState("");
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<ShortLink | null>(null);
  const [recent, setRecent] = useState<ShortLink[]>(loadRecent);
  const [copiedUrl, setCopiedUrl] = useState<string | null>(null);
  const [healthState, setHealthState] = useState<HealthState>("checking");
  const urlRef = useRef<HTMLInputElement>(null);
  const customCodeRef = useRef<HTMLInputElement>(null);
  const customExpiryRef = useRef<HTMLInputElement>(null);

  const copy = messages[language];
  const ttlLabel = copy.ttl(URL_TTL_DAYS);
  const expiryPreview = expiryFromChoice(expiryChoice, customExpiry, new Date());
  const expiryPreviewValid = !Number.isNaN(expiryPreview.getTime());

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

  function focusField(field: keyof FieldErrors) {
    const target = {
      url: urlRef,
      customCode: customCodeRef,
      expiry: customExpiryRef,
    }[field];
    target.current?.focus();
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const destination = normalizeInput(url);
    const code = customCode.trim();
    const now = new Date();

    const errors: FieldErrors = {
      url: !destination
        ? copy.errors.empty
        : isValidDestination(destination)
          ? undefined
          : copy.errors.invalidUrl,
      customCode: validateCustomCode(code, copy.errors),
      expiry: validateExpiry(expiryChoice, customExpiry, now, copy.errors),
    };

    if (errors.url || errors.customCode || errors.expiry) {
      setFieldErrors(errors);
      setError(null);
      focusField(
        errors.url ? "url" : errors.customCode ? "customCode" : "expiry",
      );
      return;
    }

    setLoading(true);
    setError(null);
    setFieldErrors({});
    setCopiedUrl(null);

    const expiry = expiryFromChoice(expiryChoice, customExpiry, now);

    try {
      const shortUrl = await generateShortUrl(
        destination,
        { username, password },
        {
          customCode: code || undefined,
          expiresAt:
            expiryChoice === DEFAULT_EXPIRY
              ? undefined
              : Math.floor(expiry.getTime() / 1000),
        },
      );
      const link: ShortLink = {
        shortUrl,
        actualUrl: destination,
        createdAt: new Date().toISOString(),
        expiresAt: expiry.toISOString(),
      };
      setResult(link);
      addRecent(link);
      setUrl("");
      setCustomCode("");
      setExpiryChoice(DEFAULT_EXPIRY);
      setCustomExpiry("");
    } catch (caught) {
      if (caught instanceof ApiError) {
        if (caught.status === 401) {
          setShowAuth(true);
          setError(copy.errors.unauthorized);
        } else {
          const item = caught.errors[0];
          const message = item?.cause ?? caught.message;
          const field = fieldForEntity(item?.entity);
          if (field) {
            setFieldErrors({ [field]: message });
            focusField(field);
          } else {
            setError(message);
          }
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
            <div
              className={`input-row ${fieldErrors.url ? "input-row-error" : ""}`}
            >
              <span className="input-icon">
                <IconLink size={19} />
              </span>
              <input
                id="destination"
                ref={urlRef}
                type="text"
                inputMode="url"
                autoComplete="off"
                autoCapitalize="none"
                spellCheck={false}
                placeholder="https://example.com/a/very/long/path"
                value={url}
                onChange={(event) => {
                  setUrl(event.target.value);
                  if (fieldErrors.url) {
                    setFieldErrors((current) => ({ ...current, url: undefined }));
                  }
                }}
                aria-invalid={fieldErrors.url ? "true" : "false"}
                aria-describedby={
                  fieldErrors.url ? "url-hint url-error" : "url-hint"
                }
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
            {fieldErrors.url && (
              <p id="url-error" className="field-error" role="alert">
                {fieldErrors.url}
              </p>
            )}
            <p id="url-hint" className="hint">
              {copy.form.hint(ttlLabel)}
            </p>

            <div className="options-grid">
              <div className={`field ${fieldErrors.customCode ? "field-invalid" : ""}`}>
                <div className="field-head">
                  <label htmlFor="custom-code">{copy.form.customCode}</label>
                  <span className="field-meta">
                    {copy.form.customCodeCount(customCode.trim().length)}
                  </span>
                </div>
                <div className="code-input">
                  <span className="code-prefix" aria-hidden="true">
                    {SHORT_PREFIX}
                  </span>
                  <input
                    id="custom-code"
                    ref={customCodeRef}
                    type="text"
                    autoComplete="off"
                    autoCapitalize="none"
                    spellCheck={false}
                    maxLength={CUSTOM_CODE_MAX}
                    value={customCode}
                    onChange={(event) => {
                      setCustomCode(event.target.value);
                      if (fieldErrors.customCode) {
                        setFieldErrors((current) => ({
                          ...current,
                          customCode: undefined,
                        }));
                      }
                    }}
                    onBlur={() =>
                      setFieldErrors((current) => ({
                        ...current,
                        customCode: validateCustomCode(
                          customCode.trim(),
                          copy.errors,
                        ),
                      }))
                    }
                    aria-invalid={fieldErrors.customCode ? "true" : "false"}
                    aria-describedby={
                      fieldErrors.customCode
                        ? "custom-code-hint custom-code-error"
                        : "custom-code-hint"
                    }
                  />
                </div>
                {fieldErrors.customCode && (
                  <p id="custom-code-error" className="field-error" role="alert">
                    {fieldErrors.customCode}
                  </p>
                )}
                <p id="custom-code-hint" className="hint">
                  {copy.form.customCodeHelp}
                </p>
              </div>

              <div className={`field ${fieldErrors.expiry ? "field-invalid" : ""}`}>
                <span id="expiry-label" className="field-label">
                  {copy.form.expiry}
                </span>
                <div
                  className="choice-group"
                  role="radiogroup"
                  aria-labelledby="expiry-label"
                >
                  {EXPIRY_CHOICES.map((choice) => (
                    <label className="choice" key={choice}>
                      <input
                        type="radio"
                        name="expiry"
                        value={choice}
                        checked={expiryChoice === choice}
                        onChange={() => {
                          setExpiryChoice(choice);
                          if (fieldErrors.expiry) {
                            setFieldErrors((current) => ({
                              ...current,
                              expiry: undefined,
                            }));
                          }
                        }}
                      />
                      <span>
                        {choice === "custom"
                          ? copy.form.expiryCustom
                          : copy.ttl(Number(choice))}
                      </span>
                    </label>
                  ))}
                </div>

                {expiryChoice === "custom" && (
                  <div className="field">
                    <label htmlFor="custom-expiry">
                      {copy.form.expiryCustomLabel}
                    </label>
                    <input
                      id="custom-expiry"
                      ref={customExpiryRef}
                      type="datetime-local"
                      min={toLocalInputValue(new Date())}
                      max={toLocalInputValue(
                        new Date(Date.now() + MAX_EXPIRY_DAYS * DAY_MS),
                      )}
                      value={customExpiry}
                      onChange={(event) => {
                        setCustomExpiry(event.target.value);
                        if (fieldErrors.expiry) {
                          setFieldErrors((current) => ({
                            ...current,
                            expiry: undefined,
                          }));
                        }
                      }}
                      onBlur={() =>
                        setFieldErrors((current) => ({
                          ...current,
                          expiry: validateExpiry(
                            expiryChoice,
                            customExpiry,
                            new Date(),
                            copy.errors,
                          ),
                        }))
                      }
                      aria-invalid={fieldErrors.expiry ? "true" : "false"}
                      aria-describedby={
                        fieldErrors.expiry
                          ? "custom-expiry-hint custom-expiry-error"
                          : "custom-expiry-hint"
                      }
                    />
                    <p id="custom-expiry-hint" className="hint">
                      {copy.form.expiryHelp}
                    </p>
                  </div>
                )}

                {expiryPreviewValid && (
                  <p className="expiry-summary">
                    {copy.form.expirySummary(
                      formatExpiry(expiryPreview, language),
                    )}
                  </p>
                )}
                {fieldErrors.expiry && (
                  <p id="custom-expiry-error" className="field-error" role="alert">
                    {fieldErrors.expiry}
                  </p>
                )}
              </div>
            </div>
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
                    formatExpiry(linkExpiry(result), language),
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
      </main>

      <footer className="footer">
        <span>{copy.footer.local}</span>
        <span className="footer-dot" />
        <span>{copy.footer.retention(URL_TTL_DAYS)}</span>
      </footer>
    </div>
  );
}
