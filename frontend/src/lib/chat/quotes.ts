import { useEffect } from "react";
import { chatApi } from "@/lib/api/chat";
import { ApiError } from "@/lib/api/client";
import type { Message } from "@/lib/api/types";
import { useChatStore } from "@/lib/store/chat";

const inFlight = new Set<string>();

function requestQuoted(conversationId: string, messageId: string): void {
  if (inFlight.has(messageId)) {
    return;
  }
  inFlight.add(messageId);
  chatApi
    .message(conversationId, messageId)
    .then((message) => useChatStore.getState().rememberQuoted(messageId, message))
    .catch((e: unknown) => {
      if (e instanceof ApiError && e.status === 404) {
        useChatStore.getState().rememberQuoted(messageId, null);
      }
    })
    .finally(() => inFlight.delete(messageId));
}

/**
 * The message a reply points at: from the loaded window ({@code local}), the remembered ones, or fetched once.
 * {@code undefined} while loading, {@code null} when it is not visible to the caller.
 */
export function useQuotedMessage(
  conversationId: string,
  messageId: string,
  local: Message | undefined,
): Message | null | undefined {
  const remembered = useChatStore((s) => s.quoted[messageId]);
  const missing = !local && remembered === undefined;
  useEffect(() => {
    if (missing) {
      requestQuoted(conversationId, messageId);
    }
  }, [missing, conversationId, messageId]);
  return local ?? remembered;
}
