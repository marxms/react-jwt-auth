import { Link, NavLink, Outlet, useNavigate } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";

export default function Layout() {
  const { user, isAuthenticated, hasRole, signout } = useAuth();
  const navigate = useNavigate();

  async function handleSignout() {
    await signout();
    navigate("/login", { replace: true });
  }

  const linkClass = ({ isActive }: { isActive: boolean }) => (isActive ? "nav-link active" : "nav-link");

  return (
    <div className="app">
      <header>
        <h1>React JWT Auth</h1>
        <nav aria-label="Main navigation">
          <NavLink className={linkClass} to="/" end>
            Home
          </NavLink>
          {isAuthenticated && (
            <>
              <NavLink className={linkClass} to="/profile">
                Profile
              </NavLink>
              <NavLink className={linkClass} to="/boards/user">
                User board
              </NavLink>
              {hasRole("ROLE_MODERATOR") && (
                <NavLink className={linkClass} to="/boards/moderator">
                  Moderator board
                </NavLink>
              )}
              {hasRole("ROLE_ADMIN") && (
                <NavLink className={linkClass} to="/boards/admin">
                  Admin board
                </NavLink>
              )}
              <button type="button" onClick={handleSignout}>
                Sign out
              </button>
            </>
          )}
          {!isAuthenticated && (
            <>
              <NavLink className={linkClass} to="/login">
                Sign in
              </NavLink>
              <NavLink className={linkClass} to="/register">
                Register
              </NavLink>
            </>
          )}
        </nav>
        {user && (
          <p className="session">
            Signed in as <strong>{user.username}</strong> ({user.roles.join(", ")})
          </p>
        )}
      </header>
      <main>
        <Outlet />
      </main>
      <footer>
        <Link to="/">React JWT Auth reference</Link>
      </footer>
    </div>
  );
}
