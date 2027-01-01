import type { AxiosError } from "axios";

import type {
  ApiErrorBody,
  AuthResponse,
  PanelResponse,
  RefreshTokenPayload,
  SigninPayload,
  SignupPayload,
  UserDto,
} from "../types/auth";
import { http, refreshClient } from "./http";

/** Extracts a human readable message from a backend error response. */
export function errorMessage(error: unknown, fallback: string): string {
  const axiosError = error as AxiosError<ApiErrorBody> | undefined;
  const body = axiosError?.response?.data;
  if (body && typeof body === "object" && typeof body.message === "string" && body.message) {
    return body.message;
  }
  return fallback;
}

/** `POST /api/auth/signup` — creates a ROLE_USER account. */
export async function signup(payload: SignupPayload): Promise<UserDto> {
  const response = await refreshClient.post<UserDto>("/auth/signup", payload);
  return response.data;
}

/** `POST /api/auth/signin` — returns a fresh access/refresh token pair. */
export async function signin(payload: SigninPayload): Promise<AuthResponse> {
  const response = await refreshClient.post<AuthResponse>("/auth/signin", payload);
  return response.data;
}

/** `POST /api/auth/logout` — revokes the presented refresh token (204). */
export async function logout(refreshToken: string): Promise<void> {
  const payload: RefreshTokenPayload = { refreshToken };
  await refreshClient.post<void>("/auth/logout", payload);
}

/** `GET /api/user/me` — profile of the authenticated user. */
export async function fetchMe(): Promise<UserDto> {
  const response = await http.get<UserDto>("/user/me");
  return response.data;
}

/** `GET /api/moderator/panel` — requires ROLE_MODERATOR or ROLE_ADMIN. */
export async function fetchModeratorPanel(): Promise<PanelResponse> {
  const response = await http.get<PanelResponse>("/moderator/panel");
  return response.data;
}

/** `GET /api/admin/panel` — requires ROLE_ADMIN. */
export async function fetchAdminPanel(): Promise<PanelResponse> {
  const response = await http.get<PanelResponse>("/admin/panel");
  return response.data;
}
