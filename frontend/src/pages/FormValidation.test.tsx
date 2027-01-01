import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it } from "vitest";

import { installMockAdapter, renderApp, resetStorage } from "../testUtils";

describe("login form validation", () => {
  beforeEach(() => {
    resetStorage();
  });

  it("shows inline errors and sends no request when username and password are empty", async () => {
    const { requests } = installMockAdapter(() => ({ status: 404 }));
    renderApp("/login");

    await userEvent.click(screen.getByRole("button", { name: /sign in/i }));

    expect(await screen.findByText("Username is required")).toBeInTheDocument();
    expect(screen.getByText("Password is required")).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });

  it("submits trimmed credentials when the form is valid", async () => {
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/auth/signin") {
        return {
          status: 200,
          data: {
            accessToken: "access-1",
            refreshToken: "refresh-1",
            tokenType: "Bearer",
            expiresIn: 900,
            user: { id: 1, username: "alice", email: "alice@example.com", roles: ["ROLE_USER"] },
          },
        };
      }
      return { status: 404 };
    });

    renderApp("/login");
    await userEvent.type(screen.getByLabelText(/username/i), "  alice  ");
    await userEvent.type(screen.getByLabelText(/^password$/i), "secret123");
    await userEvent.click(screen.getByRole("button", { name: /sign in/i }));

    await waitFor(() =>
      expect(screen.getByRole("heading", { name: /profile/i })).toBeInTheDocument(),
    );
    const signin = requests.find((request) => request.url === "/auth/signin");
    expect(signin?.body).toEqual({ username: "alice", password: "secret123" });
  });
});

describe("register form validation", () => {
  beforeEach(() => {
    resetStorage();
  });

  it("shows inline errors for an empty form and makes no HTTP request", async () => {
    const { requests } = installMockAdapter(() => ({ status: 404 }));
    renderApp("/register");

    await userEvent.click(screen.getByRole("button", { name: /^register$/i }));

    expect(await screen.findByText("Username is required")).toBeInTheDocument();
    expect(screen.getByText("Email is required")).toBeInTheDocument();
    expect(screen.getByText("Password is required")).toBeInTheDocument();
    expect(screen.getByText("Please repeat the password")).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });

  it("rejects an invalid email and a short password without calling the API", async () => {
    const { requests } = installMockAdapter(() => ({ status: 404 }));
    renderApp("/register");

    await userEvent.type(screen.getByLabelText(/username/i), "alice");
    await userEvent.type(screen.getByLabelText(/email/i), "not-an-email");
    await userEvent.type(screen.getByLabelText(/^password$/i), "short");
    await userEvent.type(screen.getByLabelText(/repeat password/i), "short");
    await userEvent.click(screen.getByRole("button", { name: /^register$/i }));

    expect(await screen.findByText("Email must be a valid address")).toBeInTheDocument();
    expect(screen.getByText(/Password must be between 8 and 128 characters/)).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });

  it("flags mismatched repeat passwords and skips the API call", async () => {
    const { requests } = installMockAdapter(() => ({ status: 404 }));
    renderApp("/register");

    await userEvent.type(screen.getByLabelText(/username/i), "alice");
    await userEvent.type(screen.getByLabelText(/email/i), "alice@example.com");
    await userEvent.type(screen.getByLabelText(/^password$/i), "secret123");
    await userEvent.type(screen.getByLabelText(/repeat password/i), "secret124");
    await userEvent.click(screen.getByRole("button", { name: /^register$/i }));

    expect(await screen.findByText("Passwords do not match")).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });

  it("posts the payload and redirects to /login for valid input", async () => {
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/auth/signup") {
        return {
          status: 201,
          data: { id: 1, username: "alice", email: "alice@example.com", roles: ["ROLE_USER"] },
        };
      }
      return { status: 404 };
    });

    renderApp("/register");
    await userEvent.type(screen.getByLabelText(/username/i), "alice");
    await userEvent.type(screen.getByLabelText(/email/i), "alice@example.com");
    await userEvent.type(screen.getByLabelText(/^password$/i), "secret123");
    await userEvent.type(screen.getByLabelText(/repeat password/i), "secret123");
    await userEvent.click(screen.getByRole("button", { name: /^register$/i }));

    await waitFor(() =>
      expect(screen.getByRole("heading", { name: /^login$/i })).toBeInTheDocument(),
    );
    const signup = requests.find((request) => request.url === "/auth/signup");
    expect(signup?.method).toBe("post");
    expect(signup?.body).toEqual({
      username: "alice",
      email: "alice@example.com",
      password: "secret123",
    });
  });

  it("surfaces backend validation errors inline", async () => {
    const { requests } = installMockAdapter((config) => {
      if (config.url === "/auth/signup") {
        return { status: 409, data: { message: "Username is already taken" } };
      }
      return { status: 404 };
    });

    renderApp("/register");
    await userEvent.type(screen.getByLabelText(/username/i), "alice");
    await userEvent.type(screen.getByLabelText(/email/i), "alice@example.com");
    await userEvent.type(screen.getByLabelText(/^password$/i), "secret123");
    await userEvent.type(screen.getByLabelText(/repeat password/i), "secret123");
    await userEvent.click(screen.getByRole("button", { name: /^register$/i }));

    expect(await screen.findByText("Username is already taken")).toBeInTheDocument();
    expect(requests.filter((request) => request.url === "/auth/signup")).toHaveLength(1);
  });
});
