import type { AuthResponse, User } from "./types";

/**
 * Token persistence.
 *
 * Tokens are kept in `localStorage` so a reload keeps the session. `localStorage` is readable
 * by any script running on the page, so a successful XSS attack can exfiltrate the tokens —
 * see the trade-off discussion in README.md. Only non-secret display data is derived from them.
 */
export const ACCESS_TOKEN_KEY = "react-jwt-auth.accessToken";
export const REFRESH_TOKEN_KEY = "react-jwt-auth.refreshToken";
export const USER_KEY = "react-jwt-auth.user";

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
    /* storage unavailable (private mode / quota) - the session simply is not persisted */
  }
}

function safeRemove(key: string): void {
  try {
    window.localStorage.removeItem(key);
  } catch {
    /* ignore */
  }
}

export const tokenStorage = {
  getAccessToken(): string | null {
    return safeGet(ACCESS_TOKEN_KEY);
  },

  getRefreshToken(): string | null {
    return safeGet(REFRESH_TOKEN_KEY);
  },

  getUser(): User | null {
    const raw = safeGet(USER_KEY);
    if (!raw) {
      return null;
    }
    try {
      return JSON.parse(raw) as User;
    } catch {
      safeRemove(USER_KEY);
      return null;
    }
  },

  /** Persists a fresh token pair and the user it belongs to. */
  saveSession(response: Pick<AuthResponse, "accessToken" | "refreshToken" | "user">): void {
    safeSet(ACCESS_TOKEN_KEY, response.accessToken);
    safeSet(REFRESH_TOKEN_KEY, response.refreshToken);
    safeSet(USER_KEY, JSON.stringify(response.user));
  },

  /** Updates the cached user without touching the tokens. */
  saveUser(user: User): void {
    safeSet(USER_KEY, JSON.stringify(user));
  },

  clear(): void {
    safeRemove(ACCESS_TOKEN_KEY);
    safeRemove(REFRESH_TOKEN_KEY);
    safeRemove(USER_KEY);
  },
};
