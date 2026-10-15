"use client";

import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { NavRail } from "@/components/nav-rail";
import { Spinner } from "@/components/ui";
import { useSession } from "@/lib/auth/session";
import { RealtimeProvider } from "@/lib/chat/realtime";

export default function AppLayout({ children }: { children: ReactNode }) {
  const { status } = useSession();
  const router = useRouter();

  useEffect(() => {
    if (status === "anonymous") {
      router.replace("/login");
    }
  }, [status, router]);

  if (status !== "authenticated") {
    return (
      <div className="flex h-full items-center justify-center text-muted">
        <Spinner className="size-6" />
      </div>
    );
  }

  return (
    <RealtimeProvider>
      <div className="flex h-dvh bg-app">
        <NavRail />
        <div className="min-w-0 flex-1">{children}</div>
      </div>
    </RealtimeProvider>
  );
}
