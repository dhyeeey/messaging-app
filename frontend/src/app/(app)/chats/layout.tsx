"use client";

import { useParams } from "next/navigation";
import type { ReactNode } from "react";
import { ConversationList } from "@/components/conversation-list";
import { cn } from "@/components/ui";

export default function ChatsLayout({ children }: { children: ReactNode }) {
  const params = useParams<{ conversationId?: string }>();
  const open = Boolean(params.conversationId);
  return (
    <div className="flex h-full">
      {/* On small screens show either the list or the open conversation. */}
      <div
        className={cn(
          "h-full w-full shrink-0 border-r border-line md:block md:w-[340px] lg:w-[400px]",
          open && "hidden",
        )}
      >
        <ConversationList />
      </div>
      <main className={cn("h-full min-w-0 flex-1", !open && "hidden md:block")}>{children}</main>
    </div>
  );
}
