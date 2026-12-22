"use client";

import { motion, useReducedMotion } from "motion/react";
import { useState } from "react";
import { CircleCheck } from "lucide-react";
import { CodeStep, maskContact } from "@/components/code-step";
import { Back, Continue, StepTitle, StepTransition } from "@/components/auth/steps";
import { PhoneInput, phoneFromE164, phoneToE164 } from "@/components/phone-input";
import { Alert, Field, Input } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import type { ChallengeResponse } from "@/lib/api/types";
import { errorMessage } from "@/lib/api/client";

export function ContactFlow({ kind, current, onboarding = false, onDone, onCancel }: {
  kind: "email" | "phone";
  current: string | null;
  onboarding?: boolean;
  onDone: () => void;
  onCancel: () => void;
}) {
  const reduced = useReducedMotion();
  const [phone, setPhone] = useState(() => phoneFromE164(current));
  const [email, setEmail] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [pending, setPending] = useState<{ target: string; challenge: ChallengeResponse } | null>(null);
  const sms = kind === "phone";
  const contact = sms ? "phone number" : "email address";
  const target = sms ? phoneToE164(phone) : email.trim().toLowerCase();
  const send = sms ? authApi.addPhone : authApi.addEmail;

  async function start() {
    if (busy) return;
    if (!target || (!sms && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(target))) {
      setError(`Enter a valid ${contact}.`);
      return;
    }
    if (target === current) {
      setError(`This ${contact} is already verified.`);
      return;
    }
    setBusy(true);
    setError("");
    try {
      setPending({ target, challenge: await send(target) });
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <StepTransition step={pending ? "verify" : "entry"} back={!pending}>
      {pending ? (
        <CodeStep title={`Verify your ${contact}`} sentTo={maskContact(pending.target)}
          backLabel={`Change ${contact}`} onBack={() => setPending(null)}
          initial={pending.challenge} resend={() => send(pending.target)}
          confirm={authApi.verifyIdentity} onVerified={onDone}
          skip={onboarding ? onCancel : undefined} submitLabel="Verify and continue" />
      ) : (
        <form className="space-y-5" onSubmit={(e) => { e.preventDefault(); void start(); }}>
          {onboarding ? (
            <motion.div initial={reduced ? false : { opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.24 }} role="status" className="flex items-center gap-2 text-sm font-medium text-primary">
              <CircleCheck className="size-5" /> Account created
            </motion.div>
          ) : <Back onClick={onCancel} disabled={busy}>Account</Back>}
          <StepTitle title={`${current ? "Change your" : "Add a"} ${contact}`}>
            {onboarding ? "This is optional. Verify your number now or add it later in Settings → Account."
              : current ? `Your current ${contact} stays active until you verify the new one.`
                : "Enter your number to receive a verification code."}
          </StepTitle>
          <fieldset disabled={busy} onChange={() => setError("")}>
            {sms ? (
              <>
                <label className="mb-2 block text-sm font-medium" htmlFor="contact-phone">Phone number</label>
                <PhoneInput id="contact-phone" value={phone} onChange={setPhone} />
              </>
            ) : (
              <Field label="New email address">
                <Input autoFocus type="email" required maxLength={254} value={email}
                  autoComplete="email" onChange={(e) => setEmail(e.target.value)} />
              </Field>
            )}
          </fieldset>
          {error && <Alert>{error}</Alert>}
          <Continue busy={busy}>Send verification code</Continue>
          {onboarding && (
            <button type="button" className="w-full cursor-pointer py-1 text-sm font-medium text-primary hover:underline"
              disabled={busy} onClick={onCancel}>Skip for now</button>
          )}
        </form>
      )}
    </StepTransition>
  );
}
