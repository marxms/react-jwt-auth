import { api } from "./client";

/** Response of the moderator and admin panel endpoints. */
export interface PanelResponse {
  message: string;
  principal: string;
  permissions: string[];
}

export const boardService = {
  /** GET /api/moderator/panel -> 200 for ROLE_MODERATOR or ROLE_ADMIN, 403 otherwise. */
  async moderatorPanel(): Promise<PanelResponse> {
    const { data } = await api.client.get<PanelResponse>("/moderator/panel");
    return data;
  },

  /** GET /api/admin/panel -> 200 for ROLE_ADMIN only, 403 otherwise. */
  async adminPanel(): Promise<PanelResponse> {
    const { data } = await api.client.get<PanelResponse>("/admin/panel");
    return data;
  },
};
