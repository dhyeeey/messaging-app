"use client";

import { useParams } from "next/navigation";
import type { ReactNode } from "react";
import { ChatSplit } from "@/components/chat-split";
import { ConversationList } from "@/components/conversation-list";

export default function ChatsLayout({ children }: { children: ReactNode }) {
  const params = useParams<{ conversationId?: string; userId?: string }>();
  // Real chat or draft-before-first-message (D57).
  const open = Boolean(params.conversationId || params.userId);
  return (
    <ChatSplit list={<ConversationList />} chatOpen={open}>
      {children}
    </ChatSplit>
  );
}
