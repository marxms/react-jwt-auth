import { Link } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";

export default function HomePage() {
  const { user, isAuthenticated } = useAuth();

  return (
    <section aria-labelledby="home-heading">
      <h2 id="home-heading">Welcome</h2>
      <p>
        A reference implementation of JWT authentication: Spring Boot 3 issues short-lived access
        tokens and rotating refresh tokens; this React single-page app stores them, attaches the
        access token to every API call and refreshes it transparently.
      </p>

      {isAuthenticated && user ? (
        <ul>
          <li>
            You are signed in as <strong>{user.username}</strong> with roles {user.roles.join(", ")}.
          </li>
          <li>
            <Link to="/profile">View your profile</Link>
          </li>
          <li>
            <Link to="/boards/user">Open the user board</Link>
          </li>
        </ul>
      ) : (
        <ul>
          <li>
            <Link to="/register">Create an account</Link> (always granted ROLE_USER)
          </li>
          <li>
            <Link to="/login">Sign in</Link> with an existing account
          </li>
        </ul>
      )}
    </section>
  );
}
