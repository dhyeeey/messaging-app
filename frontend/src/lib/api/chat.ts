import { api } from "./client";
import {
  ChangesPageSchema,
  ConversationDetailSchema,
  ConversationPageSchema,
  HistoryPageSchema,
  MessageSchema,
  SyncPageSchema,
} from "./types";

export const chatApi = {
  conversations: (cursor?: string) =>
    api("/conversations", { query: { cursor, limit: 100 }, schema: ConversationPageSchema }),

  conversation: (id: string) => api(`/conversations/${id}`, { schema: ConversationDetailSchema }),

  createDirect: (userId: string) =>
    api("/conversations/direct", { method: "POST", body: { userId }, schema: ConversationDetailSchema }),

  createGroup: (title: string, memberIds: string[]) =>
    api("/conversations/groups", { method: "POST", body: { title, memberIds }, schema: ConversationDetailSchema }),

  /** Newest page by default; {@code before} pages backwards (seq < before), {@code after} forwards (seq > after). */
  history: (id: string, range: { before?: number; after?: number } = {}, limit = 50) =>
    api(`/conversations/${id}/messages`, {
      query: { before: range.before, after: range.after, limit },
      schema: HistoryPageSchema,
    }),

  message: (id: string, messageId: string) =>
    api(`/conversations/${id}/messages/${messageId}`, { schema: MessageSchema }),

  changes: (id: string, sinceEventSeq: number) =>
    api(`/conversations/${id}/changes`, { query: { sinceEventSeq, limit: 100 }, schema: ChangesPageSchema }),

  sync: (since?: string, afterId?: string | null) =>
    api("/sync", { query: { since, afterId, limit: 200 }, schema: SyncPageSchema }),
};
