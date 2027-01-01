import { boardService } from "../api/boardService";
import BoardPage from "./BoardPage";

/** /boards/moderator — ROLE_MODERATOR or ROLE_ADMIN (GET /api/moderator/panel). */
export default function ModeratorBoardPage() {
  return (
    <BoardPage
      title="the moderator board"
      heading="Moderator board"
      requirement="Visible to accounts holding ROLE_MODERATOR or ROLE_ADMIN."
      load={boardService.moderatorPanel}
    />
  );
}
