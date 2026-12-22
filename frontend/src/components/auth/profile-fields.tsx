"use client";

import { useEffect, useState } from "react";
import { Check } from "lucide-react";
import { Field, Input, PasswordInput, cn } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import { ApiError } from "@/lib/api/client";

export const usernamePattern = /^(?=.*[a-z])[a-z0-9_.]{3,32}$/;
export type Profile = { username: string; displayName: string };

export function ProfileFields({ value, onChange, proof, taken = false }: {
  value: Profile;
  onChange: (value: Profile) => void;
  proof?: string;
  taken?: boolean;
}) {
  const { username, displayName } = value;
  const [result, setResult] = useState<{ name: string; status: "available" | "taken" | "offline" | "expired" }>();
  const valid = usernamePattern.test(username);
  useEffect(() => {
    if (!valid || !proof || taken) return;
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const available = await authApi.usernameAvailable(username, proof);
        if (!cancelled) setResult({ name: username, status: available ? "available" : "taken" });
      } catch (e) {
        if (!cancelled) setResult({ name: username, status:
          e instanceof ApiError && e.code === "EMAIL_NOT_VERIFIED" ? "expired" : "offline" });
      }
    }, 400);
    return () => { cancelled = true; clearTimeout(timer); };
  }, [username, proof, valid, taken]);

  const status = taken ? "taken" : result?.name === username ? result.status : null;
  return (
    <>
      <Field label="Display name">
        <Input autoFocus value={displayName} required maxLength={64} autoComplete="name"
          onChange={(e) => onChange({ username, displayName: e.target.value })} />
      </Field>
      <div className="space-y-1.5">
        <Field label="Username">
          <Input value={username} required maxLength={32} autoComplete="username" spellCheck={false}
            autoCapitalize="none" aria-describedby="username-help" aria-invalid={status === "taken"}
            ref={(input: HTMLInputElement | null) => {
              input?.setCustomValidity(status === "taken" ? "Choose a different username." : "");
            }}
            onChange={(e) => onChange({ displayName, username: e.target.value.toLowerCase() })} />
        </Field>
        <div id="username-help" className="text-xs text-muted" aria-live="polite">
          {!valid ? "Use 3–32 letters, numbers, periods or underscores. Include at least one letter."
            : status === "taken" ? (
              <div className="flex flex-wrap items-center gap-2">
                <span>Username taken. Try</span>
                {["_01", ".me"].map((suffix) => {
                  const base = username.slice(0, 32 - suffix.length);
                  const name = (/[a-z]/.test(base) ? base : "u" + base.slice(1)) + suffix;
                  return name !== username && (
                    <button key={name} type="button" className="cursor-pointer break-all font-medium text-primary underline"
                      onClick={() => onChange({ displayName, username: name })}>@{name}</button>
                  );
                })}
              </div>
            ) : status === "available" ? <span className="flex items-center gap-1 text-primary"><Check className="size-4" /> Username available</span>
            : status === "expired" ? "Email verification expired. Go back to verify again."
            : status === "offline" ? "Availability will be checked when you submit."
            : proof ? "Checking availability…" : "Your public handle in Messaging."}
        </div>
      </div>
    </>
  );
}

export function NewPassword({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const variety = [/[a-z]/, /[A-Z]/, /\d/, /[^a-zA-Z0-9]/].filter((pattern) => pattern.test(value)).length;
  const score = !value ? 0 : value.length < 8 || new Set(value).size < 5 ? 1
    : value.length >= 16 && variety >= 2 ? 4 : value.length >= 12 && variety >= 2 ? 3 : 2;
  return (
    <div className="space-y-2">
      <Field label="Password">
        <PasswordInput value={value} required minLength={8} maxLength={128} autoComplete="new-password"
          aria-describedby="password-help" onChange={(e) => onChange(e.target.value)} />
      </Field>
      <div className="flex gap-1" aria-hidden="true">
        {[1, 2, 3, 4].map((n) => <span key={n} className={cn("h-1 flex-1 rounded-full transition-colors",
          n > score ? "bg-line" : score < 3 ? "bg-amber-500" : "bg-primary")} />)}
      </div>
      <p id="password-help" className="text-xs text-muted">
        {score > 0 && <strong>{["", "Weak", "Fair", "Good", "Strong"][score]} · </strong>}
        At least 8 characters. A longer, unique passphrase is better.
      </p>
    </div>
  );
}
