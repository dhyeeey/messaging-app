"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { EMPTY_PHONE, PhoneInput, phoneToE164, type PhoneValue } from "@/components/phone-input";
import { Alert, Button, Card, Field, Input, PasswordInput, Spinner } from "@/components/ui";
import { VerifiableField } from "@/components/verifiable-field";
import { authApi } from "@/lib/api/auth";
import { ApiError, errorMessage } from "@/lib/api/client";
import { useSession } from "@/lib/auth/session";

const EMAIL_PATTERN = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

/** A confirmed sign-up code for one exact value; editing the value makes it stale. */
interface Proof {
  value: string;
  challengeId: string;
}

/** One sign-up form (D62): email always verified, phone optional but verified when given. */
export default function RegisterPage() {
  const { signIn } = useSession();
  const [form, setForm] = useState({ displayName: "", username: "", email: "", password: "" });
  const [phone, setPhone] = useState<PhoneValue>(EMPTY_PHONE);
  const [emailProof, setEmailProof] = useState<Proof | null>(null);
  const [phoneProof, setPhoneProof] = useState<Proof | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const update = (key: keyof typeof form) => (e: { target: { value: string } }) =>
    setForm((f) => ({ ...f, [key]: e.target.value }));

  const email = form.email.trim().toLowerCase();
  const emailValid = EMAIL_PATTERN.test(email);
  const emailVerified = emailProof?.value === email;

  const phoneEntered = phone.digits !== "";
  const phoneE164 = phoneToE164(phone);
  const phoneVerified = phoneE164 !== null && phoneProof?.value === phoneE164;

  const ready = emailVerified && (!phoneEntered || phoneVerified);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!emailProof || !ready) return;
    setBusy(true);
    setError(null);
    try {
      signIn(
        await authApi.register({
          displayName: form.displayName.trim(),
          username: form.username.trim(),
          email,
          emailChallengeId: emailProof.challengeId,
          phone: phoneVerified ? (phoneE164 ?? undefined) : undefined,
          phoneChallengeId: phoneVerified ? phoneProof?.challengeId : undefined,
          password: form.password,
        }),
      );
    } catch (e) {
      if (e instanceof ApiError && e.code === "EMAIL_NOT_VERIFIED") setEmailProof(null);
      if (e instanceof ApiError && e.code === "PHONE_NOT_VERIFIED") setPhoneProof(null);
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card>
      <h2 className="mb-4 text-lg font-semibold">Create an account</h2>
      <form className="space-y-4" onSubmit={submit}>
        <Field label="Display name">
          <Input value={form.displayName} onChange={update("displayName")} maxLength={64} required />
        </Field>
        <Field label="Username" hint="3-32 characters: a-z, 0-9, _ and . (at least one letter)">
          <Input
            value={form.username}
            onChange={update("username")}
            autoComplete="username"
            pattern="(?=.*[A-Za-z])[A-Za-z0-9_.]{3,32}"
            maxLength={32}
            required
          />
        </Field>
        <VerifiableField
          label="Email"
          value={email}
          verified={emailVerified}
          canSend={emailValid}
          sentTo={email}
          sendCode={() => authApi.registerVerification("EMAIL", email)}
          confirmCode={authApi.confirmRegisterCode}
          onVerified={(challengeId) => setEmailProof({ value: email, challengeId })}
        >
          <Input value={form.email} onChange={update("email")} type="email" autoComplete="email" maxLength={254} required />
        </VerifiableField>
        <VerifiableField
          label="Phone (optional)"
          hint="You can also add it later in Settings."
          value={phoneE164 ?? ""}
          verified={phoneVerified}
          canSend={phoneE164 !== null}
          sentTo={phoneE164 ?? ""}
          sendCode={() => authApi.registerVerification("PHONE", phoneE164!)}
          confirmCode={authApi.confirmRegisterCode}
          onVerified={(challengeId) => setPhoneProof({ value: phoneE164!, challengeId })}
        >
          <PhoneInput value={phone} onChange={setPhone} />
        </VerifiableField>
        <Field label="Password" hint="At least 8 characters">
          <PasswordInput
            value={form.password}
            onChange={update("password")}
            autoComplete="new-password"
            minLength={8}
            maxLength={128}
            required
          />
        </Field>
        {error && <Alert>{error}</Alert>}
        <Button type="submit" className="w-full cursor-pointer" disabled={busy || !ready}>
          {busy && <Spinner />} Create account
        </Button>
        {!ready && (
          <p className="text-center text-xs text-muted">
            {!emailVerified ? "Verify your email to continue." : "Verify your phone number, or clear it to continue."}
          </p>
        )}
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
