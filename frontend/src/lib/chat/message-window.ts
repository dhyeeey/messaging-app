import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, type RefObject } from "react";
import { chatApi } from "@/lib/api/chat";
import { errorMessage } from "@/lib/api/client";
import type { Conversation, Message } from "@/lib/api/types";
import { unreadOf } from "@/lib/chat/conversations-cache";
import { useChatStore, type MessageWindow, type WindowBounds } from "@/lib/store/chat";

/** Messages per history request. */
const PAGE_SIZE = 50;
/** Most messages kept in the DOM; loading a page on one side drops messages on the other (D54). */
const WINDOW_MAX = 150;
/** Messages kept around the visible ones when trimming, so nothing on screen is ever removed. */
const VISIBLE_MARGIN = 10;
/** Load the next page once an edge of the window is this close (and at least one screen away). */
const EDGE_MIN_PX = 600;
const AT_BOTTOM_PX = 120;
/** Space left above the unread divider when a chat opens at its first unread message. */
const UNREAD_TOP_PX = 56;
const RETRY_AFTER_MS = 3000;

type Target = { kind: "latest" } | { kind: "around"; seq: number; align: "center" | "unread"; flash: boolean };

interface Focus {
  seq: number;
  align: "center" | "unread";
  flash: boolean;
}

export interface UnreadMarker {
  seq: number;
  count: number;
}

export interface MessageWindowView {
  scroller: RefObject<HTMLDivElement | null>;
  messageWindow: MessageWindow | undefined;
  messages: Message[];
  loading: "before" | "after" | "jump" | null;
  error: string | null;
  /** True while the newest message is in the window and on screen. */
  atLatest: boolean;
  unread: UnreadMarker | null;
  onScroll: () => void;
  retry: () => void;
  jumpToMessage: (messageId: string) => void;
  /** Scrolls to the newest message, reloading the newest page if the window is detached. */
  scrollToLatest: () => void;
  /** Before sending: make sure the window shows the newest messages and follows them. */
  followLatest: () => void;
}

function findSeq(root: HTMLElement, seq: number): HTMLElement | null {
  return root.querySelector<HTMLElement>(`[data-seq="${seq}"]`);
}

function visibleRange(root: HTMLElement): { first: { seq: number; offset: number }; lastSeq: number } | null {
  const top = root.getBoundingClientRect().top;
  const bottom = top + root.clientHeight;
  let first: { seq: number; offset: number } | null = null;
  let lastSeq = 0;
  for (const node of root.querySelectorAll<HTMLElement>("[data-seq]")) {
    const rect = node.getBoundingClientRect();
    if (rect.bottom <= top) {
      continue;
    }
    if (rect.top >= bottom) {
      break;
    }
    const seq = Number(node.dataset.seq);
    first ??= { seq, offset: rect.top - top };
    lastSeq = seq;
  }
  return first ? { first, lastSeq } : null;
}

function flash(node: HTMLElement): void {
  node.animate(
    [{ backgroundColor: "rgb(37 211 102 / 0.25)" }, { backgroundColor: "rgb(37 211 102 / 0)" }],
    { duration: 1600, easing: "ease-out" },
  );
}

/**
 * WhatsApp-style bidirectional sliding window over a conversation's history (D54). Only a bounded run of
 * messages is rendered: reaching an edge loads the next page in that direction and drops messages on the
 * far side, keeping the first visible message fixed on screen. Jumping (to the newest message, a quoted
 * message or the first unread one) replaces the window instead of loading everything in between.
 */
export function useMessageWindow({
  conversationId,
  conversation,
  pendingCount,
  catchUp,
}: {
  conversationId: string;
  conversation: Conversation | undefined;
  pendingCount: number;
  catchUp: (conversationId: string) => Promise<void>;
}): MessageWindowView {
  const messageWindow = useChatStore((s) => s.conversations[conversationId]);
  const localReadSeq = useChatStore((s) => s.localReadSeq);
  const scroller = useRef<HTMLDivElement>(null);
  const stick = useRef(true);
  const anchor = useRef<{ seq: number; offset: number } | null>(null);
  const focus = useRef<Focus | null>(null);
  const generation = useRef(0);
  const busy = useRef(false);
  const failedAt = useRef(0);
  const opened = useRef(false);
  const [loading, setLoading] = useState<MessageWindowView["loading"]>(null);
  const [error, setError] = useState<string | null>(null);
  const [atLatest, setAtLatest] = useState(true);
  const [unread, setUnread] = useState<UnreadMarker | null>(null);

  const messages = useMemo(
    () => (messageWindow ? Object.values(messageWindow.bySeq).sort((a, b) => a.seq - b.seq) : []),
    [messageWindow],
  );
  // The scroll container only mounts once the conversation is known.
  const ready = conversation !== undefined;

  const current = useCallback(() => useChatStore.getState().conversations[conversationId], [conversationId]);

  /**
   * Live changes that arrived while a page was loading were skipped if they fell outside the old window.
   * If the cursor moved during the request, replay from where it was.
   */
  const reconcile = useCallback(
    (cursorAtRequest: number) => {
      const now = current();
      if (now && now.eventCursor > cursorAtRequest) {
        useChatStore.getState().rewindCursor(conversationId, cursorAtRequest);
        void catchUp(conversationId).catch(() => undefined);
      }
    },
    [conversationId, current, catchUp],
  );

  const replace = useCallback(
    async (target: Target, initialCursor?: number) => {
      const gen = ++generation.current;
      busy.current = true;
      setLoading("jump");
      setError(null);
      const cursor = current()?.eventCursor;
      try {
        let fetched: Message[];
        let bounds: WindowBounds;
        if (target.kind === "latest") {
          const page = await chatApi.history(conversationId, {}, PAGE_SIZE);
          fetched = page.messages;
          bounds = { hasMoreBefore: page.hasMore, hasMoreAfter: false };
        } else {
          const [before, after] = await Promise.all([
            chatApi.history(conversationId, { before: target.seq }, PAGE_SIZE / 2),
            chatApi.history(conversationId, { after: target.seq - 1 }, PAGE_SIZE),
          ]);
          fetched = [...before.messages, ...after.messages];
          bounds = { hasMoreBefore: before.hasMore, hasMoreAfter: after.hasMore };
        }
        if (gen !== generation.current) {
          return;
        }
        anchor.current = null;
        stick.current = target.kind === "latest";
        focus.current = target.kind === "around" ? { seq: target.seq, align: target.align, flash: target.flash } : null;
        setAtLatest(target.kind === "latest");
        useChatStore.getState().replaceWindow(conversationId, fetched, bounds, initialCursor);
        if (cursor === undefined) {
          void catchUp(conversationId).catch(() => undefined);
        } else {
          reconcile(cursor);
        }
      } catch (e) {
        if (gen === generation.current) {
          setError(errorMessage(e));
        }
      } finally {
        if (gen === generation.current) {
          busy.current = false;
          setLoading(null);
        }
      }
    },
    [conversationId, current, catchUp, reconcile],
  );

  const extend = useCallback(
    async (direction: "before" | "after") => {
      const held = current();
      if (!held || held.oldestSeq === null || busy.current) {
        return;
      }
      const gen = generation.current;
      busy.current = true;
      setLoading(direction);
      const cursor = held.eventCursor;
      try {
        const page = await chatApi.history(
          conversationId,
          direction === "before" ? { before: held.oldestSeq } : { after: held.newestSeq },
          PAGE_SIZE,
        );
        if (gen !== generation.current) {
          return;
        }
        const visible = scroller.current ? visibleRange(scroller.current) : null;
        anchor.current = visible?.first ?? null;
        useChatStore.getState().extendWindow(conversationId, direction, page, {
          max: WINDOW_MAX,
          keepFrom: visible ? visible.first.seq - VISIBLE_MARGIN : null,
          keepTo: visible ? visible.lastSeq + VISIBLE_MARGIN : null,
        });
        reconcile(cursor);
      } catch (e) {
        if (gen === generation.current) {
          failedAt.current = Date.now();
          setError(errorMessage(e));
        }
      } finally {
        if (gen === generation.current) {
          busy.current = false;
          setLoading(null);
        }
      }
    },
    [conversationId, current, reconcile],
  );

  const checkEdges = useCallback(() => {
    const el = scroller.current;
    const held = current();
    if (!el || !held || busy.current || Date.now() - failedAt.current < RETRY_AFTER_MS) {
      return;
    }
    const margin = Math.max(EDGE_MIN_PX, el.clientHeight);
    if (held.hasMoreBefore && el.scrollTop < margin) {
      void extend("before");
    } else if (held.hasMoreAfter && el.scrollHeight - el.scrollTop - el.clientHeight < margin) {
      void extend("after");
    }
  }, [current, extend]);

  // Open: a new chat starts at its first unread message (or the newest page); a chat held from earlier
  // continues from its window if that still ends at the newest message.
  useEffect(() => {
    if (!conversation || opened.current) {
      return;
    }
    opened.current = true;
    const held = current();
    if (held) {
      if (held.hasMoreAfter) {
        void replace({ kind: "latest" });
        return;
      }
      const seqs = Object.keys(held.bySeq).map(Number).sort((a, b) => a - b);
      if (seqs.length > WINDOW_MAX) {
        useChatStore.getState().trimWindow(conversationId, seqs[seqs.length - WINDOW_MAX]!, Number.POSITIVE_INFINITY);
      }
      void catchUp(conversationId).catch(() => undefined);
      return;
    }
    // The event cursor is taken from the detail before history is read, so the /changes call afterwards
    // returns anything that changed in between.
    const unreadCount = unreadOf(conversation, localReadSeq);
    if (unreadCount > 0) {
      const seq = Math.max(conversation.lastReadSeq, localReadSeq[conversationId] ?? 0) + 1;
      setUnread({ seq, count: unreadCount });
      void replace({ kind: "around", seq, align: "unread", flash: false }, conversation.lastEventSeq);
    } else {
      void replace({ kind: "latest" }, conversation.lastEventSeq);
    }
  }, [conversation, conversationId, current, replace, catchUp, localReadSeq]);

  // Before paint: keep the anchored message where it was, follow the newest message, or show a jump target.
  useLayoutEffect(() => {
    const el = scroller.current;
    if (!el) {
      return;
    }
    const target = focus.current;
    if (target) {
      focus.current = null;
      const node = findSeq(el, target.seq);
      if (node) {
        const offset = node.getBoundingClientRect().top - el.getBoundingClientRect().top;
        el.scrollTop +=
          target.align === "center" ? offset - (el.clientHeight - node.offsetHeight) / 2 : offset - UNREAD_TOP_PX;
        if (target.flash) {
          flash(node);
        }
      }
      return;
    }
    if (stick.current && !current()?.hasMoreAfter) {
      anchor.current = null;
      el.scrollTop = el.scrollHeight;
      return;
    }
    const saved = anchor.current;
    if (saved) {
      anchor.current = null;
      const node = findSeq(el, saved.seq);
      if (node) {
        const delta = node.getBoundingClientRect().top - el.getBoundingClientRect().top - saved.offset;
        if (Math.abs(delta) >= 1) {
          el.scrollTop += delta;
        }
      }
    }
  }, [messages, pendingCount, ready, current]);

  // After each change: cap a window that grew from live messages while following them, then keep loading
  // while the viewport is near an edge (also covers a window too short to scroll).
  useEffect(() => {
    const held = current();
    if (held && !held.hasMoreAfter && stick.current && messages.length > WINDOW_MAX + PAGE_SIZE) {
      useChatStore.getState().trimWindow(conversationId, messages[messages.length - WINDOW_MAX]!.seq, Number.POSITIVE_INFINITY);
      return;
    }
    checkEdges();
  }, [messages, ready, conversationId, current, checkEdges]);

  const onScroll = useCallback(() => {
    const el = scroller.current;
    if (!el) {
      return;
    }
    const nearBottom = el.scrollHeight - el.scrollTop - el.clientHeight < AT_BOTTOM_PX;
    const latest = nearBottom && !current()?.hasMoreAfter;
    stick.current = latest;
    setAtLatest(latest);
    checkEdges();
  }, [current, checkEdges]);

  const retry = useCallback(() => {
    setError(null);
    failedAt.current = 0;
    if (!current()) {
      void replace({ kind: "latest" }, conversation?.lastEventSeq);
    } else {
      checkEdges();
    }
  }, [current, replace, conversation?.lastEventSeq, checkEdges]);

  const jumpToMessage = useCallback(
    (messageId: string) => {
      void (async () => {
        const state = useChatStore.getState();
        let seq =
          messages.find((m) => m.id === messageId)?.seq ?? state.quoted[messageId]?.seq;
        if (seq === undefined) {
          try {
            const message = await chatApi.message(conversationId, messageId);
            useChatStore.getState().rememberQuoted(messageId, message);
            seq = message.seq;
          } catch (e) {
            setError(errorMessage(e));
            return;
          }
        }
        const node = scroller.current ? findSeq(scroller.current, seq) : null;
        if (node) {
          node.scrollIntoView({ block: "center", behavior: "smooth" });
          flash(node);
          return;
        }
        await replace({ kind: "around", seq, align: "center", flash: true });
      })();
    },
    [conversationId, messages, replace],
  );

  const scrollToLatest = useCallback(() => {
    if (current()?.hasMoreAfter) {
      void replace({ kind: "latest" });
      return;
    }
    const el = scroller.current;
    if (el) {
      stick.current = true;
      el.scrollTo({ top: el.scrollHeight, behavior: "smooth" });
    }
  }, [current, replace]);

  const followLatest = useCallback(() => {
    if (current()?.hasMoreAfter) {
      void replace({ kind: "latest" });
    } else {
      stick.current = true;
    }
  }, [current, replace]);

  return {
    scroller,
    messageWindow,
    messages,
    loading,
    error,
    atLatest,
    unread,
    onScroll,
    retry,
    jumpToMessage,
    scrollToLatest,
    followLatest,
  };
}
