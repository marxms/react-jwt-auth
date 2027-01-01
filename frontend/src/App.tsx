import { Route, Routes } from "react-router-dom";

import Layout from "./components/Layout";
import ProtectedRoute from "./components/ProtectedRoute";
import AdminBoardPage from "./pages/AdminBoardPage";
import HomePage from "./pages/HomePage";
import LoginPage from "./pages/LoginPage";
import ModeratorBoardPage from "./pages/ModeratorBoardPage";
import ProfilePage from "./pages/ProfilePage";
import RegisterPage from "./pages/RegisterPage";
import UserBoardPage from "./pages/UserBoardPage";

/**
 * Route table.
 *
 * `/`               public landing page
 * `/login`          sign in
 * `/register`       create account
 * `/profile`        authenticated user profile
 * `/boards/user`    any authenticated user
 * `/boards/moderator`  ROLE_MODERATOR or ROLE_ADMIN
 * `/boards/admin`   ROLE_ADMIN
 */
export default function App() {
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
        <Route
          path="*"
          element={
            <section className="card">
              <h1>404 — Not found</h1>
              <p>The page you requested does not exist.</p>
            </section>
          }
        />
      </Route>
    </Routes>
  );
}
