"use client";

import { format, parseISO } from "date-fns";
import { ChartFrame, Stat } from "@/components/charts/Charts";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { useGetSplitsWeeklyQuery } from "@/features/reports/reportsApi";
import { ReportLoading } from "@/features/reports/ReportShared";
import { cn } from "@/lib/cn";
import { formatDateLabel } from "@/lib/dates";
import { formatMoney, formatMoneySigned } from "@/lib/money";

export function SplitsWeeklyReport({ refDate }: { refDate: string }) {
  const {
    currentData: data,
    isFetching,
    isError,
    error,
    refetch,
  } = useGetSplitsWeeklyQuery({ ref: refDate });

  if (isFetching) return <ReportLoading />;
  if (isError || !data) return <ErrorPanel error={error} onRetry={refetch} />;

  const asOfLabel = data.balanceAsOf ? `as of ${formatDateLabel(data.balanceAsOf)}` : "as of period end";

  return (
    <div className="space-y-4">
      <p className="text-xs text-slate-400 dark:text-slate-500">
        Week {format(parseISO(data.weekStart), "d MMM")} –{" "}
        {format(parseISO(data.weekEnd), "d MMM yyyy")}
      </p>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <Stat
          label="New split expenses"
          value={String(data.newSplitExpenseCount)}
          caption={formatMoney(data.newSplitExpenseTotal)}
        />
        <Stat
          label="Settlements"
          value={String(data.settlementCount)}
          caption={`${formatMoney(data.settlementsPaidByMe)} paid by me · ${formatMoney(data.settlementsReceivedByMe)} received`}
        />
        <Stat
          label="Net balance"
          value={formatMoneySigned(data.currentNetBalance)}
          tone={data.currentNetBalance < 0 ? "negative" : "positive"}
          caption={`you owe vs owed to you · ${asOfLabel}`}
        />
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Stat
          label={`You Owe (${asOfLabel})`}
          value={formatMoney(data.currentYouOwe)}
          tone={data.currentYouOwe > 0 ? "negative" : "muted"}
        />
        <Stat
          label={`Owed To You (${asOfLabel})`}
          value={formatMoney(data.currentOwedToYou)}
          tone={data.currentOwedToYou > 0 ? "positive" : "muted"}
        />
      </div>

      <ChartFrame title="People overview" subtitle={`net with me · ${asOfLabel}`}>
        {data.peopleOverview.length === 0 ? (
          <p className="rounded-xl bg-slate-50 dark:bg-slate-950 px-3 py-4 text-center text-xs text-slate-400 dark:text-slate-500">
            No people yet - add someone to start splitting.
          </p>
        ) : (
          <ul className="divide-y divide-slate-100 dark:divide-slate-800 text-sm">
            {data.peopleOverview.map((p) => (
              <li key={p.personId} className="flex items-center justify-between gap-2 py-2">
                <span className="text-slate-700 dark:text-slate-300">{p.name}</span>
                <span
                  className={cn(
                    "font-medium tabular-nums",
                    p.netWithMe > 0
                      ? "text-actual-700 dark:text-actual-300"
                      : p.netWithMe < 0
                        ? "text-red-600 dark:text-red-400"
                        : "text-slate-400 dark:text-slate-500",
                  )}
                >
                  {p.netWithMe > 0
                    ? `owes you ${formatMoney(p.netWithMe)}`
                    : p.netWithMe < 0
                      ? `you owe ${formatMoney(-p.netWithMe)}`
                      : "settled"}
                </span>
              </li>
            ))}
          </ul>
        )}
      </ChartFrame>
    </div>
  );
}
