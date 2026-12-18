"use client";

import { useQueryClient } from "@tanstack/react-query";
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { authApi } from "@/lib/api/auth";
import { getSessionSnapshot, onSessionChange, refreshSession, rememberSession } from "@/lib/api/client";
import type { AuthResponse, UserView } from "@/lib/api/types";
import { useChatStore } from "@/lib/store/chat";

type SessionStatus = "loading" | "authenticated" | "anonymous";

interface SessionContextValue {
  status: SessionStatus;
  user: UserView | null;
  sessionId: string | null;
  /** Stores a session returned by login or registration. */
  signIn: (session: AuthResponse) => void;
  /** Calls the server, then clears local state. */
  logout: () => Promise<void>;
  logoutAll: () => Promise<void>;
  /** Clears local state only (session already revoked elsewhere). */
  dropSession: () => void;
}

const SessionContext = createContext<SessionContextValue | null>(null);

function statusOf(snapshot: AuthResponse | null | undefined): SessionStatus {
  if (snapshot === undefined) {
    return "loading";
  }
  return snapshot ? "authenticated" : "anonymous";
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [status, setStatus] = useState<SessionStatus>(() => statusOf(getSessionSnapshot()));
  const [user, setUser] = useState<UserView | null>(() => getSessionSnapshot()?.user ?? null);
  const [sessionId, setSessionId] = useState<string | null>(() => getSessionSnapshot()?.sessionId ?? null);

  const apply = useCallback((session: AuthResponse | null) => {
    rememberSession(session);
    if (session) {
      setUser(session.user);
      setSessionId(session.sessionId);
      setStatus("authenticated");
    } else {
      setUser(null);
      setSessionId(null);
      setStatus("anonymous");
    }
  }, []);

  const dropSession = useCallback(() => {
    apply(null);
    queryClient.clear();
    useChatStore.getState().reset();
  }, [apply, queryClient]);

  useEffect(() => {
    let cancelled = false;
    onSessionChange((session) => {
      if (cancelled) {
        return;
      }
      session ? apply(session) : dropSession();
    });
    const existing = getSessionSnapshot();
    if (existing) {
      apply(existing);
    } else if (existing === null) {
      apply(null);
    } else {
      // Restore from the refresh cookie. Apply here as well as via the listener: Fast Refresh can
      // unmount this effect before /auth/refresh returns, and the listener would then be null.
      void refreshSession().then((session) => {
        if (cancelled) {
          return;
        }
        if (session) {
          apply(session);
          return;
        }
        const kept = getSessionSnapshot();
        if (kept) {
          apply(kept);
          return;
        }
        apply(null);
      });
    }
    return () => {
      cancelled = true;
      onSessionChange(null);
    };
  }, [apply, dropSession]);

  const logout = useCallback(async () => {
    try {
      await authApi.logout();
    } catch {
      // Clearing local state is what matters; the cookie is cleared by the server when reachable.
    }
    dropSession();
  }, [dropSession]);

  const logoutAll = useCallback(async () => {
    try {
      await authApi.logoutAll();
    } finally {
      dropSession();
    }
  }, [dropSession]);

  const value = useMemo<SessionContextValue>(
    () => ({ status, user, sessionId, signIn: apply, logout, logoutAll, dropSession }),
    [status, user, sessionId, apply, logout, logoutAll, dropSession],
  );

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}

export function useSession(): SessionContextValue {
  const value = useContext(SessionContext);
  if (!value) {
    throw new Error("useSession must be used inside SessionProvider");
  }
  return value;
}
