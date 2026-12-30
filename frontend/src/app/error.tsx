"use client";

import { useEffect } from "react";
import Link from "next/link";
import { AlertIcon } from "@/components/icons";
import { AppLogo } from "@/components/ui/AppLogo";
import { Button } from "@/components/ui/Button";

export default function RootError({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  useEffect(() => {
    console.error(error);
  }, [error]);

  return (
    <div className="flex min-h-screen items-center justify-center px-4 py-12">
      <div className="w-full max-w-md space-y-6 text-center">
        <div className="flex justify-center">
          <AppLogo size="md" />
        </div>
        <div
          role="alert"
          className="card rounded-2xl p-6 shadow-[var(--shadow-md)]"
        >
          <div className="mx-auto flex size-11 items-center justify-center rounded-xl bg-red-50 text-red-600 dark:bg-red-500/15 dark:text-red-400">
            <AlertIcon className="size-5" />
          </div>
          <h1 className="mt-4 font-display text-lg font-semibold text-slate-900 dark:text-slate-100">
            Something went wrong
          </h1>
          <p className="mt-1.5 text-sm text-slate-500 dark:text-slate-400">
            An unexpected error interrupted rendering this page. Your saved data
            was not affected.
          </p>
          <div className="mt-5 flex flex-wrap justify-center gap-2">
            <Button type="button" onClick={reset}>
              Try again
            </Button>
            <Link
              href="/"
              className="inline-flex items-center justify-center rounded-xl border border-slate-200 bg-white/70 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-800/40 dark:text-slate-200 dark:hover:bg-slate-800"
            >
              Go to dashboard
            </Link>
          </div>
        </div>
      </div>
    </div>
  );
}
