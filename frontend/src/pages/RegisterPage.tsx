import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";

import { errorMessage } from "../api/authApi";
import { useAuth } from "../auth/AuthContext";
import {
  hasErrors,
  validateSignup,
  type FieldErrors,
  type SignupFormValues,
} from "../validation/authValidation";

/** `/register` — creates a ROLE_USER account, then redirects to `/login`. */
export default function RegisterPage() {
  const { signup } = useAuth();
  const navigate = useNavigate();

  const [values, setValues] = useState<SignupFormValues>({
    username: "",
    email: "",
    password: "",
    confirmPassword: "",
  });
  const [errors, setErrors] = useState<FieldErrors<SignupFormValues>>({});
  const [serverError, setServerError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  function update(field: keyof SignupFormValues, value: string) {
    setValues((current) => ({ ...current, [field]: value }));
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setServerError(null);

    const validationErrors = validateSignup(values);
    setErrors(validationErrors);
    if (hasErrors(validationErrors)) {
      // Invalid input: no request is sent to the API.
      return;
    }

    setSubmitting(true);
    try {
      await signup({
        username: values.username.trim(),
        email: values.email.trim(),
        password: values.password,
      });
      navigate("/login", { replace: true, state: { registered: true } });
    } catch (error) {
      setServerError(errorMessage(error, "Registration failed"));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="card">
      <h1>Register</h1>
      {/* `noValidate` disables the browser's native bubbles so that the explicit
          JavaScript validation in `handleSubmit` always runs first and renders
          the inline messages below each field. */}
      <form onSubmit={handleSubmit} aria-label="register-form" noValidate>
        <div className="field">
          <label htmlFor="register-username">Username</label>
          <input
            id="register-username"
            name="username"
            type="text"
            autoComplete="username"
            value={values.username}
            onChange={(event) => update("username", event.target.value)}
            aria-invalid={errors.username ? "true" : "false"}
            aria-describedby={errors.username ? "register-username-error" : undefined}
          />
          {errors.username && (
            <p className="error" id="register-username-error" role="alert">
              {errors.username}
            </p>
          )}
        </div>

        <div className="field">
          <label htmlFor="register-email">Email</label>
          <input
            id="register-email"
            name="email"
            type="email"
            autoComplete="email"
            value={values.email}
            onChange={(event) => update("email", event.target.value)}
            aria-invalid={errors.email ? "true" : "false"}
            aria-describedby={errors.email ? "register-email-error" : undefined}
          />
          {errors.email && (
            <p className="error" id="register-email-error" role="alert">
              {errors.email}
            </p>
          )}
        </div>

        <div className="field">
          <label htmlFor="register-password">Password</label>
          <input
            id="register-password"
            name="password"
            type="password"
            autoComplete="new-password"
            value={values.password}
            onChange={(event) => update("password", event.target.value)}
            aria-invalid={errors.password ? "true" : "false"}
            aria-describedby={errors.password ? "register-password-error" : undefined}
          />
          {errors.password && (
            <p className="error" id="register-password-error" role="alert">
              {errors.password}
            </p>
          )}
          <p className="hint">At least 8 characters.</p>
        </div>

        <div className="field">
          <label htmlFor="register-confirm-password">Repeat password</label>
          <input
            id="register-confirm-password"
            name="confirmPassword"
            type="password"
            autoComplete="new-password"
            value={values.confirmPassword}
            onChange={(event) => update("confirmPassword", event.target.value)}
            aria-invalid={errors.confirmPassword ? "true" : "false"}
            aria-describedby={
              errors.confirmPassword ? "register-confirm-password-error" : undefined
            }
          />
          {errors.confirmPassword && (
            <p className="error" id="register-confirm-password-error" role="alert">
              {errors.confirmPassword}
            </p>
          )}
        </div>

        {serverError && (
          <p className="error" role="alert">
            {serverError}
          </p>
        )}

        <button type="submit" disabled={submitting}>
          {submitting ? "Creating account…" : "Register"}
        </button>
      </form>
      <p className="hint">
        Already registered? <Link to="/login">Login</Link>.
      </p>
    </section>
  );
}
