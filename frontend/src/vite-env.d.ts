/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE_URL?: string;
  readonly VITE_DEFAULT_AUTH_USERNAME?: string;
  readonly VITE_DEFAULT_AUTH_PASSWORD?: string;
  readonly VITE_URL_TTL_DAYS?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
