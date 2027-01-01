import { useCallback } from "react";
import { authService } from "../api/authService";
import BoardPage from "./BoardPage";

/** /boards/user — any authenticated user (GET /api/user/me). */
export default function UserBoardPage() {
  const load = useCallback(async () => {
    const me = await authService.me();
    return {
      message: `Hello ${me.username}, this content is available to any authenticated user.`,
      principal: me.username,
      permissions: me.roles,
    };
  }, []);

  return (
    <BoardPage
      title="the user board"
      heading="User board"
      requirement="Visible to every authenticated user."
      load={load}
    />
  );
}
