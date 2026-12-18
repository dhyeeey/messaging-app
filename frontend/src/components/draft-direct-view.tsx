"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, EllipsisVertical, CircleX, Info, Mic, Paperclip, Phone, Search, SendHorizontal, Smile, Video, X } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useLayoutEffect, useRef, useState, type KeyboardEvent, type RefObject } from "react";
import { EmojiPicker } from "@/components/emoji-picker";
import { Alert, Avatar, IconButton, Menu, Spinner, cn, useDismiss } from "@/components/ui";
import { chatApi } from "@/lib/api/chat";
import { errorMessage } from "@/lib/api/client";
import { ensureDirectConversation } from "@/lib/chat/people";
import { CONVERSATIONS_QUERY_KEY, upsertConversation } from "@/lib/chat/conversations-cache";
import { useRealtime } from "@/lib/chat/realtime";
import { displayName, useUsers } from "@/lib/store/users";

const MAX_BODY_BYTES = 65536;
const encoder = new TextEncoder();

/**
 * Draft direct chat for a peer who does not yet have a conversation row (D57). Looks like a normal
 * chat; {@code POST /conversations/direct} runs only when the first message is sent.
 */
export function DraftDirectView({ userId }: { userId: string }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const { sendMessage } = useRealtime();
  const users = useUsers([userId]);
  const peer = users[userId];
  const [infoOpen, setInfoOpen] = useState(false);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const composerInput = useRef<HTMLTextAreaElement>(null);
  const { data: conversationPage } = useQuery({
    queryKey: CONVERSATIONS_QUERY_KEY,
    queryFn: () => chatApi.conversations(),
  });

  // If a direct chat already exists (e.g. created on another device), open that instead.
  useEffect(() => {
    const known = conversationPage?.conversations.find((c) => c.type === "DIRECT" && c.peerUserId === userId);
    if (known) {
      router.replace(`/chats/${known.id}`);
    }
  }, [userId, conversationPage, router]);

  const title = peer ? peer.displayName : displayName(users, userId);
  const subtitle = peer?.username ? `@${peer.username}` : "Click here for contact info";

  async function onSend(body: string) {
    if (sending) {
      return;
    }
    setSending(true);
    setError(null);
    try {
      const created = await ensureDirectConversation(userId);
      upsertConversation(queryClient, created.conversation, true);
      sendMessage(created.conversation.id, body);
      router.replace(`/chats/${created.conversation.id}`);
    } catch (e) {
      setError(errorMessage(e));
      setSending(false);
    }
  }

  return (
    <div className="relative flex h-full">
      <section className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-[59px] shrink-0 items-center border-b border-[#e9edef] bg-white pl-4 pr-2 dark:border-line dark:bg-header">
          <Link
            href="/chats"
            aria-label="Back to chats"
            className="inline-flex size-10 items-center justify-center rounded-full text-[#54656f] hover:bg-[#f5f6f6] md:hidden"
          >
            <ArrowLeft className="size-5" strokeWidth={2} />
          </Link>
          <button
            type="button"
            onClick={() => setInfoOpen(true)}
            aria-label="Profile details"
            title="Profile details"
            className="flex min-w-0 flex-1 cursor-pointer items-center gap-3.5 text-left"
          >
            <Avatar name={title} seed={userId} className="size-10 text-sm" />
            <span className="min-w-0">
              <span className="block truncate text-[16px] font-medium leading-5 text-[#111b21] dark:text-fg">{title}</span>
              <span className="mt-0.5 block truncate text-[13px] leading-4 text-[#667781] dark:text-muted">{subtitle}</span>
            </span>
          </button>
          <div className="flex shrink-0 items-center gap-2.5">
            <button
              type="button"
              aria-label="Video call"
              title="Video call (not in this POC)"
              className="inline-flex size-10 cursor-pointer items-center justify-center rounded-full text-[#54656f] hover:bg-[#f5f6f6]"
            >
              <Video className="size-[24px]" strokeWidth={1.75} />
            </button>
            <button
              type="button"
              aria-label="Voice call"
              title="Voice call (not in this POC)"
              className="inline-flex size-10 cursor-pointer items-center justify-center rounded-full text-[#54656f] hover:bg-[#f5f6f6]"
            >
              <Phone className="size-[22px]" strokeWidth={1.75} />
            </button>
            <button
              type="button"
              aria-label="Search"
              title="Search in chat (not in this POC)"
              className="inline-flex size-10 cursor-pointer items-center justify-center rounded-full text-[#54656f] hover:bg-[#f5f6f6]"
            >
              <Search className="size-[22px]" strokeWidth={1.75} />
            </button>
            <Menu
              label="Chat menu"
              triggerClassName="size-10 cursor-pointer text-[#54656f] hover:bg-[#f5f6f6]"
              trigger={<EllipsisVertical className="size-[22px]" strokeWidth={1.75} />}
              items={[
                { label: "Contact info", icon: <Info />, onSelect: () => setInfoOpen(true) },
                { label: "Close chat", icon: <CircleX />, onSelect: () => router.push("/chats") },
              ]}
            />
          </div>
        </header>

        <div className="wa-wallpaper relative flex min-h-0 flex-1 flex-col">
          <div aria-hidden className="wa-doodle pointer-events-none absolute inset-0" />
          <div className="relative flex min-h-0 flex-1 flex-col items-center justify-center gap-3 px-6 py-8">
            <Avatar name={title} seed={userId} className="size-24 text-3xl" />
            <div className="text-center">
              <h2 className="text-xl font-medium text-fg">{title}</h2>
              {peer?.username && <p className="mt-0.5 text-sm text-muted">@{peer.username}</p>}
            </div>
            <p className="max-w-sm text-center text-sm text-muted">
              Send a message to start the conversation. No chat is created until then.
            </p>
            {!peer && (
              <p className="text-sm text-muted">
                <Spinner className="mr-2 inline size-3.5" />
                Loading profile…
              </p>
            )}
          </div>

          <div className="relative z-10 shrink-0 bg-transparent px-3 pb-3 pt-0 md:px-4">
            {error && (
              <div className="mb-2">
                <Alert>{error}</Alert>
              </div>
            )}
            <DraftComposer
              inputRef={composerInput}
              disabled={sending || !peer}
              busy={sending}
              onSend={(body) => void onSend(body)}
            />
          </div>
        </div>
      </section>

      {infoOpen && (
        <aside className="absolute inset-0 z-20 flex flex-col bg-panel lg:static lg:w-[380px] lg:shrink-0 lg:border-l lg:border-line">
          <header className="flex h-16 shrink-0 items-center gap-4 px-3">
            <IconButton label="Close" onClick={() => setInfoOpen(false)}>
              <X className="size-5" />
            </IconButton>
            <h2 className="text-base font-medium">Contact info</h2>
          </header>
          <div className="wa-scroll min-h-0 flex-1 overflow-y-auto">
            <div className="flex flex-col items-center gap-1 border-b-8 border-app px-6 pb-6 pt-4 text-center">
              <Avatar name={title} seed={userId} className="mb-3 size-36 text-5xl" />
              <h3 className="text-2xl">{title}</h3>
              {peer?.username && <p className="text-sm text-muted">@{peer.username}</p>}
            </div>
            <section className="space-y-4 px-6 py-5 text-sm">
              <div>
                <div className="text-muted">Name</div>
                <div>{peer?.displayName ?? "…"}</div>
              </div>
              {peer?.username && (
                <div>
                  <div className="text-muted">Username</div>
                  <div>@{peer.username}</div>
                </div>
              )}
            </section>
          </div>
        </aside>
      )}
    </div>
  );
}

function DraftComposer({
  inputRef,
  disabled,
  busy,
  onSend,
}: {
  inputRef: RefObject<HTMLTextAreaElement | null>;
  disabled: boolean;
  busy: boolean;
  onSend: (body: string) => void;
}) {
  const [body, setBody] = useState("");
  const [emojiOpen, setEmojiOpen] = useState(false);
  const emojiRoot = useRef<HTMLDivElement>(null);
  useDismiss(emojiOpen, emojiRoot, () => setEmojiOpen(false));
  const tooLong = encoder.encode(body).length > MAX_BODY_BYTES;
  const canSend = body.trim().length > 0 && !tooLong && !disabled;

  useLayoutEffect(() => {
    const el = inputRef.current;
    if (el) {
      el.style.height = "auto";
      el.style.height = `${Math.min(el.scrollHeight, 160)}px`;
    }
  }, [body, inputRef]);

  function submit() {
    const trimmed = body.trim();
    if (!trimmed || tooLong || disabled) {
      return;
    }
    onSend(trimmed);
    setBody("");
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      submit();
    }
  }

  function insertEmoji(emoji: string) {
    if (disabled) {
      return;
    }
    const el = inputRef.current;
    const start = el?.selectionStart ?? body.length;
    const end = el?.selectionEnd ?? body.length;
    setBody(body.slice(0, start) + emoji + body.slice(end));
    requestAnimationFrame(() => {
      if (el) {
        el.focus();
        el.setSelectionRange(start + emoji.length, start + emoji.length);
      }
    });
  }

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        submit();
      }}
    >
      <div
        className={cn(
          "flex min-w-0 flex-col overflow-hidden rounded-full bg-white shadow-[0_1px_3px_rgb(11_20_26/0.08)] dark:bg-panel",
          tooLong && "ring-1 ring-red-400",
        )}
      >
        <div className="flex min-h-[52px] items-end gap-0.5 px-2 py-1">
          <button
            type="button"
            aria-label="Attach"
            title="Attach"
            className="mb-px inline-flex size-10 shrink-0 items-center justify-center rounded-full text-[#54656f] hover:bg-[#f0f2f5] dark:text-muted dark:hover:bg-hover"
          >
            <Paperclip className="size-[24px]" strokeWidth={1.6} />
          </button>
          <div ref={emojiRoot} className="relative shrink-0">
            <button
              type="button"
              aria-label="Emojis, GIFs, Stickers"
              disabled={disabled}
              onClick={() => setEmojiOpen((v) => !v)}
              className={cn(
                "mb-px inline-flex size-10 items-center justify-center rounded-full text-[#54656f] hover:bg-[#f0f2f5] disabled:opacity-60 dark:text-muted dark:hover:bg-hover",
                emojiOpen && "text-primary",
              )}
            >
              <Smile className="size-[24px]" strokeWidth={1.5} />
            </button>
            {emojiOpen && !disabled && (
              <div className="absolute bottom-full left-0 z-30 mb-3">
                <EmojiPicker onPick={insertEmoji} />
              </div>
            )}
          </div>
          <textarea
            ref={inputRef}
            value={body}
            onChange={(e) => setBody(e.target.value)}
            onKeyDown={onKeyDown}
            rows={1}
            disabled={disabled}
            placeholder={busy ? "Starting chat…" : "Type a message"}
            aria-label="Message"
            className="wa-scroll max-h-40 min-h-[42px] flex-1 resize-none bg-transparent py-[11px] pl-1 pr-2 text-[15px] leading-[20px] text-[#111b21] placeholder:text-[#667781] focus:outline-none disabled:opacity-60 dark:text-fg dark:placeholder:text-muted"
          />
          {canSend || busy ? (
            <button
              type="submit"
              disabled={!canSend}
              aria-label="Send"
              title={tooLong ? "Message is too long" : "Send"}
              className="mb-px inline-flex size-10 shrink-0 items-center justify-center rounded-full bg-primary text-primary-fg transition-opacity disabled:opacity-40"
            >
              {busy ? <Spinner className="size-[18px]" /> : <SendHorizontal className="size-[18px]" />}
            </button>
          ) : (
            <button
              type="button"
              aria-label="Voice message"
              title="Voice message (not in this POC)"
              className="mb-px inline-flex size-10 shrink-0 items-center justify-center rounded-full text-[#54656f] hover:bg-[#f0f2f5] dark:text-muted dark:hover:bg-hover"
            >
              <Mic className="size-[24px]" strokeWidth={1.6} />
            </button>
          )}
        </div>
      </div>
    </form>
  );
}
