"use client";

import { useQuery } from "@tanstack/react-query";
import { MessageSquareText, Moon, Search, Settings, Sun } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { PeopleSearchDialog } from "@/components/people-search";
import { Avatar, cn } from "@/components/ui";
import { chatApi } from "@/lib/api/chat";
import { useSession } from "@/lib/auth/session";
import { CONVERSATIONS_QUERY_KEY } from "@/lib/chat/realtime";
import { useTheme } from "@/lib/theme";

function RailLink({ href, label, active, children }: { href: string; label: string; active: boolean; children: ReactNode }) {
  return (
    <Link
      href={href}
      aria-label={label}
      title={label}
      className={cn(
        "relative inline-flex size-10 items-center justify-center rounded-full text-fg/80 transition-colors hover:bg-hover",
        active && "bg-active text-fg",
      )}
    >
      {children}
    </Link>
  );
}

/** WhatsApp-style icon column on the far left (desktop only). */
export function NavRail() {
  const pathname = usePathname();
  const { user } = useSession();
  const { theme, toggle } = useTheme();
  const { data } = useQuery({ queryKey: CONVERSATIONS_QUERY_KEY, queryFn: () => chatApi.conversations() });
  const unreadChats = data?.conversations.filter((c) => c.unreadCount > 0).length ?? 0;
  const [searching, setSearching] = useState(false);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setSearching(true);
      }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, []);

  return (
    <nav className="hidden w-16 shrink-0 flex-col items-center gap-2 border-r border-line bg-app py-3 md:flex">
      <button
        type="button"
        onClick={() => setSearching(true)}
        aria-label="Search people"
        title="Search people (Ctrl+K)"
        className={cn(
          "inline-flex size-10 items-center justify-center rounded-full text-fg/80 transition-colors hover:bg-hover",
          searching && "bg-active text-fg",
        )}
      >
        <Search className="size-5" />
      </button>
      {searching && <PeopleSearchDialog onClose={() => setSearching(false)} />}
      <RailLink href="/chats" label="Chats" active={pathname.startsWith("/chats")}>
        <MessageSquareText className="size-5" />
        {unreadChats > 0 && (
          <span className="absolute -right-0.5 -top-0.5 flex min-w-5 items-center justify-center rounded-full bg-primary px-1 text-[11px] font-semibold text-primary-fg">
            {unreadChats}
          </span>
        )}
      </RailLink>
      <div className="flex-1" />
      <button
        type="button"
        onClick={toggle}
        aria-label={theme === "dark" ? "Switch to light theme" : "Switch to dark theme"}
        title={theme === "dark" ? "Light theme" : "Dark theme"}
        className="inline-flex size-10 items-center justify-center rounded-full text-fg/80 hover:bg-hover"
      >
        {theme === "dark" ? <Sun className="size-5" /> : <Moon className="size-5" />}
      </button>
      <RailLink href="/settings" label="Settings" active={pathname.startsWith("/settings")}>
        <Settings className="size-5" />
      </RailLink>
      <Link href="/settings" aria-label="Profile" title="Profile">
        <Avatar name={user?.displayName ?? "?"} seed={user?.id} className="size-9 text-sm" />
      </Link>
    </nav>
  );
}
