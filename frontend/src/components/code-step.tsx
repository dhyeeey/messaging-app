"use client";

import { useState, type FormEvent, type ReactNode } from "react";
import { Alert, Button, Field, Input, Spinner } from "@/components/ui";
import { errorMessage } from "@/lib/api/client";

/** Six-digit verification code entry, shared by sign-up and password reset. */
export function CodeStep({
  sentTo,
  submitLabel,
  extraFields,
  onSubmit,
  onBack,
}: {
  sentTo: string;
  submitLabel: string;
  extraFields?: ReactNode;
  onSubmit: (code: string) => Promise<void>;
  onBack: () => void;
}) {
  const [code, setCode] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await onSubmit(code);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="space-y-4" onSubmit={submit}>
      <Alert kind="info">
        We sent a 6-digit code to {sentTo}. Check your inbox, and the spam folder if it does not arrive.
        {process.env.NODE_ENV === "development" && (
          <>
            {" "}
            Local development: open the Mailpit inbox at{" "}
            <a className="font-medium underline" href="http://localhost:8025" target="_blank" rel="noreferrer">
              localhost:8025
            </a>
            .
          </>
        )}
      </Alert>
      <Field label="Verification code">
        <Input
          value={code}
          onChange={(e) => setCode(e.target.value.replace(/\D/g, "").slice(0, 6))}
          inputMode="numeric"
          autoComplete="one-time-code"
          pattern="\d{6}"
          required
        />
      </Field>
      {extraFields}
      {error && <Alert>{error}</Alert>}
      <div className="flex gap-2">
        <Button type="button" variant="secondary" onClick={onBack} disabled={busy}>
          Back
        </Button>
        <Button type="submit" className="flex-1" disabled={busy || code.length !== 6}>
          {busy && <Spinner />} {submitLabel}
        </Button>
      </div>
    </form>
  );
}
