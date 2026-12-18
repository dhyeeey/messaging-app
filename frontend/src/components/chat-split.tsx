"use client";

import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type CSSProperties,
  type KeyboardEvent,
  type PointerEvent as ReactPointerEvent,
  type ReactNode,
} from "react";
import { cn } from "@/components/ui";
import { jsonCodec, useLocalStorage } from "@/lib/storage";

export const CHAT_LIST_WIDTH_KEY = "messaging.chats.listWidth";
const MIN = 280;
const MAX = 560;
const DEFAULT = 415;
const STEP = 16;
const CHAT_MIN = 360;

const widthCodec = jsonCodec<number>((value): value is number => typeof value === "number" && Number.isFinite(value));

function clamp(width: number, ceiling = MAX): number {
  return Math.min(ceiling, Math.max(MIN, Math.round(width)));
}

/**
 * Conversation list + chat pane with a draggable divider on md+. Width is kept in localStorage so the
 * next visit restores it. Small screens still swap between list and chat instead of splitting.
 */
export function ChatSplit({ list, chatOpen, children }: { list: ReactNode; chatOpen: boolean; children: ReactNode }) {
  const shell = useRef<HTMLDivElement>(null);
  const live = useRef<number | null>(null);
  const origin = useRef({ x: 0, width: DEFAULT });
  const [stored, setStored] = useLocalStorage(CHAT_LIST_WIDTH_KEY, DEFAULT, widthCodec);
  const [dragging, setDragging] = useState<number | null>(null);
  const [maxWidth, setMaxWidth] = useState(MAX);

  useEffect(() => {
    const el = shell.current;
    if (!el) {
      return;
    }
    const measure = () => setMaxWidth(Math.min(MAX, Math.max(MIN, el.clientWidth - CHAT_MIN)));
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(el);
    return () => observer.disconnect();
  }, []);

  const width = clamp(dragging ?? stored, maxWidth);

  const finish = useCallback(
    (next: number) => {
      live.current = null;
      setDragging(null);
      setStored(clamp(next, maxWidth));
    },
    [maxWidth, setStored],
  );

  useEffect(() => {
    if (dragging === null) {
      return;
    }
    const previous = document.body.style.cursor;
    const previousSelect = document.body.style.userSelect;
    document.body.style.cursor = "col-resize";
    document.body.style.userSelect = "none";
    return () => {
      document.body.style.cursor = previous;
      document.body.style.userSelect = previousSelect;
    };
  }, [dragging]);

  function onPointerDown(event: ReactPointerEvent<HTMLDivElement>) {
    if (event.button !== 0) {
      return;
    }
    event.preventDefault();
    origin.current = { x: event.clientX, width };
    live.current = width;
    setDragging(width);
    event.currentTarget.setPointerCapture(event.pointerId);
  }

  function onPointerMove(event: ReactPointerEvent<HTMLDivElement>) {
    if (live.current === null) {
      return;
    }
    const next = clamp(origin.current.width + (event.clientX - origin.current.x), maxWidth);
    live.current = next;
    setDragging(next);
  }

  function onPointerUp(event: ReactPointerEvent<HTMLDivElement>) {
    if (live.current === null) {
      return;
    }
    finish(live.current);
    if (event.currentTarget.hasPointerCapture(event.pointerId)) {
      event.currentTarget.releasePointerCapture(event.pointerId);
    }
  }

  function onKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    let next: number | null = null;
    if (event.key === "ArrowLeft") {
      next = width - STEP;
    } else if (event.key === "ArrowRight") {
      next = width + STEP;
    } else if (event.key === "Home") {
      next = MIN;
    } else if (event.key === "End") {
      next = maxWidth;
    } else if (event.key === "Enter" || event.key === " ") {
      next = DEFAULT;
    }
    if (next === null) {
      return;
    }
    event.preventDefault();
    setStored(clamp(next, maxWidth));
  }

  return (
    <div ref={shell} className="flex h-full">
      <div
        className={cn(
          "h-full shrink-0 md:w-[var(--chat-list-width)]",
          chatOpen ? "hidden md:block" : "w-full",
        )}
        style={{ "--chat-list-width": `${width}px` } as CSSProperties}
      >
        {list}
      </div>
      <div
        role="separator"
        aria-orientation="vertical"
        aria-label="Resize chat list"
        aria-valuemin={MIN}
        aria-valuemax={maxWidth}
        aria-valuenow={width}
        tabIndex={0}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={onPointerUp}
        onDoubleClick={() => setStored(DEFAULT)}
        onKeyDown={onKeyDown}
        className={cn(
          "relative z-10 hidden w-px shrink-0 cursor-col-resize touch-none bg-line md:block",
          "focus-visible:outline-none focus-visible:bg-primary",
          dragging !== null ? "bg-primary" : "hover:bg-primary",
        )}
      >
        <span className="absolute inset-y-0 -left-1.5 w-3" aria-hidden />
      </div>
      <main className={cn("h-full min-w-0 flex-1", !chatOpen && "hidden md:block")}>{children}</main>
    </div>
  );
}
