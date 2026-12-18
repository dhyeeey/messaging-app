"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  Ban,
  BellOff,
  CheckSquare,
  ChevronDown,
  CircleX,
  Copy,
  Download,
  EllipsisVertical,
  Eraser,
  Flag,
  Forward,
  Heart,
  Info,
  Link2,
  ListPlus,
  Mic,
  Paintbrush,
  Paperclip,
  Phone,
  PhoneCall,
  Pin,
  Reply,
  RotateCw,
  Search,
  SendHorizontal,
  Smile,
  Star,
  Timer,
  Trash2,
  Video,
  X,
} from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  Fragment,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent,
  type ReactNode,
  type RefObject,
} from "react";
import { EmojiPicker } from "@/components/emoji-picker";
import { TickMark, tickFor, type Tick } from "@/components/ticks";
import { Alert, Avatar, IconButton, Menu, Spinner, cn, useDismiss } from "@/components/ui";
import { chatApi } from "@/lib/api/chat";
import { CONVERSATIONS_QUERY_KEY, conversationQueryKey } from "@/lib/chat/conversations-cache";
import { errorMessage } from "@/lib/api/client";
import type { Conversation, ConversationDetail, ConversationPage, Member, Message, UserView } from "@/lib/api/types";
import { useSession } from "@/lib/auth/session";
import {
  conversationTitle,
  dayLabel,
  formatClock,
  messageText,
  sameDay,
  senderColor,
  systemText,
  systemUserIds,
} from "@/lib/chat/format";
import { useMessageWindow } from "@/lib/chat/message-window";
import { useQuotedMessage } from "@/lib/chat/quotes";
import { useRealtime } from "@/lib/chat/realtime";
import { useChatStore, type PendingMessage } from "@/lib/store/chat";
import { displayName, useUsers } from "@/lib/store/users";

const MAX_BODY_BYTES = 65536;
const encoder = new TextEncoder();

export function ConversationView({ conversationId }: { conversationId: string }) {
  const { user } = useSession();
  const myId = user?.id ?? "";
  const router = useRouter();
  const queryClient = useQueryClient();
  const { sendMessage, deleteMessage, retry, markRead, catchUp } = useRealtime();
  // Seed from the chat-list cache so switching never blanks to a white spinner (WA keeps chrome up).
  const listed = queryClient
    .getQueryData<ConversationPage>(CONVERSATIONS_QUERY_KEY)
    ?.conversations.find((c) => c.id === conversationId);
  const detail = useQuery({
    queryKey: conversationQueryKey(conversationId),
    queryFn: () => chatApi.conversation(conversationId),
    placeholderData: listed ? ({ conversation: listed, members: [] } satisfies ConversationDetail) : undefined,
  });
  const allPending = useChatStore((s) => s.pending);
  const cursors = useChatStore((s) => s.cursors[conversationId]);
  const [infoOpen, setInfoOpen] = useState(false);
  const [replyTo, setReplyTo] = useState<Message | null>(null);
  const composerInput = useRef<HTMLTextAreaElement>(null);

  const pending = useMemo(
    () =>
      Object.values(allPending)
        .filter((p) => p.conversationId === conversationId)
        .sort((a, b) => a.createdAt.localeCompare(b.createdAt)),
    [allPending, conversationId],
  );

  const conversation = detail.data?.conversation;
  const {
    scroller,
    messageWindow: held,
    messages,
    loading,
    error: loadError,
    atLatest,
    unread,
    onScroll,
    retry: retryLoad,
    jumpToMessage,
    scrollToLatest,
    followLatest,
  } = useMessageWindow({ conversationId, conversation, pendingCount: pending.length, catchUp });
  const byId = useMemo(() => new Map(messages.map((m) => [m.id, m])), [messages]);
  // Pending messages belong after the newest message; a window scrolled back into history does not show them.
  const showPending = !held?.hasMoreAfter;
  const members = useMemo(() => detail.data?.members ?? [], [detail.data]);
  const users = useUsers([
    ...members.map((m) => m.userId),
    ...(conversation?.peerUserId ? [conversation.peerUserId] : []),
    ...messages.flatMap((m) => (m.type === "SYSTEM" ? [m.senderId, ...systemUserIds(m)] : [m.senderId])),
  ]);

  useEffect(() => {
    useChatStore.getState().setActiveConversation(conversationId);
    return () => useChatStore.getState().setActiveConversation(null);
  }, [conversationId]);

  // Opening a chat marks it read. While the window is detached from the latest messages, only seqs in
  // view are marked, so messages the user has not reached yet stay unread.
  const newestSeq = held?.newestSeq ?? 0;
  const lastSeq = conversation?.lastSeq ?? 0;
  const detached = Boolean(held?.hasMoreAfter);
  useEffect(() => {
    const upTo = detached ? newestSeq : Math.max(newestSeq, lastSeq);
    if (upTo > 0) {
      markRead(conversationId, upTo);
    }
  }, [conversationId, newestSeq, lastSeq, detached, markRead]);

  function startReply(message: Message) {
    setReplyTo(message);
    composerInput.current?.focus();
  }

  // Ticks need every other member's cursor; these are only known from receipt.update frames seen this session.
  const others = members.filter((m) => m.userId !== myId);
  const readUpTo = others.length ? Math.min(...others.map((m) => cursors?.[m.userId]?.readSeq ?? 0)) : 0;
  const deliveredUpTo = others.length
    ? Math.max(readUpTo, Math.min(...others.map((m) => cursors?.[m.userId]?.deliveredSeq ?? 0)))
    : 0;

  if (detail.error && !conversation) {
    return (
      <div className="flex h-full items-center justify-center bg-chat p-6">
        <Alert>{errorMessage(detail.error)}</Alert>
      </div>
    );
  }

  const title = conversation ? conversationTitle(conversation, users) : "…";
  const isGroup = Boolean(conversation && conversation.type !== "DIRECT");
  const peer = conversation?.peerUserId ? users[conversation.peerUserId] : undefined;
  const subtitle = !conversation
    ? ""
    : isGroup
      ? [
          ...members.filter((m) => m.userId !== myId).map((m) => displayName(users, m.userId)),
          ...(members.some((m) => m.userId === myId) ? ["You"] : []),
        ].join(", ")
      : peer?.username
        ? `@${peer.username}`
        : "Click here for contact info";

  const quoteFor = (id: string | null | undefined, local?: Message) =>
    id ? (
      <ReplyQuote
        conversationId={conversationId}
        messageId={id}
        local={byId.get(id) ?? local}
        myId={myId}
        users={users}
        onJump={jumpToMessage}
      />
    ) : null;

  return (
    <div className="relative flex h-full">
      <section className="flex min-w-0 flex-1 flex-col">
        {/* WA chat header is white (not panel grey); action icons are solid #54656f, not faded. */}
        <header className="flex h-[59px] shrink-0 items-center border-b border-[#e9edef] bg-white pl-4 pr-2 dark:border-line dark:bg-header">
          <Link
            href="/chats"
            aria-label="Back to chats"
            className="inline-flex size-10 items-center justify-center rounded-full text-[#54656f] hover:bg-hover md:hidden"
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
            <Avatar name={title} seed={conversationId} group={isGroup} className="size-10 text-sm" />
            <span className="min-w-0">
              <span className="block truncate text-[16px] font-medium leading-5 text-[#111b21] dark:text-fg">{title}</span>
              <span className="mt-0.5 block truncate text-[13px] leading-4 text-[#667781] dark:text-muted">{subtitle}</span>
            </span>
          </button>
          <div className="flex shrink-0 items-center gap-2.5">
            {/* Stubs stay clickable visually — `disabled` would apply opacity-50 and wash them out. */}
            <button
              type="button"
              aria-label="Video call"
              title="Video call (not in this POC)"
              className="inline-flex size-10 cursor-pointer items-center justify-center rounded-full text-[#3b4a54] hover:bg-[#f5f6f6] dark:text-muted dark:hover:bg-hover"
            >
              <Video className="size-[24px]" strokeWidth={2} />
            </button>
            <button
              type="button"
              aria-label="Voice call"
              title="Voice call (not in this POC)"
              className="inline-flex size-10 cursor-pointer items-center justify-center rounded-full text-[#3b4a54] hover:bg-[#f5f6f6] dark:text-muted dark:hover:bg-hover"
            >
              <Phone className="size-[22px]" strokeWidth={2} />
            </button>
            <button
              type="button"
              aria-label="Search"
              title="Search in chat (not in this POC)"
              className="inline-flex size-10 cursor-pointer items-center justify-center rounded-full text-[#3b4a54] hover:bg-[#f5f6f6] dark:text-muted dark:hover:bg-hover"
            >
              <Search className="size-[22px]" strokeWidth={2} />
            </button>
            <Menu
              label="Chat menu"
              triggerClassName="size-10 cursor-pointer text-[#3b4a54] hover:bg-[#f5f6f6] dark:text-muted"
              trigger={<EllipsisVertical className="size-[22px]" strokeWidth={2} />}
              items={[
                {
                  label: isGroup ? "Group info" : "Contact info",
                  icon: <Info />,
                  onSelect: () => setInfoOpen(true),
                },
                { label: "Search", icon: <Search />, onSelect: () => undefined },
                { label: "Select messages", icon: <CheckSquare />, onSelect: () => undefined },
                { label: "Mute notifications", icon: <BellOff />, chevron: true, onSelect: () => undefined, dividerAfter: true },
                { label: "Disappearing messages", icon: <Timer />, onSelect: () => undefined },
                { label: "Chat theme", icon: <Paintbrush />, onSelect: () => undefined },
                { label: "Add to favourites", icon: <Heart />, onSelect: () => undefined },
                { label: "Add to list", icon: <ListPlus />, chevron: true, onSelect: () => undefined },
                { label: "Export chat", icon: <Download />, onSelect: () => undefined, dividerAfter: true },
                { label: "Close chat", icon: <CircleX />, onSelect: () => router.push("/chats") },
                { label: "Send call link", icon: <Link2 />, onSelect: () => undefined },
                { label: "New group call", icon: <PhoneCall />, onSelect: () => undefined, dividerAfter: true },
                { label: "Report", icon: <Flag />, onSelect: () => undefined },
                { label: "Block", icon: <Ban />, onSelect: () => undefined },
                { label: "Clear chat", icon: <Eraser />, onSelect: () => undefined },
                { label: "Delete chat", icon: <Trash2 />, danger: true, onSelect: () => undefined },
              ]}
            />
          </div>
        </header>

        <div className="wa-wallpaper relative flex min-h-0 flex-1 flex-col">
          <div aria-hidden className="wa-doodle pointer-events-none absolute inset-0" />
          <div className="relative min-h-0 flex-1">
            <div ref={scroller} onScroll={onScroll} className="wa-scroll h-full overflow-y-auto py-3 pb-6">
              {(loading === "before" || (held?.hasMoreBefore && messages.length > 0)) && (
                <div className="flex justify-center py-2 text-muted">
                  <Spinner />
                </div>
              )}
              {!held && !loadError && (
                <div className="flex justify-center p-6 text-muted">
                  <Spinner className="size-6" />
                </div>
              )}
              {loadError && (
                <div className="mx-auto flex max-w-md flex-col items-center gap-2 px-4 py-2">
                  <Alert>{loadError}</Alert>
                  <button type="button" onClick={retryLoad} className="text-sm font-medium text-primary hover:underline">
                    Try again
                  </button>
                </div>
              )}
              {held && !held.hasMoreBefore && !held.hasMoreAfter && messages.length === 0 && pending.length === 0 && (
                <div className="flex justify-center py-8">
                  <span className="rounded-lg bg-system px-4 py-2 text-sm text-muted shadow-sm">
                    No messages yet. Say hello! 👋
                  </span>
                </div>
              )}

              <ol>
                {messages.map((message, index) => {
                  const previous = messages[index - 1];
                  const newDay = !previous || !sameDay(previous.sentAt, message.sentAt);
                  const firstInRun =
                    newDay || !previous || previous.senderId !== message.senderId || previous.type === "SYSTEM";
                  return (
                    <Fragment key={message.seq}>
                      {newDay && <DaySeparator label={dayLabel(message.sentAt)} />}
                      {unread?.seq === message.seq && <UnreadDivider count={unread.count} />}
                      {message.type === "SYSTEM" ? (
                        <SystemNote seq={message.seq} text={systemText(message, users)} />
                      ) : (
                        <MessageBubble
                          message={message}
                          mine={message.senderId === myId}
                          isGroup={isGroup}
                          canDelete={!isGroup || message.senderId === myId}
                          firstInRun={firstInRun}
                          senderName={displayName(users, message.senderId)}
                          tick={tickFor(message.seq, deliveredUpTo, readUpTo)}
                          quote={quoteFor(message.replyToMessageId)}
                          onReply={() => startReply(message)}
                          onDelete={() => {
                            if (replyTo?.id === message.id) {
                              setReplyTo(null);
                            }
                            deleteMessage(conversationId, message.id);
                          }}
                        />
                      )}
                    </Fragment>
                  );
                })}
                {showPending &&
                  pending.map((p, index) => (
                    <PendingBubble
                      key={p.clientMsgId}
                      pending={p}
                      firstInRun={index === 0 && messages[messages.length - 1]?.senderId !== myId}
                      quote={quoteFor(p.replyToMessageId)}
                      onRetry={() => retry(p.clientMsgId)}
                    />
                  ))}
              </ol>
              {loading === "after" || held?.hasMoreAfter ? (
                <div className="flex justify-center py-2 text-muted">
                  <Spinner />
                </div>
              ) : null}
            </div>
            {held && loading === "jump" && (
              <div className="pointer-events-none absolute inset-x-0 top-3 z-20 flex justify-center">
                <span className="rounded-full bg-panel p-2 text-muted shadow-md ring-1 ring-line">
                  <Spinner />
                </span>
              </div>
            )}
            {!atLatest && (
              <button
                type="button"
                onClick={scrollToLatest}
                aria-label="Scroll to newest message"
                className="absolute bottom-3 right-5 inline-flex size-10 items-center justify-center rounded-full bg-panel text-muted shadow-md ring-1 ring-line hover:text-fg"
              >
                <ChevronDown className="size-5" />
              </button>
            )}
          </div>

          {/* No top padding — that was the beige strip above the bar. Gap comes from message-list pb. */}
          <div className="relative z-10 shrink-0 bg-transparent px-3 pb-3 pt-0 md:px-4">
            {conversation && !conversation.active ? (
              <p className="rounded-full bg-white px-4 py-3 text-center text-sm text-muted shadow-sm dark:bg-panel">
                You can&apos;t send messages to this group because you&apos;re no longer a member.
              </p>
            ) : (
              <Composer
                inputRef={composerInput}
                reply={replyTo ? quoteFor(replyTo.id, replyTo) : null}
                onCancelReply={replyTo ? () => setReplyTo(null) : undefined}
                onSend={(body) => {
                  followLatest();
                  sendMessage(conversationId, body, replyTo?.id);
                  setReplyTo(null);
                }}
              />
            )}
          </div>
        </div>
      </section>

      {infoOpen && conversation && (
        <InfoPanel
          conversation={conversation}
          title={title}
          members={members}
          users={users}
          myId={myId}
          onClose={() => setInfoOpen(false)}
        />
      )}
    </div>
  );
}

function DaySeparator({ label }: { label: string }) {
  return (
    <li className="sticky top-2 z-10 flex justify-center py-3">
      <span className="rounded-[7.5px] bg-[#e1f2fa] px-[12px] py-[5px] text-[12.5px] font-medium leading-none text-[#54656f] shadow-[0_1px_0.5px_rgb(11_20_26/0.13)] dark:bg-system dark:text-muted">
        {label}
      </span>
    </li>
  );
}

function UnreadDivider({ count }: { count: number }) {
  return (
    <li className="my-2 flex justify-center bg-system/60 py-1.5">
      <span className="rounded-full bg-panel px-4 py-1 text-xs font-medium text-muted shadow-sm">
        {count} unread {count === 1 ? "message" : "messages"}
      </span>
    </li>
  );
}

function SystemNote({ seq, text }: { seq: number; text: string }) {
  return (
    <li data-seq={seq} className="flex justify-center px-4 py-1.5">
      <span className="max-w-md rounded-lg bg-system px-3 py-1.5 text-center text-xs text-muted shadow-sm">{text}</span>
    </li>
  );
}

function ReplyQuote({
  conversationId,
  messageId,
  local,
  myId,
  users,
  onJump,
}: {
  conversationId: string;
  messageId: string;
  local: Message | undefined;
  myId: string;
  users: Record<string, UserView>;
  onJump: (messageId: string) => void;
}) {
  const target = useQuotedMessage(conversationId, messageId, local);
  if (target === undefined) {
    return <Quote name="Message" text="Loading…" />;
  }
  if (target === null) {
    return <Quote name="Message" text="This message is not available" />;
  }
  const mine = target.senderId === myId;
  return (
    <Quote
      name={mine ? "You" : displayName(users, target.senderId)}
      color={mine ? "var(--wa-primary)" : senderColor(target.senderId)}
      text={messageText(target, users)}
      onClick={() => onJump(messageId)}
    />
  );
}

function Quote({
  name,
  color,
  text,
  onClick,
}: {
  name: string;
  color?: string | undefined;
  text: string;
  onClick?: (() => void) | undefined;
}) {
  const accent = color ?? "var(--wa-muted)";
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={!onClick}
      className="block w-full overflow-hidden rounded-md border-l-[4px] bg-[#f0f2f5] px-2.5 py-1.5 text-left disabled:cursor-default dark:bg-quote"
      style={{ borderColor: accent }}
    >
      <span className="block truncate text-[13px] font-medium leading-[18px]" style={{ color: accent }}>
        {name}
      </span>
      <span className="mt-0.5 line-clamp-2 text-[13px] leading-[18px] text-[#667781] dark:text-muted">{text}</span>
    </button>
  );
}

/** The little triangle on the first bubble of a run. */
function BubbleTail({ mine }: { mine: boolean }) {
  return (
    <span
      aria-hidden
      className={cn(
        "absolute top-0 h-3 w-2",
        mine
          ? "-right-2 bg-bubble-out [clip-path:polygon(0_0,100%_0,0_100%)]"
          : "-left-2 bg-bubble-in [clip-path:polygon(0_0,100%_0,100%_100%)]",
      )}
    />
  );
}

function BubbleRow({
  seq,
  mine,
  firstInRun,
  avatar,
  children,
}: {
  seq?: number;
  mine: boolean;
  firstInRun: boolean;
  avatar?: ReactNode;
  children: ReactNode;
}) {
  return (
    <li
      data-seq={seq}
      className={cn("flex px-3 md:px-5", mine ? "justify-end" : "justify-start", firstInRun ? "mt-2.5" : "mt-0.5")}
    >
      {avatar}
      {children}
    </li>
  );
}

const BUBBLE =
  "group relative max-w-[90%] rounded-[7.5px] px-[9px] pb-[8px] pt-[6px] text-[14.2px] leading-[19px] text-[#111b21] shadow-[0_1px_0.5px_rgb(11_20_26/0.13)] dark:text-fg md:max-w-[80%]";

function MessageBubble({
  message,
  mine,
  isGroup,
  canDelete,
  firstInRun,
  senderName,
  tick,
  quote,
  onReply,
  onDelete,
}: {
  message: Message;
  mine: boolean;
  isGroup: boolean;
  canDelete: boolean;
  firstInRun: boolean;
  senderName: string;
  tick: Tick;
  quote: ReactNode;
  onReply: () => void;
  onDelete: () => void;
}) {
  const showSender = isGroup && !mine && firstInRun;
  const text = messageText(message, {});
  const avatar =
    isGroup && !mine ? (
      firstInRun ? (
        <Avatar name={senderName} seed={message.senderId} className="mr-2 size-7 text-[11px]" />
      ) : (
        <span className="mr-2 w-7 shrink-0" />
      )
    ) : undefined;

  return (
    <BubbleRow seq={message.seq} mine={mine} firstInRun={firstInRun} avatar={avatar}>
      <div
        className={cn(
          BUBBLE,
          mine ? "bg-bubble-out" : "bg-bubble-in",
          firstInRun && (mine ? "rounded-tr-none" : "rounded-tl-none"),
        )}
      >
        {firstInRun && <BubbleTail mine={mine} />}
        <BubbleActions
          mine={mine}
          text={message.body ?? ""}
          canDelete={canDelete}
          onReply={onReply}
          onDelete={onDelete}
        />
        {showSender && (
          <div className="mb-0.5 truncate text-[13px] font-medium" style={{ color: senderColor(message.senderId) }}>
            {senderName}
          </div>
        )}
        {quote && <div className="mb-1">{quote}</div>}
        <div className="whitespace-pre-wrap break-words">
          {text}
          {/* Reserves room so the last line never runs under the time. */}
          <span aria-hidden className={cn("inline-block", mine ? "w-[72px]" : "w-[52px]", message.editedAt && "!w-[110px]")} />
        </div>
        <span className="absolute bottom-1 right-2 flex items-center gap-1 text-[11px] leading-none text-muted">
          {message.editedAt && <span>Edited</span>}
          {formatClock(message.sentAt)}
          {mine && <TickMark tick={tick} />}
        </span>
      </div>
    </BubbleRow>
  );
}

function BubbleActions({
  mine,
  text,
  canDelete,
  onReply,
  onDelete,
}: {
  mine: boolean;
  text: string;
  canDelete: boolean;
  onReply: () => void;
  onDelete: () => void;
}) {
  const [open, setOpen] = useState(false);
  const [coords, setCoords] = useState<{ top: number; left: number } | null>(null);
  const root = useRef<HTMLDivElement>(null);
  const panel = useRef<HTMLUListElement>(null);
  useDismiss(open, root, () => setOpen(false));

  useEffect(() => {
    if (!open) {
      setCoords(null);
      return;
    }
    const place = () => {
      const triggerEl = root.current;
      const menuEl = panel.current;
      if (!triggerEl || !menuEl) {
        return;
      }
      const rect = triggerEl.getBoundingClientRect();
      const menuW = menuEl.offsetWidth;
      const menuH = menuEl.offsetHeight;
      const pad = 8;
      // Prefer below the chevron; flip above when near the composer / viewport bottom.
      let top = rect.bottom + 4;
      if (top + menuH > window.innerHeight - pad) {
        top = Math.max(pad, rect.top - menuH - 4);
      }
      let left = mine ? rect.right - menuW : rect.left;
      left = Math.min(Math.max(pad, left), window.innerWidth - menuW - pad);
      setCoords({ top, left });
    };
    place();
    const id = requestAnimationFrame(place);
    window.addEventListener("resize", place);
    window.addEventListener("scroll", place, true);
    return () => {
      cancelAnimationFrame(id);
      window.removeEventListener("resize", place);
      window.removeEventListener("scroll", place, true);
    };
  }, [open, mine, canDelete]);

  // Width hugs longest label; each row is inset + rounded (WA hover chip, not edge-to-edge).
  const row =
    "flex h-[36px] w-full cursor-pointer items-center gap-3 whitespace-nowrap rounded-lg px-3 text-left text-[14.5px] leading-5 text-[#111b21] hover:bg-[#f5f6f6] dark:text-fg dark:hover:bg-hover";
  const icon = "size-[17px] shrink-0 text-[#54656f] dark:text-muted";
  const item = "list-none px-1.5";
  const divider = <li role="separator" className="mx-3 my-1.5 h-px list-none bg-[#e9edef] dark:bg-line" />;

  return (
    <div ref={root} className="absolute right-1 top-1 z-10">
      <button
        type="button"
        aria-label="Message options"
        onClick={() => setOpen((v) => !v)}
        className={cn(
          "rounded-full p-0.5 text-muted opacity-0 transition-opacity group-hover:opacity-100 focus:opacity-100",
          mine ? "bg-bubble-out" : "bg-bubble-in",
          open && "opacity-100",
        )}
      >
        <ChevronDown className="size-4" />
      </button>
      {open && (
        <ul
          ref={panel}
          role="menu"
          style={
            coords
              ? { position: "fixed", top: coords.top, left: coords.left, visibility: "visible" }
              : { position: "fixed", top: 0, left: 0, visibility: "hidden" }
          }
          className="z-[60] w-max overflow-hidden rounded-[8px] bg-white py-1.5 shadow-[0_2px_5px_0_rgb(11_20_26/0.26),0_2px_10px_0_rgb(11_20_26/0.16)] dark:bg-panel"
        >
          <li role="none" className={item}>
            <button
              type="button"
              role="menuitem"
              onClick={() => {
                setOpen(false);
                onReply();
              }}
              className={row}
            >
              <Reply className={icon} strokeWidth={1.75} /> Reply
            </button>
          </li>
          <li role="none" className={item}>
            <button
              type="button"
              role="menuitem"
              onClick={() => {
                setOpen(false);
                void navigator.clipboard?.writeText(text);
              }}
              className={row}
            >
              <Copy className={icon} strokeWidth={1.75} /> Copy
            </button>
          </li>
          <li role="none" className={item}>
            <button type="button" role="menuitem" onClick={() => setOpen(false)} className={row}>
              <Forward className={icon} strokeWidth={1.75} /> Forward
            </button>
          </li>
          <li role="none" className={item}>
            <button type="button" role="menuitem" onClick={() => setOpen(false)} className={row}>
              <Pin className={icon} strokeWidth={1.75} /> Pin
            </button>
          </li>
          <li role="none" className={item}>
            <button type="button" role="menuitem" onClick={() => setOpen(false)} className={row}>
              <Star className={icon} strokeWidth={1.75} /> Star
            </button>
          </li>
          {divider}
          <li role="none" className={item}>
            <button type="button" role="menuitem" onClick={() => setOpen(false)} className={row}>
              <Flag className={icon} strokeWidth={1.75} /> Report
            </button>
          </li>
          {canDelete && (
            <>
              {divider}
              <li role="none" className={item}>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => {
                    setOpen(false);
                    onDelete();
                  }}
                  className={cn(row, "text-[#ea0038] hover:bg-[#f5f6f6] dark:text-[#ea0038]")}
                >
                  <Trash2 className="size-[17px] shrink-0" strokeWidth={1.75} /> Delete
                </button>
              </li>
            </>
          )}
        </ul>
      )}
    </div>
  );
}

function PendingBubble({
  pending,
  firstInRun,
  quote,
  onRetry,
}: {
  pending: PendingMessage;
  firstInRun: boolean;
  quote: ReactNode;
  onRetry: () => void;
}) {
  const failed = pending.status === "failed";
  return (
    <BubbleRow mine firstInRun={firstInRun}>
      <div className={cn(BUBBLE, "bg-bubble-out", firstInRun && "rounded-tr-none", failed && "ring-1 ring-red-400")}>
        {firstInRun && <BubbleTail mine />}
        {quote && <div className="mb-1">{quote}</div>}
        <div className="whitespace-pre-wrap break-words">
          {pending.body}
          <span aria-hidden className="inline-block w-[72px]" />
        </div>
        <span className="absolute bottom-1 right-2 flex items-center gap-1 text-[11px] leading-none text-muted">
          {formatClock(pending.createdAt)}
          <TickMark tick="pending" />
        </span>
        {failed && (
          <div className="mt-1 flex items-center justify-end gap-2 border-t border-red-300/50 pt-1 text-xs">
            <span className="text-red-600 dark:text-red-400">{pending.error ?? "Not sent"}</span>
            {pending.retryable !== false && (
              <button
                type="button"
                onClick={onRetry}
                className="inline-flex items-center gap-1 font-medium text-primary hover:underline"
              >
                <RotateCw className="size-3" /> Retry
              </button>
            )}
          </div>
        )}
      </div>
    </BubbleRow>
  );
}

function Composer({
  inputRef,
  reply,
  onCancelReply,
  onSend,
}: {
  inputRef: RefObject<HTMLTextAreaElement | null>;
  reply: ReactNode;
  onCancelReply?: () => void;
  onSend: (body: string) => void;
}) {
  const [body, setBody] = useState("");
  const [emojiOpen, setEmojiOpen] = useState(false);
  const emojiRoot = useRef<HTMLDivElement>(null);
  useDismiss(emojiOpen, emojiRoot, () => setEmojiOpen(false));
  const tooLong = encoder.encode(body).length > MAX_BODY_BYTES;
  const canSend = body.trim().length > 0 && !tooLong;
  const replying = Boolean(reply);

  useLayoutEffect(() => {
    const el = inputRef.current;
    if (el) {
      el.style.height = "auto";
      el.style.height = `${Math.min(el.scrollHeight, 160)}px`;
    }
  }, [body, inputRef]);

  function submit() {
    const trimmed = body.trim();
    if (!trimmed || tooLong) {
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
      {/* WA: one white card. Reply inset clears the corner radius so the quote can’t square-notch the curve. */}
      <div
        className={cn(
          "flex min-w-0 flex-col overflow-hidden bg-white shadow-[0_1px_3px_rgb(11_20_26/0.08)] dark:bg-panel",
          replying ? "rounded-[16px]" : "rounded-full",
          tooLong && "ring-1 ring-red-400",
        )}
      >
        {replying && (
          <div className="flex items-center gap-1 px-3 pb-1 pt-3">
            <div className="min-w-0 flex-1 overflow-hidden rounded-md">{reply}</div>
            <button
              type="button"
              aria-label="Cancel reply"
              title="Cancel reply"
              onClick={onCancelReply}
              className="inline-flex size-9 shrink-0 items-center justify-center rounded-full text-[#54656f] hover:bg-[#f0f2f5] dark:text-muted dark:hover:bg-hover"
            >
              <X className="size-5" strokeWidth={1.75} />
            </button>
          </div>
        )}
        <div className={cn("flex min-h-[52px] items-end gap-0.5 px-2 py-1", replying && "pt-0")}>
          <button
            type="button"
            aria-label="Attach"
            title="Attach (not in this POC)"
            className="mb-px inline-flex size-10 shrink-0 items-center justify-center rounded-full text-[#54656f] hover:bg-[#f0f2f5] dark:text-muted dark:hover:bg-hover"
          >
            <Paperclip className="size-[24px]" strokeWidth={1.6} />
          </button>
          <div ref={emojiRoot} className="relative shrink-0">
            <button
              type="button"
              aria-label="Emojis, GIFs, Stickers"
              onClick={() => setEmojiOpen((v) => !v)}
              className={cn(
                "mb-px inline-flex size-10 items-center justify-center rounded-full text-[#54656f] hover:bg-[#f0f2f5] dark:text-muted dark:hover:bg-hover",
                emojiOpen && "text-primary",
              )}
            >
              <Smile className="size-[24px]" strokeWidth={1.5} />
            </button>
            {emojiOpen && (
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
            placeholder="Type a message"
            aria-label="Message"
            className="wa-scroll max-h-40 min-h-[42px] flex-1 resize-none bg-transparent py-[11px] pl-1 pr-2 text-[15px] leading-[20px] text-[#111b21] placeholder:text-[#667781] focus:outline-none dark:text-fg dark:placeholder:text-muted"
          />
          {canSend ? (
            <button
              type="submit"
              aria-label="Send"
              title={tooLong ? "Message is too long" : "Send"}
              className="mb-px inline-flex size-10 shrink-0 items-center justify-center rounded-full bg-primary text-primary-fg"
            >
              <SendHorizontal className="size-[18px]" />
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

const ROLE_ORDER: Record<string, number> = { OWNER: 0, ADMIN: 1 };

function InfoPanel({
  conversation,
  title,
  members,
  users,
  myId,
  onClose,
}: {
  conversation: Conversation;
  title: string;
  members: Member[];
  users: Record<string, UserView>;
  myId: string;
  onClose: () => void;
}) {
  const isGroup = conversation.type !== "DIRECT";
  const peer = conversation.peerUserId ? users[conversation.peerUserId] : undefined;
  const sorted = [...members].sort((a, b) => {
    if (a.userId === myId || b.userId === myId) {
      return a.userId === myId ? -1 : 1;
    }
    const byRole = (ROLE_ORDER[a.role] ?? 2) - (ROLE_ORDER[b.role] ?? 2);
    return byRole || displayName(users, a.userId).localeCompare(displayName(users, b.userId));
  });

  return (
    <aside className="absolute inset-0 z-20 flex flex-col bg-panel lg:static lg:w-[380px] lg:shrink-0 lg:border-l lg:border-line">
      <header className="flex h-[60px] shrink-0 items-center gap-4 bg-header px-3">
        <IconButton label="Close" onClick={onClose}>
          <X className="size-5" />
        </IconButton>
        <h2 className="text-base font-medium">{isGroup ? "Group info" : "Contact info"}</h2>
      </header>
      <div className="wa-scroll min-h-0 flex-1 overflow-y-auto">
        <div className="flex flex-col items-center gap-1 border-b-8 border-app px-6 pb-6 pt-4 text-center">
          <Avatar name={title} seed={conversation.id} group={isGroup} className="mb-3 size-36 text-5xl" />
          <h3 className="text-2xl">{title}</h3>
          <p className="text-sm text-muted">
            {isGroup ? (
              <>
                Group · <span className="text-primary">{members.length} members</span>
              </>
            ) : peer?.username ? (
              `@${peer.username}`
            ) : null}
          </p>
        </div>
        {isGroup ? (
          <section className="py-3">
            <h4 className="px-6 pb-2 text-sm text-muted">{members.length} members</h4>
            <ul>
              {sorted.map((member) => {
                const user = users[member.userId];
                const me = member.userId === myId;
                return (
                  <li key={member.userId} className="flex items-center gap-3 px-6 py-2.5 hover:bg-hover">
                    <Avatar name={displayName(users, member.userId)} seed={member.userId} className="size-10 text-sm" />
                    <div className="min-w-0 flex-1">
                      <div className="truncate">{me ? "You" : displayName(users, member.userId)}</div>
                      {user?.username && <div className="truncate text-xs text-muted">@{user.username}</div>}
                    </div>
                    {(member.role === "OWNER" || member.role === "ADMIN") && (
                      <span className="shrink-0 rounded-md bg-chip px-2 py-0.5 text-[11px] font-medium text-chip-fg">
                        Group admin
                      </span>
                    )}
                  </li>
                );
              })}
            </ul>
          </section>
        ) : (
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
        )}
      </div>
    </aside>
  );
}
