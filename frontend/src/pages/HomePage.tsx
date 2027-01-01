import { Link } from "react-router-dom";

import { useAuth } from "../auth/AuthContext";

/** Public landing page. */
export default function HomePage() {
  const { isAuthenticated, user } = useAuth();

  return (
    <section className="card">
      <h1>React JWT Auth</h1>
      <p>
        A reference implementation of JWT authentication: Spring Boot 3 issues short-lived HS256
        access tokens plus rotating opaque refresh tokens, and this React 19 client stores them,
        refreshes them silently and gates routes by role.
      </p>
      {isAuthenticated ? (
        <p>
          Signed in as <strong>{user?.username}</strong>. Open your{" "}
          <Link to="/profile">profile</Link> or the <Link to="/boards/user">user board</Link>.
        </p>
      ) : (
        <p>
          <Link to="/login">Login</Link> or <Link to="/register">create an account</Link> to get
          started.
        </p>
      )}
    </section>
  );
}
