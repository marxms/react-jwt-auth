import { Navigate, useLocation } from "react-router-dom";
import type { ReactNode } from "react";

import { useAuth } from "../auth/AuthContext";
import type { Role } from "../types/auth";

interface ProtectedRouteProps {
  children: ReactNode;
  /** When present, the user must hold at least one of these roles. */
  roles?: Role[];
}

/**
 * Guards a route: unauthenticated users are redirected to `/login` (with the
 * attempted path in `state.from`), authenticated users without the required
 * role get a dedicated 403 panel instead of the protected content.
 */
export default function ProtectedRoute({ children, roles }: ProtectedRouteProps) {
  const { isAuthenticated, initializing, hasRole } = useAuth();
  const location = useLocation();

  if (initializing) {
    return <p className="status">Restoring session…</p>;
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  if (roles && roles.length > 0 && !hasRole(...roles)) {
    return (
      <section className="card" role="alert">
        <h2>403 — Forbidden</h2>
        <p>Your account does not have the role required to view this page.</p>
      </section>
    );
  }

  return <>{children}</>;
}
