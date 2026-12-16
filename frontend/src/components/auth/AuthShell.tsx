import { ThemeToggle } from "@/components/theme/ThemeToggle";
import { AppLogo, LogoMark } from "@/components/ui/AppLogo";

const SYSTEMS = [
  { name: "Ideal", line: "Plan what should happen.", dot: "bg-ideal-400" },
  { name: "Actual", line: "Record what did happen.", dot: "bg-actual-400" },
  { name: "Splits", line: "Settle what's shared.", dot: "bg-splits-400" },
];

export function AuthShell({
  title,
  subtitle,
  children,
  footer,
}: {
  title: string;
  subtitle: string;
  children: React.ReactNode;
  footer?: React.ReactNode;
}) {
  return (
    <div className="relative grid min-h-screen grid-cols-1 lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
      {/* Brand panel (desktop) */}
      <aside className="hero-surface relative hidden overflow-hidden lg:flex lg:flex-col lg:justify-between lg:p-12">
        {/* oversized mark as a quiet watermark */}
        <LogoMark className="pointer-events-none absolute -bottom-24 -right-24 size-[420px] opacity-[0.07] [&_rect]:fill-transparent" />

        <div className="flex items-center gap-2.5">
          <LogoMark className="size-10 rounded-[28%] ring-1 ring-snow/25" />
          <span className="font-display text-lg font-semibold tracking-tight">
            Expense Tracker
          </span>
        </div>

        <div className="max-w-sm">
          <h2 className="font-display text-4xl font-semibold leading-[1.1] tracking-tight">
            Three ledgers.
            <br />
            <span className="text-snow/60">One clear picture.</span>
          </h2>
          <ul className="mt-10 space-y-4">
            {SYSTEMS.map((s) => (
              <li
                key={s.name}
                className="flex items-baseline gap-3 border-t border-snow/15 pt-4"
              >
                <span className={`size-2 shrink-0 translate-y-[-1px] rounded-full ${s.dot}`} />
                <span className="w-16 shrink-0 text-sm font-semibold">{s.name}</span>
                <span className="text-sm text-snow/70">{s.line}</span>
              </li>
            ))}
          </ul>
        </div>

        <p className="text-xs text-snow/50">
          Kept deliberately independent — a plan is never a bank balance.
        </p>
      </aside>

      {/* Form column */}
      <main className="relative flex items-center justify-center px-4 py-12 sm:px-8">
        <div className="absolute right-4 top-4 sm:right-6 sm:top-6">
          <ThemeToggle />
        </div>
        <div className="w-full max-w-[400px]">
          <div className="mb-8 lg:hidden">
            <AppLogo size="lg" tagline="Ideal · Actual · Splits" />
          </div>

          <h1 className="font-display text-[28px] font-semibold tracking-tight text-slate-900 dark:text-slate-100">
            {title}
          </h1>
          <p className="mt-1 mb-7 text-sm text-slate-500 dark:text-slate-400">
            {subtitle}
          </p>

          <div className="card rounded-2xl p-6 sm:p-7">{children}</div>

          {footer && (
            <p className="mt-5 text-center text-sm text-slate-600 dark:text-slate-400">
              {footer}
            </p>
          )}
        </div>
      </main>
    </div>
  );
}
