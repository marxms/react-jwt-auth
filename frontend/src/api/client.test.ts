import type { AxiosAdapter, AxiosResponse, InternalAxiosRequestConfig } from "axios";
import { createApiClient, errorMessage, errorStatus } from "./client";
import { tokenStorage } from "../auth/tokenStorage";
import type { User } from "../auth/types";

const user: User = { id: 1, username: "alice", email: "a@example.com", roles: ["ROLE_USER"] };

function ok<T>(data: T): AxiosResponse<T> {
  return { data, status: 200, statusText: "OK", headers: {}, config: {} as InternalAxiosRequestConfig };
}

function status(code: number, data: unknown): AxiosResponse {
  return {
    data,
    status: code,
    statusText: code === 401 ? "Unauthorized" : "Error",
    headers: {},
    config: {} as InternalAxiosRequestConfig,
  };
}

/**
 * Fake transport: maps "METHOD url" to a response. Adapters receive the request config and
 * must reject with an Axios-shaped error for non-2xx statuses, which is what axios does.
 */
function adapterFor(
  routes: Record<string, (config: InternalAxiosRequestConfig) => AxiosResponse>,
): AxiosAdapter {
  return async (config) => {
    const key = `${(config.method ?? "get").toUpperCase()} ${config.url ?? ""}`;
    const handler = routes[key];
    const response = handler ? handler(config) : status(404, { message: "Not found" });
    if (response.status >= 400) {
      const error = Object.assign(new Error(response.statusText), {
        isAxiosError: true,
        config,
        response,
      });
      throw error;
    }
    return response;
  };
}

const session = (overrides: Partial<{ accessToken: string; refreshToken: string }> = {}) =>
  tokenStorage.saveSession({
    accessToken: overrides.accessToken ?? "stale",
    refreshToken: overrides.refreshToken ?? "refresh-1",
    user,
  });

const refreshSuccess = () =>
  ok({
    accessToken: "fresh",
    refreshToken: "refresh-2",
    tokenType: "Bearer",
    expiresIn: 900,
    user,
  });

describe("api client", () => {
  afterEach(() => {
    tokenStorage.clear();
  });

  it("attaches the access token as a Bearer header", async () => {
    session({ accessToken: "access-1" });
    let seen: string | undefined;
    const { client } = createApiClient({
      adapter: adapterFor({
        "GET /user/me": (config) => {
          seen = config.headers.get("Authorization") as string;
          return ok({ username: "alice" });
        },
      }),
    });

    await client.get("/user/me");
    expect(seen).toBe("Bearer access-1");
  });

  it("does not attach a token to auth endpoints", async () => {
    session({ accessToken: "access-1" });
    let seen: unknown = "unset";
    const { client } = createApiClient({
      adapter: adapterFor({
        "POST /auth/signin": (config) => {
          seen = config.headers.get("Authorization");
          return ok({});
        },
      }),
    });

    await client.post("/auth/signin", { username: "alice", password: "x" });
    expect(seen).toBeFalsy();
  });

  it("refreshes once on 401 and retries the original request", async () => {
    session();
    let attempts = 0;
    let refreshCalls = 0;
    const { client } = createApiClient({
      adapter: adapterFor({
        "GET /user/me": () => {
          attempts += 1;
          return attempts === 1 ? status(401, { message: "expired" }) : ok({ username: "alice" });
        },
        "POST /auth/refresh": () => {
          refreshCalls += 1;
          return refreshSuccess();
        },
      }),
    });

    const response = await client.get("/user/me");
    expect(response.status).toBe(200);
    expect(attempts).toBe(2);
    expect(refreshCalls).toBe(1);
    expect(tokenStorage.getAccessToken()).toBe("fresh");
    expect(tokenStorage.getRefreshToken()).toBe("refresh-2");
  });

  it("shares a single refresh between concurrent 401 responses", async () => {
    session();
    let refreshCalls = 0;
    let seenFreshInFlight = false;
    const { client } = createApiClient({
      adapter: adapterFor({
        "GET /user/me": (config) =>
          config.headers.get("Authorization") === "Bearer fresh"
            ? ok({ username: "alice" })
            : status(401, { message: "expired" }),
        "GET /moderator/panel": (config) =>
          config.headers.get("Authorization") === "Bearer fresh"
            ? ok({ message: "ok" })
            : status(401, { message: "expired" }),
        "POST /auth/refresh": () => {
          refreshCalls += 1;
          seenFreshInFlight = true;
          return refreshSuccess();
        },
      }),
    });

    const [a, b] = await Promise.all([client.get("/user/me"), client.get("/moderator/panel")]);
    expect(a.status).toBe(200);
    expect(b.status).toBe(200);
    expect(refreshCalls).toBe(1);
    expect(seenFreshInFlight).toBe(true);
  });

  it("clears the session and notifies when the refresh fails", async () => {
    session();
    const onAuthFailure = vi.fn();
    const { client } = createApiClient({
      onAuthFailure,
      adapter: adapterFor({
        "GET /user/me": () => status(401, { message: "expired" }),
        "POST /auth/refresh": () => status(401, { message: "Invalid refresh token" }),
      }),
    });

    await expect(client.get("/user/me")).rejects.toBeTruthy();
    expect(onAuthFailure).toHaveBeenCalledTimes(1);
    expect(tokenStorage.getAccessToken()).toBeNull();
    expect(tokenStorage.getRefreshToken()).toBeNull();
    expect(tokenStorage.getUser()).toBeNull();
  });

  it("does not try to refresh when no refresh token is stored", async () => {
    tokenStorage.clear();
    let refreshCalls = 0;
    const onAuthFailure = vi.fn();
    const { client } = createApiClient({
      onAuthFailure,
      adapter: adapterFor({
        "GET /user/me": () => status(401, { message: "expired" }),
        "POST /auth/refresh": () => {
          refreshCalls += 1;
          return refreshSuccess();
        },
      }),
    });

    await expect(client.get("/user/me")).rejects.toBeTruthy();
    expect(refreshCalls).toBe(0);
    expect(onAuthFailure).toHaveBeenCalledTimes(1);
  });

  it("retries at most once per request", async () => {
    session();
    let attempts = 0;
    const { client } = createApiClient({
      adapter: adapterFor({
        "GET /user/me": () => {
          attempts += 1;
          return status(401, { message: "still unauthorized" });
        },
        "POST /auth/refresh": () => refreshSuccess(),
      }),
    });

    await expect(client.get("/user/me")).rejects.toBeTruthy();
    expect(attempts).toBe(2);
  });

  it("never refreshes on a 401 from an auth endpoint", async () => {
    session();
    let refreshCalls = 0;
    const { client } = createApiClient({
      adapter: adapterFor({
        "POST /auth/signin": () => status(401, { message: "Invalid username or password" }),
        "POST /auth/refresh": () => {
          refreshCalls += 1;
          return refreshSuccess();
        },
      }),
    });

    await expect(client.post("/auth/signin", { username: "a", password: "b" })).rejects.toBeTruthy();
    expect(refreshCalls).toBe(0);
  });

  it("never refreshes on a 401 from the logout endpoint", async () => {
    session();
    let refreshCalls = 0;
    const { client } = createApiClient({
      adapter: adapterFor({
        "POST /auth/logout": () => status(401, { message: "Unknown refresh token" }),
        "POST /auth/refresh": () => {
          refreshCalls += 1;
          return refreshSuccess();
        },
      }),
    });

    await expect(client.post("/auth/logout", { refreshToken: "refresh-1" })).rejects.toBeTruthy();
    expect(refreshCalls).toBe(0);
  });
});

describe("error helpers", () => {
  it("prefers the backend message", () => {
    const error = Object.assign(new Error("Request failed"), {
      isAxiosError: true,
      response: { status: 401, data: { message: "Invalid username or password" } },
    });
    expect(errorMessage(error)).toBe("Invalid username or password");
    expect(errorStatus(error)).toBe(401);
  });

  it("joins validation details when there is no top-level message", () => {
    const error = Object.assign(new Error("Request failed"), {
      isAxiosError: true,
      response: {
        status: 400,
        data: { details: [{ message: "username is required" }, { message: "password is required" }] },
      },
    });
    expect(errorMessage(error)).toBe("username is required, password is required");
  });

  it("falls back when the error is not an Axios error", () => {
    expect(errorMessage(new Error("boom"))).toBe("boom");
    expect(errorMessage("nope", "fallback")).toBe("fallback");
    expect(errorStatus(new Error("boom"))).toBeUndefined();
  });
});
