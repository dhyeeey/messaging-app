"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Search, Users, X } from "lucide-react";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { PeopleStatus, PersonRow } from "@/components/people-search";
import { Alert, Avatar, Button, Field, Input, Spinner } from "@/components/ui";
import { chatApi } from "@/lib/api/chat";
import { errorMessage } from "@/lib/api/client";
import type { UserView } from "@/lib/api/types";
import { upsertConversation } from "@/lib/chat/conversations-cache";
import { usePeopleSearch, useOpenDirectChat } from "@/lib/chat/people";

function SearchBox({ value, onChange, autoFocus }: { value: string; onChange: (value: string) => void; autoFocus?: boolean }) {
  return (
    <div className="bg-panel px-3 pb-2 pt-3">
      <label className="flex h-10 items-center gap-3 rounded-full bg-[#f0f2f5] px-4 text-[#54656f] ring-1 ring-transparent transition-[background-color,box-shadow,color] focus-within:bg-white focus-within:text-primary focus-within:ring-[#00a884] dark:bg-search dark:text-muted dark:focus-within:bg-panel dark:focus-within:ring-primary">
        <Search className="size-[18px] shrink-0" strokeWidth={1.75} />
        <input
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder="Search name or username"
          aria-label="Search people"
          autoFocus={autoFocus}
          className="w-full bg-transparent text-[14.5px] text-fg placeholder:text-[#54656f] focus:outline-none dark:placeholder:text-muted"
        />
      </label>
    </div>
  );
}

/** Start a direct chat (pick one person) or a group (title + picked members), both from people search (D56). */
export function NewConversation({
  mode,
  onDone,
  onNewGroup,
}: {
  mode: "direct" | "group";
  onDone: () => void;
  onNewGroup?: () => void;
}) {
  return mode === "direct" ? <NewDirect onDone={onDone} onNewGroup={onNewGroup} /> : <NewGroup onDone={onDone} />;
}

function NewDirect({ onDone, onNewGroup }: { onDone: () => void; onNewGroup?: () => void }) {
  const [text, setText] = useState("");
  const search = usePeopleSearch(text);
  const { open } = useOpenDirectChat();

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <SearchBox value={text} onChange={setText} autoFocus />
      <div className="wa-scroll min-h-0 flex-1 overflow-y-auto">
        {onNewGroup && (
          <button
            type="button"
            onClick={onNewGroup}
            className="flex h-[72px] w-full items-center gap-3.5 px-3 text-left hover:bg-hover"
          >
            <span className="inline-flex size-[49px] shrink-0 items-center justify-center rounded-full bg-primary text-primary-fg">
              <Users className="size-6" strokeWidth={1.75} />
            </span>
            <span className="min-w-0 flex-1 self-stretch border-b border-line py-[13px]">
              <span className="block text-[17px] text-fg">New group</span>
            </span>
          </button>
        )}
        <PeopleStatus text={text} search={search} idle={onNewGroup ? null : undefined} />
        <ul>
          {search.people.map((user) => (
            <PersonRow
              key={user.id}
              user={user}
              onPick={(u) => {
                open(u);
                onDone();
              }}
            />
          ))}
        </ul>
      </div>
    </div>
  );
}

function NewGroup({ onDone }: { onDone: () => void }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [title, setTitle] = useState("");
  const [text, setText] = useState("");
  const [members, setMembers] = useState<UserView[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const search = usePeopleSearch(text);
  const selected = new Set(members.map((m) => m.id));

  function toggle(user: UserView) {
    setMembers((current) =>
      current.some((m) => m.id === user.id) ? current.filter((m) => m.id !== user.id) : [...current, user],
    );
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (members.length === 0) {
      setError("Add at least one member");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const created = await chatApi.createGroup(title.trim(), members.map((m) => m.id));
      upsertConversation(queryClient, created.conversation, true);
      onDone();
      router.push(`/chats/${created.conversation.id}`);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="flex min-h-0 flex-1 flex-col">
      <div className="space-y-3 px-5 pb-3">
        <Field label="Group title">
          <Input value={title} onChange={(e) => setTitle(e.target.value)} maxLength={128} required autoFocus />
        </Field>
        {members.length > 0 && (
          <ul className="wa-scroll flex max-h-24 flex-wrap gap-2 overflow-y-auto" aria-label="Members">
            {members.map((member) => (
              <li key={member.id} className="flex items-center gap-1.5 rounded-full bg-chip py-1 pl-1 pr-2 text-sm text-chip-fg">
                <Avatar name={member.displayName} seed={member.id} className="size-6 text-[10px]" />
                <span className="max-w-32 truncate">{member.displayName}</span>
                <button
                  type="button"
                  onClick={() => toggle(member)}
                  aria-label={`Remove ${member.displayName}`}
                  className="rounded-full p-0.5 hover:bg-hover"
                >
                  <X className="size-3.5" />
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
      <SearchBox value={text} onChange={setText} />
      <div className="wa-scroll min-h-0 flex-1 overflow-y-auto px-2 py-2">
        <PeopleStatus text={text} search={search} idle="Search people to add them to the group." />
        <ul>
          {search.people.map((user) => (
            <PersonRow key={user.id} user={user} selected={selected.has(user.id)} onPick={toggle} />
          ))}
        </ul>
      </div>
      <div className="space-y-3 border-t border-line px-5 py-3">
        {error && <Alert>{error}</Alert>}
        <div className="flex items-center justify-between gap-2">
          <span className="text-sm text-muted">
            {members.length === 0 ? "No members yet" : `${members.length} member${members.length === 1 ? "" : "s"}`}
          </span>
          <div className="flex gap-2">
            <Button type="button" variant="ghost" onClick={onDone} disabled={busy}>
              Cancel
            </Button>
            <Button type="submit" disabled={busy || members.length === 0 || !title.trim()}>
              {busy && <Spinner />} Create group
            </Button>
          </div>
        </div>
      </div>
    </form>
  );
}
