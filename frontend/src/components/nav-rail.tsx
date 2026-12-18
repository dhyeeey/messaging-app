"use client";

import { useQuery } from "@tanstack/react-query";
import {
  CircleDashed,
  FolderClosed,
  Megaphone,
  MessageCircle,
  Moon,
  Phone,
  Settings,
  Sparkles,
  Star,
  Sun,
  Users,
} from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { Avatar, cn } from "@/components/ui";
import { chatApi } from "@/lib/api/chat";
import { useSession } from "@/lib/auth/session";
import { CONVERSATIONS_QUERY_KEY, unreadMessageTotal } from "@/lib/chat/conversations-cache";
import { rememberNewChat, requestNewChat } from "@/lib/chat/new-chat";
import { useChatStore } from "@/lib/store/chat";
import { useTheme } from "@/lib/theme";

function RailLink({
  href,
  label,
  active,
  children,
}: {
  href: string;
  label: string;
  active: boolean;
  children: ReactNode;
}) {
  return (
    <Link
      href={href}
      aria-label={label}
      title={label}
      className={cn(
        "relative inline-flex size-11 items-center justify-center rounded-full text-[#54656f] transition-colors hover:bg-[#e9edef] hover:text-fg dark:text-muted dark:hover:bg-hover dark:hover:text-fg",
        active && "bg-[#e9edef] text-fg dark:bg-active",
      )}
    >
      {children}
    </Link>
  );
}

function RailStub({ label, children }: { label: string; children: ReactNode }) {
  return (
    <button
      type="button"
      aria-label={label}
      title={`${label} (not in this POC)`}
      disabled
      className="inline-flex size-11 items-center justify-center rounded-full text-[#54656f]/60 dark:text-muted/50"
    >
      {children}
    </button>
  );
}

/** WhatsApp Web–style icon column (desktop). Extra rail items are visual stubs only. */
export function NavRail() {
  const pathname = usePathname();
  const router = useRouter();
  const { user } = useSession();
  const { theme, toggle } = useTheme();
  const { data } = useQuery({ queryKey: CONVERSATIONS_QUERY_KEY, queryFn: () => chatApi.conversations() });
  const localReadSeq = useChatStore((s) => s.localReadSeq);
  const unreadMessages = unreadMessageTotal(data?.conversations ?? [], localReadSeq);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        if (pathname.startsWith("/chats")) {
          requestNewChat();
        } else {
          rememberNewChat();
          router.push("/chats");
        }
      }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [pathname, router]);

  return (
    <nav className="hidden w-16 shrink-0 flex-col items-center border-r border-line bg-rail py-2 md:flex">
      <div className="flex flex-col items-center gap-0.5 pt-1">
        <RailLink
          href="/chats"
          label={unreadMessages > 0 ? `Chats, ${unreadMessages} unread` : "Chats"}
          active={pathname.startsWith("/chats")}
        >
          <MessageCircle className="size-[22px]" strokeWidth={1.75} />
          {unreadMessages > 0 && (
            <span className="absolute -right-0.5 -top-0.5 flex h-[18px] min-w-[18px] items-center justify-center rounded-full bg-primary px-1 text-[11px] font-medium leading-none text-primary-fg">
              {unreadMessages > 99 ? "99+" : unreadMessages}
            </span>
          )}
        </RailLink>
        <RailStub label="Calls">
          <Phone className="size-[22px]" strokeWidth={1.75} />
        </RailStub>
        <RailStub label="Status">
          <CircleDashed className="size-[22px]" strokeWidth={1.75} />
        </RailStub>
        <RailStub label="Channels">
          <Megaphone className="size-[22px]" strokeWidth={1.75} />
        </RailStub>
        <RailStub label="Communities">
          <Users className="size-[22px]" strokeWidth={1.75} />
        </RailStub>
        <RailStub label="Meta AI">
          <Sparkles className="size-[22px]" strokeWidth={1.75} />
        </RailStub>
      </div>
      <div className="flex-1" />
      <div className="flex flex-col items-center gap-0.5 pb-1">
        <RailStub label="Archived">
          <FolderClosed className="size-[22px]" strokeWidth={1.75} />
        </RailStub>
        <RailStub label="Starred">
          <Star className="size-[22px]" strokeWidth={1.75} />
        </RailStub>
        <button
          type="button"
          onClick={toggle}
          aria-label={theme === "dark" ? "Switch to light theme" : "Switch to dark theme"}
          title={theme === "dark" ? "Light theme" : "Dark theme"}
          className="inline-flex size-11 items-center justify-center rounded-full text-[#54656f] transition-colors hover:bg-[#e9edef] hover:text-fg dark:text-muted dark:hover:bg-hover dark:hover:text-fg"
        >
          {theme === "dark" ? <Sun className="size-[22px]" strokeWidth={1.75} /> : <Moon className="size-[22px]" strokeWidth={1.75} />}
        </button>
        <RailLink href="/settings" label="Settings" active={pathname.startsWith("/settings")}>
          <Settings className="size-[22px]" strokeWidth={1.75} />
        </RailLink>
        <Link
          href="/settings"
          aria-label="Profile"
          title="Profile"
          className="mt-0.5 inline-flex size-11 items-center justify-center rounded-full hover:bg-[#e9edef] dark:hover:bg-hover"
        >
          <Avatar name={user?.displayName ?? "?"} seed={user?.id} className="size-8 text-xs" />
        </Link>
      </div>
    </nav>
  );
}
