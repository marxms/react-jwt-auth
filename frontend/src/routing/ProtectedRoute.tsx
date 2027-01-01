import { Navigate, useLocation } from "react-router-dom";
import type { ReactNode } from "react";
import { useAuth } from "../auth/AuthContext";
import type { Role } from "../auth/types";

export interface ProtectedRouteProps {
  children: ReactNode;
  /** Roles allowed to see the route. Any authenticated user sees it when omitted. */
  roles?: Role[];
}

/**
 * Guards a route:
 * - while the stored session is being validated it renders a loading state (no flicker);
 * - an anonymous visitor is redirected to /login and the intended path is kept in location state;
 * - an authenticated user without one of the required roles sees a 403 panel.
 */
export default function ProtectedRoute({ children, roles }: ProtectedRouteProps) {
  const { user, initializing } = useAuth();
  const location = useLocation();

  if (initializing) {
    return <p role="status">Checking your session…</p>;
  }

  if (!user) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  if (roles && roles.length > 0 && !roles.some((role) => user.roles.includes(role))) {
    return (
      <section aria-labelledby="forbidden-heading" role="alert">
        <h2 id="forbidden-heading">403 — Access denied</h2>
        <p>
          Your account ({user.username}) does not have permission to view this page. Required
          role: {roles.join(" or ")}.
        </p>
      </section>
    );
  }

  return <>{children}</>;
}
