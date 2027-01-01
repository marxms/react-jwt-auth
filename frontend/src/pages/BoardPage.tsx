import { useEffect, useState } from "react";
import { errorMessage, errorStatus } from "../api/client";
import type { PanelResponse } from "../api/boardService";

export interface BoardPageProps {
  title: string;
  heading: string;
  /** Calls the protected endpoint backing this board. */
  load: () => Promise<PanelResponse>;
  /** Explains who is allowed to see this board. */
  requirement: string;
}

/**
 * Shared board screen: calls a protected endpoint and renders the payload, a loading state,
 * or an error (403 is shown as an explicit "not allowed" panel rather than a generic failure).
 */
export default function BoardPage({ title, heading, load, requirement }: BoardPageProps) {
  const [panel, setPanel] = useState<PanelResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [forbidden, setForbidden] = useState(false);
  const [loading, setLoading] = useState(true);
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    setForbidden(false);
    load()
      .then((data) => {
        if (!cancelled) {
          setPanel(data);
        }
      })
      .catch((err: unknown) => {
        if (cancelled) {
          return;
        }
        if (errorStatus(err) === 403) {
          setForbidden(true);
        } else {
          setError(errorMessage(err, "Could not load this board"));
        }
        setPanel(null);
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [load, reloadKey]);

  return (
    <section aria-labelledby="board-heading">
      <h2 id="board-heading">{heading}</h2>
      <p>{requirement}</p>
      {loading && <p role="status">Loading {title}…</p>}
      {forbidden && (
        <p role="alert" className="error">
          403 — you do not have permission to view this board.
        </p>
      )}
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {!loading && panel && (
        <>
          <p>{panel.message}</p>
          <dl>
            <dt>Requested by</dt>
            <dd>{panel.principal}</dd>
            <dt>Permissions</dt>
            <dd>{panel.permissions.join(", ")}</dd>
          </dl>
          <button type="button" onClick={() => setReloadKey((key) => key + 1)}>
            Reload
          </button>
        </>
      )}
    </section>
  );
}
