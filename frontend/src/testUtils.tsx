import { render } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { AxiosError, type AxiosResponse, type InternalAxiosRequestConfig } from "axios";

import App from "./App";
import { http, refreshClient } from "./api/http";
import { AuthProvider } from "./auth/AuthContext";
import type { AuthResponse, UserDto } from "./types/auth";

/** Renders the whole app (routes + auth provider) at a given path. */
export function renderApp(initialPath = "/") {
  return render(
    <MemoryRouter initialEntries={[initialPath]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

export interface RecordedRequest {
  method: string;
  url: string;
  authorization: string | undefined;
  body: unknown;
}

export interface MockResponse {
  status: number;
  data?: unknown;
}

export type AdapterHandler = (
  config: InternalAxiosRequestConfig,
) => MockResponse | Promise<MockResponse>;

/**
 * Replaces the axios adapters of both instances with an in-memory fake so tests
 * can assert on the exact requests that reach the network layer.
 */
export function installMockAdapter(handler: AdapterHandler) {
  const requests: RecordedRequest[] = [];

  const adapter = async (config: InternalAxiosRequestConfig): Promise<AxiosResponse> => {
    const headers = config.headers as unknown as Record<string, string | undefined>;
    const rawBody = config.data as string | undefined;
    requests.push({
      method: (config.method ?? "get").toLowerCase(),
      url: config.url ?? "",
      authorization: headers?.Authorization ?? headers?.authorization,
      body: rawBody ? JSON.parse(rawBody) : undefined,
    });

    const response = await handler(config);
    const axiosResponse = {
      data: response.data ?? {},
      status: response.status,
      statusText: String(response.status),
      headers: {},
      config,
    } as AxiosResponse;

    // Adapters are responsible for rejecting non-2xx statuses (that is what
    // axios' own `settle` does inside the xhr/http adapters).
    if (response.status < 200 || response.status >= 300) {
      throw new AxiosError(
        `Request failed with status code ${response.status}`,
        response.status >= 500 ? AxiosError.ERR_BAD_RESPONSE : AxiosError.ERR_BAD_REQUEST,
        config,
        null,
        axiosResponse,
      );
    }
    return axiosResponse;
  };

  http.defaults.adapter = adapter;
  refreshClient.defaults.adapter = adapter;

  return { requests };
}

export const aliceUser: UserDto = {
  id: 1,
  username: "alice",
  email: "alice@example.com",
  roles: ["ROLE_USER"],
};

export const adminUser: UserDto = {
  id: 2,
  username: "root",
  email: "root@example.com",
  roles: ["ROLE_ADMIN"],
};

export function authResponse(user: UserDto, suffix = "1"): AuthResponse {
  return {
    accessToken: `access-${suffix}`,
    refreshToken: `refresh-${suffix}`,
    tokenType: "Bearer",
    expiresIn: 900,
    user,
  };
}

/** Clears persisted tokens between tests. */
export function resetStorage(): void {
  window.localStorage.clear();
}
