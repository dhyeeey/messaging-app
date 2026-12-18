"use client";

import { Eye, EyeOff, Users } from "lucide-react";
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
        "inline-flex size-10 shrink-0 cursor-pointer items-center justify-center rounded-full text-muted transition-colors hover:bg-hover",
        "focus-visible:outline-2 focus-visible:outline-primary disabled:cursor-not-allowed disabled:opacity-50",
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

/** Password field with a show/hide control. Lives outside the value so login and register share one. */
export function PasswordInput({ className, ...props }: Omit<InputHTMLAttributes<HTMLInputElement>, "type">) {
  const [visible, setVisible] = useState(false);
  return (
    <div className="relative">
      <Input {...props} type={visible ? "text" : "password"} className={cn("pr-10", className)} />
      <button
        type="button"
        aria-label={visible ? "Hide password" : "Show password"}
        aria-pressed={visible}
        onMouseDown={(event) => event.preventDefault()}
        onClick={() => setVisible((show) => !show)}
        className="absolute inset-y-0 right-0 flex w-10 items-center justify-center text-muted hover:text-fg focus-visible:outline-2 focus-visible:outline-primary"
      >
        {visible ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
      </button>
    </div>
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
  /** WA submenu affordance (› on the right). */
  chevron?: boolean;
  /** Draw a WA-style hairline under this row. */
  dividerAfter?: boolean;
  onSelect: () => void;
}

/** WhatsApp Web–style dropdown: content-width, 8px corners, no inner scroll. */
export function Menu({
  label,
  trigger,
  items,
  align = "right",
  className,
  triggerClassName,
}: {
  label: string;
  trigger: ReactNode;
  items: MenuItem[];
  align?: "left" | "right";
  className?: string;
  /** Classes for the trigger only — never applied to menu rows. */
  triggerClassName?: string;
}) {
  const [open, setOpen] = useState(false);
  const [coords, setCoords] = useState<{ top: number; left: number } | null>(null);
  const root = useRef<HTMLDivElement>(null);
  const panel = useRef<HTMLUListElement>(null);
  useDismiss(open, root, () => setOpen(false));

  useEffect(() => {
    if (!open) {
      setCoords(null);
      return;
    }
    const place = () => {
      const triggerEl = root.current;
      const menuEl = panel.current;
      if (!triggerEl || !menuEl) {
        return;
      }
      const rect = triggerEl.getBoundingClientRect();
      const menuW = menuEl.offsetWidth;
      const menuH = menuEl.offsetHeight;
      const pad = 8;
      let top = rect.bottom + 4;
      if (top + menuH > window.innerHeight - pad) {
        top = Math.max(pad, rect.top - menuH - 4);
      }
      let left = align === "right" ? rect.right - menuW : rect.left;
      left = Math.min(Math.max(pad, left), window.innerWidth - menuW - pad);
      setCoords({ top, left });
    };
    place();
    // Second pass after fonts/layout settle so height is accurate for flip.
    const id = requestAnimationFrame(place);
    window.addEventListener("resize", place);
    return () => {
      cancelAnimationFrame(id);
      window.removeEventListener("resize", place);
    };
  }, [open, align, items.length]);

  return (
    <div ref={root} className={cn("relative", className)}>
      <IconButton
        label={label}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
        className={triggerClassName}
      >
        {trigger}
      </IconButton>
      {open && (
        <ul
          ref={panel}
          role="menu"
          style={
            coords
              ? { position: "fixed", top: coords.top, left: coords.left, visibility: "visible" }
              : { position: "fixed", top: 0, left: 0, visibility: "hidden" }
          }
          className={cn(
            // Content-width; rows inset + rounded hover (same treatment as message ▾ menu).
            "z-50 w-max max-w-[min(280px,calc(100vw-16px))] overflow-hidden rounded-[8px] bg-white py-1.5 dark:bg-panel",
            "shadow-[0_2px_5px_0_rgb(11_20_26/0.26),0_2px_10px_0_rgb(11_20_26/0.16)]",
          )}
        >
          {items.map((item) => (
            <li key={item.label} role="none" className="list-none px-1.5">
              <button
                type="button"
                role="menuitem"
                onClick={() => {
                  setOpen(false);
                  item.onSelect();
                }}
                className={cn(
                  "flex h-[36px] w-full cursor-pointer items-center gap-3 whitespace-nowrap rounded-lg px-3 text-left text-[14.5px] leading-5 hover:bg-[#f5f6f6] dark:hover:bg-hover",
                  item.danger ? "text-[#ea0038]" : "text-[#111b21] dark:text-fg",
                )}
              >
                {item.icon && (
                  <span className="inline-flex size-[17px] shrink-0 items-center justify-center text-[#54656f] dark:text-muted [&>svg]:size-[17px] [&>svg]:stroke-[1.75]">
                    {item.icon}
                  </span>
                )}
                <span className="flex-1">{item.label}</span>
                {item.chevron && (
                  <span aria-hidden className="ml-4 inline-flex text-[#54656f] dark:text-muted">
                    <svg width="10" height="10" viewBox="0 0 10 10" fill="none">
                      <path d="M3.5 1.5 7 5 3.5 8.5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
                    </svg>
                  </span>
                )}
              </button>
              {item.dividerAfter && (
                <div role="separator" className="mx-1.5 my-1.5 h-px bg-[#e9edef] dark:bg-line" />
              )}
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
