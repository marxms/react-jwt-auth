import { useAuth } from "../auth/AuthContext";

/** `/boards/user` — any authenticated user. */
export default function UserBoardPage() {
  const { user } = useAuth();

  return (
    <section className="card">
      <h1>User board</h1>
      <p>
        This page is readable by any authenticated account. Signed in as{" "}
        <strong>{user?.username}</strong>.
      </p>
      <p className="hint">Endpoint used: GET /api/user/me</p>
    </section>
  );
}
