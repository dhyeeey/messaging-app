"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, ChevronRight, CircleUserRound, LogOut, MonitorSmartphone, Moon, ShieldOff, Sun } from "lucide-react";
import Link from "next/link";
import { useState, type ReactNode } from "react";
import { Alert, Avatar, Button, IconButton, Spinner, cn } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import { errorMessage } from "@/lib/api/client";
import { useSession } from "@/lib/auth/session";
import { useTheme } from "@/lib/theme";

const SESSIONS_QUERY_KEY = ["sessions"] as const;

type Section = "profile" | "devices";

function formatDateTime(iso: string | null): string {
  return iso ? new Date(iso).toLocaleString() : "never";
}

function SettingsItem({
  icon,
  title,
  subtitle,
  active,
  danger,
  onClick,
  trailing,
}: {
  icon: ReactNode;
  title: string;
  subtitle?: string;
  active?: boolean;
  danger?: boolean;
  onClick: () => void;
  trailing?: ReactNode;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={cn(
        "flex w-full items-center gap-5 rounded-lg px-4 py-3 text-left transition-colors hover:bg-hover",
        active && "bg-active hover:bg-active",
      )}
    >
      <span className={cn("[&>svg]:size-5", danger ? "text-red-600 dark:text-red-400" : "text-muted")}>{icon}</span>
      <span className="min-w-0 flex-1">
        <span className={cn("block", danger && "text-red-600 dark:text-red-400")}>{title}</span>
        {subtitle && <span className="block truncate text-sm text-muted">{subtitle}</span>}
      </span>
      {trailing}
    </button>
  );
}

export default function SettingsPage() {
  const { user, logout, logoutAll } = useSession();
  const { theme, preference, setPreference } = useTheme();
  const [section, setSection] = useState<Section | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (e) {
      setError(errorMessage(e));
      setBusy(false);
    }
  }

  return (
    <div className="flex h-full">
      <aside
        className={cn(
          "flex h-full w-full shrink-0 flex-col border-r border-line bg-panel md:w-[340px] lg:w-[400px]",
          section && "hidden md:flex",
        )}
      >
        <header className="flex items-center gap-2 px-4 pb-2 pt-4">
          <Link
            href="/chats"
            aria-label="Back to chats"
            className="inline-flex size-10 items-center justify-center rounded-full text-fg/80 hover:bg-hover md:hidden"
          >
            <ArrowLeft className="size-5" />
          </Link>
          <h1 className="text-[22px] font-bold">Settings</h1>
        </header>

        <div className="wa-scroll min-h-0 flex-1 overflow-y-auto px-2 pb-4">
          <button
            type="button"
            onClick={() => setSection("profile")}
            className="mb-2 flex w-full items-center gap-4 rounded-lg px-4 py-4 text-left hover:bg-hover"
          >
            <Avatar name={user?.displayName ?? "?"} seed={user?.id} className="size-16 text-xl" />
            <span className="min-w-0">
              <span className="block truncate text-lg">{user?.displayName}</span>
              {user?.username && <span className="block truncate text-sm text-muted">@{user.username}</span>}
            </span>
          </button>

          {error && (
            <div className="px-2 pb-2">
              <Alert>{error}</Alert>
            </div>
          )}

          <SettingsItem
            icon={<CircleUserRound />}
            title="Profile"
            subtitle="Name, username, email, phone"
            active={section === "profile"}
            onClick={() => setSection("profile")}
            trailing={<ChevronRight className="size-4 text-muted" />}
          />
          <SettingsItem
            icon={<MonitorSmartphone />}
            title="Linked devices"
            subtitle="Where you are signed in"
            active={section === "devices"}
            onClick={() => setSection("devices")}
            trailing={<ChevronRight className="size-4 text-muted" />}
          />
          <div className="flex items-center gap-5 px-4 py-3">
            <span className="text-muted [&>svg]:size-5">{theme === "dark" ? <Moon /> : <Sun />}</span>
            <span className="flex-1">Theme</span>
            <div role="radiogroup" aria-label="Theme" className="flex rounded-full bg-surface p-0.5 text-xs">
              {(
                [
                  ["light", "Light"],
                  ["dark", "Dark"],
                  ["system", "System"],
                ] as const
              ).map(([value, label]) => (
                <button
                  key={value}
                  type="button"
                  role="radio"
                  aria-checked={preference === value}
                  onClick={() => setPreference(value)}
                  className={cn(
                    "rounded-full px-2.5 py-1 transition-colors",
                    preference === value ? "bg-chip font-medium text-chip-fg" : "text-muted hover:text-fg",
                  )}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>
          <div className="my-2 border-t border-line" />
          <SettingsItem icon={<LogOut />} title={busy ? "Logging out…" : "Log out"} danger onClick={() => void run(logout)} />
          <SettingsItem
            icon={<ShieldOff />}
            title="Log out of all devices"
            danger
            onClick={() => void run(logoutAll)}
          />
        </div>
      </aside>

      <main className={cn("h-full min-w-0 flex-1 bg-app", !section && "hidden md:block")}>
        {section === "profile" && <ProfileSection onBack={() => setSection(null)} />}
        {section === "devices" && <DevicesSection onBack={() => setSection(null)} />}
        {!section && (
          <div className="flex h-full flex-col items-center justify-center gap-3 text-muted">
            <CircleUserRound className="size-16 opacity-40" />
            <p className="text-sm">Choose a setting on the left.</p>
          </div>
        )}
      </main>
    </div>
  );
}

function SectionShell({ title, onBack, children }: { title: string; onBack: () => void; children: ReactNode }) {
  return (
    <div className="flex h-full flex-col">
      <header className="flex h-16 shrink-0 items-center gap-3 border-b border-line bg-panel px-3">
        <IconButton label="Back" onClick={onBack} className="md:hidden">
          <ArrowLeft className="size-5" />
        </IconButton>
        <h2 className="text-base font-medium">{title}</h2>
      </header>
      <div className="wa-scroll min-h-0 flex-1 overflow-y-auto p-4 md:p-8">
        <div className="mx-auto max-w-2xl">{children}</div>
      </div>
    </div>
  );
}

function ProfileSection({ onBack }: { onBack: () => void }) {
  const me = useQuery({ queryKey: ["me"], queryFn: authApi.me });
  return (
    <SectionShell title="Profile" onBack={onBack}>
      {me.isLoading && <Spinner />}
      {me.error && <Alert>{errorMessage(me.error)}</Alert>}
      {me.data && (
        <div className="rounded-2xl bg-panel p-6 shadow-sm ring-1 ring-line">
          <div className="mb-6 flex flex-col items-center gap-2">
            <Avatar name={me.data.displayName} seed={me.data.id} className="size-32 text-4xl" />
            <div className="text-xl">{me.data.displayName}</div>
          </div>
          <dl className="space-y-4 text-sm">
            {(
              [
                ["Name", me.data.displayName],
                ["Username", me.data.username ? `@${me.data.username}` : null],
                ["Email", me.data.email],
                ["Phone", me.data.phone],
              ] as const
            ).map(([label, value]) => (
              <div key={label} className="border-b border-line pb-3 last:border-0">
                <dt className="text-xs text-primary">{label}</dt>
                <dd className="mt-1">{value ?? "—"}</dd>
              </div>
            ))}
          </dl>
        </div>
      )}
    </SectionShell>
  );
}

function DevicesSection({ onBack }: { onBack: () => void }) {
  const queryClient = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const sessions = useQuery({ queryKey: SESSIONS_QUERY_KEY, queryFn: authApi.sessions });
  const revoke = useMutation({
    mutationFn: authApi.revokeSession,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: SESSIONS_QUERY_KEY }),
    onError: (e) => setError(errorMessage(e)),
  });

  return (
    <SectionShell title="Linked devices" onBack={onBack}>
      {error && (
        <div className="mb-4">
          <Alert>{error}</Alert>
        </div>
      )}
      {sessions.isLoading && <Spinner />}
      {sessions.error && <Alert>{errorMessage(sessions.error)}</Alert>}
      <ul className="divide-y divide-line overflow-hidden rounded-2xl bg-panel shadow-sm ring-1 ring-line">
        {sessions.data?.map((session) => (
          <li key={session.id} className="flex items-center gap-4 px-5 py-4">
            <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-full bg-chip text-chip-fg">
              <MonitorSmartphone className="size-5" />
            </span>
            <div className="min-w-0 flex-1 text-sm">
              <div className="flex items-center gap-2">
                <span className="truncate font-medium">{session.deviceName ?? session.platform}</span>
                {session.current && (
                  <span className="shrink-0 rounded-md bg-chip px-2 py-0.5 text-[11px] text-chip-fg">This device</span>
                )}
              </div>
              <div className="text-xs text-muted">
                {session.platform} · signed in {formatDateTime(session.createdAt)}
              </div>
              <div className="text-xs text-muted">Last active {formatDateTime(session.lastUsedAt)}</div>
            </div>
            {!session.current && (
              <Button
                variant="secondary"
                onClick={() => revoke.mutate(session.id)}
                disabled={revoke.isPending && revoke.variables === session.id}
              >
                Log out
              </Button>
            )}
          </li>
        ))}
      </ul>
    </SectionShell>
  );
}
