import axios, { AxiosError, type AxiosInstance, type InternalAxiosRequestConfig } from "axios";

import { clearTokens, getAccessToken, getRefreshToken, setTokens } from "../auth/tokenStorage";
import type { AuthResponse } from "../types/auth";

/** Paths that must never trigger a refresh: they are how you obtain tokens. */
const AUTH_PATHS = ["/auth/signin", "/auth/signup", "/auth/refresh", "/auth/logout"];

/** Event dispatched on `window` when the session is gone and the UI must reset. */
export const SESSION_EXPIRED_EVENT = "rjwt:session-expired";

/** Extends the axios config with the "already retried once" marker. */
interface RetryableConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

/** Instance used for API calls; carries interceptors. */
export const http: AxiosInstance = axios.create({
  baseURL: "/api",
  headers: { "Content-Type": "application/json" },
});

/** Bare instance used for the refresh call itself (no interceptors, no recursion). */
export const refreshClient: AxiosInstance = axios.create({
  baseURL: "/api",
  headers: { "Content-Type": "application/json" },
});

function isAuthPath(url: string | undefined): boolean {
  if (!url) {
    return false;
  }
  return AUTH_PATHS.some((path) => url.endsWith(path) || url.includes(path));
}

/** Single-flight refresh: concurrent 401s share one refresh request. */
let refreshPromise: Promise<string> | null = null;

/**
 * Exchanges the stored refresh token for a new token pair.
 *
 * All concurrent callers await the same in-flight request, so a burst of
 * parallel 401s can never replay the same refresh token (which the backend
 * treats as token theft and answers by revoking the whole token family).
 */
export function refreshSession(): Promise<string> {
  if (refreshPromise) {
    return refreshPromise;
  }
  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    return Promise.reject(new Error("No refresh token available"));
  }

  refreshPromise = refreshClient
    .post<AuthResponse>("/auth/refresh", { refreshToken })
    .then((response) => {
      setTokens(response.data.accessToken, response.data.refreshToken);
      return response.data.accessToken;
    })
    .finally(() => {
      refreshPromise = null;
    });

  return refreshPromise;
}

function notifySessionExpired(): void {
  clearTokens();
  if (typeof window !== "undefined" && typeof window.dispatchEvent === "function") {
    window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
  }
}

http.interceptors.request.use((config) => {
  const token = getAccessToken();
  if (token && !isAuthPath(config.url)) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

http.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const config = error.config as RetryableConfig | undefined;
    const status = error.response?.status;

    if (!config || status !== 401 || config._retry || isAuthPath(config.url)) {
      return Promise.reject(error);
    }

    // The access token expired: refresh once and replay the original request.
    config._retry = true;
    try {
      const accessToken = await refreshSession();
      config.headers.Authorization = `Bearer ${accessToken}`;
      return http.request(config);
    } catch (refreshError) {
      notifySessionExpired();
      return Promise.reject(refreshError);
    }
  },
);
