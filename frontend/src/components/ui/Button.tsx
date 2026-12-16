"use client";

import { cn } from "@/lib/cn";
import { Spinner } from "@/components/ui/Spinner";

type Variant = "primary" | "secondary" | "danger" | "ghost";
type Size = "sm" | "md" | "lg";

export interface ButtonProps
  extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  size?: Size;
  loading?: boolean;
}

const variantClasses: Record<Variant, string> = {
  primary:
    "bg-brand text-brand-ink shadow-[var(--shadow-glow,var(--shadow-sm))] hover:bg-brand-hover focus-visible:outline-brand disabled:opacity-50 disabled:shadow-none",
  secondary:
    "bg-white/70 text-slate-800 border border-slate-200 hover:bg-slate-100 hover:border-slate-300 focus-visible:outline-slate-400 disabled:text-slate-400 dark:bg-slate-800/40 dark:text-slate-200 dark:border-slate-700 dark:hover:bg-slate-800 dark:disabled:text-slate-600",
  danger:
    "bg-red-600 text-snow hover:bg-red-500 focus-visible:outline-red-600 disabled:bg-red-300 dark:disabled:bg-red-900 dark:disabled:text-red-200",
  ghost:
    "text-slate-600 hover:bg-slate-100 hover:text-slate-900 focus-visible:outline-slate-400 disabled:text-slate-300 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-slate-100 dark:disabled:text-slate-600",
};

const sizeClasses: Record<Size, string> = {
  sm: "text-xs px-3 py-1.5 gap-1 rounded-lg",
  md: "text-sm px-4 py-2 gap-1.5 rounded-xl",
  lg: "text-base px-5 py-3 gap-2 rounded-xl",
};

export function Button({
  variant = "primary",
  size = "md",
  loading = false,
  className,
  disabled,
  children,
  ...props
}: ButtonProps) {
  return (
    <button
      className={cn(
        "inline-flex items-center justify-center font-medium transition-[background-color,border-color,color,box-shadow,transform] active:scale-[0.98] focus-visible:outline-2 focus-visible:outline-offset-2 cursor-pointer disabled:cursor-not-allowed select-none",
        variantClasses[variant],
        sizeClasses[size],
        className,
      )}
      disabled={disabled || loading}
      {...props}
    >
      {loading && <Spinner className="size-4" />}
      {children}
    </button>
  );
}
