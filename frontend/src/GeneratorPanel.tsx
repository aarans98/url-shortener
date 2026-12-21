import { useEffect, useRef, useState, type FormEvent } from "react";
import { ApiError, apiBaseUrl, generateShortUrl } from "./api";
import {
  CUSTOM_CODE_MAX,
  DEFAULT_EXPIRY,
  EXPIRY_CHOICES,
  MAX_EXPIRY_DAYS,
  SHORT_PREFIX,
  URL_TTL_DAYS,
  DAY_MS,
  expiryFromChoice,
  fieldForEntity,
  formatExpiry,
  isValidDestination,
  linkExpiry,
  normalizeInput,
  toLocalInputValue,
  validateCustomCode,
  validateExpiry,
  type ExpiryChoice,
  type FieldErrors,
} from "./generator";
import type { Copy, Language } from "./i18n";
import {
  IconAlert,
  IconArrowRight,
  IconCheck,
  IconClock,
  IconCopy,
  IconExternal,
  IconLink,
} from "./icons";
import { QrDesignPanel } from "./QrDesignPanel";
import { QrPreview } from "./QrPreview";
import { isQrDesignBlocked, type QrDesign } from "./qrDesign";
import type { ShortLink } from "./types";

type GeneratorPanelProps = {
  mode: "link" | "qr";
  copy: Copy;
  language: Language;
  username: string;
  password: string;
  copiedUrl: string | null;
  onCopy: (value: string) => void;
  onCreated: (link: ShortLink, design: QrDesign) => void;
  onUnauthorized: () => void;
  design: QrDesign;
  onDesignChange: (patch: Partial<QrDesign>) => void;
  pendingReopen?: ShortLink | null;
  onReopenConsumed?: () => void;
};

export function GeneratorPanel({
  mode,
  copy,
  language,
  username,
  password,
  copiedUrl,
  onCopy,
  onCreated,
  onUnauthorized,
  design,
  onDesignChange,
  pendingReopen,
  onReopenConsumed,
}: GeneratorPanelProps) {
  const [url, setUrl] = useState("");
  const [customCode, setCustomCode] = useState("");
  const [expiryChoice, setExpiryChoice] = useState<ExpiryChoice>(DEFAULT_EXPIRY);
  const [customExpiry, setCustomExpiry] = useState("");
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<ShortLink | null>(null);
  const [loading, setLoading] = useState(false);
  const urlRef = useRef<HTMLInputElement>(null);
  const customCodeRef = useRef<HTMLInputElement>(null);
  const customExpiryRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (pendingReopen) {
      setResult(pendingReopen);
      setError(null);
      setFieldErrors({});
      onReopenConsumed?.();
    }
  }, [pendingReopen, onReopenConsumed]);

  const designBlocked = mode === "qr" && isQrDesignBlocked(design);
  const ttlLabel = copy.ttl(URL_TTL_DAYS);
  const expiryPreview = expiryFromChoice(expiryChoice, customExpiry, new Date());
  const expiryPreviewValid = !Number.isNaN(expiryPreview.getTime());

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

    if (mode === "qr" && isQrDesignBlocked(design)) {
      setError(copy.qrDesign.blockedSubmit);
      return;
    }

    setLoading(true);
    setError(null);
    setFieldErrors({});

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
      onCreated(link, design);
      setUrl("");
      setCustomCode("");
      setExpiryChoice(DEFAULT_EXPIRY);
      setCustomExpiry("");
    } catch (caught) {
      if (caught instanceof ApiError) {
        if (caught.status === 401) {
          onUnauthorized();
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
    <>
      <div className="generator-layout" data-mode={mode}>
        <div className="generator-input">
        <form className="shorten-form" onSubmit={handleSubmit}>
          <div className="field-head">
            <label htmlFor={`destination-${mode}`}>{copy.form.destination}</label>
            <span className="field-meta">{copy.form.meta}</span>
          </div>
          <div className={`input-row ${fieldErrors.url ? "input-row-error" : ""}`}>
            <span className="input-icon">
              <IconLink size={19} />
            </span>
            <input
              id={`destination-${mode}`}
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
                fieldErrors.url ? `url-hint-${mode} url-error-${mode}` : `url-hint-${mode}`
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
            <p id={`url-error-${mode}`} className="field-error" role="alert">
              {fieldErrors.url}
            </p>
          )}
          <p id={`url-hint-${mode}`} className="hint">
            {copy.form.hint(ttlLabel)}
          </p>

          <div className="options-grid">
            <div className={`field ${fieldErrors.customCode ? "field-invalid" : ""}`}>
              <div className="field-head">
                <label htmlFor={`custom-code-${mode}`}>{copy.form.customCode}</label>
                <span className="field-meta">
                  {copy.form.customCodeCount(customCode.trim().length)}
                </span>
              </div>
              <div className="code-input">
                <span className="code-prefix" aria-hidden="true">
                  {SHORT_PREFIX}
                </span>
                <input
                  id={`custom-code-${mode}`}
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
                      customCode: validateCustomCode(customCode.trim(), copy.errors),
                    }))
                  }
                  aria-invalid={fieldErrors.customCode ? "true" : "false"}
                  aria-describedby={
                    fieldErrors.customCode
                      ? `custom-code-hint-${mode} custom-code-error-${mode}`
                      : `custom-code-hint-${mode}`
                  }
                />
              </div>
              {fieldErrors.customCode && (
                <p id={`custom-code-error-${mode}`} className="field-error" role="alert">
                  {fieldErrors.customCode}
                </p>
              )}
              <p id={`custom-code-hint-${mode}`} className="hint">
                {copy.form.customCodeHelp}
              </p>
            </div>

            <div className={`field ${fieldErrors.expiry ? "field-invalid" : ""}`}>
              <span id={`expiry-label-${mode}`} className="field-label">
                {copy.form.expiry}
              </span>
              <div
                className="choice-group"
                role="radiogroup"
                aria-labelledby={`expiry-label-${mode}`}
              >
                {EXPIRY_CHOICES.map((choice) => (
                  <label className="choice" key={choice}>
                    <input
                      type="radio"
                      name={`expiry-${mode}`}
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
                  <label htmlFor={`custom-expiry-${mode}`}>
                    {copy.form.expiryCustomLabel}
                  </label>
                  <input
                    id={`custom-expiry-${mode}`}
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
                        ? `custom-expiry-hint-${mode} custom-expiry-error-${mode}`
                        : `custom-expiry-hint-${mode}`
                    }
                  />
                  <p id={`custom-expiry-hint-${mode}`} className="hint">
                    {copy.form.expiryHelp}
                  </p>
                </div>
              )}

              {expiryPreviewValid && (
                <p className="expiry-summary">
                  {copy.form.expirySummary(formatExpiry(expiryPreview, language))}
                </p>
              )}
              {fieldErrors.expiry && (
                <p id={`custom-expiry-error-${mode}`} className="field-error" role="alert">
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
        </div>
        <div className="generator-output">
        {result && (
          <div className="result" aria-live="polite">
            <div className="result-top">
              <span className="result-badge">
                <IconCheck size={14} />
                {copy.result.ready}
              </span>
              <span className="result-expiry">
                <IconClock size={14} />
                {copy.result.expires(formatExpiry(linkExpiry(result), language))}
              </span>
            </div>

            <div className="result-body">
              <div className="result-text">
                <a className="short-link" href={result.shortUrl} target="_blank" rel="noreferrer">
                  {result.shortUrl}
                </a>
                <p className="destination" title={result.actualUrl}>
                  {result.actualUrl}
                </p>

                <div className="result-actions">
                  <button
                    className="secondary-button"
                    type="button"
                    onClick={() => onCopy(result.shortUrl)}
                  >
                    {copiedUrl === result.shortUrl ? <IconCheck size={17} /> : <IconCopy size={17} />}
                    {copiedUrl === result.shortUrl ? copy.result.copied : copy.result.copy}
                  </button>
                  <a className="ghost-button" href={result.shortUrl} target="_blank" rel="noreferrer">
                    {copy.result.open}
                    <IconExternal size={16} />
                  </a>
                </div>
              </div>

              {mode === "qr" && (
                <QrPreview
                  shortUrl={result.shortUrl}
                  design={design}
                  blocked={designBlocked}
                  copy={copy.qr}
                />
              )}
            </div>
          </div>
        )}

        {mode === "qr" && !result && <div className="qr-slot">{copy.qr.empty}</div>}
        </div>
        {mode === "qr" && result && (
          <QrDesignPanel design={design} onChange={onDesignChange} copy={copy.qrDesign} />
        )}
      </div>
    </>
  );
}
