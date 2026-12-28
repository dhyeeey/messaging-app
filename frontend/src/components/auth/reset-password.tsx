"use client";

import { useState } from "react";
import { NewPassword } from "@/components/auth/profile-fields";
import { Back, Continue, StepTitle, StepTransition } from "@/components/auth/steps";
import { CodeStep, maskContact } from "@/components/code-step";
import { Alert, Field, Input } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import { errorMessage } from "@/lib/api/client";
import type { ChallengeResponse } from "@/lib/api/types";

export function ResetPassword({ email, onBack, onDone }: {
  email?: string;
  onBack?: () => void;
  onDone: () => void;
}) {
  const [identifier, setIdentifier] = useState(email ?? "");
  const [password, setPassword] = useState("");
  const [challenge, setChallenge] = useState<ChallengeResponse | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const account = identifier.trim();

  async function sendCode() {
    if (busy || !account || password.length < 8) return;
    setBusy(true);
    setError("");
    try {
      setChallenge(await authApi.forgotPassword(account));
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <StepTransition step={challenge ? "verify" : "password"} back={!challenge}>
      {challenge ? (
        <CodeStep initial={challenge} sentTo={account.includes("@") ? maskContact(account) : "your email"}
          title="Confirm your password change" backLabel="Edit details" onBack={() => setChallenge(null)}
          submitLabel="Change password" autoSubmit={false} resend={() => authApi.forgotPassword(account)}
          confirm={(id, code) => authApi.resetPassword(id, code, password)} onVerified={onDone} />
      ) : (
        <form className="space-y-5" onSubmit={(e) => { e.preventDefault(); void sendCode(); }}>
          {onBack && <Back onClick={onBack} disabled={busy}>Account</Back>}
          <StepTitle title="Choose a new password">
            Take your time. The code will go to {email ? maskContact(email) : "the email on your account"}.
          </StepTitle>
          <fieldset className="min-w-0 space-y-4" disabled={busy}>
            {!email && <Field label="Username or email">
              <Input autoComplete="username" required maxLength={320} value={identifier}
                onChange={(e) => { setIdentifier(e.target.value); setError(""); }} />
            </Field>}
            <NewPassword value={password} onChange={setPassword} />
          </fieldset>
          <p className="text-sm text-muted">Changing your password signs you out on all devices.</p>
          {error && <Alert>{error}</Alert>}
          <Continue busy={busy} disabled={!account || password.length < 8}>Send code</Continue>
        </form>
      )}
    </StepTransition>
  );
}
