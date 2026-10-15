import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { chatApi } from "@/lib/api/chat";
import { errorMessage } from "@/lib/api/client";
import type { ConversationPage, UserView } from "@/lib/api/types";
import { usersApi } from "@/lib/api/users";
import { CONVERSATIONS_QUERY_KEY } from "@/lib/chat/realtime";
import { useUserDirectory } from "@/lib/store/users";

/** Same minimum as auth-service's {@code GET /users/search}; shorter text returns nothing. */
export const PEOPLE_SEARCH_MIN = 2;
const DEBOUNCE_MS = 250;

function normalize(text: string): string {
  return text.trim().replace(/^@/, "").replace(/\s+/g, " ").toLowerCase();
}

/** Debounced people search (D56). Results are also cached in the user directory for names elsewhere. */
export function usePeopleSearch(text: string) {
  const typed = normalize(text);
  const [query, setQuery] = useState(typed);
  useEffect(() => {
    const timer = setTimeout(() => setQuery(typed), DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [typed]);

  const enabled = query.length >= PEOPLE_SEARCH_MIN;
  const result = useQuery({
    queryKey: ["people-search", query],
    queryFn: async () => {
      const users = await usersApi.search(query);
      useUserDirectory.getState().remember(users);
      return users;
    },
    enabled,
    staleTime: 30_000,
    placeholderData: keepPreviousData,
  });

  const active = typed.length >= PEOPLE_SEARCH_MIN;
  return {
    /** The user typed enough to search. */
    active,
    people: active && enabled ? (result.data ?? []) : [],
    /** Waiting for the debounce or the request. */
    searching: active && (typed !== query || result.isFetching),
    error: active && result.error ? errorMessage(result.error) : null,
  };
}

/**
 * Opens the direct chat with a user: the one already in the chat list if there is one, otherwise
 * {@code POST /conversations/direct}, which returns the existing chat or creates it.
 */
export function useStartDirectChat() {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [pendingId, setPendingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function start(user: UserView): Promise<boolean> {
    setPendingId(user.id);
    setError(null);
    try {
      const page = queryClient.getQueryData<ConversationPage>(CONVERSATIONS_QUERY_KEY);
      const known = page?.conversations.find((c) => c.type === "DIRECT" && c.peerUserId === user.id);
      let conversationId = known?.id;
      if (!conversationId) {
        conversationId = (await chatApi.createDirect(user.id)).conversation.id;
        await queryClient.invalidateQueries({ queryKey: CONVERSATIONS_QUERY_KEY });
      }
      router.push(`/chats/${conversationId}`);
      return true;
    } catch (e) {
      setError(errorMessage(e));
      return false;
    } finally {
      setPendingId(null);
    }
  }

  return { start, pendingId, error };
}
