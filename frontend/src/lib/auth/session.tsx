"use client";

import { useQueryClient } from "@tanstack/react-query";
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { authApi } from "@/lib/api/auth";
import { onSessionChange, refreshSession, setAccessToken } from "@/lib/api/client";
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

export function SessionProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [status, setStatus] = useState<SessionStatus>("loading");
  const [user, setUser] = useState<UserView | null>(null);
  const [sessionId, setSessionId] = useState<string | null>(null);

  const apply = useCallback((session: AuthResponse | null) => {
    if (session) {
      setAccessToken(session.accessToken);
      setUser(session.user);
      setSessionId(session.sessionId);
      setStatus("authenticated");
    } else {
      setAccessToken(null);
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
    onSessionChange((session) => (session ? apply(session) : dropSession()));
    // Restore the session from the refresh cookie on page load.
    void refreshSession().then((session) => {
      if (!session) {
        apply(null);
      }
    });
    return () => onSessionChange(null);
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
