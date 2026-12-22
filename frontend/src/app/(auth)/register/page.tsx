"use client";

import Link from "next/link";
import { useContext, useReducer, useState } from "react";
import { Back, Continue, StepTitle, StepTransition } from "@/components/auth/steps";
import { NewPassword, ProfileFields, usernamePattern, type Profile } from "@/components/auth/profile-fields";
import { RegistrationContext } from "@/components/auth/registration-context";
import { CodeStep, maskContact } from "@/components/code-step";
import { Alert, Card, Field, Input, cn } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import { ApiError, errorMessage } from "@/lib/api/client";
import type { ChallengeResponse } from "@/lib/api/types";

type Stage =
  | { step: "email"; back?: boolean }
  | { step: "verify"; challenge: ChallengeResponse }
  | { step: "profile"; proof: string };

type Action = { type: "back" } | { type: "sent"; challenge: ChallengeResponse } | { type: "verified"; proof: string };

function transition(stage: Stage, action: Action): Stage {
  switch (action.type) {
    case "back": return { step: "email", back: true };
    case "sent": return stage.step === "email" ? { step: "verify", challenge: action.challenge } : stage;
    case "verified": return stage.step === "verify" ? { step: "profile", proof: action.proof } : stage;
  }
}

export default function RegisterPage() {
  const complete = useContext(RegistrationContext);
  const [stage, dispatch] = useReducer(transition, { step: "email" });
  const [email, setEmail] = useState("");
  const [profile, setProfile] = useState<Profile>({ username: "", displayName: "" });
  const [password, setPassword] = useState("");
  const [taken, setTaken] = useState(false);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const address = email.trim().toLowerCase();
  const send = () => authApi.registerVerification("EMAIL", address);
  const index = ["email", "verify", "profile"].indexOf(stage.step);

  function back() {
    setError("");
    dispatch({ type: "back" });
  }

  async function submit() {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      if (stage.step === "email") {
        dispatch({ type: "sent", challenge: await send() });
      } else if (stage.step === "profile") {
        complete(await authApi.register({
          email: address, emailChallengeId: stage.proof, password,
          username: profile.username, displayName: profile.displayName.trim(),
        }));
      }
    } catch (e) {
      if (e instanceof ApiError && e.code === "EMAIL_NOT_VERIFIED") back();
      if (e instanceof ApiError && e.code === "USERNAME_TAKEN") setTaken(true);
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card className="overflow-hidden">
      <div className="mb-6 flex items-center gap-3">
        <div className="flex flex-1 gap-1.5" aria-hidden="true">
          {[0, 1, 2].map((n) => <span key={n} className={cn("h-1 flex-1 rounded-full transition-colors",
            index >= n ? "bg-primary" : "bg-line")} />)}
        </div>
        <span aria-live="polite" className="text-xs font-medium tabular-nums text-muted">Step {index + 1} of 3</span>
      </div>
      <StepTransition step={stage.step} back={stage.step === "email" && stage.back}>
        {stage.step === "verify" ? (
          <CodeStep initial={stage.challenge} title="Verify your email" sentTo={maskContact(address)}
            backLabel="Change email" onBack={back} resend={send} confirm={authApi.confirmRegisterCode}
            onVerified={(proof) => dispatch({ type: "verified", proof })} />
        ) : (
          <form className="space-y-5" onSubmit={(e) => { e.preventDefault(); void submit(); }}>
            <fieldset disabled={busy} className="min-w-0 space-y-5">
              {stage.step === "email" ? (
                <>
                  <StepTitle title="Create your account">Enter your email to receive a verification code.</StepTitle>
                  <Field label="Email address">
                    <Input autoFocus autoComplete="email" required maxLength={254} type="email"
                      value={email} onChange={(e) => { setError(""); setEmail(e.target.value); }} />
                  </Field>
                </>
              ) : (
                <>
                  <Back onClick={back}>Change email</Back>
                  <StepTitle title="Set up your profile">Choose how you appear in conversations.</StepTitle>
                  <ProfileFields value={profile} proof={stage.proof} taken={taken}
                    onChange={(next) => { if (next.username !== profile.username) setTaken(false); setError(""); setProfile(next); }} />
                  <NewPassword value={password} onChange={setPassword} />
                </>
              )}
            </fieldset>
            {error && <Alert>{error}</Alert>}
            <Continue busy={busy} disabled={stage.step === "profile" &&
              (!profile.displayName.trim() || !usernamePattern.test(profile.username) || password.length < 8)}>
              {stage.step === "email" ? "Continue" : "Create account"}
            </Continue>
          </form>
        )}
      </StepTransition>
      <p className="mt-6 border-t border-line pt-5 text-center text-sm text-muted">
        Already have an account? <Link className="font-medium text-primary hover:underline" href="/login">Log in</Link>
      </p>
    </Card>
  );
}
