import type { QueryClient } from "@tanstack/react-query";
import type { Conversation, ConversationDetail, ConversationPage, Message } from "@/lib/api/types";

export const CONVERSATIONS_QUERY_KEY = ["conversations"] as const;

export function conversationQueryKey(conversationId: string) {
  return ["conversation", conversationId] as const;
}

/** Unread messages in one chat: server lastSeq minus the farther of the server and this-tab read cursors. */
export function unreadOf(conversation: Conversation, localReadSeq: Record<string, number>): number {
  const read = Math.max(conversation.lastReadSeq, localReadSeq[conversation.id] ?? 0);
  return Math.max(0, conversation.lastSeq - Math.max(read, conversation.joinedSeq));
}

export function unreadMessageTotal(conversations: Conversation[], localReadSeq: Record<string, number>): number {
  return conversations.reduce((sum, conversation) => sum + unreadOf(conversation, localReadSeq), 0);
}

function apply(conversation: Conversation, seq: number): Conversation {
  const lastReadSeq = Math.max(conversation.lastReadSeq, seq);
  const lastDeliveredSeq = Math.max(conversation.lastDeliveredSeq, lastReadSeq);
  const unreadCount = Math.max(0, conversation.lastSeq - Math.max(lastReadSeq, conversation.joinedSeq));
  if (
    lastReadSeq === conversation.lastReadSeq &&
    lastDeliveredSeq === conversation.lastDeliveredSeq &&
    unreadCount === conversation.unreadCount
  ) {
    return conversation;
  }
  return { ...conversation, lastReadSeq, lastDeliveredSeq, unreadCount };
}

function previewOf(message: Message): NonNullable<Conversation["lastMessagePreview"]> {
  return {
    id: message.id,
    seq: message.seq,
    senderId: message.senderId,
    type: message.type,
    text: message.type === "TEXT" && message.body ? message.body.slice(0, 160) : null,
    payload: message.type === "SYSTEM" ? message.payload : null,
    sentAt: message.sentAt,
    edited: Boolean(message.editedAt),
    deleted: Boolean(message.deletedAt),
  };
}

function patchConversation(
  queryClient: QueryClient,
  conversationId: string,
  update: (conversation: Conversation) => Conversation,
): void {
  queryClient.setQueryData<ConversationPage>(CONVERSATIONS_QUERY_KEY, (page) => {
    if (!page) {
      return page;
    }
    let changed = false;
    const conversations = page.conversations.map((conversation) => {
      if (conversation.id !== conversationId) {
        return conversation;
      }
      const next = update(conversation);
      if (next !== conversation) {
        changed = true;
      }
      return next;
    });
    return changed ? { ...page, conversations } : page;
  });
  queryClient.setQueryData<ConversationDetail>(conversationQueryKey(conversationId), (detail) => {
    if (!detail) {
      return detail;
    }
    const conversation = update(detail.conversation);
    return conversation === detail.conversation ? detail : { ...detail, conversation };
  });
}

/** Inserts or replaces a row in the chat list. {@code front} puts it first (create / new activity). */
export function upsertConversation(queryClient: QueryClient, conversation: Conversation, front = false): void {
  queryClient.setQueryData<ConversationPage>(CONVERSATIONS_QUERY_KEY, (page) => {
    const rest = (page?.conversations ?? []).filter((row) => row.id !== conversation.id);
    return {
      conversations: front ? [conversation, ...rest] : [...rest, conversation],
      nextCursor: page?.nextCursor ?? null,
    };
  });
}

/** Moves this member's read cursor in the conversation list without waiting for a round trip. */
export function applyReadCursor(queryClient: QueryClient, conversationId: string, seq: number): void {
  patchConversation(queryClient, conversationId, (conversation) => apply(conversation, seq));
}

/**
 * Folds a live message into the list row. {@code reading} means this tab has the chat open and visible, so
 * the message is treated as already read (D36 for own sends).
 */
export function applyLiveMessage(
  queryClient: QueryClient,
  message: Message,
  opts: { mine: boolean; reading: boolean },
): void {
  patchConversation(queryClient, message.conversationId, (conversation) => {
    const newer = message.seq > conversation.lastSeq;
    const readUpTo = opts.mine || opts.reading ? message.seq : conversation.lastReadSeq;
    const next = newer
      ? {
          ...conversation,
          lastSeq: message.seq,
          lastEventSeq: Math.max(conversation.lastEventSeq, message.modSeq),
          lastMessageId: message.id,
          lastMessageAt: message.sentAt,
          lastSenderId: message.senderId,
          lastMessagePreview: previewOf(message),
        }
      : conversation;
    return apply(next, readUpTo);
  });
}
