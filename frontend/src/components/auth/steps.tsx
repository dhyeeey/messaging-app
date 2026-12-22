"use client";

import { AnimatePresence, motion, useIsPresent, useReducedMotion } from "motion/react";
import { ArrowLeft, ArrowRight } from "lucide-react";
import type { ReactNode } from "react";
import { Button, Spinner } from "@/components/ui";

// Prevent clicks on the outgoing form while the next step is mounting.
function ActiveStep({ children }: { children: ReactNode }) {
  const present = useIsPresent();
  return <div inert={!present}>{children}</div>;
}

export function StepTransition({ step, back = false, children }: {
  step: string;
  back?: boolean;
  children: ReactNode;
}) {
  const reduced = useReducedMotion();
  const distance = reduced ? 0 : back ? -28 : 28;
  return (
    <motion.div layout={reduced ? false : "size"} transition={{ duration: 0.22 }}>
      <AnimatePresence initial={false} mode="wait" custom={distance}>
        <motion.div
          key={step}
          custom={distance}
          variants={{
            enter: (x: number) => ({ x, opacity: 0 }),
            active: { x: 0, opacity: 1 },
            leave: (x: number) => ({ x: -x, opacity: 0 }),
          }}
          initial="enter"
          animate="active"
          exit="leave"
          transition={{ duration: reduced ? 0 : 0.13, ease: "easeOut" }}
        >
          <ActiveStep>{children}</ActiveStep>
        </motion.div>
      </AnimatePresence>
    </motion.div>
  );
}

export function StepTitle({ title, children }: { title: string; children: ReactNode }) {
  return (
    <header className="space-y-2">
      <h2 className="text-2xl font-semibold tracking-tight text-fg">{title}</h2>
      <p className="text-sm leading-relaxed text-muted">{children}</p>
    </header>
  );
}

export function Back({ onClick, disabled, children }: {
  onClick: () => void; disabled?: boolean; children: ReactNode;
}) {
  return (
    <button type="button" onClick={onClick} disabled={disabled}
      className="inline-flex cursor-pointer items-center gap-2 text-sm font-medium text-primary hover:underline disabled:opacity-50">
      <ArrowLeft className="size-4" />{children}
    </button>
  );
}

export function Continue({ busy, disabled, children }: {
  busy: boolean; disabled?: boolean; children: ReactNode;
}) {
  return (
    <Button className="min-h-11 w-full cursor-pointer" type="submit" disabled={busy || disabled}>
      {busy ? <Spinner /> : children}
      {!busy && <ArrowRight className="size-4" />}
    </Button>
  );
}
