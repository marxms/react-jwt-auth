/** Roles the backend can put into an access token and user payload. */
export type Role = "ROLE_USER" | "ROLE_MODERATOR" | "ROLE_ADMIN";

/** Public user shape returned by /api/auth/* and /api/user/me (never contains the password). */
export interface User {
  id: number;
  username: string;
  email: string;
  roles: Role[];
}

/** Successful signup response body. */
export type SignupResponse = User;

/** Successful signin/refresh response body. */
export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  user: User;
}

/** Error payload returned by the backend for every non-2xx response. */
export interface ApiErrorBody {
  timestamp?: string;
  status?: number;
  error?: string;
  message?: string;
  path?: string;
  details?: { field: string; message: string }[];
}
