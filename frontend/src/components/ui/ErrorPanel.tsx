"use client";

import { AlertIcon } from "@/components/icons";
import { Button } from "@/components/ui/Button";
import { getApiError } from "@/lib/apiError";
import { cn } from "@/lib/cn";

export interface ErrorPanelProps {
  error: unknown;
  onRetry?: () => void;
  title?: string;
  compact?: boolean;
  className?: string;
}

/**
 * Shared error display for failed API reads so network or server outages
 * never look like empty user data (review flaw U1).
 */
export function ErrorPanel({
  error,
  onRetry,
  title = "Couldn't load data",
  compact = false,
  className,
}: ErrorPanelProps) {
  const { message } = getApiError(error);

  return (
    <div
      role="alert"
      className={cn(
        "flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-red-200 bg-red-50/90 text-sm text-red-800 dark:border-red-500/30 dark:bg-red-500/10 dark:text-red-200",
        compact ? "px-3.5 py-2.5" : "px-4 py-3.5",
        className,
      )}
    >
      <div className="flex min-w-0 items-start gap-2.5">
        <AlertIcon className="mt-0.5 size-4 shrink-0 text-red-600 dark:text-red-400" />
        <div className="min-w-0">
          <p className="font-medium">{title}</p>
          <p className="mt-0.5 text-xs text-red-700/90 dark:text-red-300/90">
            {message}
          </p>
        </div>
      </div>
      {onRetry ? (
        <Button
          type="button"
          size="sm"
          variant="secondary"
          onClick={onRetry}
          className="shrink-0"
        >
          Retry
        </Button>
      ) : null}
    </div>
  );
}
