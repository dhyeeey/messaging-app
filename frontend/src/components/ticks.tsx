import { Check, CheckCheck, Clock } from "lucide-react";
import { cn } from "@/components/ui";

export type Tick = "pending" | "sent" | "delivered" | "read";

const LABELS: Record<Tick, string> = { pending: "Sending", sent: "Sent", delivered: "Delivered", read: "Read" };

export function TickMark({ tick, className }: { tick: Tick; className?: string }) {
  const Icon = tick === "pending" ? Clock : tick === "sent" ? Check : CheckCheck;
  return (
    <Icon
      aria-label={LABELS[tick]}
      className={cn(
        "inline-block shrink-0",
        tick === "pending" ? "size-3" : "size-4",
        tick === "read" ? "text-tick" : "text-muted",
        className,
      )}
    />
  );
}

/** Tick for one of my messages given how far the other members have delivered and read. */
export function tickFor(seq: number, deliveredUpTo: number, readUpTo: number): Tick {
  return seq <= readUpTo ? "read" : seq <= deliveredUpTo ? "delivered" : "sent";
}
