import { cn } from "@/lib/cn";

type Accent = "neutral" | "ideal" | "actual" | "splits";

const accentChip: Record<Accent, string> = {
  neutral: "bg-brand-subtle text-brand dark:bg-brand/15",
  ideal: "bg-ideal-100 text-ideal-700 dark:bg-ideal-500/15 dark:text-ideal-300",
  actual:
    "bg-actual-100 text-actual-700 dark:bg-actual-500/15 dark:text-actual-300",
  splits:
    "bg-splits-100 text-splits-700 dark:bg-splits-500/15 dark:text-splits-300",
};

export function PageHeader({
  title,
  subtitle,
  icon,
  accent = "neutral",
  actions,
}: {
  title: string;
  subtitle?: string;
  icon?: React.ReactNode;
  accent?: Accent;
  actions?: React.ReactNode;
}) {
  return (
    <div className="mb-6 flex flex-wrap items-start justify-between gap-3">
      <div className="flex min-w-0 items-start gap-3">
        {icon && (
          <div
            className={cn(
              "flex size-10 shrink-0 items-center justify-center rounded-xl text-xl [&_svg]:size-5",
              accentChip[accent],
            )}
          >
            {icon}
          </div>
        )}
        <div>
          <h1 className="font-display text-2xl font-semibold tracking-tight text-slate-900 sm:text-[28px] dark:text-slate-100">
            {title}
          </h1>
          {subtitle && (
            <p className="mt-0.5 text-sm text-slate-500 dark:text-slate-400">
              {subtitle}
            </p>
          )}
        </div>
      </div>
      {actions && (
        // Phones: actions take a full row and share it equally.
        <div className="flex flex-wrap items-center gap-2 max-sm:w-full max-sm:[&>*]:flex-1 max-sm:[&>*]:justify-center">
          {actions}
        </div>
      )}
    </div>
  );
}
