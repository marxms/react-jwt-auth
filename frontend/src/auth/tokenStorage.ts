/**
 * Token storage backed by `localStorage`.
 *
 * Only the two opaque token strings are stored; the user profile is re-fetched
 * from `GET /api/user/me` after a reload. `localStorage` is readable by any
 * script running in the origin, so a successful XSS attack could exfiltrate the
 * tokens — the trade-off is documented in README.md (HttpOnly cookies would be
 * the alternative, at the cost of CSRF handling).
 */
export const ACCESS_TOKEN_KEY = "rjwt.accessToken";
export const REFRESH_TOKEN_KEY = "rjwt.refreshToken";

function safeGet(key: string): string | null {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
}

function safeSet(key: string, value: string): void {
  try {
    window.localStorage.setItem(key, value);
  } catch {
    /* storage unavailable (private mode, quota, ...): ignore */
  }
}

function safeRemove(key: string): void {
  try {
    window.localStorage.removeItem(key);
  } catch {
    /* ignore */
  }
}

export function getAccessToken(): string | null {
  return safeGet(ACCESS_TOKEN_KEY);
}

export function getRefreshToken(): string | null {
  return safeGet(REFRESH_TOKEN_KEY);
}

export function setTokens(accessToken: string, refreshToken: string): void {
  safeSet(ACCESS_TOKEN_KEY, accessToken);
  safeSet(REFRESH_TOKEN_KEY, refreshToken);
}

export function setAccessToken(accessToken: string): void {
  safeSet(ACCESS_TOKEN_KEY, accessToken);
}

export function clearTokens(): void {
  safeRemove(ACCESS_TOKEN_KEY);
  safeRemove(REFRESH_TOKEN_KEY);
}
