import { useState, type FormEvent } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";

import { errorMessage } from "../api/authApi";
import { useAuth } from "../auth/AuthContext";
import { hasErrors, validateSignin, type FieldErrors, type SigninFormValues } from "../validation/authValidation";

/** `/login` — signs in with username and password. */
export default function LoginPage() {
  const { signin, isAuthenticated } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from ?? "/profile";

  const [values, setValues] = useState<SigninFormValues>({ username: "", password: "" });
  const [errors, setErrors] = useState<FieldErrors<SigninFormValues>>({});
  const [serverError, setServerError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  function update(field: keyof SigninFormValues, value: string) {
    setValues((current) => ({ ...current, [field]: value }));
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setServerError(null);

    const validationErrors = validateSignin(values);
    setErrors(validationErrors);
    if (hasErrors(validationErrors)) {
      // Invalid input: no request is sent to the API.
      return;
    }

    setSubmitting(true);
    try {
      await signin({ username: values.username.trim(), password: values.password });
      navigate(from, { replace: true });
    } catch (error) {
      setServerError(errorMessage(error, "Sign in failed"));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="card">
      <h1>Login</h1>
      {isAuthenticated && <p className="status">You are already signed in.</p>}
      {/* `noValidate` disables the browser's native bubbles so that the explicit
          JavaScript validation in `handleSubmit` always runs first and renders
          the inline messages below each field. */}
      <form onSubmit={handleSubmit} aria-label="login-form" noValidate>
        <div className="field">
          <label htmlFor="login-username">Username</label>
          <input
            id="login-username"
            name="username"
            type="text"
            autoComplete="username"
            value={values.username}
            onChange={(event) => update("username", event.target.value)}
            aria-invalid={errors.username ? "true" : "false"}
            aria-describedby={errors.username ? "login-username-error" : undefined}
          />
          {errors.username && (
            <p className="error" id="login-username-error" role="alert">
              {errors.username}
            </p>
          )}
        </div>

        <div className="field">
          <label htmlFor="login-password">Password</label>
          <input
            id="login-password"
            name="password"
            type="password"
            autoComplete="current-password"
            value={values.password}
            onChange={(event) => update("password", event.target.value)}
            aria-invalid={errors.password ? "true" : "false"}
            aria-describedby={errors.password ? "login-password-error" : undefined}
          />
          {errors.password && (
            <p className="error" id="login-password-error" role="alert">
              {errors.password}
            </p>
          )}
        </div>

        {serverError && (
          <p className="error" role="alert">
            {serverError}
          </p>
        )}

        <button type="submit" disabled={submitting}>
          {submitting ? "Signing in…" : "Sign in"}
        </button>
      </form>
      <p className="hint">
        No account yet? <Link to="/register">Register</Link>.
      </p>
    </section>
  );
}
