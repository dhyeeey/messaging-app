"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, EllipsisVertical, LogOut, MessageSquarePlus, Moon, Plus, Search, Settings, Sun, Users } from "lucide-react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { NewConversation } from "@/components/new-conversation";
import { PersonRow } from "@/components/people-search";
import { TickMark, tickFor } from "@/components/ticks";
import { Avatar, IconButton, Menu, Spinner, cn } from "@/components/ui";
import type { Conversation, Message, UserView } from "@/lib/api/types";
import { chatApi } from "@/lib/api/chat";
import { useSession } from "@/lib/auth/session";
import { conversationTitle, formatTime, lastMessageOf, messageText, systemUserIds } from "@/lib/chat/format";
import { usePeopleSearch, useOpenDirectChat } from "@/lib/chat/people";
import { CONVERSATIONS_QUERY_KEY, conversationQueryKey, unreadOf } from "@/lib/chat/conversations-cache";
import { NEW_CHAT_EVENT, takeRememberedNewChat } from "@/lib/chat/new-chat";
import { useChatStore, type MemberCursors } from "@/lib/store/chat";
import { displayName, useUsers } from "@/lib/store/users";
import { useTheme } from "@/lib/theme";

type Filter = "all" | "unread" | "groups";

const SOCKET_LABEL = { open: null, connecting: "Connecting…", closed: "Offline — messages will send when you reconnect" } as const;

export function ConversationList() {
  const { user, logout } = useSession();
  const router = useRouter();
  const queryClient = useQueryClient();
  const { theme, toggle: toggleTheme } = useTheme();
  const params = useParams<{ conversationId?: string }>();
  const socketState = useChatStore((s) => s.socketState);
  const latest = useChatStore((s) => s.latest);
  const cursors = useChatStore((s) => s.cursors);
  const localReadSeq = useChatStore((s) => s.localReadSeq);
  const [creating, setCreating] = useState<"direct" | "group" | null>(null);
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState<Filter>("all");

  useEffect(() => {
    const open = () => setCreating("direct");
    if (takeRememberedNewChat()) {
      open();
    }
    window.addEventListener(NEW_CHAT_EVENT, open);
    return () => window.removeEventListener(NEW_CHAT_EVENT, open);
  }, []);
  const { data, isLoading, error } = useQuery({
    queryKey: CONVERSATIONS_QUERY_KEY,
    queryFn: () => chatApi.conversations(),
  });
  const conversations = useMemo(() => data?.conversations ?? [], [data]);
  const users = useUsers(
    conversations.flatMap((c) => {
      const preview = lastMessageOf(c, latest[c.id]);
      return [
        ...(c.peerUserId ? [c.peerUserId] : []),
        ...(c.lastSenderId ? [c.lastSenderId] : []),
        ...(preview?.type === "SYSTEM" ? systemUserIds(preview) : []),
      ];
    }),
  );

  const unreadChats = conversations.filter((c) => unreadOf(c, localReadSeq) > 0).length;
  const query = search.trim().toLowerCase();
  const visible = conversations.filter((c) => {
    if (filter === "unread" && unreadOf(c, localReadSeq) === 0 && c.id !== params.conversationId) {
      return false;
    }
    if (filter === "groups" && c.type === "DIRECT") {
      return false;
    }
    if (!query) {
      return true;
    }
    const peer = c.peerUserId ? users[c.peerUserId] : undefined;
    return [conversationTitle(c, users), peer?.username ?? ""].some((text) => text.toLowerCase().includes(query));
  });
  // People on the platform matching the search, minus those whose direct chat is already listed above.
  const peopleSearch = usePeopleSearch(filter === "all" ? search : "");
  const { open } = useOpenDirectChat();
  const listedPeers = new Set(visible.filter((c) => c.type === "DIRECT").map((c) => c.peerUserId));
  const people = peopleSearch.people.filter((p) => !listedPeers.has(p.id));

  if (creating) {
    return (
      <aside className="flex h-full w-full flex-col border-r border-line bg-panel">
        {/* WhatsApp Web new-chat panel: teal header, white title/back. */}
        <header className="flex h-[108px] flex-col justify-end bg-primary-strong px-4 pb-4 pt-6">
          <div className="flex items-center gap-6">
            <button
              type="button"
              aria-label="Back"
              title="Back"
              onClick={() => setCreating(null)}
              className="inline-flex size-10 items-center justify-center rounded-full text-white hover:bg-white/10"
            >
              <ArrowLeft className="size-6" strokeWidth={1.75} />
            </button>
            <h1 className="text-[19px] font-medium text-white">
              {creating === "direct" ? "New chat" : "New group"}
            </h1>
          </div>
        </header>
        <NewConversation
          mode={creating}
          onDone={() => setCreating(null)}
          onNewGroup={creating === "direct" ? () => setCreating("group") : undefined}
        />
      </aside>
    );
  }

  return (
    <aside className="flex h-full w-full flex-col border-r border-line bg-panel">
      <header className="flex h-[60px] items-center justify-between bg-panel px-4">
        <h1 className="text-[22px] font-bold tracking-tight text-fg">Chats</h1>
        <div className="flex items-center gap-1">
          <Menu
            label="Menu"
            trigger={<EllipsisVertical className="size-5" strokeWidth={1.75} />}
            items={[
              { label: "New group", icon: <Users />, onSelect: () => setCreating("group") },
              { label: "New chat", icon: <MessageSquarePlus />, onSelect: () => setCreating("direct") },
              {
                label: theme === "dark" ? "Light theme" : "Dark theme",
                icon: theme === "dark" ? <Sun /> : <Moon />,
                onSelect: toggleTheme,
              },
              { label: "Settings", icon: <Settings />, onSelect: () => router.push("/settings") },
              { label: "Log out", icon: <LogOut />, danger: true, onSelect: () => void logout() },
            ]}
          />
          <button
            type="button"
            onClick={() => setCreating("direct")}
            aria-label="New chat"
            title="New chat"
            className="inline-flex size-10 shrink-0 items-center justify-center rounded-full bg-primary text-primary-fg transition-colors hover:bg-primary-strong focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary"
          >
            <Plus className="size-5" strokeWidth={2.25} />
          </button>
        </div>
      </header>

      {SOCKET_LABEL[socketState] && (
        <div className="mx-3 mt-2 flex items-center gap-2 rounded-lg bg-[#fff6d6] px-3 py-2 text-xs text-[#54656f] dark:bg-[#182229] dark:text-[#f5dd8b]">
          {socketState === "connecting" && <Spinner className="size-3" />}
          {SOCKET_LABEL[socketState]}
        </div>
      )}

      {/* WA: pill search, green ring on focus; list rows inset with rounded corners. */}
      <div className="px-3 pb-0 pt-1.5">
        <label className="group flex h-10 items-center gap-3 rounded-full bg-[#f0f2f5] px-4 text-[#54656f] ring-1 ring-transparent transition-[background-color,box-shadow,color] focus-within:bg-white focus-within:text-primary focus-within:ring-[#00a884] dark:bg-search dark:text-muted dark:focus-within:bg-panel dark:focus-within:ring-primary">
          <Search className="size-[18px] shrink-0" strokeWidth={1.75} />
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search or start a new chat"
            aria-label="Search chats and people"
            className="w-full bg-transparent text-[14px] text-fg placeholder:text-[#54656f] focus:outline-none dark:placeholder:text-muted"
          />
        </label>
      </div>

      <div className="flex gap-1.5 overflow-x-auto px-3 pb-2 pt-2" role="tablist" aria-label="chat-list-filters">
        {(
          [
            ["all", "All"],
            ["unread", unreadChats ? `Unread ${unreadChats}` : "Unread"],
            ["groups", "Groups"],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            role="tab"
            aria-selected={filter === value}
            onClick={() => setFilter(value)}
            className={cn(
              "shrink-0 rounded-full px-3 py-[6px] text-[14px] leading-none transition-colors",
              filter === value
                ? "bg-chip font-medium text-chip-fg"
                : "bg-transparent text-[#54656f] ring-1 ring-[#e9edef] hover:bg-hover dark:text-muted dark:ring-line",
            )}
          >
            {label}
          </button>
        ))}
      </div>

      <nav className="wa-scroll min-h-0 flex-1 overflow-y-auto">
        {isLoading && (
          <div className="flex justify-center p-6 text-muted">
            <Spinner />
          </div>
        )}
        {error && <p className="p-4 text-sm text-red-600">Could not load chats.</p>}
        {!isLoading && !error && visible.length === 0 && people.length === 0 && !peopleSearch.searching && (
          <p className="px-6 py-10 text-center text-sm text-muted">
            {conversations.length === 0 && !query
              ? "No chats yet. Tap the new-chat icon to find people or start a group."
              : peopleSearch.active
                ? "No chats or people match."
                : "No chats match."}
          </p>
        )}
        <ul className="space-y-0.5 px-3.5 pb-3">
          {visible.map((conversation) => (
            <ConversationRow
              key={conversation.id}
              conversation={conversation}
              active={params.conversationId === conversation.id}
              users={users}
              myId={user?.id ?? ""}
              preview={latest[conversation.id]}
              cursors={cursors[conversation.id]}
              unread={unreadOf(conversation, localReadSeq)}
              onPrefetch={() => {
                void queryClient.prefetchQuery({
                  queryKey: conversationQueryKey(conversation.id),
                  queryFn: () => chatApi.conversation(conversation.id),
                });
              }}
            />
          ))}
        </ul>
        {peopleSearch.active && (people.length > 0 || peopleSearch.searching || peopleSearch.error) && (
          <section aria-label="People" className="mt-1 border-t border-line">
            <h2 className="flex items-center gap-2 px-4 py-2 text-[13px] font-medium text-muted">
              People {peopleSearch.searching && <Spinner className="size-3" />}
            </h2>
            {peopleSearch.error && <p className="px-4 pb-2 text-sm text-red-600">{peopleSearch.error}</p>}
            <ul className="space-y-0.5 px-3.5 pb-3">
              {people.map((person) => (
                <PersonRow
                  key={person.id}
                  user={person}
                  inset
                  onPick={(u) => {
                    open(u);
                    setSearch("");
                  }}
                />
              ))}
            </ul>
          </section>
        )}
      </nav>
    </aside>
  );
}

function ConversationRow({
  conversation,
  active,
  users,
  myId,
  preview,
  cursors,
  unread,
  onPrefetch,
}: {
  conversation: Conversation;
  active: boolean;
  users: Record<string, UserView>;
  myId: string;
  preview: Message | undefined;
  cursors: Record<string, MemberCursors> | undefined;
  unread: number;
  onPrefetch: () => void;
}) {
  const title = conversationTitle(conversation, users);
  const isGroup = conversation.type !== "DIRECT";
  const current = lastMessageOf(conversation, preview);
  const mine = current?.senderId === myId && current.type !== "SYSTEM";
  const peerCursors = conversation.peerUserId ? cursors?.[conversation.peerUserId] : undefined;

  let previewText: string;
  if (current) {
    const prefix =
      isGroup && current.type !== "SYSTEM" && !mine ? `${displayName(users, current.senderId)}: ` : "";
    previewText = prefix + messageText(current, users);
  } else {
    previewText = isGroup ? "Group" : "Start the conversation";
  }

  return (
    <li>
      {/* WA: inset rounded row with side gap — not full-bleed rectangle. */}
      <Link
        href={`/chats/${conversation.id}`}
        onMouseEnter={onPrefetch}
        onFocus={onPrefetch}
        className={cn(
          "flex h-[68px] w-full items-center gap-3 rounded-xl px-3 transition-colors",
          active
            ? "bg-[#f0f2f5] hover:bg-[#f0f2f5] dark:bg-active dark:hover:bg-active"
            : "hover:bg-[#f5f6f6] dark:hover:bg-hover",
        )}
      >
        <Avatar name={title} seed={conversation.id} group={isGroup} className="size-[49px] text-[17px]" />
        <div className="min-w-0 flex-1 py-2.5 pr-1">
          <div className="flex items-baseline justify-between gap-2">
            <span className="truncate text-[17px] font-normal leading-[21px] text-fg">{title}</span>
            <span className={cn("shrink-0 text-[12px] leading-none", unread > 0 ? "font-medium text-primary" : "text-muted")}>
              {formatTime(conversation.lastMessageAt ?? conversation.createdAt)}
            </span>
          </div>
          <div className="mt-[2px] flex items-center justify-between gap-2">
            <span className="flex min-w-0 items-center gap-1 text-[14px] leading-[20px] text-muted">
              {mine && current && (
                <TickMark
                  tick={
                    isGroup || !peerCursors
                      ? "sent"
                      : tickFor(current.seq, peerCursors.deliveredSeq, peerCursors.readSeq)
                  }
                />
              )}
              <span className="truncate">{previewText}</span>
            </span>
            {unread > 0 && (
              <span
                aria-label={`${unread} unread`}
                className="flex h-[20px] min-w-[20px] shrink-0 items-center justify-center rounded-full bg-primary px-1.5 text-[12px] font-medium leading-none text-primary-fg"
              >
                {unread}
              </span>
            )}
          </div>
        </div>
      </Link>
    </li>
  );
}
