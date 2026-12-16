import { useId } from "react";
import { cn } from "@/lib/cn";

/**
 * Brand mark: a coin split on the diagonal, its halves pulled apart —
 * money that gets planned, spent and shared. The tile follows the active
 * theme's primary colour; the mark itself is always white.
 */
export function LogoMark({ className }: { className?: string }) {
  const id = useId();
  const tile = `${id}-tile`;
  const sheen = `${id}-sheen`;
  return (
    <svg
      viewBox="0 0 32 32"
      className={cn("shrink-0", className)}
      aria-hidden="true"
    >
      <defs>
        <linearGradient id={tile} x1="0" y1="0" x2="1" y2="1">
          {/* CSS vars only resolve via style, not presentation attributes */}
          <stop
            offset="0"
            style={{ stopColor: "var(--primary-hover, var(--primary))" }}
          />
          <stop
            offset="1"
            style={{
              stopColor: "color-mix(in srgb, var(--primary) 60%, #000)",
            }}
          />
        </linearGradient>
        <linearGradient id={sheen} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#fff" stopOpacity="0.28" />
          <stop offset="0.5" stopColor="#fff" stopOpacity="0" />
        </linearGradient>
      </defs>
      <rect width="32" height="32" rx="9" fill={`url(#${tile})`} />
      <rect width="32" height="32" rx="9" fill={`url(#${sheen})`} />
      <MarkPaths />
    </svg>
  );
}

/** The bare coin halves (white), shared by LogoMark and the favicon. */
function MarkPaths() {
  return (
    <>
      <path
        d="M22.08 9.92A8.6 8.6 0 0 0 9.92 22.08Z"
        transform="translate(-1.1 -1.1)"
        fill="#fff"
      />
      <path
        d="M22.08 9.92A8.6 8.6 0 0 1 9.92 22.08Z"
        transform="translate(1.1 1.1)"
        fill="#fff"
        fillOpacity="0.55"
      />
    </>
  );
}

/** Mark + wordmark lockup used in the sidebar, top bar and auth screens. */
export function AppLogo({
  size = "md",
  tagline,
  className,
}: {
  size?: "sm" | "md" | "lg";
  tagline?: string;
  className?: string;
}) {
  const mark = { sm: "size-8", md: "size-9", lg: "size-12" }[size];
  const word = {
    sm: "text-[15px]",
    md: "text-base",
    lg: "text-2xl",
  }[size];
  return (
    <span className={cn("flex items-center gap-2.5", className)}>
      <LogoMark className={cn(mark, "rounded-[28%] shadow-[var(--shadow-glow,none)]")} />
      <span className="flex flex-col">
        <span
          className={cn(
            "font-display font-semibold leading-none tracking-tight text-slate-900 dark:text-slate-100",
            word,
          )}
        >
          Expense Tracker
        </span>
        {tagline ? (
          <span className="mt-1 text-[11px] leading-none text-slate-400 dark:text-slate-500">
            {tagline}
          </span>
        ) : null}
      </span>
    </span>
  );
}
