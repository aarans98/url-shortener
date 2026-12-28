import type { RangeIssue } from "./analytics";
import type {
  QrCornerDotStyle,
  QrCornerSquareStyle,
  QrDotStyle,
  QrGradientDirection,
  QrPresetId,
} from "./qrDesign";
import type { BreakdownDim } from "./types";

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
    customCode: string;
    customCodeHelp: string;
    customCodeCount: (count: number) => string;
    expiry: string;
    expiryCustom: string;
    expiryCustomLabel: string;
    expiryHelp: string;
    expirySummary: (date: string) => string;
  };
  errors: {
    empty: string;
    invalidUrl: string;
    unauthorized: string;
    unreachable: (api: string) => string;
    copy: string;
    codeLength: string;
    codeChars: string;
    codeReserved: string;
    expiryInvalid: string;
    expiryPast: string;
    expiryTooLate: string;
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
  adminAuth: Copy["auth"];
  tabs: {
    link: string;
    qr: string;
    aria: string;
  };
  qr: {
    empty: string;
    label: (shortUrl: string) => string;
    renderFailed: string;
    downloadPng: string;
    downloadSvg: string;
    preparing: string;
    downloadFailed: string;
  };
  qrDesign: {
    title: string;
    reset: string;
    presetsLabel: string;
    presets: Record<QrPresetId, string>;
    foreground: string;
    background: string;
    colorHint: string;
    dotStyle: string;
    dotStyles: Record<QrDotStyle, string>;
    cornerSquareStyle: string;
    cornerSquareStyles: Record<QrCornerSquareStyle, string>;
    cornerDotStyle: string;
    cornerDotStyles: Record<QrCornerDotStyle, string>;
    gradient: string;
    gradientToggle: string;
    gradientEnd: string;
    gradientDirection: string;
    directions: Record<QrGradientDirection, string>;
    logo: string;
    logoHint: string;
    logoChoose: string;
    logoRemove: string;
    logoTooLarge: string;
    logoType: string;
    logoFailed: string;
    errors: {
      hex: string;
      contrast: (ratio: string) => string;
    };
    blockedSubmit: string;
  };
  recent: {
    kicker: string;
    title: string;
    clear: string;
  };
  qrHistory: {
    kicker: string;
    title: string;
    clear: string;
    clearConfirm: string;
    expired: string;
    aria: {
      reopen: (url: string) => string;
      remove: (url: string) => string;
    };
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
  analytics: {
    title: string;
    subtitle: string;
    scope: string;
    reset: string;
    exportCsv: string;
    exporting: string;
    exportFailed: string;
    range: {
      label: string;
      presets: Record<"7" | "30" | "90", string>;
      custom: string;
      from: string;
      to: string;
    };
    rangeIssues: Record<RangeIssue, string>;
    dims: Record<BreakdownDim, string>;
    dimLabel: string;
    kpi: {
      clicks: string;
      linksCreated: string;
      activeLinks: string;
    };
    trend: {
      title: string;
      clicks: string;
      empty: string;
      aria: (from: string, to: string) => string;
    };
    links: {
      title: string;
      code: string;
      clicks: string;
      lastClicked: string;
      never: string;
      empty: string;
      prev: string;
      next: string;
      page: (page: number, pages: number) => string;
    };
    breakdown: {
      title: string;
      value: string;
      clicks: string;
      empty: string;
    };
    heatmap: {
      title: string;
      tooLarge: (days: number) => string;
      empty: string;
      caption: string;
      less: string;
      more: string;
      cell: (day: string, hour: number, clicks: number) => string;
    };
    states: {
      loading: string;
      retry: string;
      noActivity: string;
    };
    errors: {
      unauthorized: string;
      notFound: string;
      invalidRange: string;
      generic: string;
    };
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
    customCode: "Custom code (optional)",
    customCodeHelp:
      "4–64 characters. Start with a letter or digit, then use letters, digits, - or _.",
    customCodeCount: (count) => `${count}/64`,
    expiry: "Expiry",
    expiryCustom: "Custom date and time",
    expiryCustomLabel: "Expiry date and time",
    expiryHelp: "Must be in the future and within 30 days.",
    expirySummary: (date) => `Expires on ${date}`,
  },
  errors: {
    empty: "Paste a destination URL first.",
    invalidUrl: "Hey, this doesn't look like a valid URL. Check it and try again.",
    unauthorized: "Unauthorized. Check the API credentials below.",
    unreachable: (api) =>
      `Could not reach the API at ${api}. Is the Docker stack running?`,
    copy: "Copy this link",
    codeLength: "Custom code must be 4–64 characters.",
    codeChars:
      "Start with a letter or digit, then use only letters, digits, - or _.",
    codeReserved: "That code is reserved. Try another.",
    expiryInvalid: "Choose a valid date and time.",
    expiryPast: "Expiry must be in the future.",
    expiryTooLate: "Expiry can be at most 30 days from now.",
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
  adminAuth: {
    title: "Admin credentials",
    sub: "Basic auth for GET /v1/analytics",
    notSet: "not set",
    username: "Username",
    password: "Password",
    note: "Kept in this browser session only. API: ",
  },
  tabs: {
    link: "Short link",
    qr: "QR code",
    aria: "Choose what to create",
  },
  qr: {
    empty: "QR code preview is coming in the next update.",
    label: (shortUrl) => `QR code for ${shortUrl}`,
    renderFailed: "Could not draw the QR code. The short link still works.",
    downloadPng: "PNG",
    downloadSvg: "SVG",
    preparing: "Preparing...",
    downloadFailed: "Could not save the QR code. Try again.",
  },
  qrDesign: {
    title: "Style",
    reset: "Reset",
    presetsLabel: "Presets",
    presets: {
      clean: "Clean",
      sunset: "Sunset",
      night: "Night",
      mint: "Mint",
      bold: "Bold",
    },
    foreground: "Dot color",
    background: "Background",
    colorHint: "Hex, like #0f172a",
    dotStyle: "Dot style",
    dotStyles: {
      square: "Square",
      rounded: "Rounded",
      dots: "Dots",
      classy: "Classy",
    },
    cornerSquareStyle: "Corner square",
    cornerSquareStyles: {
      square: "Square",
      "extra-rounded": "Rounded",
      dot: "Dot",
    },
    cornerDotStyle: "Corner dot",
    cornerDotStyles: {
      square: "Square",
      dot: "Dot",
    },
    gradient: "Gradient",
    gradientToggle: "Two-color gradient",
    gradientEnd: "Second color",
    gradientDirection: "Direction",
    directions: {
      vertical: "Top to bottom",
      horizontal: "Left to right",
    },
    logo: "Center logo",
    logoHint: "PNG, JPEG, WebP, or GIF up to 1 MB. Stays in this browser.",
    logoChoose: "Upload logo",
    logoRemove: "Remove logo",
    logoTooLarge: "This image is over 1 MB. Pick a smaller file.",
    logoType: "Use a PNG, JPEG, WebP, or GIF image.",
    logoFailed: "Could not read this image. Try another file.",
    errors: {
      hex: "Use a 6-digit hex color, like #0f172a.",
      contrast: (ratio) =>
        `Contrast is ${ratio}:1. Phone cameras need at least 4.5:1. Pick a darker dot color or a lighter background.`,
    },
    blockedSubmit: "Fix the design colors before creating a new QR code.",
  },
  recent: {
    kicker: "This browser",
    title: "Recent links",
    clear: "Clear all",
  },
  qrHistory: {
    kicker: "This browser",
    title: "Past QR codes",
    clear: "Clear history",
    clearConfirm: "Clear all saved QR codes? This cannot be undone.",
    expired: "Expired",
    aria: {
      reopen: (url) => `Reopen QR code for ${url}`,
      remove: (url) => `Remove QR code for ${url}`,
    },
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
  analytics: {
    title: "Analytics",
    subtitle: "Raw hits on all links, bots included. All dates are UTC.",
    scope: "All links (Admin)",
    reset: "Reset",
    exportCsv: "Export CSV",
    exporting: "Exporting...",
    exportFailed: "Could not export the CSV. Try again.",
    range: {
      label: "Date range",
      presets: { "7": "7d", "30": "30d", "90": "90d" },
      custom: "Custom",
      from: "From",
      to: "To",
    },
    rangeIssues: {
      incomplete: "Choose both dates.",
      malformed: "Use a valid date.",
      reversed: "From must be on or before To.",
      tooLong: "The range can be at most 90 days.",
    },
    dims: {
      device_type: "Device",
      os_type: "OS",
      browser: "Browser",
    },
    dimLabel: "Group by",
    kpi: {
      clicks: "Raw hits",
      linksCreated: "Links created",
      activeLinks: "Active links",
    },
    trend: {
      title: "Traffic trend",
      clicks: "Raw hits",
      empty: "No clicks in this range.",
      aria: (from, to) => `Daily raw hits from ${from} to ${to}`,
    },
    links: {
      title: "Top links",
      code: "Short code",
      clicks: "Raw hits",
      lastClicked: "Last clicked",
      never: "Never",
      empty: "No link clicks in this range.",
      prev: "Previous",
      next: "Next",
      page: (page, pages) => `Page ${page} of ${pages}`,
    },
    breakdown: {
      title: "Breakdown",
      value: "Value",
      clicks: "Raw hits",
      empty: "No breakdown data in this range.",
    },
    heatmap: {
      title: "Hour by weekday (UTC)",
      tooLarge: (days) =>
        `The heatmap covers up to ${days} days. Choose a shorter range to see it.`,
      empty: "No clicks in this range.",
      caption: "Raw hits per hour",
      less: "Less",
      more: "More",
      cell: (day, hour, clicks) => `${day} ${hour}:00 UTC, ${clicks} raw hits`,
    },
    states: {
      loading: "Loading...",
      retry: "Try again",
      noActivity: "No link activity in this range.",
    },
    errors: {
      unauthorized: "Unauthorized. Check the API credentials below.",
      notFound: "This link was not found.",
      invalidRange: "The API rejected this date range.",
      generic: "Could not load this panel.",
    },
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
    customCode: "Kode kustom (opsional)",
    customCodeHelp:
      "4–64 karakter. Mulai dengan huruf atau angka, lalu gunakan huruf, angka, - atau _.",
    customCodeCount: (count) => `${count}/64`,
    expiry: "Kedaluwarsa",
    expiryCustom: "Tanggal dan waktu kustom",
    expiryCustomLabel: "Tanggal dan waktu kedaluwarsa",
    expiryHelp: "Harus di masa depan dan paling lama 30 hari.",
    expirySummary: (date) => `Kedaluwarsa pada ${date}`,
  },
  errors: {
    empty: "Tempel URL tujuan terlebih dahulu.",
    invalidUrl: "Hei, URL ini sepertinya tidak valid. Periksa lalu coba lagi.",
    unauthorized: "Tidak diizinkan. Periksa kredensial API di bawah.",
    unreachable: (api) =>
      `Tidak dapat menghubungi API di ${api}. Apakah stack Docker sudah berjalan?`,
    copy: "Salin tautan ini",
    codeLength: "Kode kustom harus 4–64 karakter.",
    codeChars:
      "Mulai dengan huruf atau angka, lalu hanya gunakan huruf, angka, - atau _.",
    codeReserved: "Kode itu sudah dicadangkan. Coba kode lain.",
    expiryInvalid: "Pilih tanggal dan waktu yang valid.",
    expiryPast: "Waktu kedaluwarsa harus di masa depan.",
    expiryTooLate: "Waktu kedaluwarsa paling lama 30 hari dari sekarang.",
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
  adminAuth: {
    title: "Kredensial admin",
    sub: "Basic auth untuk GET /v1/analytics",
    notSet: "belum diatur",
    username: "Nama pengguna",
    password: "Kata sandi",
    note: "Hanya disimpan di sesi browser ini. API: ",
  },
  tabs: {
    link: "Tautan pendek",
    qr: "Kode QR",
    aria: "Pilih yang ingin dibuat",
  },
  qr: {
    empty: "Pratinjau kode QR segera hadir.",
    label: (shortUrl) => `Kode QR untuk ${shortUrl}`,
    renderFailed: "Kode QR tidak bisa dibuat. Tautan pendek tetap bisa dipakai.",
    downloadPng: "PNG",
    downloadSvg: "SVG",
    preparing: "Menyiapkan...",
    downloadFailed: "Kode QR tidak bisa disimpan. Coba lagi.",
  },
  qrDesign: {
    title: "Gaya",
    reset: "Atur ulang",
    presetsLabel: "Preset",
    presets: {
      clean: "Bersih",
      sunset: "Senja",
      night: "Malam",
      mint: "Mint",
      bold: "Tebal",
    },
    foreground: "Warna titik",
    background: "Warna latar",
    colorHint: "Hex, misalnya #0f172a",
    dotStyle: "Gaya titik",
    dotStyles: {
      square: "Kotak",
      rounded: "Membulat",
      dots: "Bulat",
      classy: "Elegan",
    },
    cornerSquareStyle: "Sudut luar",
    cornerSquareStyles: {
      square: "Kotak",
      "extra-rounded": "Membulat",
      dot: "Bulat",
    },
    cornerDotStyle: "Titik sudut",
    cornerDotStyles: {
      square: "Kotak",
      dot: "Bulat",
    },
    gradient: "Gradasi",
    gradientToggle: "Gradasi dua warna",
    gradientEnd: "Warna kedua",
    gradientDirection: "Arah",
    directions: {
      vertical: "Atas ke bawah",
      horizontal: "Kiri ke kanan",
    },
    logo: "Logo di tengah",
    logoHint: "PNG, JPEG, WebP, atau GIF maksimal 1 MB. Tetap tersimpan di browser ini.",
    logoChoose: "Unggah logo",
    logoRemove: "Hapus logo",
    logoTooLarge: "Gambar lebih dari 1 MB. Pilih file yang lebih kecil.",
    logoType: "Gunakan gambar PNG, JPEG, WebP, atau GIF.",
    logoFailed: "Gambar tidak bisa dibaca. Coba file lain.",
    errors: {
      hex: "Gunakan warna hex 6 digit, misalnya #0f172a.",
      contrast: (ratio) =>
        `Kontras ${ratio}:1. Kamera ponsel butuh minimal 4,5:1. Pilih warna titik yang lebih gelap atau latar yang lebih terang.`,
    },
    blockedSubmit: "Perbaiki warna desain sebelum membuat kode QR baru.",
  },
  recent: {
    kicker: "Browser ini",
    title: "Tautan terbaru",
    clear: "Hapus semua",
  },
  qrHistory: {
    kicker: "Browser ini",
    title: "Kode QR sebelumnya",
    clear: "Hapus riwayat",
    clearConfirm: "Hapus semua kode QR tersimpan? Tindakan ini tidak bisa dibatalkan.",
    expired: "Kedaluwarsa",
    aria: {
      reopen: (url) => `Buka ulang kode QR untuk ${url}`,
      remove: (url) => `Hapus kode QR untuk ${url}`,
    },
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
  analytics: {
    title: "Analitik",
    subtitle: "Kunjungan mentah pada semua tautan, termasuk bot. Semua tanggal dalam UTC.",
    scope: "Semua tautan (Admin)",
    reset: "Atur ulang",
    exportCsv: "Ekspor CSV",
    exporting: "Mengekspor...",
    exportFailed: "CSV tidak bisa diekspor. Coba lagi.",
    range: {
      label: "Rentang tanggal",
      presets: { "7": "7d", "30": "30d", "90": "90d" },
      custom: "Kustom",
      from: "Dari",
      to: "Sampai",
    },
    rangeIssues: {
      incomplete: "Pilih kedua tanggal.",
      malformed: "Gunakan tanggal yang valid.",
      reversed: "Dari harus sebelum atau sama dengan Sampai.",
      tooLong: "Rentang paling lama 90 hari.",
    },
    dims: {
      device_type: "Perangkat",
      os_type: "OS",
      browser: "Browser",
    },
    dimLabel: "Kelompokkan menurut",
    kpi: {
      clicks: "Kunjungan mentah",
      linksCreated: "Tautan dibuat",
      activeLinks: "Tautan aktif",
    },
    trend: {
      title: "Tren kunjungan",
      clicks: "Kunjungan mentah",
      empty: "Tidak ada klik pada rentang ini.",
      aria: (from, to) => `Kunjungan mentah harian dari ${from} sampai ${to}`,
    },
    links: {
      title: "Tautan teratas",
      code: "Kode pendek",
      clicks: "Kunjungan mentah",
      lastClicked: "Terakhir diklik",
      never: "Belum pernah",
      empty: "Tidak ada klik tautan pada rentang ini.",
      prev: "Sebelumnya",
      next: "Berikutnya",
      page: (page, pages) => `Halaman ${page} dari ${pages}`,
    },
    breakdown: {
      title: "Rincian",
      value: "Nilai",
      clicks: "Kunjungan mentah",
      empty: "Tidak ada data rincian pada rentang ini.",
    },
    heatmap: {
      title: "Jam per hari (UTC)",
      tooLarge: (days) =>
        `Heatmap hanya mencakup hingga ${days} hari. Pilih rentang yang lebih pendek untuk melihatnya.`,
      empty: "Tidak ada klik pada rentang ini.",
      caption: "Kunjungan mentah per jam",
      less: "Sedikit",
      more: "Banyak",
      cell: (day, hour, clicks) => `${day} ${hour}:00 UTC, ${clicks} kunjungan mentah`,
    },
    states: {
      loading: "Memuat...",
      retry: "Coba lagi",
      noActivity: "Tidak ada aktivitas tautan pada rentang ini.",
    },
    errors: {
      unauthorized: "Tidak diizinkan. Periksa kredensial API di bawah.",
      notFound: "Tautan ini tidak ditemukan.",
      invalidRange: "API menolak rentang tanggal ini.",
      generic: "Panel ini tidak bisa dimuat.",
    },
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
