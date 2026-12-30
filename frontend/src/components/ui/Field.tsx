"use client";

import { useId, type Ref } from "react";
import { cn } from "@/lib/cn";

export interface FieldProps {
  label?: string;
  error?: string;
  hint?: string;
  required?: boolean;
}

export function fieldClasses(hasError: boolean): string {
  return cn(
    "w-full rounded-xl border bg-white px-3.5 py-2.5 text-sm text-slate-900 placeholder:text-slate-400 transition-colors",
    "focus:outline-none focus:ring-2 focus:ring-offset-0 disabled:bg-slate-50 disabled:text-slate-400",
    "dark:bg-slate-950/60 dark:text-slate-100 dark:placeholder:text-slate-500 dark:disabled:bg-slate-800/50 dark:disabled:text-slate-600",
    hasError
      ? "border-red-400 focus:border-red-500 focus:ring-red-200 dark:border-red-500/60 dark:focus:border-red-400 dark:focus:ring-red-500/25"
      : "border-slate-200 focus:border-brand focus:ring-brand/20 dark:border-slate-700 dark:focus:border-brand dark:focus:ring-brand/25",
  );
}

export function FieldShell({
  label,
  error,
  hint,
  required,
  htmlFor,
  errorId,
  hintId,
  children,
}: FieldProps & {
  htmlFor?: string;
  errorId?: string;
  hintId?: string;
  children: React.ReactNode;
}) {
  return (
    <div className="space-y-1">
      {label && (
        <label
          htmlFor={htmlFor}
          className="block text-sm font-medium text-slate-700 dark:text-slate-300"
        >
          {label}
          {required && <span className="ml-0.5 text-red-500">*</span>}
        </label>
      )}
      {children}
      {error ? (
        <p id={errorId} className="text-xs text-red-600 dark:text-red-400">
          {error}
        </p>
      ) : hint ? (
        <p id={hintId} className="text-xs text-slate-500 dark:text-slate-400">
          {hint}
        </p>
      ) : null}
    </div>
  );
}

function mergeDescribedBy(
  existing: string | undefined,
  extra: string | undefined,
): string | undefined {
  const parts = [existing, extra].filter(Boolean);
  return parts.length > 0 ? parts.join(" ") : undefined;
}

export interface InputProps
  extends Omit<React.InputHTMLAttributes<HTMLInputElement>, "ref"> {
  label?: string;
  error?: string;
  hint?: string;
  ref?: Ref<HTMLInputElement>;
}

export function Input({
  label,
  error,
  hint,
  className,
  id,
  required,
  "aria-describedby": ariaDescribedBy,
  ...props
}: InputProps) {
  const fallbackId = useId();
  const inputId = id ?? props.name ?? fallbackId;
  const errorId = `${inputId}-error`;
  const hintId = `${inputId}-hint`;
  const describedBy = mergeDescribedBy(
    ariaDescribedBy,
    error ? errorId : hint ? hintId : undefined,
  );

  return (
    <FieldShell
      label={label}
      error={error}
      hint={hint}
      required={required}
      htmlFor={inputId}
      errorId={errorId}
      hintId={hintId}
    >
      <input
        id={inputId}
        required={required}
        aria-invalid={!!error || undefined}
        aria-describedby={describedBy}
        className={cn(fieldClasses(!!error), className)}
        {...props}
      />
    </FieldShell>
  );
}

export interface TextareaProps
  extends Omit<React.TextareaHTMLAttributes<HTMLTextAreaElement>, "ref"> {
  label?: string;
  error?: string;
  hint?: string;
  ref?: Ref<HTMLTextAreaElement>;
}

export function Textarea({
  label,
  error,
  hint,
  className,
  id,
  required,
  "aria-describedby": ariaDescribedBy,
  ...props
}: TextareaProps) {
  const fallbackId = useId();
  const areaId = id ?? props.name ?? fallbackId;
  const errorId = `${areaId}-error`;
  const hintId = `${areaId}-hint`;
  const describedBy = mergeDescribedBy(
    ariaDescribedBy,
    error ? errorId : hint ? hintId : undefined,
  );

  return (
    <FieldShell
      label={label}
      error={error}
      hint={hint}
      required={required}
      htmlFor={areaId}
      errorId={errorId}
      hintId={hintId}
    >
      <textarea
        id={areaId}
        required={required}
        aria-invalid={!!error || undefined}
        aria-describedby={describedBy}
        className={cn(fieldClasses(!!error), "min-h-20 resize-y", className)}
        {...props}
      />
    </FieldShell>
  );
}

export interface SelectProps
  extends Omit<React.SelectHTMLAttributes<HTMLSelectElement>, "ref"> {
  label?: string;
  error?: string;
  hint?: string;
  ref?: Ref<HTMLSelectElement>;
}

export function Select({
  label,
  error,
  hint,
  className,
  id,
  required,
  "aria-describedby": ariaDescribedBy,
  children,
  ...props
}: SelectProps) {
  const fallbackId = useId();
  const selectId = id ?? props.name ?? fallbackId;
  const errorId = `${selectId}-error`;
  const hintId = `${selectId}-hint`;
  const describedBy = mergeDescribedBy(
    ariaDescribedBy,
    error ? errorId : hint ? hintId : undefined,
  );

  return (
    <FieldShell
      label={label}
      error={error}
      hint={hint}
      required={required}
      htmlFor={selectId}
      errorId={errorId}
      hintId={hintId}
    >
      <select
        id={selectId}
        required={required}
        aria-invalid={!!error || undefined}
        aria-describedby={describedBy}
        className={cn(fieldClasses(!!error), "appearance-none pr-8", className)}
        {...props}
      >
        {children}
      </select>
    </FieldShell>
  );
}
