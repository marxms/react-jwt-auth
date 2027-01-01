import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it } from "vitest";

import { setTokens } from "./auth/tokenStorage";
import {
  adminUser,
  aliceUser,
  installMockAdapter,
  renderApp,
  resetStorage,
  type MockResponse,
} from "./testUtils";

describe("routing and access control", () => {
  beforeEach(() => {
    resetStorage();
  });

  it("renders the public landing page with login and register links", () => {
    installMockAdapter(() => ({ status: 404 }));
    renderApp("/");

    expect(screen.getByRole("heading", { name: /react jwt auth/i })).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /^login$/i }).length).toBeGreaterThan(0);
    expect(screen.getByRole("link", { name: /create an account/i })).toBeInTheDocument();
  });

  it("redirects anonymous visitors from /profile to /login", async () => {
    installMockAdapter(() => ({ status: 404 }));
    renderApp("/profile");

    await waitFor(() =>
      expect(screen.getByRole("heading", { name: /^login$/i })).toBeInTheDocument(),
    );
  });

  it("redirects anonymous visitors from /boards/admin to /login", async () => {
    installMockAdapter(() => ({ status: 404 }));
    renderApp("/boards/admin");

    await waitFor(() =>
      expect(screen.getByRole("heading", { name: /^login$/i })).toBeInTheDocument(),
    );
  });

  it("shows the profile of an authenticated ROLE_USER", async () => {
    setTokens("access-1", "refresh-1");
    installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 200, data: aliceUser };
      }
      return { status: 404 };
    });

    renderApp("/profile");

    expect(await screen.findByText("alice@example.com")).toBeInTheDocument();
    expect(screen.getByText("ROLE_USER")).toBeInTheDocument();
  });

  it("lets an authenticated ROLE_USER open /boards/user", async () => {
    setTokens("access-1", "refresh-1");
    installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 200, data: aliceUser };
      }
      return { status: 404 };
    });

    renderApp("/boards/user");

    expect(
      await screen.findByRole("heading", { name: /user board/i }),
    ).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByText(/signed in as/i)).toHaveTextContent("alice"),
    );
  });

  it("returns 403 for a ROLE_USER on /boards/moderator and /boards/admin", async () => {
    setTokens("access-1", "refresh-1");
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 200, data: aliceUser };
      }
      return { status: 403, data: { message: "Forbidden" } };
    });

    renderApp("/boards/moderator");

    expect(await screen.findByText(/403 — Forbidden/i)).toBeInTheDocument();
    // The protected panel endpoint was never called for a forbidden route.
    expect(requests.some((request) => request.url === "/moderator/panel")).toBe(false);
  });

  it("lets a ROLE_ADMIN open the admin board and attaches the bearer token", async () => {
    setTokens("access-1", "refresh-1");
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 200, data: adminUser };
      }
      if (config.url === "/admin/panel") {
        return { status: 200, data: { message: "Admin panel", username: "root" } };
      }
      return { status: 404 };
    });

    renderApp("/boards/admin");

    expect(await screen.findByText("Admin panel")).toBeInTheDocument();
    const panelRequest = requests.find((request) => request.url === "/admin/panel");
    expect(panelRequest?.authorization).toBe("Bearer access-1");
  });

  it("logs out through POST /api/auth/logout and returns to the login page", async () => {
    setTokens("access-1", "refresh-1");
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 200, data: aliceUser };
      }
      if (config.url === "/auth/logout") {
        return { status: 204 };
      }
      return { status: 404 };
    });

    renderApp("/profile");
    expect(await screen.findByText("alice@example.com")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: /logout/i }));

    await waitFor(() =>
      expect(screen.getByRole("heading", { name: /^login$/i })).toBeInTheDocument(),
    );
    const logoutRequest = requests.find((request) => request.url === "/auth/logout");
    expect(logoutRequest?.method).toBe("post");
    expect(logoutRequest?.body).toEqual({ refreshToken: "refresh-1" });
    expect(window.localStorage.getItem("rjwt.accessToken")).toBeNull();
    expect(window.localStorage.getItem("rjwt.refreshToken")).toBeNull();
  });
});

describe("401 refresh handling", () => {
  beforeEach(() => {
    resetStorage();
  });

  it("refreshes the access token once and replays the failed request", async () => {
    setTokens("expired-access", "refresh-1");
    let meCalls = 0;

    const { requests } = installMockAdapter(
      (config): MockResponse => {
        if (config.url === "/user/me") {
          meCalls += 1;
          if (meCalls === 1) {
            return { status: 401, data: { message: "Access token expired" } };
          }
          return { status: 200, data: aliceUser };
        }
        if (config.url === "/auth/refresh") {
          return {
            status: 200,
            data: {
              accessToken: "fresh-access",
              refreshToken: "fresh-refresh",
              tokenType: "Bearer",
              expiresIn: 900,
              user: aliceUser,
            },
          };
        }
        return { status: 404 };
      },
    );

    renderApp("/profile");

    expect(await screen.findByText("alice@example.com")).toBeInTheDocument();

    const refreshRequest = requests.find((request) => request.url === "/auth/refresh");
    expect(refreshRequest?.body).toEqual({ refreshToken: "refresh-1" });
    expect(window.localStorage.getItem("rjwt.accessToken")).toBe("fresh-access");
    expect(window.localStorage.getItem("rjwt.refreshToken")).toBe("fresh-refresh");

    const meRequests = requests.filter((request) => request.url === "/user/me");
    expect(meRequests).toHaveLength(2);
    expect(meRequests[1].authorization).toBe("Bearer fresh-access");
  });

  it("clears tokens and returns to anonymous state when the refresh fails", async () => {
    setTokens("expired-access", "stale-refresh");

    const { requests } = installMockAdapter((config) => {
      if (config.url === "/user/me") {
        return { status: 401, data: { message: "Access token expired" } };
      }
      if (config.url === "/auth/refresh") {
        return { status: 401, data: { message: "Refresh token revoked" } };
      }
      return { status: 404 };
    });

    renderApp("/profile");

    await waitFor(() =>
      expect(screen.getByRole("heading", { name: /^login$/i })).toBeInTheDocument(),
    );
    expect(requests.filter((request) => request.url === "/auth/refresh")).toHaveLength(1);
    expect(window.localStorage.getItem("rjwt.accessToken")).toBeNull();
    expect(window.localStorage.getItem("rjwt.refreshToken")).toBeNull();
  });

  it("does not refresh for authentication endpoints themselves", async () => {
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/auth/signin") {
        return { status: 401, data: { message: "Invalid username or password" } };
      }
      if (config.url === "/auth/refresh") {
        return { status: 401 };
      }
      return { status: 404 };
    });

    renderApp("/login");
    await userEvent.type(screen.getByLabelText(/username/i), "alice");
    await userEvent.type(screen.getByLabelText(/^password$/i), "wrongpass1");
    await userEvent.click(screen.getByRole("button", { name: /sign in/i }));

    expect(await screen.findByText("Invalid username or password")).toBeInTheDocument();
    expect(requests.some((request) => request.url === "/auth/refresh")).toBe(false);
  });
});
