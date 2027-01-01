import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { AppRoutes } from "../App";
import { AuthProvider } from "../auth/AuthContext";
import { tokenStorage } from "../auth/tokenStorage";
import type { User } from "../auth/types";
import { authService } from "../api/authService";
import { boardService } from "../api/boardService";

vi.mock("../api/authService", () => ({
  authService: {
    signup: vi.fn(),
    signin: vi.fn(),
    refresh: vi.fn(),
    logout: vi.fn(),
    me: vi.fn(),
  },
}));

vi.mock("../api/boardService", () => ({
  boardService: {
    moderatorPanel: vi.fn(),
    adminPanel: vi.fn(),
  },
}));

const authMock = vi.mocked(authService);
const boardMock = vi.mocked(boardService);

const alice: User = { id: 1, username: "alice", email: "alice@example.com", roles: ["ROLE_USER"] };
const admin: User = {
  id: 2,
  username: "admin",
  email: "admin@example.com",
  roles: ["ROLE_USER", "ROLE_MODERATOR", "ROLE_ADMIN"],
};

function renderAt(path: string, signedIn?: User) {
  if (signedIn) {
    tokenStorage.saveSession({
      accessToken: "stored-access",
      refreshToken: "stored-refresh",
      user: signedIn,
    });
  }
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider initialUser={signedIn ?? null} skipInitialValidation>
        <AppRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
}

/** Builds an Axios-shaped error so errorMessage() can read the backend payload. */
function apiError(status: number, message: string) {
  return Object.assign(new Error("Request failed"), {
    isAxiosError: true,
    response: { status, data: { status, message } },
  });
}

describe("LoginPage", () => {
  beforeEach(() => {
    tokenStorage.clear();
  });

  it("signs in and lands on /profile with the session summary", async () => {
    authMock.me.mockResolvedValue(alice);
    authMock.signin.mockResolvedValue({
      accessToken: "access-1",
      refreshToken: "refresh-1",
      tokenType: "Bearer",
      expiresIn: 900,
      user: alice,
    });
    const user = userEvent.setup();
    renderAt("/login");

    await user.type(screen.getByLabelText(/username/i), "alice");
    await user.type(screen.getByLabelText(/^password$/i), "password");
    await user.click(screen.getByRole("button", { name: /sign in/i }));

    await waitFor(() =>
      expect(screen.getByRole("heading", { name: /your profile/i })).toBeInTheDocument(),
    );
    expect(authMock.signin).toHaveBeenCalledWith({ username: "alice", password: "password" });
    expect(tokenStorage.getAccessToken()).toBe("access-1");
    expect(tokenStorage.getRefreshToken()).toBe("refresh-1");
    expect(screen.getByText(/signed in as/i)).toHaveTextContent("alice");
  });

  it("shows the backend message when the credentials are rejected", async () => {
    authMock.signin.mockRejectedValue(apiError(401, "Invalid username or password"));
    const user = userEvent.setup();
    renderAt("/login");

    await user.type(screen.getByLabelText(/username/i), "alice");
    await user.type(screen.getByLabelText(/^password$/i), "wrong-password");
    await user.click(screen.getByRole("button", { name: /sign in/i }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Invalid username or password");
    expect(tokenStorage.getAccessToken()).toBeNull();
    expect(screen.getByRole("heading", { name: /sign in/i })).toBeInTheDocument();
  });

  it("returns to the page the visitor originally requested", async () => {
    authMock.signin.mockResolvedValue({
      accessToken: "access-1",
      refreshToken: "refresh-1",
      tokenType: "Bearer",
      expiresIn: 900,
      user: admin,
    });
    boardMock.adminPanel.mockResolvedValue({
      message: "Admin panel",
      principal: "admin",
      permissions: ["ROLE_ADMIN"],
    });
    const user = userEvent.setup();
    renderAt("/boards/admin");

    // ProtectedRoute redirected to /login keeping the requested path in location state.
    await user.type(screen.getByLabelText(/username/i), "admin");
    await user.type(screen.getByLabelText(/^password$/i), "password");
    await user.click(screen.getByRole("button", { name: /sign in/i }));

    expect(
      await screen.findByRole("heading", { name: /admin board/i }),
    ).toBeInTheDocument();
  });
});

describe("RegisterPage", () => {
  beforeEach(() => {
    tokenStorage.clear();
  });

  it("creates an account and sends the visitor to /login with a confirmation", async () => {
    authMock.signup.mockResolvedValue({
      id: 7,
      username: "newbie",
      email: "newbie@example.com",
      roles: ["ROLE_USER"],
    });
    const user = userEvent.setup();
    renderAt("/register");

    await user.type(screen.getByLabelText(/username/i), "newbie");
    await user.type(screen.getByLabelText(/email/i), "newbie@example.com");
    await user.type(screen.getByLabelText(/^password$/i), "password123");
    await user.click(screen.getByRole("button", { name: /register/i }));

    expect(await screen.findByRole("status")).toHaveTextContent(/newbie/);
    expect(screen.getByRole("heading", { name: /sign in/i })).toBeInTheDocument();
    expect(screen.getByLabelText(/username/i)).toHaveValue("newbie");
    expect(authMock.signup).toHaveBeenCalledWith({
      username: "newbie",
      email: "newbie@example.com",
      password: "password123",
    });
    // Signup never issues tokens: the visitor is not authenticated yet.
    expect(tokenStorage.getAccessToken()).toBeNull();
  });

  it("shows the backend message when the username is taken", async () => {
    authMock.signup.mockRejectedValue(apiError(409, "Username is already taken"));
    const user = userEvent.setup();
    renderAt("/register");

    await user.type(screen.getByLabelText(/username/i), "alice");
    await user.type(screen.getByLabelText(/email/i), "alice@example.com");
    await user.type(screen.getByLabelText(/^password$/i), "password123");
    await user.click(screen.getByRole("button", { name: /register/i }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Username is already taken");
    expect(screen.getByRole("heading", { name: /create an account/i })).toBeInTheDocument();
  });
});

describe("boards", () => {
  beforeEach(() => {
    tokenStorage.clear();
    vi.clearAllMocks();
  });

  it("renders the user board from GET /api/user/me", async () => {
    authMock.me.mockResolvedValue(alice);
    renderAt("/boards/user", alice);

    expect(await screen.findByText(/this content is available/i)).toBeInTheDocument();
    expect(screen.getByText("Requested by")).toBeInTheDocument();
    expect(screen.getByText("ROLE_USER")).toBeInTheDocument();
  });

  it("renders the moderator board for a moderator", async () => {
    boardMock.moderatorPanel.mockResolvedValue({
      message: "Moderator panel",
      principal: "mod",
      permissions: ["ROLE_MODERATOR"],
    });
    renderAt("/boards/moderator", { ...alice, username: "mod", roles: ["ROLE_USER", "ROLE_MODERATOR"] });

    expect(await screen.findByText("Moderator panel")).toBeInTheDocument();
    expect(screen.getByText("ROLE_MODERATOR")).toBeInTheDocument();
  });

  it("blocks a plain user from the moderator board", () => {
    renderAt("/boards/moderator", alice);
    expect(screen.getByRole("alert")).toHaveTextContent(/403/);
    expect(boardMock.moderatorPanel).not.toHaveBeenCalled();
  });

  it("blocks a non-admin from the admin board", () => {
    renderAt("/boards/admin", alice);
    expect(screen.getByRole("alert")).toHaveTextContent(/403/);
    expect(boardMock.adminPanel).not.toHaveBeenCalled();
  });

  it("shows a 403 panel when the backend answers 403", async () => {
    boardMock.adminPanel.mockRejectedValue(apiError(403, "Forbidden"));
    renderAt("/boards/admin", admin);

    expect(await screen.findByRole("alert")).toHaveTextContent(/403/);
  });

  it("keeps a plain user on the user board without any error", async () => {
    authMock.me.mockResolvedValue(alice);
    renderAt("/boards/user", alice);

    expect(await screen.findByText(/this content is available/i)).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });
});
