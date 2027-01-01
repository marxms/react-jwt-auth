import { api } from "./client";
import type { AuthResponse, SignupResponse, User } from "../auth/types";

export interface SignupPayload {
  username: string;
  email: string;
  password: string;
}

export interface SigninPayload {
  username: string;
  password: string;
}

export const authService = {
  /** POST /api/auth/signup -> 201 with the created user (never a token pair). */
  async signup(payload: SignupPayload): Promise<SignupResponse> {
    const { data } = await api.client.post<SignupResponse>("/auth/signup", payload);
    return data;
  },

  /** POST /api/auth/signin -> 200 with access + refresh tokens and the user. */
  async signin(payload: SigninPayload): Promise<AuthResponse> {
    const { data } = await api.client.post<AuthResponse>("/auth/signin", payload);
    return data;
  },

  /** POST /api/auth/refresh -> 200 with a rotated token pair. */
  async refresh(refreshToken: string): Promise<AuthResponse> {
    const { data } = await api.client.post<AuthResponse>("/auth/refresh", { refreshToken });
    return data;
  },

  /** POST /api/auth/logout -> 204. Returns 401 for an unknown or already revoked token. */
  async logout(refreshToken: string): Promise<void> {
    await api.client.post("/auth/logout", { refreshToken });
  },

  /** GET /api/user/me -> the authenticated user. */
  async me(): Promise<User> {
    const { data } = await api.client.get<User>("/user/me");
    return data;
  },
};
