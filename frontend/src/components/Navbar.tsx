import { Link, useNavigate } from "react-router-dom";

import { useAuth } from "../auth/AuthContext";

/** Navigation bar: shows different links depending on session and roles. */
export default function Navbar() {
  const { user, isAuthenticated, hasRole, logout } = useAuth();
  const navigate = useNavigate();

  async function handleLogout() {
    await logout();
    navigate("/login", { replace: true });
  }

  return (
    <header className="navbar">
      <Link className="brand" to="/">
        React JWT Auth
      </Link>
      <nav aria-label="Main navigation">
        <Link to="/">Home</Link>
        {isAuthenticated && <Link to="/profile">Profile</Link>}
        {isAuthenticated && <Link to="/boards/user">User board</Link>}
        {hasRole("ROLE_MODERATOR", "ROLE_ADMIN") && <Link to="/boards/moderator">Moderator board</Link>}
        {hasRole("ROLE_ADMIN") && <Link to="/boards/admin">Admin board</Link>}
        {!isAuthenticated && <Link to="/login">Login</Link>}
        {!isAuthenticated && <Link to="/register">Register</Link>}
        {isAuthenticated && (
          <button type="button" className="link-button" onClick={handleLogout}>
            Logout{user ? ` (${user.username})` : ""}
          </button>
        )}
      </nav>
    </header>
  );
}
