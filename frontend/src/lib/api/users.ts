import { api } from "./client";
import { UserViewSchema, type UserView } from "./types";

const MAX_BATCH = 200;

export const usersApi = {
  byUsername: (username: string) =>
    api(`/users/by-username/${encodeURIComponent(username.trim().replace(/^@/, ""))}`, { schema: UserViewSchema }),

  /** Active users (never the caller) whose username or display name contains {@code q}; best matches first. */
  search: (q: string, limit = 20) => api("/users/search", { query: { q, limit }, schema: UserViewSchema.array() }),

  async batch(ids: string[]): Promise<UserView[]> {
    const unique = [...new Set(ids)];
    const result: UserView[] = [];
    for (let i = 0; i < unique.length; i += MAX_BATCH) {
      const chunk = unique.slice(i, i + MAX_BATCH);
      result.push(...(await api("/users/batch", { method: "POST", body: { ids: chunk }, schema: UserViewSchema.array() })));
    }
    return result;
  },
};
