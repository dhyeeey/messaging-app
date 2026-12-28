"use client";

import { CircleCheck } from "lucide-react";
import { motion, useReducedMotion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Back, Continue, StepTitle } from "@/components/auth/steps";
import { Alert, cn } from "@/components/ui";
import { ApiError, errorMessage } from "@/lib/api/client";
import type { ChallengeResponse } from "@/lib/api/types";

export function maskContact(value: string) {
  const at = value.lastIndexOf("@");
  return at < 0 ? "••• ••• " + value.slice(-4) : value.slice(0, 1) + "•••" + value.slice(at);
}

export function CodeStep({ initial, title, sentTo, backLabel, onBack, resend, confirm, onVerified,
  skip, autoSubmit = true, submitLabel = "Verify" }: {
  initial: ChallengeResponse;
  title: string;
  sentTo: string;
  backLabel: string;
  onBack: () => void;
  resend: () => Promise<ChallengeResponse>;
  confirm: (id: string, code: string) => Promise<void>;
  onVerified: (id: string) => void;
  skip?: () => void;
  autoSubmit?: boolean;
  submitLabel?: string;
}) {
  const [challenge, setChallenge] = useState(initial);
  const [code, setCode] = useState("");
  const [status, setStatus] = useState<"idle" | "sending" | "verifying" | "verified">("idle");
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [resendAt, setResendAt] = useState(() => Date.now() + 30000);
  const [now, setNow] = useState(Date.now);
  const input = useRef<HTMLInputElement>(null);
  const locked = useRef(false);
  const reduced = useReducedMotion();
  const busy = status !== "idle";
  const cooldown = Math.ceil((resendAt - now) / 1000);
  const [serverExpired, setServerExpired] = useState(false);
  const deadline = Date.parse(challenge.expiresAt);
  const remaining = Math.ceil((deadline - now) / 1000);
  const expired = serverExpired || remaining <= 0;

  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(id);
  }, []);

  async function verify(value: string) {
    if (locked.current || value.length !== 6 || expired) return;
    if (Date.now() >= deadline) {
      setNow(Date.now());
      return;
    }
    locked.current = true;
    setStatus("verifying");
    setError("");
    try {
      await confirm(challenge.challengeId, value);
    } catch (e) {
      locked.current = false;
      setStatus("idle");
      setCode("");
      setAttempt((n) => n + 1);
      if (e instanceof ApiError && e.code === "CODE_EXPIRED") setServerExpired(true);
      else setError(errorMessage(e));
      input.current?.focus();
      return;
    }
    setStatus("verified");
    setCode("");
    if (!reduced) await new Promise((resolve) => setTimeout(resolve, 320));
    onVerified(challenge.challengeId);
  }

  async function sendAgain() {
    if (locked.current || Date.now() < resendAt) return;
    locked.current = true;
    setStatus("sending");
    setError("");
    try {
      setChallenge(await resend());
      setServerExpired(false);
      setResendAt(Date.now() + 30000);
      setNow(Date.now());
      setCode("");
      input.current?.focus();
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      locked.current = false;
      setStatus("idle");
    }
  }

  function enter(raw: string) {
    if (locked.current || expired) return;
    const next = raw.replace(/\D/g, "").slice(0, 6);
    setError("");
    setCode(next);
    if (autoSubmit && next.length === 6) void verify(next);
  }

  return (
    <form className="space-y-5" onSubmit={(e) => { e.preventDefault(); void verify(code); }}>
      <Back onClick={onBack} disabled={busy}>{backLabel}</Back>
      <StepTitle title={title}>
        Enter the 6-digit code sent to <strong className="break-all font-medium text-fg">{sentTo}</strong>.
      </StepTitle>
      <div className="relative">
        <input ref={input} autoFocus autoComplete="one-time-code" inputMode="numeric" type="text"
          aria-label="Verification code" aria-invalid={!!error || expired} value={code} readOnly={busy || expired}
          onChange={(e) => enter(e.target.value)}
          onPaste={(e) => { e.preventDefault(); enter(e.clipboardData.getData("text")); }}
          className="peer absolute inset-0 z-10 size-full cursor-text opacity-0" />
        <motion.div key={attempt} aria-hidden="true"
          animate={attempt && !reduced ? { x: [0, -5, 5, -3, 3, 0] } : { x: 0 }}
          transition={{ duration: 0.24 }}
          className="grid grid-cols-6 gap-1.5 peer-focus:[&_.active-digit]:border-primary peer-focus:[&_.active-digit]:ring-2 peer-focus:[&_.active-digit]:ring-primary/20">
          {Array.from({ length: 6 }, (_, i) => (
            <span key={i} className={cn("flex h-12 items-center justify-center rounded-xl border bg-panel text-xl font-semibold tabular-nums",
              i === Math.min(code.length, 5) && "active-digit", error ? "border-red-500" : "border-line")}>
              {code[i]}
            </span>
          ))}
        </motion.div>
      </div>
      {!expired && status !== "verified" && (
        <p role="timer" className="text-sm tabular-nums text-muted">
          Code expires in {Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, "0")}
        </p>
      )}
      {error && <Alert>{error}</Alert>}
      {expired && !busy && <Alert>Code expired. Request a new code to continue.</Alert>}
      {status === "verified" ? (
        <motion.div role="status" initial={{ scale: reduced ? 1 : 0.92 }} animate={{ scale: 1 }}
          className="flex h-11 items-center justify-center gap-2 text-primary"><CircleCheck /> Verified</motion.div>
      ) : (
        <Continue busy={status === "verifying"} disabled={busy || expired || code.length !== 6}>
          {submitLabel}
        </Continue>
      )}
      <div className="flex flex-wrap items-center justify-between gap-3 text-sm">
        <button type="button" disabled={busy || cooldown > 0} onClick={sendAgain}
          className="cursor-pointer text-primary disabled:cursor-default disabled:text-muted">
          {status === "sending" ? "Sending…" : cooldown > 0 ? `Resend code in 0:${String(cooldown).padStart(2, "0")}` : "Resend code"}
        </button>
        {skip && <button type="button" className="cursor-pointer font-medium text-primary" disabled={busy} onClick={skip}>Skip for now</button>}
      </div>
      {process.env.NODE_ENV === "development" && process.env.NEXT_PUBLIC_MAILPIT_URL && (
        <a className="block text-xs text-muted underline" href={process.env.NEXT_PUBLIC_MAILPIT_URL} target="_blank" rel="noreferrer">
          Open Mailpit inbox
        </a>
      )}
    </form>
  );
}
