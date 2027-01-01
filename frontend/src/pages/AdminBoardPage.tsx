import { useEffect, useState } from "react";

import { errorMessage, fetchAdminPanel } from "../api/authApi";
import type { PanelResponse } from "../types/auth";

/** `/boards/admin` — requires ROLE_ADMIN. */
export default function AdminBoardPage() {
  const [panel, setPanel] = useState<PanelResponse | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    fetchAdminPanel()
      .then((data) => {
        if (!cancelled) {
          setPanel(data);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(errorMessage(err, "Could not load the admin panel"));
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <section className="card">
      <h1>Admin board</h1>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {panel && (
        <>
          <p>{panel.message}</p>
          <p className="hint">API: GET /api/admin/panel — role required: ROLE_ADMIN</p>
        </>
      )}
      {!panel && !error && <p className="status">Loading admin panel…</p>}
    </section>
  );
}
