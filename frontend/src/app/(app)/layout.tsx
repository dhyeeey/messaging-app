"use client";

import { useEffect, type ReactNode } from "react";
import { NavRail } from "@/components/nav-rail";
import { Spinner } from "@/components/ui";
import { useSession } from "@/lib/auth/session";
import { RealtimeProvider } from "@/lib/chat/realtime";

export default function AppLayout({ children }: { children: ReactNode }) {
  const { status } = useSession();

  useEffect(() => {
    if (status === "anonymous") {
      // Hard navigation: Next's router.replace is cancelled when Turbopack storms /_next/hmr,
      // which left this layout on the spinner forever (anonymous and loading look the same).
      window.location.replace("/login");
    }
  }, [status]);

  if (status !== "authenticated") {
    return (
      <div className="flex h-full items-center justify-center text-muted">
        <Spinner className="size-6" />
      </div>
    );
  }

  return (
    <RealtimeProvider>
      <div className="wa-shell h-dvh w-full overflow-hidden">
        <div className="wa-shell-inner min-h-0 min-w-0 w-full flex-1">
          <NavRail />
          <div className="min-h-0 min-w-0 w-full flex-1">{children}</div>
        </div>
      </div>
    </RealtimeProvider>
  );
}
