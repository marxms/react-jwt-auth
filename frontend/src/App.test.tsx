import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import App, { AppRoutes } from "./App";
import { AuthProvider } from "./auth/AuthContext";
import type { User } from "./auth/types";
import { tokenStorage } from "./auth/tokenStorage";

function renderRoutes(path: string, user: User | null = null) {
  if (user) {
    tokenStorage.saveSession({
      accessToken: "access-token",
      refreshToken: "refresh-token",
      user,
    });
  }
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider initialUser={user} skipInitialValidation>
        <AppRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("App", () => {
  afterEach(() => {
    tokenStorage.clear();
  });

  it("renders the heading", () => {
    render(<App />);
    expect(screen.getByRole("heading", { name: /react jwt auth/i })).toBeInTheDocument();
  });

  it("renders the public home page", () => {
    renderRoutes("/");
    expect(screen.getByRole("heading", { name: /welcome/i })).toBeInTheDocument();
  });

  it("renders the login page at /login", () => {
    renderRoutes("/login");
    expect(screen.getByRole("heading", { name: /sign in/i })).toBeInTheDocument();
    expect(screen.getByLabelText(/username/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/^password$/i)).toBeInTheDocument();
  });

  it("renders the register page at /register", () => {
    renderRoutes("/register");
    expect(screen.getByRole("heading", { name: /create an account/i })).toBeInTheDocument();
    expect(screen.getByLabelText(/email/i)).toBeInTheDocument();
  });

  it("redirects anonymous visitors from protected routes to /login", () => {
    renderRoutes("/profile");
    expect(screen.getByRole("heading", { name: /sign in/i })).toBeInTheDocument();
  });

  it("redirects unknown routes to the home page", () => {
    renderRoutes("/does-not-exist");
    expect(screen.getByRole("heading", { name: /welcome/i })).toBeInTheDocument();
  });

  it("hides privileged links from a plain user", () => {
    renderRoutes("/profile", {
      id: 1,
      username: "alice",
      email: "alice@example.com",
      roles: ["ROLE_USER"],
    });
    const nav = screen.getByRole("navigation", { name: /main navigation/i });
    expect(nav).toHaveTextContent("User board");
    expect(nav).not.toHaveTextContent("Moderator board");
    expect(nav).not.toHaveTextContent("Admin board");
    expect(screen.getByText(/signed in as/i)).toHaveTextContent("alice");
    expect(screen.getByText(/signed in as/i)).toHaveTextContent("ROLE_USER");
  });

  it("shows the moderator link for a moderator but not the admin link", () => {
    renderRoutes("/profile", {
      id: 2,
      username: "mod",
      email: "mod@example.com",
      roles: ["ROLE_USER", "ROLE_MODERATOR"],
    });
    const nav = screen.getByRole("navigation", { name: /main navigation/i });
    expect(nav).toHaveTextContent("Moderator board");
    expect(nav).not.toHaveTextContent("Admin board");
  });

  it("shows both privileged links for an admin", () => {
    renderRoutes("/profile", {
      id: 3,
      username: "admin",
      email: "admin@example.com",
      roles: ["ROLE_USER", "ROLE_MODERATOR", "ROLE_ADMIN"],
    });
    const nav = screen.getByRole("navigation", { name: /main navigation/i });
    expect(nav).toHaveTextContent("Moderator board");
    expect(nav).toHaveTextContent("Admin board");
  });
});
