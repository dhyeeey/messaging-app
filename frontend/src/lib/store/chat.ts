import { create } from "zustand";
import type { HistoryPage, Message } from "@/lib/api/types";
import type { SocketState } from "@/lib/ws/socket";

export interface PendingMessage {
  clientMsgId: string;
  conversationId: string;
  frameId: string;
  body: string;
  replyToMessageId?: string;
  createdAt: string;
  status: "sending" | "failed";
  error?: string;
  /** False for final rejections (not a member, invalid message...). */
  retryable?: boolean;
}

/**
 * The contiguous run of one conversation's messages the client holds: a sliding window over its history
 * (D54). Scrolling loads a page on one side and drops messages on the other, so the window stays bounded.
 * While {@code hasMoreAfter} is set the window is detached from the newest message and live messages are
 * not appended; they are read again when the window moves back down.
 */
export interface MessageWindow {
  bySeq: Record<number, Message>;
  oldestSeq: number | null;
  /** Newest seq in the window; 0 when it is empty. */
  newestSeq: number;
  hasMoreBefore: boolean;
  hasMoreAfter: boolean;
  /** {@code sinceEventSeq} for the next {@code /changes} call. */
  eventCursor: number;
}

export interface WindowBounds {
  hasMoreBefore: boolean;
  hasMoreAfter: boolean;
}

/** How far a window may grow when a page is added, and which seqs must survive trimming (the visible ones). */
export interface ExtendLimits {
  max: number;
  keepFrom?: number | null;
  keepTo?: number | null;
}

export interface MemberCursors {
  deliveredSeq: number;
  readSeq: number;
}

/** Messages remembered outside the windows, so reply quotes render without refetching. */
const QUOTED_MAX = 500;

interface ChatState {
  conversations: Record<string, MessageWindow>;
  /** Newest message seen per conversation (also for ones never opened), for chat-list previews. */
  latest: Record<string, Message>;
  /** Messages by id that are not (or no longer) in a window; null = known to be unavailable. */
  quoted: Record<string, Message | null>;
  pending: Record<string, PendingMessage>;
  /** conversationId -> userId -> cursors learned from receipt.update in this session. */
  cursors: Record<string, Record<string, MemberCursors>>;
  /** This tab's lastReadSeq per conversation; survives a stale list refetch (D47). */
  localReadSeq: Record<string, number>;
  activeConversationId: string | null;
  socketState: SocketState;
  syncSince: string | null;

  /** Replaces the window (open, jump to latest, jump to a message). {@code eventCursor} only moves forward. */
  replaceWindow: (conversationId: string, messages: Message[], bounds: WindowBounds, eventCursor?: number) => void;
  /** Adds a history page on one side and trims the other side down to {@code limits.max}. */
  extendWindow: (conversationId: string, direction: "before" | "after", page: HistoryPage, limits: ExtendLimits) => void;
  /** Keeps only {@code fromSeq <= seq <= toSeq}. */
  trimWindow: (conversationId: string, fromSeq: number, toSeq: number) => void;
  /**
   * Applies live or synced messages: replaces the ones inside the window, appends newer ones while the window
   * is attached to the newest message, and ignores the rest. {@code fromCursor} is the cursor the caller read
   * from; if the cursor was rewound meanwhile it is left alone.
   */
  upsertMessages: (conversationId: string, messages: Message[], eventCursor?: number, fromCursor?: number) => void;
  /** Moves the event cursor back so the next /changes call replays everything after {@code to}. */
  rewindCursor: (conversationId: string, to: number) => void;
  rememberQuoted: (messageId: string, message: Message | null) => void;
  addPending: (pending: PendingMessage) => void;
  updatePending: (clientMsgId: string, patch: Partial<PendingMessage>) => void;
  acknowledge: (ack: { clientMsgId: string; conversationId: string; messageId: string; seq: number; sentAt: string }, senderId: string) => void;
  applyCursors: (conversationId: string, userId: string, cursors: MemberCursors) => void;
  /**
   * This tab's read cursor, kept even when the conversation list refetch still has a stale lastReadSeq.
   * The sending connection never sees its own receipt.update (D47), so badges cannot wait on that frame.
   */
  markLocalRead: (conversationId: string, seq: number) => void;
  setActiveConversation: (conversationId: string | null) => void;
  setSocketState: (state: SocketState) => void;
  setSyncSince: (since: string) => void;
  reset: () => void;
}

const initial = {
  conversations: {},
  latest: {},
  quoted: {},
  pending: {},
  cursors: {},
  localReadSeq: {} as Record<string, number>,
  activeConversationId: null,
  socketState: "closed" as SocketState,
  syncSince: null,
};

function sortedSeqs(bySeq: Record<number, Message>): number[] {
  return Object.keys(bySeq)
    .map(Number)
    .sort((a, b) => a - b);
}

function withMessages(window: MessageWindow, bySeq: Record<number, Message>, patch?: Partial<MessageWindow>): MessageWindow {
  const seqs = sortedSeqs(bySeq);
  return {
    ...window,
    ...patch,
    bySeq,
    oldestSeq: seqs.length ? seqs[0]! : null,
    newestSeq: seqs.length ? seqs[seqs.length - 1]! : 0,
  };
}

/** A message only replaces a newer-or-equal version of itself (higher modSeq wins). */
function isNewer(existing: Message | null | undefined, message: Message): boolean {
  return !existing || message.modSeq >= existing.modSeq;
}

function absorb(window: MessageWindow, messages: Message[]): { window: MessageWindow; outside: Message[] } {
  let bySeq = window.bySeq;
  const outside: Message[] = [];
  for (const message of messages) {
    // Soft-delete: drop the bubble from the window (history also omits it). Quotes still get the tombstone.
    if (message.deletedAt) {
      outside.push(message);
      if (bySeq[message.seq]) {
        if (bySeq === window.bySeq) {
          bySeq = { ...bySeq };
        }
        delete bySeq[message.seq];
      }
      continue;
    }
    const inside = window.oldestSeq !== null && message.seq >= window.oldestSeq && message.seq <= window.newestSeq;
    const live = !window.hasMoreAfter && message.seq > window.newestSeq;
    if (!inside && !live) {
      outside.push(message);
      continue;
    }
    if (!isNewer(bySeq[message.seq], message)) {
      continue;
    }
    if (bySeq === window.bySeq) {
      bySeq = { ...bySeq };
    }
    bySeq[message.seq] = message;
  }
  return { window: bySeq === window.bySeq ? window : withMessages(window, bySeq), outside };
}

function trim(window: MessageWindow, fromSeq: number, toSeq: number): { window: MessageWindow; removed: Message[] } {
  const bySeq: Record<number, Message> = {};
  const removed: Message[] = [];
  let below = false;
  let above = false;
  for (const message of Object.values(window.bySeq)) {
    if (message.seq < fromSeq) {
      below = true;
      removed.push(message);
    } else if (message.seq > toSeq) {
      above = true;
      removed.push(message);
    } else {
      bySeq[message.seq] = message;
    }
  }
  if (!removed.length) {
    return { window, removed };
  }
  return {
    window: withMessages(window, bySeq, {
      hasMoreBefore: window.hasMoreBefore || below,
      hasMoreAfter: window.hasMoreAfter || above,
    }),
    removed,
  };
}

/** Insertion-ordered and bounded: the oldest remembered entries are dropped first. */
function remember(quoted: Record<string, Message | null>, messages: Message[]): Record<string, Message | null> {
  if (!messages.length) {
    return quoted;
  }
  const next = { ...quoted };
  for (const message of messages) {
    delete next[message.id];
    next[message.id] = message;
  }
  const keys = Object.keys(next);
  for (let i = 0; i < keys.length - QUOTED_MAX; i++) {
    delete next[keys[i]!];
  }
  return next;
}

/** Keeps remembered messages current (edits, deletions) without adding new entries. */
function refreshQuoted(quoted: Record<string, Message | null>, messages: Message[]): Record<string, Message | null> {
  let next = quoted;
  for (const message of messages) {
    const known = quoted[message.id];
    if (known && isNewer(known, message)) {
      if (next === quoted) {
        next = { ...quoted };
      }
      next[message.id] = message;
    }
  }
  return next;
}

function withoutPending(pending: Record<string, PendingMessage>, messages: Message[]): Record<string, PendingMessage> {
  let next = pending;
  for (const message of messages) {
    if (message.clientMsgId && next[message.clientMsgId]) {
      if (next === pending) {
        next = { ...pending };
      }
      delete next[message.clientMsgId];
    }
  }
  return next;
}

function withLatest(latest: Record<string, Message>, conversationId: string, messages: Message[]): Record<string, Message> {
  let best = latest[conversationId];
  let changed = false;
  for (const message of messages) {
    if (message.deletedAt) {
      if (best?.id === message.id) {
        best = undefined;
        changed = true;
      }
      continue;
    }
    if (!best || message.seq > best.seq || (message.seq === best.seq && message.modSeq >= best.modSeq)) {
      best = message;
      changed = true;
    }
  }
  if (!changed) {
    return latest;
  }
  if (!best) {
    const { [conversationId]: _, ...rest } = latest;
    return rest;
  }
  return { ...latest, [conversationId]: best };
}

export const useChatStore = create<ChatState>()((set) => ({
  ...initial,

  replaceWindow: (conversationId, messages, bounds, eventCursor) =>
    set((state) => {
      const previous = state.conversations[conversationId];
      const bySeq: Record<number, Message> = {};
      for (const message of messages) {
        bySeq[message.seq] = message;
      }
      const next = withMessages(
        {
          bySeq: {},
          oldestSeq: null,
          newestSeq: 0,
          ...bounds,
          eventCursor: Math.max(previous?.eventCursor ?? 0, eventCursor ?? 0),
        },
        bySeq,
      );
      return {
        conversations: { ...state.conversations, [conversationId]: next },
        latest: bounds.hasMoreAfter ? state.latest : withLatest(state.latest, conversationId, messages),
        quoted: remember(state.quoted, previous ? Object.values(previous.bySeq) : []),
        pending: withoutPending(state.pending, messages),
      };
    }),

  extendWindow: (conversationId, direction, page, limits) =>
    set((state) => {
      const current = state.conversations[conversationId];
      if (!current) {
        return {};
      }
      const bySeq = { ...current.bySeq };
      for (const message of page.messages) {
        if (isNewer(bySeq[message.seq], message)) {
          bySeq[message.seq] = message;
        }
      }
      let next = withMessages(
        current,
        bySeq,
        direction === "before" ? { hasMoreBefore: page.hasMore } : { hasMoreAfter: page.hasMore },
      );
      let removed: Message[] = [];
      const seqs = sortedSeqs(next.bySeq);
      if (seqs.length > limits.max) {
        if (direction === "before") {
          const toSeq = Math.max(seqs[limits.max - 1]!, limits.keepTo ?? Number.NEGATIVE_INFINITY);
          ({ window: next, removed } = trim(next, Number.NEGATIVE_INFINITY, toSeq));
        } else {
          const fromSeq = Math.min(seqs[seqs.length - limits.max]!, limits.keepFrom ?? Number.POSITIVE_INFINITY);
          ({ window: next, removed } = trim(next, fromSeq, Number.POSITIVE_INFINITY));
        }
      }
      return {
        conversations: { ...state.conversations, [conversationId]: next },
        latest: next.hasMoreAfter ? state.latest : withLatest(state.latest, conversationId, page.messages),
        quoted: remember(state.quoted, removed),
        pending: withoutPending(state.pending, page.messages),
      };
    }),

  trimWindow: (conversationId, fromSeq, toSeq) =>
    set((state) => {
      const current = state.conversations[conversationId];
      if (!current) {
        return {};
      }
      const { window, removed } = trim(current, fromSeq, toSeq);
      return removed.length
        ? { conversations: { ...state.conversations, [conversationId]: window }, quoted: remember(state.quoted, removed) }
        : {};
    }),

  upsertMessages: (conversationId, messages, eventCursor, fromCursor) =>
    set((state) => {
      const latest = withLatest(state.latest, conversationId, messages);
      const pending = withoutPending(state.pending, messages);
      const current = state.conversations[conversationId];
      if (!current) {
        return { latest, pending, quoted: refreshQuoted(state.quoted, messages) };
      }
      const absorbed = absorb(current, messages);
      let window = absorbed.window;
      const rewound = fromCursor !== undefined && current.eventCursor < fromCursor;
      if (eventCursor !== undefined && !rewound && eventCursor > window.eventCursor) {
        window = { ...window, eventCursor };
      }
      return {
        conversations: window === current ? state.conversations : { ...state.conversations, [conversationId]: window },
        latest,
        pending,
        quoted: refreshQuoted(state.quoted, absorbed.outside),
      };
    }),

  rewindCursor: (conversationId, to) =>
    set((state) => {
      const current = state.conversations[conversationId];
      return current && current.eventCursor > to
        ? { conversations: { ...state.conversations, [conversationId]: { ...current, eventCursor: to } } }
        : {};
    }),

  rememberQuoted: (messageId, message) =>
    set((state) => ({
      quoted: message ? remember(state.quoted, [message]) : { ...state.quoted, [messageId]: null },
    })),

  addPending: (pending) => set((state) => ({ pending: { ...state.pending, [pending.clientMsgId]: pending } })),

  updatePending: (clientMsgId, patch) =>
    set((state) => {
      const current = state.pending[clientMsgId];
      return current ? { pending: { ...state.pending, [clientMsgId]: { ...current, ...patch } } } : {};
    }),

  acknowledge: (ack, senderId) =>
    set((state) => {
      const pending = state.pending[ack.clientMsgId];
      const rest = { ...state.pending };
      delete rest[ack.clientMsgId];
      const current = state.conversations[ack.conversationId];
      if (!pending || current?.bySeq[ack.seq]) {
        return { pending: rest };
      }
      const message: Message = {
        id: ack.messageId,
        conversationId: ack.conversationId,
        seq: ack.seq,
        // Unknown until the next /changes; 0 lets any server copy replace this local one.
        modSeq: 0,
        senderId,
        clientMsgId: ack.clientMsgId,
        type: "TEXT",
        body: pending.body,
        payload: null,
        replyToMessageId: pending.replyToMessageId ?? null,
        sentAt: ack.sentAt,
        editedAt: null,
        deletedAt: null,
      };
      const latest = withLatest(state.latest, ack.conversationId, [message]);
      if (!current) {
        return { pending: rest, latest };
      }
      return {
        pending: rest,
        latest,
        conversations: { ...state.conversations, [ack.conversationId]: absorb(current, [message]).window },
      };
    }),

  applyCursors: (conversationId, userId, cursors) =>
    set((state) => {
      const forConversation = state.cursors[conversationId] ?? {};
      const previous = forConversation[userId];
      const next: MemberCursors = {
        deliveredSeq: Math.max(previous?.deliveredSeq ?? 0, cursors.deliveredSeq),
        readSeq: Math.max(previous?.readSeq ?? 0, cursors.readSeq),
      };
      return { cursors: { ...state.cursors, [conversationId]: { ...forConversation, [userId]: next } } };
    }),

  markLocalRead: (conversationId, seq) =>
    set((state) => {
      const previous = state.localReadSeq[conversationId] ?? 0;
      return seq > previous ? { localReadSeq: { ...state.localReadSeq, [conversationId]: seq } } : {};
    }),

  setActiveConversation: (conversationId) => set({ activeConversationId: conversationId }),
  setSocketState: (socketState) => set({ socketState }),
  setSyncSince: (syncSince) => set({ syncSince }),
  reset: () => set({ ...initial }),
}));
