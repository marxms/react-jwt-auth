import axios, {
  AxiosError,
  type AxiosAdapter,
  type AxiosInstance,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from "axios";
import { tokenStorage } from "../auth/tokenStorage";
import type { AuthResponse } from "../auth/types";

/** Paths (relative to the API base URL) that must never trigger a token refresh. */
const AUTH_EXEMPT_PATHS = ["/auth/signin", "/auth/signup", "/auth/refresh", "/auth/logout"];

/** Marker set on a request that has already been retried once after a refresh. */
interface RetryableConfig extends InternalAxiosRequestConfig {
  _retried?: boolean;
}

export interface ApiClientOptions {
  baseURL?: string;
  /** Called when the session can no longer be refreshed (tokens cleared, user must sign in). */
  onAuthFailure?: () => void;
  /**
   * Optional transport override applied to both the api client and the refresh client.
   * Tests use it to stub the backend without a network.
   */
  adapter?: AxiosAdapter;
}

export interface ApiClient {
  client: AxiosInstance;
  setAuthFailureHandler: (handler: (() => void) | undefined) => void;
}

function isExempt(url: string | undefined): boolean {
  if (!url) {
    return false;
  }
  const path = url.startsWith("http") ? new URL(url).pathname : url;
  return AUTH_EXEMPT_PATHS.some((exempt) => path.endsWith(exempt));
}

/**
 * Builds the Axios instance used for every backend call.
 *
 * - requests carry `Authorization: Bearer <accessToken>` when a token is stored;
 * - a 401 on a protected endpoint triggers exactly one refresh attempt (all concurrent 401s
 *   share the same in-flight refresh request, so the single-use refresh token is not spent
 *   twice) followed by one retry of the original request;
 * - when the refresh fails the stored session is cleared and `onAuthFailure` is called.
 */
export function createApiClient(options: ApiClientOptions = {}): ApiClient {
  const baseURL = options.baseURL ?? "/api";
  let authFailureHandler = options.onAuthFailure;

  const client = axios.create({
    baseURL,
    headers: { "Content-Type": "application/json" },
    adapter: options.adapter,
  });

  // Bare instance, deliberately without interceptors, used for the refresh call itself.
  const refreshClient = axios.create({
    baseURL,
    headers: { "Content-Type": "application/json" },
    adapter: options.adapter,
  });

  let inFlightRefresh: Promise<string> | null = null;

  function notifyAuthFailure(): void {
    tokenStorage.clear();
    authFailureHandler?.();
  }

  async function performRefresh(): Promise<string> {
    const refreshToken = tokenStorage.getRefreshToken();
    if (!refreshToken) {
      throw new Error("No refresh token available");
    }
    const response = await refreshClient.post<AuthResponse>("/auth/refresh", { refreshToken });
    const data = response.data;
    tokenStorage.saveSession({
      accessToken: data.accessToken,
      refreshToken: data.refreshToken,
      user: data.user,
    });
    return data.accessToken;
  }

  /** Single-flight refresh: concurrent callers await the same promise. */
  function refreshOnce(): Promise<string> {
    if (!inFlightRefresh) {
      inFlightRefresh = performRefresh().finally(() => {
        inFlightRefresh = null;
      });
    }
    return inFlightRefresh;
  }

  client.interceptors.request.use((config: InternalAxiosRequestConfig) => {
    const token = tokenStorage.getAccessToken();
    if (token && !isExempt(config.url)) {
      config.headers.set("Authorization", `Bearer ${token}`);
    }
    return config;
  });

  client.interceptors.response.use(
    (response: AxiosResponse) => response,
    async (error: AxiosError) => {
      const config = error.config as RetryableConfig | undefined;
      const status = error.response?.status;

      if (!config || status !== 401 || isExempt(config.url) || config._retried) {
        return Promise.reject(error);
      }
      if (!tokenStorage.getRefreshToken()) {
        notifyAuthFailure();
        return Promise.reject(error);
      }

      config._retried = true;
      try {
        const accessToken = await refreshOnce();
        config.headers.set("Authorization", `Bearer ${accessToken}`);
        return client.request(config);
      } catch (refreshError) {
        notifyAuthFailure();
        return Promise.reject(refreshError);
      }
    },
  );

  return {
    client,
    setAuthFailureHandler(handler) {
      authFailureHandler = handler;
    },
  };
}

/** Shared instance used by the application code. */
export const api = createApiClient();

/** Extracts the human-readable message from an unknown thrown value. */
export function errorMessage(error: unknown, fallback = "Something went wrong"): string {
  if (axios.isAxiosError(error)) {
    const body = error.response?.data as { message?: string; details?: { message?: string }[] } | undefined;
    if (body?.message) {
      return body.message;
    }
    if (body?.details?.length) {
      return body.details.map((detail) => detail.message ?? "").filter(Boolean).join(", ") || fallback;
    }
    if (error.message) {
      return error.message;
    }
  }
  if (error instanceof Error && error.message) {
    return error.message;
  }
  return fallback;
}

/** HTTP status of an unknown thrown value, or undefined when it is not an Axios error. */
export function errorStatus(error: unknown): number | undefined {
  return axios.isAxiosError(error) ? error.response?.status : undefined;
}
