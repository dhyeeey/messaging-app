"use client";

import { Check } from "lucide-react";
import { Alert, Avatar, Spinner, cn } from "@/components/ui";
import type { UserView } from "@/lib/api/types";
import { PEOPLE_SEARCH_MIN, usePeopleSearch } from "@/lib/chat/people";

/** One person in search results: avatar, name, @username, and a spinner or check on the right. */
export function PersonRow({
  user,
  onPick,
  active = false,
  pending = false,
  selected,
  disabled = false,
  inset = false,
}: {
  user: UserView;
  onPick: (user: UserView) => void;
  active?: boolean;
  pending?: boolean;
  /** Set in pickers (new group) to show a check box. */
  selected?: boolean;
  disabled?: boolean;
  /** Rounded inset row (chat-list people results). */
  inset?: boolean;
}) {
  return (
    <li>
      <button
        type="button"
        onClick={() => onPick(user)}
        disabled={disabled}
        aria-pressed={selected}
        className={cn(
          "flex w-full items-center gap-3.5 text-left transition-colors disabled:cursor-wait",
          inset
            ? cn(
                "h-[68px] rounded-xl px-3 hover:bg-[#f5f6f6] dark:hover:bg-hover",
                active && "bg-[#f0f2f5] hover:bg-[#f0f2f5] dark:bg-active dark:hover:bg-active",
              )
            : cn("h-[76px] px-3 hover:bg-hover", active && "bg-active"),
        )}
      >
        <Avatar name={user.displayName} seed={user.id} className="size-[49px] text-[17px]" />
        <span
          className={cn(
            "min-w-0 flex-1 py-[13px]",
            !inset && "self-stretch border-b border-line",
          )}
        >
          <span className="block truncate text-[17px] leading-[21px] text-fg">{user.displayName}</span>
          {user.username && <span className="mt-[2px] block truncate text-[14px] text-muted">@{user.username}</span>}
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
