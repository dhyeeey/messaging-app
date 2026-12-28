"use client";

import Link from "next/link";
import { useState } from "react";
import { ResetPassword } from "@/components/auth/reset-password";
import { Alert, Card } from "@/components/ui";

export default function ForgotPasswordPage() {
  const [done, setDone] = useState(false);

  return (
    <Card>
      {done ? <Alert kind="info">Password updated. Sign in again on each device.</Alert>
        : <ResetPassword onDone={() => setDone(true)} />}
      <Link className="mt-4 inline-block text-sm text-muted hover:underline" href="/login">Back to log in</Link>
    </Card>
  );
}
