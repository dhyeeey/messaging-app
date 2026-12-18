import { useEffect } from "react";
import { create } from "zustand";
import { usersApi } from "@/lib/api/users";
import type { UserView } from "@/lib/api/types";

interface UserDirectoryState {
  users: Record<string, UserView>;
  requested: Set<string>;
  ensure: (ids: string[]) => void;
  remember: (users: UserView[]) => void;
}

/** Display names from processing-service's user directory, fetched once per id and cached for the session. */
export const useUserDirectory = create<UserDirectoryState>()((set, get) => ({
  users: {},
  requested: new Set(),

  ensure: (ids) => {
    const { users, requested } = get();
    const missing = [...new Set(ids)].filter((id) => !users[id] && !requested.has(id));
    if (missing.length === 0) {
      return;
    }
    missing.forEach((id) => requested.add(id));
    usersApi
      .batch(missing)
      .then((found) => get().remember(found))
      .catch(() => missing.forEach((id) => get().requested.delete(id)));
  },

  remember: (found) =>
    set((state) => {
      const users = { ...state.users };
      found.forEach((user) => (users[user.id] = user));
      return { users };
    }),
}));

/** Returns the cached users for {@code ids} and fetches the missing ones in one batch. */
export function useUsers(ids: string[]): Record<string, UserView> {
  const key = [...new Set(ids)].sort().join(",");
  const users = useUserDirectory((state) => state.users);
  useEffect(() => {
    if (key) {
      useUserDirectory.getState().ensure(key.split(","));
    }
  }, [key]);
  return users;
}

export function displayName(users: Record<string, UserView>, id: string | null | undefined): string {
  if (!id) {
    return "Unknown";
  }
  const user = users[id];
  return user ? user.displayName : "…";
}
