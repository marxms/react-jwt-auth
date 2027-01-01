import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";

import { fetchMe, signin as signinRequest, logout as logoutRequest, signup as signupRequest } from "../api/authApi";
import { SESSION_EXPIRED_EVENT } from "../api/http";
import type { AuthResponse, Role, SigninPayload, SignupPayload, UserDto } from "../types/auth";
import { clearTokens, getAccessToken, getRefreshToken, setTokens } from "./tokenStorage";

export interface AuthContextValue {
  /** Authenticated user, or null when signed out. */
  user: UserDto | null;
  /** True while the stored session is being restored on first mount. */
  initializing: boolean;
  isAuthenticated: boolean;
  /** Signs in, stores the token pair and resolves with the authenticated user. */
  signin: (payload: SigninPayload) => Promise<UserDto>;
  /** Registers a new account (does not sign in). */
  signup: (payload: SignupPayload) => Promise<UserDto>;
  /** Revokes the refresh token server side and clears local state. */
  logout: () => Promise<void>;
  /** True when the user holds at least one of the given roles. */
  hasRole: (...roles: Role[]) => boolean;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserDto | null>(null);
  const [initializing, setInitializing] = useState(true);

  // Restore the session on first mount: tokens live in localStorage, the profile is re-fetched.
  useEffect(() => {
    let cancelled = false;

    async function restore() {
      if (!getAccessToken() && !getRefreshToken()) {
        if (!cancelled) {
          setInitializing(false);
        }
        return;
      }
      try {
        const me = await fetchMe();
        if (!cancelled) {
          setUser(me);
        }
      } catch {
        if (!cancelled) {
          clearTokens();
          setUser(null);
        }
      } finally {
        if (!cancelled) {
          setInitializing(false);
        }
      }
    }

    void restore();
    return () => {
      cancelled = true;
    };
  }, []);

  // The axios interceptor announces an unrecoverable 401 (refresh failed).
  useEffect(() => {
    function onSessionExpired() {
      setUser(null);
    }
    window.addEventListener(SESSION_EXPIRED_EVENT, onSessionExpired);
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, onSessionExpired);
  }, []);

  const applyAuthResponse = useCallback((response: AuthResponse): UserDto => {
    setTokens(response.accessToken, response.refreshToken);
    setUser(response.user);
    return response.user;
  }, []);

  const signin = useCallback(
    async (payload: SigninPayload) => applyAuthResponse(await signinRequest(payload)),
    [applyAuthResponse],
  );

  const signup = useCallback(async (payload: SignupPayload) => signupRequest(payload), []);

  const logout = useCallback(async () => {
    const refreshToken = getRefreshToken();
    try {
      if (refreshToken) {
        await logoutRequest(refreshToken);
      }
    } catch {
      // The token may already be revoked/expired server side; local state is cleared anyway.
    } finally {
      clearTokens();
      setUser(null);
    }
  }, []);

  const hasRole = useCallback(
    (...roles: Role[]) => {
      if (!user) {
        return false;
      }
      return roles.some((role) => user.roles.includes(role));
    },
    [user],
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      initializing,
      isAuthenticated: user !== null,
      signin,
      signup,
      logout,
      hasRole,
    }),
    [user, initializing, signin, signup, logout, hasRole],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used inside an AuthProvider");
  }
  return context;
}
