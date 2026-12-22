"use client";

import Link from "next/link";
import { useState } from "react";
import { ResetPassword } from "@/components/auth/reset-password";
import { Continue, StepTitle } from "@/components/auth/steps";
import { Alert, Card, Field, Input } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import type { ChallengeResponse } from "@/lib/api/types";
import { errorMessage } from "@/lib/api/client";

export default function ForgotPasswordPage() {
  const [identifier, setIdentifier] = useState("");
  const [challenge, setChallenge] = useState<ChallengeResponse | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);

  async function start() {
    setBusy(true);
    setError("");
    try {
      setChallenge(await authApi.forgotPassword(identifier.trim()));
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card>
      {done ? <Alert kind="info">Password updated. Sign in again on each device.</Alert>
        : challenge ? <ResetPassword initial={challenge} identifier={identifier.trim()}
          onBack={() => setChallenge(null)} onDone={() => setDone(true)} />
        : (
          <form className="space-y-5" onSubmit={(e) => { e.preventDefault(); void start(); }}>
            <StepTitle title="Reset your password">We’ll send a code to the email on your account.</StepTitle>
            <Field label="Username or email">
              <Input autoComplete="username" value={identifier} disabled={busy} onChange={(e) => setIdentifier(e.target.value)} required />
            </Field>
            {error && <Alert>{error}</Alert>}
            <Continue busy={busy}>Send code</Continue>
          </form>
        )}
      <Link className="mt-4 inline-block text-sm text-muted hover:underline" href="/login">Back to log in</Link>
    </Card>
  );
}
