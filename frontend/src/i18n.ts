export type Language = "en" | "id";

export type HealthState = "checking" | "online" | "degraded" | "offline";

export type Copy = {
  meta: {
    title: string;
    description: string;
  };
  controls: {
    theme: string;
    light: string;
    dark: string;
    language: string;
  };
  health: Record<HealthState, string>;
  brandHome: string;
  ttl: (days: number) => string;
  hero: {
    eyebrow: string;
    line1: string;
    highlight: string;
    lede: (ttl: string) => string;
  };
  form: {
    destination: string;
    meta: string;
    submit: string;
    shortening: string;
    hint: (ttl: string) => string;
  };
  errors: {
    empty: string;
    unauthorized: string;
    unreachable: (api: string) => string;
    copy: string;
  };
  result: {
    ready: string;
    expires: (date: string) => string;
    copy: string;
    copied: string;
    open: string;
  };
  auth: {
    title: string;
    sub: string;
    notSet: string;
    username: string;
    password: string;
    note: string;
  };
  recent: {
    kicker: string;
    title: string;
    clear: string;
  };
  footer: {
    local: string;
    retention: (days: number) => string;
  };
  aria: {
    copy: (url: string) => string;
    open: (url: string) => string;
    remove: (url: string) => string;
  };
};

const en: Copy = {
  meta: {
    title: "Snip — URL shortener",
    description:
      "Snip is a local-first URL shortener with six-character links that expire after 30 days.",
  },
  controls: {
    theme: "Color theme",
    light: "Light mode",
    dark: "Dark mode",
    language: "Language",
  },
  health: {
    checking: "Checking API",
    online: "API online",
    degraded: "Cache degraded",
    offline: "API offline",
  },
  brandHome: "Snip home",
  ttl: (days) => `${days} ${days === 1 ? "day" : "days"}`,
  hero: {
    eyebrow: "Local-first URL shortener",
    line1: "Long links,",
    highlight: "beautifully short.",
    lede: (ttl) =>
      `Turn any public URL into a tidy six-character link. Every link expires after ${ttl}, automatically.`,
  },
  form: {
    destination: "Destination URL",
    meta: "HTTP / HTTPS",
    submit: "Shorten",
    shortening: "Shortening",
    hint: (ttl) =>
      `Public links only. The destination is validated and the short link expires in ${ttl}.`,
  },
  errors: {
    empty: "Paste a destination URL first.",
    unauthorized: "Unauthorized. Check the API credentials below.",
    unreachable: (api) =>
      `Could not reach the API at ${api}. Is the Docker stack running?`,
    copy: "Copy this link",
  },
  result: {
    ready: "Link ready",
    expires: (date) => `Expires ${date}`,
    copy: "Copy link",
    copied: "Copied",
    open: "Open link",
  },
  auth: {
    title: "API credentials",
    sub: "Basic auth for POST /v1/generate",
    notSet: "not set",
    username: "Username",
    password: "Password",
    note: "Kept in this browser session only. API: ",
  },
  recent: {
    kicker: "This browser",
    title: "Recent links",
    clear: "Clear all",
  },
  footer: {
    local: "Snip runs locally with Spark, PostgreSQL and Redis.",
    retention: (days) => `302 redirects · ${days}-day retention`,
  },
  aria: {
    copy: (url) => `Copy ${url}`,
    open: (url) => `Open ${url}`,
    remove: (url) => `Remove ${url}`,
  },
};

const id: Copy = {
  meta: {
    title: "Snip — Pemendek URL",
    description:
      "Snip adalah pemendek URL lokal dengan tautan enam karakter yang kedaluwarsa setelah 30 hari.",
  },
  controls: {
    theme: "Tema warna",
    light: "Mode terang",
    dark: "Mode gelap",
    language: "Bahasa",
  },
  health: {
    checking: "Memeriksa API",
    online: "API online",
    degraded: "Cache bermasalah",
    offline: "API offline",
  },
  brandHome: "Beranda Snip",
  ttl: (days) => `${days} hari`,
  hero: {
    eyebrow: "Pemendek URL lokal",
    line1: "Tautan panjang,",
    highlight: "jadi ringkas dan rapi.",
    lede: (ttl) =>
      `Ubah URL publik apa pun menjadi tautan enam karakter yang rapi. Setiap tautan kedaluwarsa secara otomatis setelah ${ttl}.`,
  },
  form: {
    destination: "URL tujuan",
    meta: "HTTP / HTTPS",
    submit: "Pendekkan",
    shortening: "Memendekkan",
    hint: (ttl) =>
      `Hanya tautan publik. Tujuan akan divalidasi dan tautan pendek kedaluwarsa dalam ${ttl}.`,
  },
  errors: {
    empty: "Tempel URL tujuan terlebih dahulu.",
    unauthorized: "Tidak diizinkan. Periksa kredensial API di bawah.",
    unreachable: (api) =>
      `Tidak dapat menghubungi API di ${api}. Apakah stack Docker sudah berjalan?`,
    copy: "Salin tautan ini",
  },
  result: {
    ready: "Tautan siap",
    expires: (date) => `Kedaluwarsa ${date}`,
    copy: "Salin tautan",
    copied: "Tersalin",
    open: "Buka tautan",
  },
  auth: {
    title: "Kredensial API",
    sub: "Basic auth untuk POST /v1/generate",
    notSet: "belum diatur",
    username: "Nama pengguna",
    password: "Kata sandi",
    note: "Hanya disimpan di sesi browser ini. API: ",
  },
  recent: {
    kicker: "Browser ini",
    title: "Tautan terbaru",
    clear: "Hapus semua",
  },
  footer: {
    local: "Snip berjalan secara lokal dengan Spark, PostgreSQL, dan Redis.",
    retention: (days) => `302 pengalihan · retensi ${days} hari`,
  },
  aria: {
    copy: (url) => `Salin ${url}`,
    open: (url) => `Buka ${url}`,
    remove: (url) => `Hapus ${url}`,
  },
};

export const messages: Record<Language, Copy> = { en, id };

export function isLanguage(value: string | null): value is Language {
  return value === "en" || value === "id";
}

export function detectLanguage(): Language {
  try {
    return navigator.language.toLowerCase().startsWith("id") ? "id" : "en";
  } catch {
    return "en";
  }
}

export function dateLocale(language: Language): string {
  return language === "id" ? "id-ID" : "en-US";
}
