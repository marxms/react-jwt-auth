import { beforeEach, describe, expect, it } from "vitest";

import { clearTokens, getAccessToken, getRefreshToken, setTokens } from "../auth/tokenStorage";
import { fetchAdminPanel, fetchMe, fetchModeratorPanel } from "./authApi";
import { installMockAdapter } from "../testUtils";

const moderatorUser = {
  id: 1,
  username: "alice",
  email: "alice@example.com",
  roles: ["ROLE_USER", "ROLE_MODERATOR"] as const,
};

describe("axios interceptors", () => {
  beforeEach(() => {
    clearTokens();
  });

  it("attaches the bearer access token to authenticated requests", async () => {
    setTokens("access-abc", "refresh-abc");
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 200, data: moderatorUser };
      }
      return { status: 404 };
    });

    await fetchMe();

    expect(requests[0].authorization).toBe("Bearer access-abc");
  });

  it("shares a single refresh request between concurrent 401 responses", async () => {
    setTokens("expired-access", "refresh-1");
    let refreshCount = 0;

    const { requests } = installMockAdapter((config) => {
      // Both protected endpoints reject the stale access token until the
      // interceptor has refreshed it.
      if (config.url === "/moderator/panel" || config.url === "/admin/panel") {
        const authorization = config.headers?.Authorization;
        if (authorization !== "Bearer fresh-access") {
          return { status: 401, data: { message: "Access token expired" } };
        }
        return {
          status: 200,
          data: {
            message: config.url === "/admin/panel" ? "Admin panel" : "Moderator panel",
            username: "alice",
          },
        };
      }
      if (config.url === "/auth/refresh") {
        refreshCount += 1;
        return {
          status: 200,
          data: {
            accessToken: "fresh-access",
            refreshToken: "fresh-refresh",
            tokenType: "Bearer",
            expiresIn: 900,
            user: moderatorUser,
          },
        };
      }
      return { status: 404 };
    });

    await Promise.all([fetchModeratorPanel(), fetchAdminPanel()]);

    expect(refreshCount).toBe(1);
    expect(requests.filter((request) => request.url === "/auth/refresh")).toHaveLength(1);
    expect(getAccessToken()).toBe("fresh-access");
    expect(getRefreshToken()).toBe("fresh-refresh");
  });

  it("does not retry more than once when the replayed request still returns 401", async () => {
    setTokens("expired-access", "refresh-1");

    const { requests } = installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 401, data: { message: "Access token expired" } };
      }
      if (config.url === "/auth/refresh") {
        return {
          status: 200,
          data: {
            accessToken: "fresh-access",
            refreshToken: "fresh-refresh",
            tokenType: "Bearer",
            expiresIn: 900,
            user: moderatorUser,
          },
        };
      }
      return { status: 404 };
    });

    await expect(fetchMe()).rejects.toThrow();

    expect(requests.filter((request) => request.url === "/user/me")).toHaveLength(2);
    expect(requests.filter((request) => request.url === "/auth/refresh")).toHaveLength(1);
  });

  it("rejects without calling /auth/refresh when no refresh token is stored", async () => {
    setTokens("expired-access", "");
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 401, data: { message: "Access token expired" } };
      }
      return { status: 404 };
    });

    await expect(fetchMe()).rejects.toThrow();
    expect(requests.some((request) => request.url === "/auth/refresh")).toBe(false);
  });
});
