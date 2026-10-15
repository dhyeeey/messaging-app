import type { Conversation, Message, UserView } from "@/lib/api/types";
import { SystemPayloadSchema } from "@/lib/api/types";
import { displayName } from "@/lib/store/users";

export function conversationTitle(conversation: Conversation, users: Record<string, UserView>): string {
  if (conversation.type === "DIRECT") {
    return displayName(users, conversation.peerUserId);
  }
  return conversation.title ?? "Untitled group";
}

const DAY_MS = 86_400_000;

function startOfDay(date: Date): number {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();
}

/** Clock time of a message, e.g. "4:43 pm". */
export function formatClock(iso: string): string {
  return new Date(iso).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
}

/** Chat-list timestamp: time today, "Yesterday", weekday within a week, otherwise the date. */
export function formatTime(iso: string | null | undefined): string {
  if (!iso) {
    return "";
  }
  const date = new Date(iso);
  const days = Math.round((startOfDay(new Date()) - startOfDay(date)) / DAY_MS);
  if (days <= 0) {
    return formatClock(iso);
  }
  if (days === 1) {
    return "Yesterday";
  }
  if (days < 7) {
    return date.toLocaleDateString([], { weekday: "long" });
  }
  return date.toLocaleDateString();
}

/** Date separator inside a chat: "Today", "Yesterday", weekday within a week, otherwise the full date. */
export function dayLabel(iso: string): string {
  const date = new Date(iso);
  const days = Math.round((startOfDay(new Date()) - startOfDay(date)) / DAY_MS);
  if (days <= 0) {
    return "Today";
  }
  if (days === 1) {
    return "Yesterday";
  }
  if (days < 7) {
    return date.toLocaleDateString([], { weekday: "long" });
  }
  return date.toLocaleDateString([], { day: "numeric", month: "long", year: "numeric" });
}

export function sameDay(a: string, b: string): boolean {
  return startOfDay(new Date(a)) === startOfDay(new Date(b));
}

const SENDER_COLORS = ["#e542a3", "#1f7aec", "#d0661a", "#06a77d", "#9d4edd", "#d13b3b", "#027eb5", "#a5730c"];

/** Stable name color for a sender in group chats. */
export function senderColor(userId: string): string {
  let hash = 0;
  for (let i = 0; i < userId.length; i++) {
    hash = (hash * 31 + userId.charCodeAt(i)) | 0;
  }
  return SENDER_COLORS[Math.abs(hash) % SENDER_COLORS.length] ?? SENDER_COLORS[0]!;
}

/**
 * The newest message to show in the chat list: whichever is newer of the server's preview and the latest
 * message this tab has seen live (which may be ahead of the cached list).
 */
export function lastMessageOf(conversation: Conversation, seen: Message | undefined): Message | undefined {
  const p = conversation.lastMessagePreview;
  if (seen && (!p || seen.seq >= p.seq)) {
    return seen;
  }
  if (!p) {
    return undefined;
  }
  return {
    id: p.id,
    conversationId: conversation.id,
    seq: p.seq,
    modSeq: 0,
    senderId: p.senderId,
    clientMsgId: null,
    type: p.type,
    body: p.text,
    payload: p.payload,
    replyToMessageId: null,
    sentAt: p.sentAt,
    editedAt: p.edited ? p.sentAt : null,
    deletedAt: p.deleted ? p.sentAt : null,
  };
}

/** One-line text for a message in previews and quotes. */
export function messageText(message: Message, users: Record<string, UserView>): string {
  if (message.type === "SYSTEM") {
    return systemText(message, users);
  }
  if (message.deletedAt) {
    return "This message was deleted";
  }
  if (message.type !== "TEXT") {
    return `${String(message.type).charAt(0)}${String(message.type).slice(1).toLowerCase()}`;
  }
  return message.body ?? "";
}

/** Ids a SYSTEM message refers to, so their names can be loaded. */
export function systemUserIds(message: Message): string[] {
  const parsed = SystemPayloadSchema.safeParse(message.payload);
  if (!parsed.success) {
    return [];
  }
  return [parsed.data.actorId, ...(parsed.data.userIds ?? []), ...(parsed.data.newOwnerId ? [parsed.data.newOwnerId] : [])];
}

export function systemText(message: Message, users: Record<string, UserView>): string {
  const parsed = SystemPayloadSchema.safeParse(message.payload);
  if (!parsed.success) {
    return "Conversation updated";
  }
  const p = parsed.data;
  const actor = displayName(users, p.actorId);
  const names = (p.userIds ?? []).map((id) => displayName(users, id)).join(", ");
  switch (p.event) {
    case "GROUP_CREATED":
      return `${actor} created the group${p.title ? ` "${p.title}"` : ""}`;
    case "TITLE_CHANGED":
      return `${actor} renamed the group to "${p.title ?? ""}"`;
    case "MEMBERS_ADDED":
      return `${actor} added ${names}`;
    case "MEMBER_REMOVED":
      return `${actor} removed ${names}`;
    case "MEMBER_LEFT":
      return p.newOwnerId ? `${actor} left; ${displayName(users, p.newOwnerId)} is now the owner` : `${actor} left`;
    default:
      return "Conversation updated";
  }
}
