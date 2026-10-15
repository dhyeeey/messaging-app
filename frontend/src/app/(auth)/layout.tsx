"use client";

import { MessageSquareText } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { Spinner } from "@/components/ui";
import { useSession } from "@/lib/auth/session";

export default function AuthLayout({ children }: { children: ReactNode }) {
  const { status } = useSession();
  const router = useRouter();

  useEffect(() => {
    if (status === "authenticated") {
      router.replace("/chats");
    }
  }, [status, router]);

  if (status !== "anonymous") {
    return (
      <div className="flex h-full items-center justify-center text-muted">
        <Spinner className="size-6" />
      </div>
    );
  }

  return (
    <div className="relative min-h-full bg-app">
      {/* Green band behind the card, like WhatsApp Web's landing page. */}
      <div aria-hidden className="absolute inset-x-0 top-0 h-56 bg-banner" />
      <main className="relative mx-auto flex min-h-full w-full max-w-md flex-col px-4 py-10">
        <div className="mb-8 flex items-center gap-2 text-white">
          <MessageSquareText className="size-7" />
          <span className="text-sm font-semibold uppercase tracking-wider">Messaging web</span>
        </div>
        {children}
        <p className="mt-6 text-center text-xs text-muted">Real-time messaging across all your devices.</p>
      </main>
    </div>
  );
}
