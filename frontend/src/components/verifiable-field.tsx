"use client";

import { CircleCheck } from "lucide-react";
import { useEffect, useState, type ReactNode } from "react";
import { Alert, Button, Input, Spinner } from "@/components/ui";
import { errorMessage } from "@/lib/api/client";

const RESEND_COOLDOWN_SECONDS = 30;

/**
 * A field (email or phone) verified in place with a 6-digit code: Verify sends the code, the code input appears
 * under the field, and a confirmed code marks the field Verified. Changing {@link value} drops any pending code.
 * Shared by sign-up and Settings, which pass their own send / confirm calls.
 */
export function VerifiableField({
  label,
  hint,
  value,
  verified,
  canSend,
  sentTo,
  sendCode,
  confirmCode,
  onVerified,
  children,
}: {
  label: string;
  hint?: string;
  /** Normalized value being verified; a change resets the pending code. */
  value: string;
  verified: boolean;
  canSend: boolean;
  sentTo: string;
  sendCode: () => Promise<{ challengeId: string }>;
  confirmCode: (challengeId: string, code: string) => Promise<void>;
  onVerified: (challengeId: string) => void;
  children: ReactNode;
}) {
  const [challengeId, setChallengeId] = useState<string | null>(null);
  const [code, setCode] = useState("");
  const [busy, setBusy] = useState<"send" | "confirm" | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [cooldown, setCooldown] = useState(0);
  const [trackedValue, setTrackedValue] = useState(value);

  if (trackedValue !== value) {
    setTrackedValue(value);
    setChallengeId(null);
    setCode("");
    setError(null);
  }

  useEffect(() => {
    if (cooldown <= 0) return;
    const timer = setTimeout(() => setCooldown((seconds) => seconds - 1), 1000);
    return () => clearTimeout(timer);
  }, [cooldown]);

  async function send() {
    setBusy("send");
    setError(null);
    try {
      const result = await sendCode();
      setChallengeId(result.challengeId);
      setCode("");
      setCooldown(RESEND_COOLDOWN_SECONDS);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(null);
    }
  }

  async function confirm() {
    if (!challengeId || code.length !== 6) return;
    setBusy("confirm");
    setError(null);
    try {
      await confirmCode(challengeId, code);
      setChallengeId(null);
      setCode("");
      onVerified(challengeId);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(null);
    }
  }

  return (
    <div className="space-y-1.5">
      <span className="block text-sm font-medium text-fg/80">{label}</span>
      <div className="flex items-stretch gap-2">
        <div className="min-w-0 flex-1">{children}</div>
        {verified ? (
          <span className="inline-flex shrink-0 items-center gap-1 px-2 text-sm font-medium text-primary">
            <CircleCheck className="size-4" /> Verified
          </span>
        ) : (
          !challengeId && (
            <Button
              type="button"
              variant="secondary"
              className="shrink-0 cursor-pointer"
              disabled={!canSend || busy !== null}
              onClick={() => void send()}
            >
              {busy === "send" && <Spinner />} Verify
            </Button>
          )
        )}
      </div>
      {hint && !challengeId && <span className="block text-xs text-muted">{hint}</span>}

      {challengeId && !verified && (
        <div className="space-y-2 rounded-xl bg-surface p-3">
          <p className="text-xs text-muted">
            Enter the 6-digit code sent to <span className="font-medium text-fg">{sentTo}</span>.
            {process.env.NODE_ENV === "development" && (
              <>
                {" "}
                Local development: codes land in{" "}
                <a className="font-medium underline" href="http://localhost:8025" target="_blank" rel="noreferrer">
                  Mailpit
                </a>
                .
              </>
            )}
          </p>
          <div className="flex gap-2">
            <Input
              aria-label={`${label} verification code`}
              value={code}
              onChange={(e) => setCode(e.target.value.replace(/\D/g, "").slice(0, 6))}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  void confirm();
                }
              }}
              inputMode="numeric"
              autoComplete="one-time-code"
              placeholder="123456"
              autoFocus
            />
            <Button
              type="button"
              className="shrink-0 cursor-pointer"
              disabled={code.length !== 6 || busy !== null}
              onClick={() => void confirm()}
            >
              {busy === "confirm" && <Spinner />} Confirm
            </Button>
          </div>
          <button
            type="button"
            className="cursor-pointer text-xs text-primary hover:underline disabled:cursor-not-allowed disabled:text-muted disabled:no-underline"
            disabled={cooldown > 0 || busy !== null}
            onClick={() => void send()}
          >
            {cooldown > 0 ? `Resend code in ${cooldown}s` : "Resend code"}
          </button>
        </div>
      )}
      {error && <Alert>{error}</Alert>}
    </div>
  );
}
