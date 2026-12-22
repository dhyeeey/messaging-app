"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { CircleCheck } from "lucide-react";
import { useState } from "react";
import { ContactFlow } from "@/components/auth/contact-flow";
import { ProfileFields, usernamePattern, type Profile } from "@/components/auth/profile-fields";
import { ResetPassword } from "@/components/auth/reset-password";
import { Back, Continue, StepTitle, StepTransition } from "@/components/auth/steps";
import { maskContact } from "@/components/code-step";
import { Alert, Avatar, Button, Card, Spinner } from "@/components/ui";
import { authApi } from "@/lib/api/auth";
import { ApiError, errorMessage, getSessionSnapshot } from "@/lib/api/client";
import type { ChallengeResponse } from "@/lib/api/types";
import { useSession } from "@/lib/auth/session";

type Editor = "overview" | "profile" | "email" | "phone" | "remove" | "password";

export function Account() {
  const { user, signIn, dropSession } = useSession();
  const queryClient = useQueryClient();
  const queryKey = ["me", user?.id] as const;
  const me = useQuery({ queryKey, queryFn: authApi.me });
  const [editor, setEditor] = useState<Editor>("overview");
  const [draft, setDraft] = useState<Profile>({ username: "", displayName: "" });
  const [reset, setReset] = useState<ChallengeResponse | null>(null);
  const [error, setError] = useState("");
  const [taken, setTaken] = useState(false);
  const [saved, setSaved] = useState("");
  const [busy, setBusy] = useState(false);

  function open(next: Editor) {
    setEditor(next);
    setError("");
    setSaved("");
    setTaken(false);
    setReset(null);
  }

  function done(message: string) {
    open("overview");
    setSaved(message);
    void queryClient.invalidateQueries({ queryKey });
  }

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError("");
    try {
      await action();
    } catch (e) {
      setTaken(e instanceof ApiError && e.code === "USERNAME_TAKEN");
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  async function saveProfile() {
    const updated = { ...draft, displayName: draft.displayName.trim() };
    await authApi.updateProfile(updated.displayName, updated.username);
    const snapshot = getSessionSnapshot();
    if (snapshot && snapshot.user.id === user?.id) {
      signIn({ ...snapshot, user: { ...snapshot.user, ...updated } });
    }
    done("Profile updated.");
  }

  if (me.isLoading) return <Spinner />;
  if (!me.data) return <Alert>{errorMessage(me.error)}</Alert>;
  const { email, phone, username, displayName, id } = me.data;
  const cancel = () => open("overview");

  return (
    <Card className="account-card mx-auto max-w-lg overflow-hidden">
      <StepTransition step={editor} back={editor === "overview"}>
        {editor === "overview" && (
          <div className="space-y-5">
            <div className="flex items-center gap-3">
              <Avatar name={displayName} seed={id} />
              <div className="min-w-0 flex-1">
                <h3 className="truncate text-lg font-semibold">{displayName}</h3>
                <p className="truncate text-sm text-muted">@{username}</p>
              </div>
              <Button variant="secondary" onClick={() => { setDraft({ username, displayName }); open("profile"); }}>Edit</Button>
            </div>
            {saved && <Alert kind="info">{saved}</Alert>}
            <h3 className="text-xs font-semibold uppercase tracking-wider text-muted">Contact information</h3>
            {(["email", "phone"] as const).map((kind) => {
              const value = kind === "email" ? email : phone;
              const label = kind === "email" ? "Email" : "Phone number";
              return (
                <div key={kind} className="flex items-center justify-between gap-2 border-b border-line pb-4">
                  <div className="min-w-0 space-y-1">
                    <div className="font-medium">{label}</div>
                    <p className="break-all text-sm text-muted">{value ? maskContact(value) : "Not added"}</p>
                    {value && <span className="flex items-center gap-1 text-xs text-primary"><CircleCheck className="size-3.5" />Verified</span>}
                  </div>
                  <div className="flex shrink-0 flex-col gap-2">
                    <button className="cursor-pointer text-sm font-medium text-primary" onClick={() => open(kind)}
                      aria-label={`${value ? "Change" : "Add"} ${label.toLowerCase()}`}>{value ? "Change" : "Add"}</button>
                    {kind === "phone" && phone && email && (
                      <button className="cursor-pointer text-sm text-red-600 dark:text-red-400" onClick={() => open("remove")}>
                        Remove
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
            <h3 className="text-xs font-semibold uppercase tracking-wider text-muted">Security</h3>
            <Button variant="secondary" disabled={busy || !email} onClick={() => void run(async () => {
              if (!email) return;
              const challenge = await authApi.forgotPassword(email);
              open("password");
              setReset(challenge);
            })}>{busy && <Spinner />} Change password</Button>
          </div>
        )}
        {editor === "password" && reset && email && (
          <ResetPassword identifier={email} initial={reset} onBack={cancel} onDone={dropSession} />
        )}
        {editor === "profile" && (
          <form className="space-y-5" onSubmit={(e) => { e.preventDefault(); void run(saveProfile); }}>
            <Back onClick={cancel} disabled={busy}>Account</Back>
            <StepTitle title="Edit profile">Your name and username are visible to other users.</StepTitle>
            <fieldset className="min-w-0 space-y-4" disabled={busy}>
              <ProfileFields value={draft} taken={taken}
                onChange={(value) => { if (value.username !== draft.username) setTaken(false); setDraft(value); setError(""); }} />
            </fieldset>
            <Continue busy={busy} disabled={!usernamePattern.test(draft.username) || !draft.displayName.trim()}>Save changes</Continue>
          </form>
        )}
        {(editor === "email" || editor === "phone") && (
          <ContactFlow kind={editor} current={editor === "email" ? email : phone} onCancel={cancel}
            onDone={() => done(editor === "email" ? "Email verified and saved." : "Phone number verified and saved.")} />
        )}
        {editor === "remove" && phone && (
          <div className="space-y-5">
            <Back onClick={cancel} disabled={busy}>Cancel</Back>
            <StepTitle title="Remove phone number?">
              This removes {maskContact(phone)} from your account. Adding it again requires verification.
            </StepTitle>
            <Button variant="danger" disabled={busy} onClick={() => void run(async () => {
              await authApi.removePhone();
              done("Phone number removed.");
            })}>{busy && <Spinner />} Remove phone number</Button>
          </div>
        )}
        {error && <div className="mt-4"><Alert>{error}</Alert></div>}
      </StepTransition>
    </Card>
  );
}
