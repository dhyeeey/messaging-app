"use client";

import { Check, Search } from "lucide-react";
import { useRef, useState, type KeyboardEvent } from "react";
import { Alert, Avatar, Spinner, cn, useDismiss } from "@/components/ui";
import type { UserView } from "@/lib/api/types";
import { PEOPLE_SEARCH_MIN, usePeopleSearch, useStartDirectChat } from "@/lib/chat/people";

/** One person in search results: avatar, name, @username, and a spinner or check on the right. */
export function PersonRow({
  user,
  onPick,
  active = false,
  pending = false,
  selected,
  disabled = false,
}: {
  user: UserView;
  onPick: (user: UserView) => void;
  active?: boolean;
  pending?: boolean;
  /** Set in pickers (new group) to show a check box. */
  selected?: boolean;
  disabled?: boolean;
}) {
  return (
    <li>
      <button
        type="button"
        onClick={() => onPick(user)}
        disabled={disabled}
        aria-pressed={selected}
        className={cn(
          "flex w-full items-center gap-3 rounded-lg px-3 py-2 text-left transition-colors hover:bg-hover disabled:cursor-wait",
          active && "bg-hover",
        )}
      >
        <Avatar name={user.displayName} seed={user.id} className="size-10 text-sm" />
        <span className="min-w-0 flex-1">
          <span className="block truncate text-sm text-fg">{user.displayName}</span>
          {user.username && <span className="block truncate text-xs text-muted">@{user.username}</span>}
        </span>
        {pending && <Spinner className="text-muted" />}
        {selected !== undefined && !pending && (
          <span
            className={cn(
              "inline-flex size-5 items-center justify-center rounded-full ring-1",
              selected ? "bg-primary text-primary-fg ring-primary" : "ring-line",
            )}
          >
            {selected && <Check className="size-3.5" />}
          </span>
        )}
      </button>
    </li>
  );
}

/** Hint, spinner, error or "no match" text for a people search; nothing when there are results. */
export function PeopleStatus({
  text,
  search,
  idle = `Type at least ${PEOPLE_SEARCH_MIN} characters of a name or username.`,
}: {
  text: string;
  search: ReturnType<typeof usePeopleSearch>;
  idle?: string | null;
}) {
  if (!search.active) {
    return idle ? <p className="px-4 py-6 text-center text-sm text-muted">{idle}</p> : null;
  }
  if (search.error) {
    return (
      <div className="px-3 py-2">
        <Alert>{search.error}</Alert>
      </div>
    );
  }
  if (search.people.length > 0) {
    return null;
  }
  if (search.searching) {
    return (
      <div className="flex justify-center p-6 text-muted">
        <Spinner />
      </div>
    );
  }
  return <p className="px-4 py-6 text-center text-sm text-muted">No people match &ldquo;{text.trim()}&rdquo;.</p>;
}

/**
 * Google Chat-style people search over every user on the platform (D56). Picking someone opens the direct
 * chat with them, creating it if it does not exist yet.
 */
export function PeopleSearchDialog({ onClose }: { onClose: () => void }) {
  const [text, setText] = useState("");
  const [activeIndex, setActiveIndex] = useState(0);
  const panel = useRef<HTMLDivElement>(null);
  const search = usePeopleSearch(text);
  const { start, pendingId, error } = useStartDirectChat();
  useDismiss(true, panel, onClose);

  const people = search.people;
  const highlighted = Math.min(activeIndex, Math.max(people.length - 1, 0));

  async function pick(user: UserView) {
    if (pendingId) {
      return;
    }
    if (await start(user)) {
      onClose();
    }
  }

  function onKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      if (people.length > 0) {
        const step = event.key === "ArrowDown" ? 1 : -1;
        setActiveIndex((highlighted + step + people.length) % people.length);
      }
    } else if (event.key === "Enter" && people[highlighted]) {
      event.preventDefault();
      void pick(people[highlighted]);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center bg-black/40 px-4 pt-[12vh]">
      <div
        ref={panel}
        role="dialog"
        aria-modal="true"
        aria-label="Search people"
        className="flex max-h-[70vh] w-full max-w-lg flex-col overflow-hidden rounded-2xl bg-panel shadow-xl ring-1 ring-line"
      >
        <label className="flex items-center gap-3 border-b border-line px-4 py-3 text-muted">
          <Search className="size-5 shrink-0" />
          <input
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              setActiveIndex(0);
            }}
            onKeyDown={onKeyDown}
            placeholder="Search people by name or username"
            aria-label="Search people"
            autoFocus
            className="w-full bg-transparent text-base text-fg placeholder:text-muted focus:outline-none"
          />
          {search.searching && search.people.length > 0 && <Spinner className="size-3.5" />}
        </label>
        {error && (
          <div className="px-3 pt-2">
            <Alert>{error}</Alert>
          </div>
        )}
        <div className="wa-scroll min-h-0 flex-1 overflow-y-auto p-2">
          <PeopleStatus text={text} search={search} />
          <ul>
            {people.map((user, index) => (
              <PersonRow
                key={user.id}
                user={user}
                active={index === highlighted}
                pending={pendingId === user.id}
                disabled={pendingId !== null}
                onPick={(u) => void pick(u)}
              />
            ))}
          </ul>
        </div>
        <p className="border-t border-line px-4 py-2 text-xs text-muted">
          Enter opens the chat · ↑ ↓ to move · Esc to close
        </p>
      </div>
    </div>
  );
}
