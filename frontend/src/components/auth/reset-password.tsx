"use client";

import { useState } from "react";
import { CodeStep, maskContact } from "@/components/code-step";
import { NewPassword } from "@/components/auth/profile-fields";
import { authApi } from "@/lib/api/auth";
import type { ChallengeResponse } from "@/lib/api/types";

export function ResetPassword({ initial, identifier, onBack, onDone }: {
  initial: ChallengeResponse;
  identifier: string;
  onBack: () => void;
  onDone: () => void;
}) {
  const [password, setPassword] = useState("");
  return (
    <CodeStep initial={initial} sentTo={identifier.includes("@") ? maskContact(identifier) : "your email"}
      title="Set a new password" backLabel="Back" onBack={onBack} submitLabel="Change password"
      disabled={password.length < 8} resend={() => authApi.forgotPassword(identifier)}
      confirm={(id, code) => authApi.resetPassword(id, code, password)} onVerified={onDone}
      extraFields={<>
        <NewPassword value={password} onChange={setPassword} />
        <p className="text-sm text-muted">Changing your password signs you out on all devices.</p>
      </>} />
  );
}
