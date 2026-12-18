import { Lock } from "lucide-react";

/**
 * Empty right pane when no chat is open — flat WA Web intro (no elevated card).
 * Calling-promo / Meta AI empty chrome from current WA is intentionally not copied.
 */
export default function ChatsIndex() {
  return (
    <div className="relative flex h-full flex-col items-center justify-center bg-shell px-10 text-center">
      <div className="flex max-w-[460px] flex-col items-center">
        <svg
          aria-hidden
          viewBox="0 0 360 200"
          className="mb-6 h-auto w-full max-w-[320px] text-muted/40"
          fill="none"
        >
          <rect x="70" y="36" width="220" height="128" rx="10" stroke="currentColor" strokeWidth="3" />
          <rect x="88" y="54" width="184" height="92" rx="4" stroke="currentColor" strokeWidth="2.5" />
          <circle cx="180" cy="100" r="22" stroke="currentColor" strokeWidth="2.5" />
          <path d="M168 100h24M180 88v24" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" />
        </svg>
        <h2 className="text-[32px] font-light leading-tight text-fg">Messaging for Web</h2>
        <p className="mt-3.5 text-[14px] leading-[20px] text-muted">
          Send and receive messages without keeping your phone online.
          <br />
          Use Messaging on up to 4 linked devices and 1 phone at the same time.
        </p>
      </div>
      <div className="absolute inset-x-0 bottom-10 flex items-center justify-center gap-2 text-[13px] text-muted">
        <Lock className="size-3.5 shrink-0" strokeWidth={2} />
        <span>Server-side messaging for this POC. End-to-end encryption is deferred.</span>
      </div>
      <div className="pointer-events-none absolute inset-x-0 bottom-0 h-[6px] bg-primary" aria-hidden />
    </div>
  );
}
