import Link from "next/link";

export default function AppNotFound() {
  return (
    <div className="mx-auto my-8 max-w-lg card rounded-2xl p-6 text-center">
      <p className="font-mono text-xs font-semibold uppercase tracking-widest text-link">
        404
      </p>
      <h1 className="mt-2 font-display text-xl font-semibold text-slate-900 dark:text-slate-100">
        Page not found
      </h1>
      <p className="mt-1.5 text-sm text-slate-500 dark:text-slate-400">
        The page you requested could not be found.
      </p>
      <div className="mt-5 flex justify-center">
        <Link
          href="/"
          className="inline-flex items-center justify-center rounded-xl bg-brand px-4 py-2 text-sm font-medium text-brand-ink hover:bg-brand-hover"
        >
          Back to dashboard
        </Link>
      </div>
    </div>
  );
}
