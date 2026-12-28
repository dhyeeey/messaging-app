"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { Alert, Button, Card, Field, Input, PasswordInput, Spinner } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import { errorMessage } from "@/lib/api/client";
import { useSession } from "@/lib/auth/session";

export default function LoginPage() {
  const { signIn } = useSession();
  const [identifier, setIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      signIn(await authApi.login(identifier.trim(), password));
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card>
      <h2 className="mb-4 text-lg font-semibold">Log in</h2>
      <form className="space-y-4" onSubmit={submit}>
        <Field label="Username or email">
          <Input value={identifier} onChange={(e) => { setIdentifier(e.target.value); setError(null); }} disabled={busy} autoComplete="username" required />
        </Field>
        <Field label="Password">
          <PasswordInput
            value={password}
            onChange={(e) => { setPassword(e.target.value); setError(null); }} disabled={busy}
            autoComplete="current-password"
            required
          />
        </Field>
        {error && <Alert>{error}</Alert>}
        <Button type="submit" className="w-full" disabled={busy}>
          {busy && <Spinner />} Log in
        </Button>
      </form>
      <div className="mt-4 flex justify-between text-sm">
        <Link className="text-primary hover:underline" href="/register">
          Create an account
        </Link>
        <Link className="text-muted hover:underline" href="/forgot-password">
          Forgot password?
        </Link>
      </div>
    </Card>
  );
}
