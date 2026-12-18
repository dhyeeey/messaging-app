"use client";

import { useQueryClient } from "@tanstack/react-query";
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, type ReactNode } from "react";
import { chatApi } from "@/lib/api/chat";
import type { Message } from "@/lib/api/types";
import { useSession } from "@/lib/auth/session";
import { applyLiveMessage, applyReadCursor, CONVERSATIONS_QUERY_KEY } from "@/lib/chat/conversations-cache";
import { useChatStore } from "@/lib/store/chat";
import type { ServerFrame } from "@/lib/ws/frames";
import { ChatSocket } from "@/lib/ws/socket";

export { CONVERSATIONS_QUERY_KEY };

/** Rejections that are final: retrying the same message cannot succeed. */
const FINAL_ERRORS = new Set([
  "NOT_A_MEMBER",
  "INVALID_MESSAGE",
  "INVALID_REPLY",
  "UNSUPPORTED_TYPE",
  "NOT_ALLOWED",
]);

const ERROR_TEXT: Record<string, string> = {
  NOT_A_MEMBER: "You are not a member of this conversation",
  INVALID_MESSAGE: "Message rejected",
  INVALID_REPLY: "The message you replied to is not available",
  UNSUPPORTED_TYPE: "Unsupported message type",
  NOT_ALLOWED: "You cannot delete this message",
  UNAVAILABLE: "Not sent: server busy",
};

interface RealtimeContextValue {
  sendMessage: (conversationId: string, body: string, replyToMessageId?: string) => void;
  /** Soft-deletes a message for everyone (D61). */
  deleteMessage: (conversationId: string, messageId: string) => void;
  retry: (clientMsgId: string) => void;
  /** Sends receipt.read up to {@code seq} once per new position. */
  markRead: (conversationId: string, seq: number) => void;
  /** Fetches /changes for a loaded conversation until it is up to date. */
  catchUp: (conversationId: string) => Promise<void>;
}

const RealtimeContext = createContext<RealtimeContextValue | null>(null);

/**
 * Owns the tab's WebSocket and wires frames into the chat store and the conversation list. Live delivery is
 * best effort: after every reconnect and on {@code resync} the client catches up through REST (D45).
 */
export function RealtimeProvider({ children }: { children: ReactNode }) {
  const { status, user, dropSession } = useSession();
  const queryClient = useQueryClient();
  const socketRef = useRef<ChatSocket | null>(null);
  const userIdRef = useRef<string | null>(null);
  const catchUps = useRef(new Map<string, Promise<void>>());
  const readSent = useRef(new Map<string, number>());
  const deliveredSent = useRef(new Map<string, number>());
  userIdRef.current = user?.id ?? null;

  const refreshConversationList = useCallback(
    () => queryClient.invalidateQueries({ queryKey: CONVERSATIONS_QUERY_KEY }),
    [queryClient],
  );

  const catchUp = useCallback((conversationId: string): Promise<void> => {
    const running = catchUps.current.get(conversationId);
    if (running) {
      return running;
    }
    const task = (async () => {
      for (;;) {
        const holder = useChatStore.getState().conversations[conversationId];
        if (!holder) {
          return;
        }
        const from = holder.eventCursor;
        const page = await chatApi.changes(conversationId, from);
        useChatStore.getState().upsertMessages(conversationId, page.messages, page.nextSinceEventSeq, from);
        // A window move may have rewound the cursor while this page was in flight; keep going from there.
        const after = useChatStore.getState().conversations[conversationId];
        if (!page.hasMore && (!after || after.eventCursor >= page.nextSinceEventSeq)) {
          return;
        }
      }
    })().finally(() => catchUps.current.delete(conversationId));
    catchUps.current.set(conversationId, task);
    return task;
  }, []);

  const runSync = useCallback(async () => {
    const store = useChatStore.getState();
    let since = store.syncSince ?? undefined;
    let afterId: string | null = null;
    try {
      for (;;) {
        const page = await chatApi.sync(since, afterId);
        for (const conversation of page.conversations) {
          const held = useChatStore.getState().conversations[conversation.id];
          if (held && conversation.lastEventSeq > held.eventCursor) {
            void catchUp(conversation.id).catch(() => undefined);
          }
        }
        since = page.nextSince;
        afterId = page.nextAfterId;
        if (!page.hasMore) {
          useChatStore.getState().setSyncSince(page.nextSince);
          break;
        }
      }
    } finally {
      void refreshConversationList();
    }
  }, [catchUp, refreshConversationList]);

  const sendReceipt = useCallback((kind: "receipt.read" | "receipt.delivered", conversationId: string, seq: number) => {
    const sent = kind === "receipt.read" ? readSent.current : deliveredSent.current;
    if ((sent.get(conversationId) ?? 0) >= seq) {
      return;
    }
    if (socketRef.current?.send({ t: kind, d: { conversationId, seq } })) {
      sent.set(conversationId, seq);
    }
  }, []);

  const markRead = useCallback(
    (conversationId: string, seq: number) => {
      if (seq > 0 && document.visibilityState === "visible") {
        // D47: this connection is skipped in receipt.update fan-out, so badges must move locally.
        useChatStore.getState().markLocalRead(conversationId, seq);
        applyReadCursor(queryClient, conversationId, seq);
        sendReceipt("receipt.read", conversationId, seq);
      }
    },
    [queryClient, sendReceipt],
  );

  const sendPending = useCallback((clientMsgId: string) => {
    const pending = useChatStore.getState().pending[clientMsgId];
    if (!pending) {
      return;
    }
    socketRef.current?.send(
      {
        t: "msg.send",
        d: {
          clientMsgId,
          conversationId: pending.conversationId,
          type: "TEXT",
          body: pending.body,
          ...(pending.replyToMessageId ? { replyToMessageId: pending.replyToMessageId } : {}),
        },
      },
      pending.frameId,
    );
  }, []);

  const onNewMessage = useCallback(
    (message: Message) => {
      const store = useChatStore.getState();
      const held = store.conversations[message.conversationId];
      if (held) {
        if (!held.hasMoreAfter && message.seq > held.newestSeq + 1) {
          // A gap: messages were missed (e.g. while offline); /changes returns them in order.
          void catchUp(message.conversationId).catch(() => undefined);
        } else {
          // A detached window ignores it; the window reads it again when it moves back down.
          store.upsertMessages(message.conversationId, [message], message.modSeq);
        }
      } else {
        // Not open yet: only remembered as the chat-list preview.
        store.upsertMessages(message.conversationId, [message]);
      }
      const mine = message.senderId === userIdRef.current;
      const reading =
        !mine && store.activeConversationId === message.conversationId && document.visibilityState === "visible";
      if (!mine) {
        if (reading) {
          useChatStore.getState().markLocalRead(message.conversationId, message.seq);
          sendReceipt("receipt.read", message.conversationId, message.seq);
        } else {
          sendReceipt("receipt.delivered", message.conversationId, message.seq);
        }
      }
      applyLiveMessage(queryClient, message, { mine, reading });
      void refreshConversationList();
    },
    [catchUp, queryClient, refreshConversationList, sendReceipt],
  );

  const onFrame = useCallback(
    (frame: ServerFrame) => {
      const store = useChatStore.getState();
      switch (frame.t) {
        case "msg.ack":
          if (userIdRef.current) {
            store.acknowledge(frame.d, userIdRef.current);
          }
          void refreshConversationList();
          break;
        case "msg.new":
          onNewMessage(frame.d);
          break;
        case "msg.deleted":
          store.upsertMessages(frame.d.conversationId, [frame.d], frame.d.modSeq);
          void refreshConversationList();
          break;
        case "receipt.update":
          store.applyCursors(frame.d.conversationId, frame.d.userId, {
            deliveredSeq: frame.d.deliveredSeq,
            readSeq: frame.d.readSeq,
          });
          if (frame.d.userId === userIdRef.current) {
            store.markLocalRead(frame.d.conversationId, frame.d.readSeq);
            applyReadCursor(queryClient, frame.d.conversationId, frame.d.readSeq);
            void refreshConversationList();
          }
          break;
        case "error":
          if (frame.d.clientMsgId) {
            store.updatePending(frame.d.clientMsgId, {
              status: "failed",
              error: ERROR_TEXT[frame.d.code] ?? frame.d.message ?? frame.d.code,
              retryable: !FINAL_ERRORS.has(frame.d.code),
            });
          }
          break;
        case "resync":
          void runSync().catch(() => undefined);
          break;
        default:
          break;
      }
    },
    [onNewMessage, queryClient, refreshConversationList, runSync],
  );

  useEffect(() => {
    if (status !== "authenticated") {
      return;
    }
    const socket = new ChatSocket({
      onFrame,
      onOpen: () => {
        // Sent while offline: the same clientMsgId makes the retry idempotent.
        Object.values(useChatStore.getState().pending)
          .filter((p) => p.status === "sending")
          .forEach((p) => sendPending(p.clientMsgId));
        void runSync().catch(() => undefined);
      },
      onStateChange: (state) => useChatStore.getState().setSocketState(state),
      onSessionRevoked: dropSession,
    });
    socketRef.current = socket;
    socket.start();

    const onOnline = () => socket.reconnectNow();
    const onVisible = () => {
      const active = useChatStore.getState().activeConversationId;
      if (document.visibilityState === "visible" && active) {
        const held = useChatStore.getState().conversations[active];
        if (held) {
          markRead(active, held.newestSeq);
        }
      }
    };
    window.addEventListener("online", onOnline);
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      window.removeEventListener("online", onOnline);
      document.removeEventListener("visibilitychange", onVisible);
      socket.stop();
      socketRef.current = null;
    };
  }, [status, onFrame, sendPending, runSync, dropSession, markRead]);

  const sendMessage = useCallback(
    (conversationId: string, body: string, replyToMessageId?: string) => {
      const clientMsgId = crypto.randomUUID();
      useChatStore.getState().addPending({
        clientMsgId,
        conversationId,
        frameId: `m-${clientMsgId.slice(0, 8)}`,
        body,
        ...(replyToMessageId ? { replyToMessageId } : {}),
        createdAt: new Date().toISOString(),
        status: "sending",
      });
      sendPending(clientMsgId);
    },
    [sendPending],
  );

  const retry = useCallback(
    (clientMsgId: string) => {
      useChatStore.getState().updatePending(clientMsgId, { status: "sending", error: undefined });
      sendPending(clientMsgId);
    },
    [sendPending],
  );

  const deleteMessage = useCallback((conversationId: string, messageId: string) => {
    const held = useChatStore.getState().conversations[conversationId];
    const existing = held
      ? Object.values(held.bySeq).find((message) => message.id === messageId)
      : undefined;
    if (existing && !existing.deletedAt) {
      // Optimistic: drop the bubble immediately; msg.deleted / /changes confirm with the real modSeq.
      useChatStore.getState().upsertMessages(conversationId, [
        { ...existing, body: null, payload: null, deletedAt: new Date().toISOString() },
      ]);
      void refreshConversationList();
    }
    socketRef.current?.send({ t: "msg.delete", d: { conversationId, messageId } });
  }, [refreshConversationList]);

  const value = useMemo<RealtimeContextValue>(
    () => ({ sendMessage, deleteMessage, retry, markRead, catchUp }),
    [sendMessage, deleteMessage, retry, markRead, catchUp],
  );

  return <RealtimeContext.Provider value={value}>{children}</RealtimeContext.Provider>;
}

export function useRealtime(): RealtimeContextValue {
  const value = useContext(RealtimeContext);
  if (!value) {
    throw new Error("useRealtime must be used inside RealtimeProvider");
  }
  return value;
}
