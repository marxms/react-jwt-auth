import { useEffect, useState } from "react";
import { useAuth } from "../auth/AuthContext";
import { errorMessage } from "../api/client";
import type { User } from "../auth/types";

/** Loads GET /api/user/me to show exactly what the server thinks the current user is. */
export default function ProfilePage() {
  const { user, refreshUser } = useAuth();
  const [profile, setProfile] = useState<User | null>(user);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    refreshUser()
      .then((me) => {
        if (!cancelled) {
          setProfile(me);
          setError(me ? null : "Your session has expired, please sign in again.");
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(errorMessage(err, "Could not load your profile"));
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [refreshUser]);

  return (
    <section aria-labelledby="profile-heading">
      <h2 id="profile-heading">Your profile</h2>
      {loading && <p role="status">Loading profile…</p>}
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {!loading && profile && (
        <dl>
          <dt>Username</dt>
          <dd>{profile.username}</dd>
          <dt>Email</dt>
          <dd>{profile.email}</dd>
          <dt>Roles</dt>
          <dd>{profile.roles.join(", ")}</dd>
        </dl>
      )}
    </section>
  );
}
