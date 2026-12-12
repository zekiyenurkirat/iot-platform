import type { LoginResponse } from "./types";

/** Arayüzün ayrı davrandığı hata türleri. */
export type ErrorKind = "unauthorized" | "forbidden" | "database" | "network" | "server" | "locked";

export class ApiError extends Error {
  constructor(
    readonly kind: ErrorKind,
    readonly status?: number,
    /** "locked" için: kaç saniye sonra yeniden denenebileceği (Retry-After). */
    readonly retryAfter?: number,
  ) {
    super(`API hatası: ${kind}${status ? ` (${status})` : ""}`);
  }
}

export type FetchFn = (url: string, init: RequestInit) => Promise<Response>;

export interface ApiClient {
  login(username: string, password: string): Promise<LoginResponse>;
  get<T>(path: string): Promise<T>;
  put<T>(path: string, body: unknown): Promise<T>;
}

/** Yanıt gelmezse istek bu süre sonunda bırakılır; ekran donmasın. API veritabanı için 5 sn bekler. */
const TIMEOUT_MS = 8000;

export function createClient(baseUrl: string, token: () => string | null, fetchFn: FetchFn): ApiClient {
  async function send<T>(path: string, init: RequestInit): Promise<T> {
    let response: Response;
    try {
      response = await fetchFn(baseUrl + path, { ...init, signal: AbortSignal.timeout(TIMEOUT_MS) });
    } catch {
      // API kapalı, ağ hatası, zaman aşımı ya da CORS reddi
      throw new ApiError("network");
    }
    if (response.status === 401) throw new ApiError("unauthorized", 401);
    if (response.status === 403) throw new ApiError("forbidden", 403);
    if (response.status === 429) {
      const seconds = Number(response.headers.get("Retry-After"));
      throw new ApiError("locked", 429, Number.isFinite(seconds) && seconds > 0 ? Math.ceil(seconds) : undefined);
    }
    if (response.status === 503) throw new ApiError("database", 503);
    if (!response.ok) throw new ApiError("server", response.status);
    try {
      return (await response.json()) as T;
    } catch {
      throw new ApiError("server", response.status);
    }
  }

  function authorization(): Record<string, string> {
    const current = token();
    return current ? { Authorization: `Bearer ${current}` } : {};
  }

  return {
    login: (username, password) =>
      send<LoginResponse>("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ username, password }),
      }),
    get: <T>(path: string) => send<T>(path, { headers: authorization() }),
    put: <T>(path: string, body: unknown) =>
      send<T>(path, {
        method: "PUT",
        headers: { ...authorization(), "Content-Type": "application/json" },
        body: JSON.stringify(body),
      }),
  };
}
