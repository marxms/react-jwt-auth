import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";
import Layout from "./components/Layout";
import { AuthProvider } from "./auth/AuthContext";
import ProtectedRoute from "./routing/ProtectedRoute";
import HomePage from "./pages/HomePage";
import LoginPage from "./pages/LoginPage";
import RegisterPage from "./pages/RegisterPage";
import ProfilePage from "./pages/ProfilePage";
import UserBoardPage from "./pages/UserBoardPage";
import ModeratorBoardPage from "./pages/ModeratorBoardPage";
import AdminBoardPage from "./pages/AdminBoardPage";

/**
 * Route table:
 *   /                   home (public)
 *   /login              sign in (public)
 *   /register           register (public)
 *   /profile            authenticated
 *   /boards/user        authenticated
 *   /boards/moderator   ROLE_MODERATOR or ROLE_ADMIN
 *   /boards/admin       ROLE_ADMIN
 */
export function AppRoutes() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route
          path="/profile"
          element={
            <ProtectedRoute>
              <ProfilePage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/boards/user"
          element={
            <ProtectedRoute>
              <UserBoardPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/boards/moderator"
          element={
            <ProtectedRoute roles={["ROLE_MODERATOR", "ROLE_ADMIN"]}>
              <ModeratorBoardPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/boards/admin"
          element={
            <ProtectedRoute roles={["ROLE_ADMIN"]}>
              <AdminBoardPage />
            </ProtectedRoute>
          }
        />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <AppRoutes />
      </AuthProvider>
    </BrowserRouter>
  );
}
