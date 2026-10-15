"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { CodeStep } from "@/components/code-step";
import { Alert, Button, Card, Field, Input, Spinner, cn } from "@/components/ui";
import { authApi, type RegisterStartInput } from "@/lib/api/auth";
import { errorMessage } from "@/lib/api/client";
import { useSession } from "@/lib/auth/session";

type Flow = "email" | "phone";

/** Phone sign-up needs an SMS provider; auth-service rejects it until one is configured (D55). */
const PHONE_SIGNUP_AVAILABLE = false;

export default function RegisterPage() {
  const { signIn } = useSession();
  const [flow, setFlow] = useState<Flow>("email");
  const [form, setForm] = useState({ username: "", email: "", phone: "", displayName: "", password: "" });
  const [challenge, setChallenge] = useState<{ id: string; sentTo: string } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const update = (key: keyof typeof form) => (e: { target: { value: string } }) =>
    setForm((f) => ({ ...f, [key]: e.target.value }));

  async function start(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    // Flow A: username + email. Flow B: phone, email and username optional (D41).
    const input: RegisterStartInput =
      flow === "email"
        ? { username: form.username.trim(), email: form.email.trim(), displayName: form.displayName.trim(), password: form.password }
        : {
            phone: form.phone.trim(),
            email: form.email.trim() || undefined,
            username: form.username.trim() || undefined,
            displayName: form.displayName.trim(),
            password: form.password,
          };
    try {
      const result = await authApi.registerStart(input);
      setChallenge({ id: result.challengeId, sentTo: flow === "email" ? input.email! : input.phone! });
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  if (challenge) {
    return (
      <Card>
        <h2 className="mb-4 text-lg font-semibold">Verify your account</h2>
        <CodeStep
          sentTo={challenge.sentTo}
          submitLabel="Create account"
          onBack={() => setChallenge(null)}
          onSubmit={async (code) => signIn(await authApi.registerVerify(challenge.id, code))}
        />
      </Card>
    );
  }

  return (
    <Card>
      <h2 className="mb-4 text-lg font-semibold">Create an account</h2>
      <div className="mb-4 grid grid-cols-2 gap-1 rounded-full bg-surface p-1 text-sm">
        {(["email", "phone"] as const).map((f) => {
          const unavailable = f === "phone" && !PHONE_SIGNUP_AVAILABLE;
          return (
            <button
              key={f}
              type="button"
              onClick={() => setFlow(f)}
              disabled={unavailable}
              title={unavailable ? "Phone sign-up is coming soon" : undefined}
              className={cn(
                "inline-flex items-center justify-center gap-1.5 rounded-full py-1.5 font-medium disabled:cursor-not-allowed disabled:opacity-60",
                flow === f ? "bg-chip text-chip-fg shadow-sm" : "text-muted",
              )}
            >
              {f === "email" ? "Username + email" : "Phone"}
              {unavailable && (
                <span className="rounded-full bg-panel px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wide text-muted ring-1 ring-line">
                  Coming soon
                </span>
              )}
            </button>
          );
        })}
      </div>
      <form className="space-y-4" onSubmit={start}>
        <Field label="Display name">
          <Input value={form.displayName} onChange={update("displayName")} maxLength={64} required />
        </Field>
        {flow === "phone" && (
          <Field label="Phone" hint="International format, e.g. +14155550123">
            <Input value={form.phone} onChange={update("phone")} type="tel" autoComplete="tel" required />
          </Field>
        )}
        <Field label={flow === "email" ? "Username" : "Username (optional)"} hint="3-32 characters: a-z, 0-9, _ and .">
          <Input
            value={form.username}
            onChange={update("username")}
            autoComplete="username"
            pattern="[A-Za-z0-9_.]{3,32}"
            required={flow === "email"}
          />
        </Field>
        <Field label={flow === "email" ? "Email" : "Email (optional)"}>
          <Input value={form.email} onChange={update("email")} type="email" autoComplete="email" required={flow === "email"} />
        </Field>
        <Field label="Password" hint="At least 8 characters">
          <Input
            value={form.password}
            onChange={update("password")}
            type="password"
            autoComplete="new-password"
            minLength={8}
            maxLength={128}
            required
          />
        </Field>
        {error && <Alert>{error}</Alert>}
        <Button type="submit" className="w-full" disabled={busy}>
          {busy && <Spinner />} Send code
        </Button>
      </form>
      <p className="mt-4 text-sm">
        Already have an account?{" "}
        <Link className="text-primary hover:underline" href="/login">
          Log in
        </Link>
      </p>
    </Card>
  );
}
