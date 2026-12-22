"use client";

import { MessageSquareText } from "lucide-react";
import { usePathname } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { ContactFlow } from "@/components/auth/contact-flow";
import { RegistrationContext } from "@/components/auth/registration-context";
import { Card, Spinner } from "@/components/ui";
import { useSession } from "@/lib/auth/session";

export default function AuthLayout({ children }: { children: ReactNode }) {
  const { status, sessionId, signIn } = useSession();
  const [registered, setRegistered] = useState<string | null>(null);
  const pathname = usePathname();
  const onboarding = pathname === "/register" && registered !== null && sessionId === registered;

  useEffect(() => {
    if (status === "authenticated" && !onboarding) window.location.replace("/chats");
  }, [status, onboarding]);

  if (status === "loading" || (status === "authenticated" && !onboarding)) {
    return <div className="flex h-full items-center justify-center text-muted"><Spinner className="size-6" /></div>;
  }

  return (
    <div className="auth-layout relative h-full overflow-y-auto bg-app">
      <div aria-hidden className="absolute inset-x-0 top-0 h-52 bg-linear-to-br from-[#00695c] to-[#008069] dark:from-[#0b332f] dark:to-[#035346]" />
      <main className="relative mx-auto w-full max-w-md px-4 py-7 sm:py-12">
        <div className="mb-7 flex items-center justify-center gap-2 text-white">
          <MessageSquareText className="size-7" />
          <span className="text-xl font-semibold tracking-tight">Messaging</span>
        </div>
        {onboarding ? (
          <Card className="overflow-hidden">
            <ContactFlow kind="phone" current={null} onboarding
              onCancel={() => setRegistered(null)} onDone={() => setRegistered(null)} />
          </Card>
        ) : (
          <RegistrationContext.Provider value={(session) => {
            setRegistered(session.sessionId);
            signIn(session);
          }}>
            {children}
          </RegistrationContext.Provider>
        )}
      </main>
    </div>
  );
}
