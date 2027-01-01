import { useEffect, useState } from "react";

import { errorMessage, fetchModeratorPanel } from "../api/authApi";
import type { PanelResponse } from "../types/auth";

/** `/boards/moderator` — requires ROLE_MODERATOR or ROLE_ADMIN. */
export default function ModeratorBoardPage() {
  const [panel, setPanel] = useState<PanelResponse | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    fetchModeratorPanel()
      .then((data) => {
        if (!cancelled) {
          setPanel(data);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(errorMessage(err, "Could not load the moderator panel"));
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <section className="card">
      <h1>Moderator board</h1>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {panel && (
        <>
          <p>{panel.message}</p>
          <p className="hint">
            API: GET /api/moderator/panel — role required: ROLE_MODERATOR (or ROLE_ADMIN)
          </p>
        </>
      )}
      {!panel && !error && <p className="status">Loading moderator panel…</p>}
    </section>
  );
}
