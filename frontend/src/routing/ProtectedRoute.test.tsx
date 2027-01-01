import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import ProtectedRoute from "./ProtectedRoute";
import { AuthProvider } from "../auth/AuthContext";
import { tokenStorage } from "../auth/tokenStorage";
import type { Role, User } from "../auth/types";

const user: User = {
  id: 1,
  username: "alice",
  email: "alice@example.com",
  roles: ["ROLE_USER"],
};

function renderProtected(roles?: Role[], sessionUser: User | null = null) {
  if (sessionUser) {
    tokenStorage.saveSession({
      accessToken: "token",
      refreshToken: "refresh",
      user: sessionUser,
    });
  }
  return render(
    <MemoryRouter initialEntries={["/secret"]}>
      <AuthProvider initialUser={sessionUser} skipInitialValidation>
        <Routes>
          <Route path="/login" element={<h1>Login screen</h1>} />
          <Route
            path="/secret"
            element={
              <ProtectedRoute roles={roles}>
                <h1>Secret content</h1>
              </ProtectedRoute>
            }
          />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("ProtectedRoute", () => {
  afterEach(() => {
    tokenStorage.clear();
  });

  it("redirects anonymous visitors to /login", () => {
    renderProtected();
    expect(screen.getByRole("heading", { name: /login screen/i })).toBeInTheDocument();
    expect(screen.queryByText("Secret content")).not.toBeInTheDocument();
  });

  it("renders the content for an authenticated user when no role is required", () => {
    renderProtected(undefined, user);
    expect(screen.getByRole("heading", { name: /secret content/i })).toBeInTheDocument();
  });

  it("renders the content when the user holds one of the required roles", () => {
    renderProtected(["ROLE_USER", "ROLE_ADMIN"], user);
    expect(screen.getByRole("heading", { name: /secret content/i })).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("shows a 403 panel when the user lacks the required role", () => {
    renderProtected(["ROLE_ADMIN"], user);
    expect(screen.queryByText("Secret content")).not.toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent(/403/);
    expect(screen.getByRole("alert")).toHaveTextContent(/ROLE_ADMIN/);
  });

  it("allows a moderator into a moderator-only route", () => {
    const moderator: User = { ...user, roles: ["ROLE_USER", "ROLE_MODERATOR"] };
    renderProtected(["ROLE_MODERATOR", "ROLE_ADMIN"], moderator);
    expect(screen.getByRole("heading", { name: /secret content/i })).toBeInTheDocument();
  });

  it("shows a loading state while the stored session is being validated", () => {
    tokenStorage.saveSession({ accessToken: "token", refreshToken: "refresh", user });
    render(
      <MemoryRouter initialEntries={["/secret"]}>
        <AuthProvider initialUser={user}>
          <Routes>
            <Route
              path="/secret"
              element={
                <ProtectedRoute>
                  <h1>Secret content</h1>
                </ProtectedRoute>
              }
            />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(screen.getByRole("status")).toHaveTextContent(/checking your session/i);
  });
});
