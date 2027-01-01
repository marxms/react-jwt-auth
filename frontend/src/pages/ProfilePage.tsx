import { useAuth } from "../auth/AuthContext";

/** `/profile` — authenticated user profile, loaded from `GET /api/user/me`. */
export default function ProfilePage() {
  const { user } = useAuth();

  return (
    <section className="card">
      <h1>Profile</h1>
      {user ? (
        <dl className="profile">
          <dt>Username</dt>
          <dd>{user.username}</dd>
          <dt>Email</dt>
          <dd>{user.email}</dd>
          <dt>Roles</dt>
          <dd>{user.roles.join(", ")}</dd>
        </dl>
      ) : (
        <p className="status">Loading profile…</p>
      )}
    </section>
  );
}
