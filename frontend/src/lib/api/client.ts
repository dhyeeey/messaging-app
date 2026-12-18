import type { z } from "zod";
import { AuthResponseSchema, type AuthResponse } from "./types";

/** Error returned by the services as a problem detail ({@code code}, {@code detail}). */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

// The access token lives only in memory; the refresh token is an HttpOnly cookie scoped to /auth.
let accessToken: string | null = null;
let refreshInFlight: Promise<AuthResponse | null> | null = null;
let sessionListener: ((session: AuthResponse | null) => void) | null = null;
/** `undefined` = refresh has not finished in this JS context; `null` = confirmed signed out. */
let sessionSnapshot: AuthResponse | null | undefined = undefined;

export function setAccessToken(token: string | null): void {
  accessToken = token;
}

/** Last known session in this tab. Survives React remounts; wiped only on a full document reload. */
export function getSessionSnapshot(): AuthResponse | null | undefined {
  return sessionSnapshot;
}

export function rememberSession(session: AuthResponse | null): void {
  sessionSnapshot = session;
  accessToken = session?.accessToken ?? null;
}

/** Called whenever the session changes through a refresh (new token, or lost). */
export function onSessionChange(listener: ((session: AuthResponse | null) => void) | null): void {
  sessionListener = listener;
}

/**
 * Exchanges the refresh cookie for a new access token. Concurrent callers share one request: the refresh
 * token rotates on every use, so parallel refreshes would race each other.
 */
export function refreshSession(): Promise<AuthResponse | null> {
  if (!refreshInFlight) {
    refreshInFlight = (async () => {
      try {
        const response = await fetch("/auth/refresh", {
          method: "POST",
          credentials: "same-origin",
          signal: AbortSignal.timeout(8_000),
        });
        if (!response.ok) {
          rememberSession(null);
          sessionListener?.(null);
          return null;
        }
        const session = AuthResponseSchema.parse(await response.json());
        rememberSession(session);
        sessionListener?.(session);
        return session;
      } catch {
        // Network / timeout: keep the current snapshot; the caller decides.
        return null;
      }
    })().finally(() => {
      refreshInFlight = null;
    });
  }
  return refreshInFlight;
}

type Method = "GET" | "POST" | "PUT" | "PATCH" | "DELETE";

export interface RequestOptions<T> {
  method?: Method;
  body?: unknown;
  schema?: z.ZodType<T>;
  /** Send the access token and refresh once on 401. Default true. */
  auth?: boolean;
  query?: Record<string, string | number | undefined | null>;
}

export async function api<T = void>(path: string, options: RequestOptions<T> = {}): Promise<T> {
  const { auth = true } = options;
  let response = await send(path, options, auth);
  if (response.status === 401 && auth) {
    const session = await refreshSession();
    if (session) {
      response = await send(path, options, auth);
    }
  }
  if (!response.ok) {
    throw await toApiError(response);
  }
  if (response.status === 204 || !options.schema) {
    return undefined as T;
  }
  return options.schema.parse(await response.json());
}

function send<T>(path: string, options: RequestOptions<T>, auth: boolean): Promise<Response> {
  const headers: Record<string, string> = { Accept: "application/json" };
  if (options.body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (auth && accessToken) {
    headers.Authorization = `Bearer ${accessToken}`;
  }
  return fetch(withQuery(path, options.query), {
    method: options.method ?? "GET",
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
    credentials: "same-origin",
  });
}

function withQuery(path: string, query: RequestOptions<unknown>["query"]): string {
  if (!query) {
    return path;
  }
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null) {
      params.set(key, String(value));
    }
  }
  const qs = params.toString();
  return qs ? `${path}?${qs}` : path;
}

async function toApiError(response: Response): Promise<ApiError> {
  try {
    const problem = (await response.json()) as { code?: string; detail?: string; title?: string };
    return new ApiError(
      response.status,
      problem.code ?? `HTTP_${response.status}`,
      problem.detail ?? problem.title ?? response.statusText,
    );
  } catch {
    return new ApiError(response.status, `HTTP_${response.status}`, response.statusText || "Request failed");
  }
}

export function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    return error.message;
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "Something went wrong";
}
