import type { ApiErrorItem, Credentials, Health } from "./types";
import { isHttpUrl } from "./url";

const API_BASE_URL = (
  import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080"
).replace(/\/+$/, "");

type ErrorEnvelope = {
  success: false;
  errors?: ApiErrorItem[];
};

type GenerateEnvelope = {
  success: true;
  data: {
    short_url: string;
  };
};

export class ApiError extends Error {
  readonly status: number;
  readonly errors: ApiErrorItem[];

  constructor(status: number, errors: ApiErrorItem[]) {
    super(errors[0]?.cause ?? "Request failed");
    this.name = "ApiError";
    this.status = status;
    this.errors = errors;
  }
}

export function apiBaseUrl(): string {
  return API_BASE_URL;
}

function encodeBasic(username: string, password: string): string {
  const bytes = new TextEncoder().encode(`${username}:${password}`);
  let binary = "";
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return btoa(binary);
}

async function toApiError(response: Response): Promise<ApiError> {
  try {
    const body = (await response.json()) as ErrorEnvelope;
    if (Array.isArray(body.errors) && body.errors.length > 0) {
      return new ApiError(response.status, body.errors);
    }
  } catch {
  }

  return new ApiError(response.status, [
    {
      code: String(response.status),
      entity: "api",
      cause: response.statusText || "Request failed",
    },
  ]);
}

export type GenerateOptions = {
  customCode?: string;
  expiresAt?: number;
};

export async function generateShortUrl(
  url: string,
  credentials: Credentials,
  options: GenerateOptions = {},
): Promise<string> {
  const payload: Record<string, string | number> = { url };
  if (options.customCode) {
    payload.custom_code = options.customCode;
  }
  if (options.expiresAt !== undefined) {
    payload.expires_at = options.expiresAt;
  }

  const response = await fetch(`${API_BASE_URL}/v1/generate`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Basic ${encodeBasic(credentials.username, credentials.password)}`,
    },
    body: JSON.stringify(payload),
  });

  if (!response.ok) {
    throw await toApiError(response);
  }

  const body = (await response.json()) as GenerateEnvelope;
  const shortUrl = body?.data?.short_url;

  if (typeof shortUrl !== "string" || !isHttpUrl(shortUrl)) {
    throw new ApiError(500, [
      {
        code: "900500",
        entity: "api",
        cause: "The API returned an unexpected response",
      },
    ]);
  }

  return shortUrl;
}

export async function apiGetAuthorized<T>(
  path: string,
  query: Record<string, string | number>,
  credentials: Credentials,
): Promise<T> {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query)) {
    params.set(key, String(value));
  }
  const response = await fetch(`${API_BASE_URL}${path}?${params.toString()}`, {
    headers: {
      Accept: "application/json",
      Authorization: `Basic ${encodeBasic(credentials.username, credentials.password)}`,
    },
  });

  if (!response.ok) {
    throw await toApiError(response);
  }

  return (await response.json()) as T;
}

export async function fetchHealth(): Promise<Health | null> {
  try {
    const response = await fetch(`${API_BASE_URL}/health`, {
      signal: AbortSignal.timeout(2_500),
      headers: { Accept: "application/json" },
    });
    const body = (await response.json()) as Health;
    if (typeof body.status !== "string") {
      return null;
    }
    return body;
  } catch {
    return null;
  }
}
