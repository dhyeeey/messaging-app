"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { CodeStep } from "@/components/code-step";
import { Alert, Button, Card, Field, Input, Spinner } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import { errorMessage } from "@/lib/api/client";

export default function ForgotPasswordPage() {
  const [identifier, setIdentifier] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [challengeId, setChallengeId] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function start(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      setChallengeId((await authApi.forgotPassword(identifier.trim())).challengeId);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  if (done) {
    return (
      <Card>
        <Alert kind="info">Your password was changed and all devices were logged out.</Alert>
        <Link className="mt-4 inline-block text-sm text-primary hover:underline" href="/login">
          Log in
        </Link>
      </Card>
    );
  }

  return (
    <Card>
      <h2 className="mb-4 text-lg font-semibold">Reset your password</h2>
      {challengeId ? (
        <CodeStep
          sentTo="your email"
          submitLabel="Set new password"
          onBack={() => setChallengeId(null)}
          extraFields={
            <Field label="New password" hint="At least 8 characters">
              <Input
                type="password"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                autoComplete="new-password"
                minLength={8}
                maxLength={128}
                required
              />
            </Field>
          }
          onSubmit={async (code) => {
            await authApi.resetPassword(challengeId, code, newPassword);
            setDone(true);
          }}
        />
      ) : (
        <form className="space-y-4" onSubmit={start}>
          <Field label="Username or email">
            <Input value={identifier} onChange={(e) => setIdentifier(e.target.value)} required />
          </Field>
          {error && <Alert>{error}</Alert>}
          <Button type="submit" className="w-full" disabled={busy}>
            {busy && <Spinner />} Send code
          </Button>
        </form>
      )}
      <Link className="mt-4 inline-block text-sm text-muted hover:underline" href="/login">
        Back to log in
      </Link>
    </Card>
  );
}
