"use client";

import { useQuery } from "@tanstack/react-query";
import { ArrowLeft, EllipsisVertical, LogOut, Moon, Search, Settings, SquarePen, Sun, Users } from "lucide-react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { NewConversation } from "@/components/new-conversation";
import { PersonRow } from "@/components/people-search";
import { TickMark, tickFor } from "@/components/ticks";
import { Avatar, IconButton, Menu, Spinner, cn } from "@/components/ui";
import type { Conversation, Message, UserView } from "@/lib/api/types";
import { chatApi } from "@/lib/api/chat";
import { useSession } from "@/lib/auth/session";
import { conversationTitle, formatTime, lastMessageOf, messageText, systemUserIds } from "@/lib/chat/format";
import { usePeopleSearch, useStartDirectChat } from "@/lib/chat/people";
import { CONVERSATIONS_QUERY_KEY } from "@/lib/chat/realtime";
import { useChatStore, type MemberCursors } from "@/lib/store/chat";
import { displayName, useUsers } from "@/lib/store/users";
import { useTheme } from "@/lib/theme";

type Filter = "all" | "unread" | "groups";

const SOCKET_LABEL = { open: null, connecting: "Connecting…", closed: "Offline — messages will send when you reconnect" } as const;

export function ConversationList() {
  const { user, logout } = useSession();
  const router = useRouter();
  const { theme, toggle: toggleTheme } = useTheme();
  const params = useParams<{ conversationId?: string }>();
  const socketState = useChatStore((s) => s.socketState);
  const latest = useChatStore((s) => s.latest);
  const cursors = useChatStore((s) => s.cursors);
  const [creating, setCreating] = useState<"direct" | "group" | null>(null);
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState<Filter>("all");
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

  const unreadCount = conversations.filter((c) => c.unreadCount > 0).length;
  const query = search.trim().toLowerCase();
  const visible = conversations.filter((c) => {
    if (filter === "unread" && c.unreadCount === 0 && c.id !== params.conversationId) {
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
  const { start, pendingId, error: startError } = useStartDirectChat();
  const listedPeers = new Set(visible.filter((c) => c.type === "DIRECT").map((c) => c.peerUserId));
  const people = peopleSearch.people.filter((p) => !listedPeers.has(p.id));

  if (creating) {
    return (
      <aside className="flex h-full w-full flex-col bg-panel">
        <header className="flex items-center gap-4 px-4 pb-3 pt-4">
          <IconButton label="Back" onClick={() => setCreating(null)}>
            <ArrowLeft className="size-5" />
          </IconButton>
          <h1 className="text-lg font-medium">{creating === "direct" ? "New chat" : "New group"}</h1>
        </header>
        {creating === "direct" && (
          <button
            type="button"
            onClick={() => setCreating("group")}
            className="mx-2 flex items-center gap-4 rounded-lg px-3 py-3 text-left hover:bg-hover"
          >
            <span className="inline-flex size-12 items-center justify-center rounded-full bg-primary text-primary-fg">
              <Users className="size-6" />
            </span>
            <span className="text-base">New group</span>
          </button>
        )}
        <NewConversation mode={creating} onDone={() => setCreating(null)} />
      </aside>
    );
  }

  return (
    <aside className="flex h-full w-full flex-col bg-panel">
      <header className="flex items-center justify-between px-4 pb-2 pt-4">
        <h1 className="text-[22px] font-bold text-primary">Messaging</h1>
        <div className="flex items-center gap-1">
          <IconButton label="New chat" onClick={() => setCreating("direct")} className="text-fg/80">
            <SquarePen className="size-5" />
          </IconButton>
          <Menu
            label="Menu"
            trigger={<EllipsisVertical className="size-5 text-fg/80" />}
            items={[
              { label: "New group", icon: <Users />, onSelect: () => setCreating("group") },
              {
                label: theme === "dark" ? "Light theme" : "Dark theme",
                icon: theme === "dark" ? <Sun /> : <Moon />,
                onSelect: toggleTheme,
              },
              { label: "Settings", icon: <Settings />, onSelect: () => router.push("/settings") },
              { label: "Log out", icon: <LogOut />, danger: true, onSelect: () => void logout() },
            ]}
          />
        </div>
      </header>

      {SOCKET_LABEL[socketState] && (
        <div className="mx-3 mb-2 flex items-center gap-2 rounded-lg bg-[#fff6d6] px-3 py-2 text-xs text-[#6b5300] dark:bg-[#3b3415] dark:text-[#f5dd8b]">
          {socketState === "connecting" && <Spinner className="size-3" />}
          {SOCKET_LABEL[socketState]}
        </div>
      )}

      <div className="px-3 pb-2">
        <label className="flex items-center gap-3 rounded-full bg-surface px-4 py-2 text-muted focus-within:ring-2 focus-within:ring-primary/40">
          <Search className="size-4 shrink-0" />
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search chats and people"
            aria-label="Search chats and people"
            className="w-full bg-transparent text-sm text-fg placeholder:text-muted focus:outline-none"
          />
        </label>
      </div>

      <div className="flex gap-2 px-3 pb-2">
        {(
          [
            ["all", "All"],
            ["unread", unreadCount ? `Unread ${unreadCount}` : "Unread"],
            ["groups", "Groups"],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            onClick={() => setFilter(value)}
            className={cn(
              "rounded-full px-3 py-1 text-sm transition-colors",
              filter === value ? "bg-chip font-medium text-chip-fg" : "text-muted ring-1 ring-line hover:bg-hover",
            )}
          >
            {label}
          </button>
        ))}
      </div>

      <nav className="wa-scroll min-h-0 flex-1 overflow-y-auto px-2 pb-2">
        {isLoading && (
          <div className="flex justify-center p-6 text-muted">
            <Spinner />
          </div>
        )}
        {error && <p className="p-4 text-sm text-red-600">Could not load chats.</p>}
        {!isLoading && !error && visible.length === 0 && people.length === 0 && !peopleSearch.searching && (
          <p className="px-4 py-10 text-center text-sm text-muted">
            {conversations.length === 0 && !query
              ? "No chats yet. Search for people above, or start one with the pencil icon."
              : peopleSearch.active
                ? "No chats or people match."
                : "No chats match."}
          </p>
        )}
        <ul>
          {visible.map((conversation) => (
            <ConversationRow
              key={conversation.id}
              conversation={conversation}
              active={params.conversationId === conversation.id}
              users={users}
              myId={user?.id ?? ""}
              preview={latest[conversation.id]}
              cursors={cursors[conversation.id]}
            />
          ))}
        </ul>
        {peopleSearch.active && (people.length > 0 || peopleSearch.searching || peopleSearch.error || startError) && (
          <section aria-label="People" className="mt-2">
            <h2 className="flex items-center gap-2 px-3 py-2 text-xs font-medium uppercase tracking-wide text-muted">
              People {peopleSearch.searching && <Spinner className="size-3" />}
            </h2>
            {(peopleSearch.error || startError) && (
              <p className="px-3 pb-2 text-sm text-red-600">{peopleSearch.error ?? startError}</p>
            )}
            <ul>
              {people.map((person) => (
                <PersonRow
                  key={person.id}
                  user={person}
                  pending={pendingId === person.id}
                  disabled={pendingId !== null}
                  onPick={async (u) => {
                    if (await start(u)) {
                      setSearch("");
                    }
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
}: {
  conversation: Conversation;
  active: boolean;
  users: Record<string, UserView>;
  myId: string;
  preview: Message | undefined;
  cursors: Record<string, MemberCursors> | undefined;
}) {
  const title = conversationTitle(conversation, users);
  const isGroup = conversation.type !== "DIRECT";
  const unread = active ? 0 : conversation.unreadCount;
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
      <Link
        href={`/chats/${conversation.id}`}
        className={cn("flex items-center gap-3 rounded-lg px-3 py-2.5 transition-colors hover:bg-hover", active && "bg-active hover:bg-active")}
      >
        <Avatar name={title} seed={conversation.id} group={isGroup} />
        <div className="min-w-0 flex-1">
          <div className="flex items-baseline justify-between gap-2">
            <span className="truncate text-base text-fg">{title}</span>
            <span className={cn("shrink-0 text-xs", unread > 0 ? "font-medium text-primary" : "text-muted")}>
              {formatTime(conversation.lastMessageAt ?? conversation.createdAt)}
            </span>
          </div>
          <div className="mt-0.5 flex items-center justify-between gap-2">
            <span className="flex min-w-0 items-center gap-1 text-sm text-muted">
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
              <span className="flex min-w-5 shrink-0 items-center justify-center rounded-full bg-primary px-1.5 py-0.5 text-[11px] font-semibold text-primary-fg">
                {unread}
              </span>
            )}
          </div>
        </div>
      </Link>
    </li>
  );
}
