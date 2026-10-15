"use client";

import { Users } from "lucide-react";
import {
  useEffect,
  useRef,
  useState,
  type ButtonHTMLAttributes,
  type InputHTMLAttributes,
  type ReactNode,
  type RefObject,
} from "react";

export function cn(...classes: Array<string | false | null | undefined>): string {
  return classes.filter(Boolean).join(" ");
}

type ButtonVariant = "primary" | "secondary" | "ghost" | "danger";

const buttonVariants: Record<ButtonVariant, string> = {
  primary: "bg-primary text-primary-fg hover:bg-primary-strong disabled:opacity-50",
  secondary: "bg-panel text-fg ring-1 ring-line hover:bg-hover disabled:text-muted",
  ghost: "text-fg hover:bg-hover disabled:text-muted",
  danger: "bg-red-600 text-white hover:bg-red-700 disabled:opacity-50",
};

export function Button({
  variant = "primary",
  className,
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: ButtonVariant }) {
  return (
    <button
      className={cn(
        "inline-flex items-center justify-center gap-2 rounded-full px-5 py-2 text-sm font-medium transition-colors",
        "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary disabled:cursor-not-allowed",
        buttonVariants[variant],
        className,
      )}
      {...props}
    />
  );
}

export function IconButton({
  label,
  className,
  children,
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { label: string; children: ReactNode }) {
  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      className={cn(
        "inline-flex size-10 shrink-0 items-center justify-center rounded-full text-muted transition-colors hover:bg-hover",
        "focus-visible:outline-2 focus-visible:outline-primary disabled:opacity-50",
        className,
      )}
      {...props}
    >
      {children}
    </button>
  );
}

export function Input({ className, ...props }: InputHTMLAttributes<HTMLInputElement>) {
  return (
    <input
      className={cn(
        "block w-full rounded-lg border border-line bg-panel px-3 py-2 text-sm text-fg",
        "placeholder:text-muted focus:border-primary focus:outline-none focus:ring-2 focus:ring-primary/30",
        className,
      )}
      {...props}
    />
  );
}

export function Field({ label, hint, children }: { label: string; hint?: string; children: ReactNode }) {
  return (
    <label className="block space-y-1.5">
      <span className="text-sm font-medium text-fg/80">{label}</span>
      {children}
      {hint && <span className="block text-xs text-muted">{hint}</span>}
    </label>
  );
}

export function Alert({ kind = "error", children }: { kind?: "error" | "info"; children: ReactNode }) {
  return (
    <div
      role={kind === "error" ? "alert" : "status"}
      className={cn(
        "rounded-lg px-3 py-2 text-sm",
        kind === "error"
          ? "bg-red-50 text-red-700 ring-1 ring-red-200 dark:bg-red-950/40 dark:text-red-300 dark:ring-red-900"
          : "bg-chip text-chip-fg",
      )}
    >
      {children}
    </div>
  );
}

export function Card({ className, children }: { className?: string; children: ReactNode }) {
  return <div className={cn("rounded-2xl bg-panel p-6 shadow-sm ring-1 ring-line", className)}>{children}</div>;
}

export function Spinner({ className }: { className?: string }) {
  return (
    <span
      aria-label="Loading"
      className={cn("inline-block size-4 animate-spin rounded-full border-2 border-current border-r-transparent", className)}
    />
  );
}

const AVATAR_TONES = [
  "bg-[#ffd7c2] text-[#a3420c] dark:bg-[#5c2a12] dark:text-[#ffd7c2]",
  "bg-[#d7e8ff] text-[#1f5fbf] dark:bg-[#173a6b] dark:text-[#d7e8ff]",
  "bg-[#d9fdd3] text-[#15603e] dark:bg-[#103529] dark:text-[#d9fdd3]",
  "bg-[#f4d7ff] text-[#8a2bb0] dark:bg-[#4a1a5e] dark:text-[#f4d7ff]",
  "bg-[#fff0bf] text-[#8a6100] dark:bg-[#4d3b00] dark:text-[#fff0bf]",
  "bg-[#ffd6de] text-[#b4234a] dark:bg-[#5e1426] dark:text-[#ffd6de]",
];

export function hashString(value: string): number {
  let hash = 0;
  for (let i = 0; i < value.length; i++) {
    hash = (hash * 31 + value.charCodeAt(i)) | 0;
  }
  return Math.abs(hash);
}

/** Initials (or a group icon) on a tone picked from {@code seed}, so a chat keeps its color. */
export function Avatar({
  name,
  seed,
  group = false,
  className,
}: {
  name: string;
  seed?: string;
  group?: boolean;
  className?: string;
}) {
  const initials = name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase() ?? "")
    .join("");
  const tone = AVATAR_TONES[hashString(seed ?? name) % AVATAR_TONES.length];
  return (
    <span
      aria-hidden
      className={cn(
        "inline-flex size-12 shrink-0 select-none items-center justify-center rounded-full text-base font-semibold",
        tone,
        className,
      )}
    >
      {group ? <Users className="size-1/2" /> : initials || "?"}
    </span>
  );
}

export interface MenuItem {
  label: string;
  icon?: ReactNode;
  danger?: boolean;
  onSelect: () => void;
}

/** A small dropdown that closes on outside click, Escape or selection. */
export function Menu({
  label,
  trigger,
  items,
  align = "right",
  className,
}: {
  label: string;
  trigger: ReactNode;
  items: MenuItem[];
  align?: "left" | "right";
  className?: string;
}) {
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  useDismiss(open, root, () => setOpen(false));

  return (
    <div ref={root} className={cn("relative", className)}>
      <IconButton label={label} aria-haspopup="menu" aria-expanded={open} onClick={() => setOpen((v) => !v)}>
        {trigger}
      </IconButton>
      {open && (
        <ul
          role="menu"
          className={cn(
            "absolute top-full z-30 mt-1 min-w-48 rounded-xl bg-panel py-2 shadow-lg ring-1 ring-line",
            align === "right" ? "right-0" : "left-0",
          )}
        >
          {items.map((item) => (
            <li key={item.label} role="none">
              <button
                type="button"
                role="menuitem"
                onClick={() => {
                  setOpen(false);
                  item.onSelect();
                }}
                className={cn(
                  "flex w-full items-center gap-3 px-4 py-2 text-left text-sm hover:bg-hover",
                  item.danger ? "text-red-600 dark:text-red-400" : "text-fg",
                )}
              >
                {item.icon && <span className="text-muted [&>svg]:size-4">{item.icon}</span>}
                {item.label}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/** Calls {@code onClose} on a click outside {@code root} or on Escape while {@code open}. */
export function useDismiss(open: boolean, root: RefObject<HTMLElement | null>, onClose: () => void) {
  const close = useRef(onClose);
  close.current = onClose;
  useEffect(() => {
    if (!open) {
      return;
    }
    const onPointer = (event: PointerEvent) => {
      if (root.current && !root.current.contains(event.target as Node)) {
        close.current();
      }
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        close.current();
      }
    };
    document.addEventListener("pointerdown", onPointer);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("pointerdown", onPointer);
      document.removeEventListener("keydown", onKey);
    };
  }, [open, root]);
}
