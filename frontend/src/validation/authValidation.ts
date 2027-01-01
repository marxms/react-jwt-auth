/**
 * Client-side form validation, run in `onSubmit` before any HTTP call is made.
 *
 * The rules mirror the backend Bean Validation constraints on `SignupRequest`
 * (username 3–50 characters, valid email up to 255 characters, password 8–128
 * characters) so that obviously invalid input never reaches the API.
 */

export interface SigninFormValues {
  username: string;
  password: string;
}

export interface SignupFormValues {
  username: string;
  email: string;
  password: string;
  confirmPassword: string;
}

export type FieldErrors<T> = Partial<Record<keyof T, string>>;

export const USERNAME_MIN = 3;
export const USERNAME_MAX = 50;
export const PASSWORD_MIN = 8;
export const PASSWORD_MAX = 128;
export const EMAIL_MAX = 255;

/** Pragmatic email shape check (something@something.tld). */
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function validateEmail(email: string): string | undefined {
  const value = email.trim();
  if (!value) {
    return "Email is required";
  }
  if (value.length > EMAIL_MAX) {
    return `Email must be at most ${EMAIL_MAX} characters`;
  }
  if (!EMAIL_PATTERN.test(value)) {
    return "Email must be a valid address";
  }
  return undefined;
}

export function validateUsername(username: string): string | undefined {
  const value = username.trim();
  if (!value) {
    return "Username is required";
  }
  if (value.length < USERNAME_MIN || value.length > USERNAME_MAX) {
    return `Username must be between ${USERNAME_MIN} and ${USERNAME_MAX} characters`;
  }
  return undefined;
}

/** Password rule shared by signup (registration) forms. */
export function validateNewPassword(password: string): string | undefined {
  if (!password) {
    return "Password is required";
  }
  if (password.length < PASSWORD_MIN || password.length > PASSWORD_MAX) {
    return `Password must be between ${PASSWORD_MIN} and ${PASSWORD_MAX} characters`;
  }
  return undefined;
}

export function validateSignin(values: SigninFormValues): FieldErrors<SigninFormValues> {
  const errors: FieldErrors<SigninFormValues> = {};
  if (!values.username.trim()) {
    errors.username = "Username is required";
  }
  if (!values.password) {
    errors.password = "Password is required";
  }
  return errors;
}

export function validateSignup(values: SignupFormValues): FieldErrors<SignupFormValues> {
  const errors: FieldErrors<SignupFormValues> = {};

  const usernameError = validateUsername(values.username);
  if (usernameError) {
    errors.username = usernameError;
  }

  const emailError = validateEmail(values.email);
  if (emailError) {
    errors.email = emailError;
  }

  const passwordError = validateNewPassword(values.password);
  if (passwordError) {
    errors.password = passwordError;
  }

  if (!values.confirmPassword) {
    errors.confirmPassword = "Please repeat the password";
  } else if (values.confirmPassword !== values.password) {
    errors.confirmPassword = "Passwords do not match";
  }

  return errors;
}

export function hasErrors<T>(errors: FieldErrors<T>): boolean {
  return Object.values(errors).some((message) => Boolean(message));
}
