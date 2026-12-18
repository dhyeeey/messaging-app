"use client";

import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { chatApi } from "@/lib/api/chat";
import { errorMessage } from "@/lib/api/client";
import type { ConversationDetail, ConversationPage, UserView } from "@/lib/api/types";
import { usersApi } from "@/lib/api/users";
import { CONVERSATIONS_QUERY_KEY } from "@/lib/chat/conversations-cache";
import { useUserDirectory } from "@/lib/store/users";

/** Same minimum as processing-service's {@code GET /users/search}; shorter text returns nothing. */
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
 * Opens a direct chat with a user without creating one on click (D57). If a DIRECT conversation with
 * them is already in the chat list, navigates there; otherwise opens the draft route
 * {@code /chats/with/{userId}}. The conversation row is created only when the first message is sent.
 */
export function useOpenDirectChat() {
  const router = useRouter();
  const queryClient = useQueryClient();

  function open(user: UserView): void {
    useUserDirectory.getState().remember([user]);
    const page = queryClient.getQueryData<ConversationPage>(CONVERSATIONS_QUERY_KEY);
    const known = page?.conversations.find((c) => c.type === "DIRECT" && c.peerUserId === user.id);
    if (known) {
      router.push(`/chats/${known.id}`);
      return;
    }
    router.push(`/chats/with/${user.id}`);
  }

  return { open };
}

/**
 * Creates (or reuses) the direct conversation with {@code peerUserId}, then returns its id.
 * Used when sending the first message from a draft chat.
 */
export async function ensureDirectConversation(peerUserId: string): Promise<ConversationDetail> {
  return chatApi.createDirect(peerUserId);
}
