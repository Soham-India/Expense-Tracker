import Link from "next/link";
import { AppLogo } from "@/components/ui/AppLogo";

export default function NotFoundPage() {
  return (
    <div className="flex min-h-screen items-center justify-center px-4 py-12">
      <div className="w-full max-w-md space-y-6 text-center">
        <div className="flex justify-center">
          <AppLogo size="md" />
        </div>
        <div className="card rounded-2xl p-6 shadow-[var(--shadow-md)]">
          <p className="font-mono text-xs font-semibold uppercase tracking-widest text-link">
            404
          </p>
          <h1 className="mt-2 font-display text-xl font-semibold text-slate-900 dark:text-slate-100">
            Page not found
          </h1>
          <p className="mt-1.5 text-sm text-slate-500 dark:text-slate-400">
            That route does not exist or may have moved.
          </p>
          <div className="mt-5 flex justify-center gap-2">
            <Link
              href="/"
              className="inline-flex items-center justify-center rounded-xl bg-brand px-4 py-2 text-sm font-medium text-brand-ink hover:bg-brand-hover"
            >
              Back to dashboard
            </Link>
          </div>
        </div>
      </div>
    </div>
  );
}
