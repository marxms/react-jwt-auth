import { useState, type FormEvent } from "react";
import { Link, Navigate, useLocation, useNavigate } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";
import { errorMessage } from "../api/client";

interface LocationState {
  from?: string;
  /** Username to prefill after a successful registration at /register. */
  registered?: string;
}

export default function LoginPage() {
  const { signin, isAuthenticated } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const state = location.state as LocationState | null;

  const [username, setUsername] = useState(state?.registered ?? "");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  if (isAuthenticated) {
    return <Navigate to={state?.from ?? "/profile"} replace />;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await signin({ username: username.trim(), password });
      navigate(state?.from ?? "/profile", { replace: true });
    } catch (err) {
      // The backend returns 401 with a generic "Invalid username or password" message.
      setError(errorMessage(err, "Sign in failed"));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section aria-labelledby="login-heading">
      <h2 id="login-heading">Sign in</h2>
      {state?.registered && (
        <p role="status">Account “{state.registered}” created. Sign in to continue.</p>
      )}
      <form onSubmit={handleSubmit} noValidate>
        <div>
          <label htmlFor="login-username">Username</label>
          <input
            id="login-username"
            name="username"
            type="text"
            autoComplete="username"
            value={username}
            onChange={(event) => setUsername(event.target.value)}
            required
          />
        </div>
        <div>
          <label htmlFor="login-password">Password</label>
          <input
            id="login-password"
            name="password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            required
          />
        </div>
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        <button type="submit" disabled={submitting}>
          {submitting ? "Signing in…" : "Sign in"}
        </button>
      </form>
      <p>
        No account yet? <Link to="/register">Register</Link>
      </p>
    </section>
  );
}
