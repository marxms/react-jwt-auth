/** Roles assigned by the backend. */
export type Role = "ROLE_USER" | "ROLE_MODERATOR" | "ROLE_ADMIN";

/** Safe user projection returned by the backend (never contains a password hash). */
export interface UserDto {
  id: number;
  username: string;
  email: string;
  roles: Role[];
}

/** Response body of `POST /api/auth/signin` and `POST /api/auth/refresh`. */
export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  user: UserDto;
}

/** Request body of `POST /api/auth/signup`. */
export interface SignupPayload {
  username: string;
  email: string;
  password: string;
}

/** Request body of `POST /api/auth/signin`. */
export interface SigninPayload {
  username: string;
  password: string;
}

/** Request body of `POST /api/auth/refresh` and `POST /api/auth/logout`. */
export interface RefreshTokenPayload {
  refreshToken: string;
}

/** Body returned by `GET /api/moderator/panel` and `GET /api/admin/panel`. */
export interface PanelResponse {
  message: string;
  username: string;
}

/** Error body produced by the backend exception handler. */
export interface ApiErrorBody {
  status: number;
  error: string;
  message: string;
  fieldErrors?: Record<string, string>;
}
