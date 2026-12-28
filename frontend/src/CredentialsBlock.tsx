import type { Copy } from "./i18n";
import { IconChevron, IconLock } from "./icons";

type CredentialsBlockProps = {
  copy: Copy["auth"];
  idPrefix: string;
  apiBase: string;
  username: string;
  password: string;
  open: boolean;
  onToggle: () => void;
  onUsernameChange: (value: string) => void;
  onPasswordChange: (value: string) => void;
};

export function CredentialsBlock({
  copy,
  idPrefix,
  apiBase,
  username,
  password,
  open,
  onToggle,
  onUsernameChange,
  onPasswordChange,
}: CredentialsBlockProps) {
  return (
    <div className="auth">
      <button className="auth-toggle" type="button" onClick={onToggle} aria-expanded={open}>
        <span className="auth-icon">
          <IconLock size={17} />
        </span>
        <span className="auth-copy">
          <span>{copy.title}</span>
          <span className="auth-sub">{copy.sub}</span>
        </span>
        <span className="auth-user">{username || copy.notSet}</span>
        <IconChevron size={17} className={`chevron ${open ? "chevron-open" : ""}`} />
      </button>

      {open && (
        <div className="auth-panel">
          <div className="auth-fields">
            <div className="field">
              <label htmlFor={`${idPrefix}-username`}>{copy.username}</label>
              <input
                id={`${idPrefix}-username`}
                value={username}
                onChange={(event) => onUsernameChange(event.target.value)}
                autoComplete="username"
              />
            </div>
            <div className="field">
              <label htmlFor={`${idPrefix}-password`}>{copy.password}</label>
              <input
                id={`${idPrefix}-password`}
                type="password"
                value={password}
                onChange={(event) => onPasswordChange(event.target.value)}
                autoComplete="current-password"
              />
            </div>
          </div>
          <p className="auth-note">
            {copy.note}
            <code>{apiBase}</code>
          </p>
        </div>
      )}
    </div>
  );
}
