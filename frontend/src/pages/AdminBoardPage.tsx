import { boardService } from "../api/boardService";
import BoardPage from "./BoardPage";

/** /boards/admin — ROLE_ADMIN only (GET /api/admin/panel). */
export default function AdminBoardPage() {
  return (
    <BoardPage
      title="the admin board"
      heading="Admin board"
      requirement="Visible to accounts holding ROLE_ADMIN only."
      load={boardService.adminPanel}
    />
  );
}
