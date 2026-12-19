import { useRef, useState, type ChangeEvent } from "react";
import type { Copy } from "./i18n";
import {
  DEFAULT_QR_DESIGN,
  LOGO_MAX_BYTES,
  LOGO_TYPES,
  QR_CORNER_DOT_STYLES,
  QR_CORNER_SQUARE_STYLES,
  QR_DOT_STYLES,
  QR_GRADIENT_DIRECTIONS,
  QR_PRESET_IDS,
  QR_PRESETS,
  checkQrDesign,
  type QrCornerDotStyle,
  type QrCornerSquareStyle,
  type QrDesign,
  type QrDotStyle,
  type QrGradientDirection,
} from "./qrDesign";

const DEFAULT_GRADIENT_END = "#7c3aed";

type QrDesignPanelProps = {
  design: QrDesign;
  onChange: (patch: Partial<QrDesign>) => void;
  copy: Copy["qrDesign"];
};

type ChoicesProps<T extends string> = {
  name: string;
  label: string;
  options: T[];
  labels: Record<T, string>;
  value: T;
  onSelect: (value: T) => void;
};

function Choices<T extends string>({ name, label, options, labels, value, onSelect }: ChoicesProps<T>) {
  return (
    <div className="field">
      <span id={`${name}-label`} className="field-label">
        {label}
      </span>
      <div className="choice-group" role="radiogroup" aria-labelledby={`${name}-label`}>
        {options.map((option) => (
          <label className="choice" key={option}>
            <input
              type="radio"
              name={name}
              value={option}
              checked={value === option}
              onChange={() => onSelect(option)}
            />
            <span>{labels[option]}</span>
          </label>
        ))}
      </div>
    </div>
  );
}

export function QrDesignPanel({ design, onChange, copy }: QrDesignPanelProps) {
  const errors = checkQrDesign(design);
  const [logoError, setLogoError] = useState<string | null>(null);
  const logoInputRef = useRef<HTMLInputElement>(null);

  function readLogo(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;
    if (!LOGO_TYPES.includes(file.type)) {
      setLogoError(copy.logoType);
      return;
    }
    if (file.size > LOGO_MAX_BYTES) {
      setLogoError(copy.logoTooLarge);
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      setLogoError(null);
      onChange({ logo: String(reader.result) });
    };
    reader.onerror = () => setLogoError(copy.logoFailed);
    reader.readAsDataURL(file);
  }

  function colorError(field: "foreground" | "background" | "gradientEnd") {
    return errors[field] ? copy.errors.hex : null;
  }

  const contrastMessage =
    errors.contrast !== undefined ? copy.errors.contrast(errors.contrast.toFixed(2)) : null;

  return (
    <section className="qr-design" aria-labelledby="qr-design-title">
      <div className="qr-design-head">
        <h2 id="qr-design-title">{copy.title}</h2>
        <button
          className="ghost-button"
          type="button"
          onClick={() => onChange(DEFAULT_QR_DESIGN)}
        >
          {copy.reset}
        </button>
      </div>

      <div className="qr-presets" role="group" aria-label={copy.presetsLabel}>
        {QR_PRESET_IDS.map((id) => {
          const preset = QR_PRESETS[id];
          return (
            <button
              className="qr-preset"
              type="button"
              key={id}
              onClick={() => onChange(preset)}
            >
              <span
                className="qr-preset-swatch"
                aria-hidden="true"
                style={{ background: preset.background }}
              >
                <span style={{ background: preset.foreground }} />
              </span>
              {copy.presets[id]}
            </button>
          );
        })}
      </div>

      <div className="qr-design-grid">
        <div className="field">
          <div className="field-head">
            <label htmlFor="qr-foreground">{copy.foreground}</label>
            <span className="field-meta">{copy.colorHint}</span>
          </div>
          <div className="color-row">
            <input
              className="color-swatch"
              type="color"
              aria-label={copy.foreground}
              value={errors.foreground ? "#000000" : design.foreground}
              onChange={(event) => onChange({ foreground: event.target.value })}
            />
            <input
              id="qr-foreground"
              type="text"
              spellCheck={false}
              autoComplete="off"
              value={design.foreground}
              aria-invalid={errors.foreground ? "true" : "false"}
              onChange={(event) => onChange({ foreground: event.target.value.trim() })}
            />
          </div>
          {colorError("foreground") && (
            <p className="field-error" role="alert">
              {copy.errors.hex}
            </p>
          )}
        </div>

        <div className="field">
          <div className="field-head">
            <label htmlFor="qr-background">{copy.background}</label>
            <span className="field-meta">{copy.colorHint}</span>
          </div>
          <div className="color-row">
            <input
              className="color-swatch"
              type="color"
              aria-label={copy.background}
              value={errors.background ? "#ffffff" : design.background}
              onChange={(event) => onChange({ background: event.target.value })}
            />
            <input
              id="qr-background"
              type="text"
              spellCheck={false}
              autoComplete="off"
              value={design.background}
              aria-invalid={errors.background ? "true" : "false"}
              onChange={(event) => onChange({ background: event.target.value.trim() })}
            />
          </div>
          {colorError("background") && (
            <p className="field-error" role="alert">
              {copy.errors.hex}
            </p>
          )}
        </div>

        {contrastMessage && (
          <p className="field-error qr-design-wide" role="alert">
            {contrastMessage}
          </p>
        )}

        <Choices<QrDotStyle>
          name="qr-dot-style"
          label={copy.dotStyle}
          options={QR_DOT_STYLES}
          labels={copy.dotStyles}
          value={design.dotStyle}
          onSelect={(dotStyle) => onChange({ dotStyle })}
        />

        <Choices<QrCornerSquareStyle>
          name="qr-corner-square"
          label={copy.cornerSquareStyle}
          options={QR_CORNER_SQUARE_STYLES}
          labels={copy.cornerSquareStyles}
          value={design.cornerSquareStyle}
          onSelect={(cornerSquareStyle) => onChange({ cornerSquareStyle })}
        />

        <Choices<QrCornerDotStyle>
          name="qr-corner-dot"
          label={copy.cornerDotStyle}
          options={QR_CORNER_DOT_STYLES}
          labels={copy.cornerDotStyles}
          value={design.cornerDotStyle}
          onSelect={(cornerDotStyle) => onChange({ cornerDotStyle })}
        />

        <div className="field qr-design-wide">
          <span className="field-label">{copy.gradient}</span>
          <div className="choice-group">
            <label className="choice">
              <input
                type="checkbox"
                checked={design.gradient !== null}
                onChange={(event) =>
                  onChange({
                    gradient: event.target.checked
                      ? { end: DEFAULT_GRADIENT_END, direction: "vertical" }
                      : null,
                  })
                }
              />
              <span>{copy.gradientToggle}</span>
            </label>
          </div>
          {design.gradient && (
            <div className="color-row">
              <input
                className="color-swatch"
                type="color"
                aria-label={copy.gradientEnd}
                value={errors.gradientEnd ? "#000000" : design.gradient.end}
                onChange={(event) =>
                  onChange({ gradient: { ...design.gradient!, end: event.target.value } })
                }
              />
              <input
                type="text"
                aria-label={copy.gradientEnd}
                spellCheck={false}
                autoComplete="off"
                value={design.gradient.end}
                aria-invalid={errors.gradientEnd ? "true" : "false"}
                onChange={(event) =>
                  onChange({ gradient: { ...design.gradient!, end: event.target.value.trim() } })
                }
              />
            </div>
          )}
          {design.gradient && colorError("gradientEnd") && (
            <p className="field-error" role="alert">
              {copy.errors.hex}
            </p>
          )}
          {design.gradient && (
            <Choices<QrGradientDirection>
              name="qr-gradient-direction"
              label={copy.gradientDirection}
              options={QR_GRADIENT_DIRECTIONS}
              labels={copy.directions}
              value={design.gradient.direction}
              onSelect={(direction) =>
                onChange({ gradient: { ...design.gradient!, direction } })
              }
            />
          )}
        </div>

        <div className="field qr-design-wide">
          <span className="field-label">{copy.logo}</span>
          <p className="hint">{copy.logoHint}</p>
          <div className="qr-logo-row">
            {design.logo && (
              <img className="qr-logo-thumb" src={design.logo} alt="" />
            )}
            <button
              className="secondary-button"
              type="button"
              onClick={() => logoInputRef.current?.click()}
            >
              {copy.logoChoose}
            </button>
            {design.logo && (
              <button
                className="ghost-button"
                type="button"
                onClick={() => onChange({ logo: null })}
              >
                {copy.logoRemove}
              </button>
            )}
            <input
              ref={logoInputRef}
              type="file"
              accept={LOGO_TYPES.join(",")}
              hidden
              onChange={readLogo}
            />
          </div>
          {logoError && (
            <p className="field-error" role="alert">
              {logoError}
            </p>
          )}
        </div>
      </div>
    </section>
  );
}
