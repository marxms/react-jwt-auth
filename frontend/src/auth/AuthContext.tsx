import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { api } from "../api/client";
import { authService, type SigninPayload, type SignupPayload } from "../api/authService";
import { tokenStorage } from "./tokenStorage";
import type { AuthResponse, Role, User } from "./types";

export interface AuthContextValue {
  user: User | null;
  /** True while the stored session is being validated on first mount. */
  initializing: boolean;
  isAuthenticated: boolean;
  hasRole: (role: Role) => boolean;
  signin: (payload: SigninPayload) => Promise<AuthResponse>;
  signup: (payload: SignupPayload) => Promise<User>;
  signout: () => Promise<void>;
  refreshUser: () => Promise<User | null>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export interface AuthProviderProps {
  children: ReactNode;
  /** Initial user, mainly for tests. Defaults to the user cached in localStorage. */
  initialUser?: User | null;
  /** Skips the GET /api/user/me validation on mount (tests only). */
  skipInitialValidation?: boolean;
}

export function AuthProvider({
  children,
  initialUser,
  skipInitialValidation = false,
}: AuthProviderProps) {
  const [user, setUser] = useState<User | null>(() =>
    initialUser !== undefined ? initialUser : tokenStorage.getUser(),
  );
  const [initializing, setInitializing] = useState(!skipInitialValidation);

  const signout = useCallback(async () => {
    const refreshToken = tokenStorage.getRefreshToken();
    try {
      if (refreshToken) {
        await authService.logout(refreshToken);
      }
    } catch {
      // Logout is not idempotent on the server (401 for unknown/revoked tokens); the client
      // session is dropped either way so the user is never stuck in a half-signed-in state.
    } finally {
      tokenStorage.clear();
      setUser(null);
    }
  }, []);

  const applySession = useCallback((response: AuthResponse) => {
    tokenStorage.saveSession(response);
    setUser(response.user);
  }, []);

  const signin = useCallback(
    async (payload: SigninPayload) => {
      const response = await authService.signin(payload);
      applySession(response);
      return response;
    },
    [applySession],
  );

  const signup = useCallback(async (payload: SignupPayload) => authService.signup(payload), []);

  const refreshUser = useCallback(async () => {
    if (!tokenStorage.getAccessToken()) {
      setUser(null);
      return null;
    }
    try {
      const me = await authService.me();
      if (!me || typeof me.username !== "string") {
        throw new Error("Unexpected /api/user/me response");
      }
      tokenStorage.saveUser(me);
      setUser(me);
      return me;
    } catch {
      tokenStorage.clear();
      setUser(null);
      return null;
    }
  }, []);

  const hasRole = useCallback((role: Role) => user?.roles.includes(role) ?? false, [user]);

  // Register the "session could not be refreshed" hook: the API client clears storage and the
  // context drops the user, so ProtectedRoute sends the visitor to /login.
  useEffect(() => {
    api.setAuthFailureHandler(() => setUser(null));
    return () => api.setAuthFailureHandler(undefined);
  }, []);

  // Revalidate a stored session once on mount, so a revoked/expired token does not show stale UI.
  useEffect(() => {
    if (skipInitialValidation) {
      setInitializing(false);
      return;
    }
    let cancelled = false;
    if (!tokenStorage.getAccessToken()) {
      setInitializing(false);
      return;
    }
    authService
      .me()
      .then((me) => {
        if (!cancelled) {
          tokenStorage.saveUser(me);
          setUser(me);
        }
      })
      .catch(() => {
        if (!cancelled) {
          tokenStorage.clear();
          setUser(null);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setInitializing(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [skipInitialValidation]);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      initializing,
      isAuthenticated: user !== null && tokenStorage.getAccessToken() !== null,
      hasRole,
      signin,
      signup,
      signout,
      refreshUser,
    }),
    [user, initializing, hasRole, signin, signup, signout, refreshUser],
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
