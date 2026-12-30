"use client";

import { format, parseISO } from "date-fns";
import {
  CHART_COLORS,
  ChartFrame,
  MoneyBarChart,
  Stat,
} from "@/components/charts/Charts";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { useGetSplitsMonthlyQuery } from "@/features/reports/reportsApi";
import {
  AnalysisPanel,
  InsightList,
  ReportLoading,
  shortMonthLabel,
} from "@/features/reports/ReportShared";
import { cn } from "@/lib/cn";
import { formatDateLabel } from "@/lib/dates";
import { formatMoney, formatMoneySigned, formatPercent } from "@/lib/money";

export function SplitsMonthlyReport({ month }: { month: string }) {
  const {
    currentData: data,
    isFetching,
    isError,
    error,
    refetch,
  } = useGetSplitsMonthlyQuery({ ref: month });

  if (isFetching) return <ReportLoading rows={2} />;
  if (isError || !data) return <ErrorPanel error={error} onRetry={refetch} />;

  const asOfLabel = data.balanceAsOf ? `as of ${formatDateLabel(data.balanceAsOf)}` : "as of period end";

  return (
    <div className="space-y-4">
      <p className="text-xs text-slate-400 dark:text-slate-500">
        {format(parseISO(`${data.month}-01`), "MMMM yyyy")} · balances {asOfLabel}
      </p>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <Stat
          label="You Owe"
          value={formatMoney(data.moneyYouOwe)}
          tone={data.moneyYouOwe > 0 ? "negative" : "muted"}
          caption={asOfLabel}
        />
        <Stat
          label="Owed To You"
          value={formatMoney(data.moneyOwedToYou)}
          tone={data.moneyOwedToYou > 0 ? "positive" : "muted"}
          caption={asOfLabel}
        />
        <Stat
          label="Net Balance"
          value={formatMoneySigned(data.netBalance)}
          tone={data.netBalance < 0 ? "negative" : "positive"}
          caption={asOfLabel}
        />
        <Stat
          label="You fronted"
          value={formatMoney(data.moneyYouFronted)}
          caption={`gross before settlements · ${asOfLabel}`}
        />
        <Stat
          label="Fronted for you"
          value={formatMoney(data.moneyFrontedForYou)}
          caption={`gross before settlements · ${asOfLabel}`}
        />
        <Stat
          label="Settlement rate"
          value={formatPercent(data.settlementRatePercent)}
          tone={data.settlementRatePercent === null ? "muted" : "default"}
          caption={asOfLabel}
        />
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Stat
          label="New split expenses"
          value={String(data.newSplitExpenses.count)}
          caption={formatMoney(data.newSplitExpenses.total)}
        />
        <Stat
          label="Settlements"
          value={String(data.settlements.count)}
          caption={`${formatMoney(data.settlements.paidByMe)} paid · ${formatMoney(data.settlements.receivedByMe)} received`}
        />
        <Stat
          label="Prev expenses"
          value={String(data.previousMonthComparison.previousExpenseCount)}
          caption={formatMoney(data.previousMonthComparison.previousExpenseTotal)}
        />
        <Stat
          label="Prev settlements"
          value={String(data.previousMonthComparison.previousSettlementCount)}
          caption={formatMoney(data.previousMonthComparison.previousSettlementTotal)}
        />
      </div>

      <ChartFrame title="Debt trends" subtitle="Last 6 months">
        <MoneyBarChart
          data={data.debtTrends.map((t) => ({
            month: shortMonthLabel(t.month),
            newDebtCreated: t.newDebtCreated,
            settledAmount: t.settledAmount,
          }))}
          xKey="month"
          series={[
            { key: "newDebtCreated", name: "New debt", color: CHART_COLORS.red },
            { key: "settledAmount", name: "Settled", color: CHART_COLORS.actual },
          ]}
        />
      </ChartFrame>

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="Per person" subtitle={asOfLabel}>
          {data.personBreakdown.length === 0 ? (
            <p className="rounded-xl bg-slate-50 dark:bg-slate-950 px-3 py-4 text-center text-xs text-slate-400 dark:text-slate-500">
              No shared activity.
            </p>
          ) : (
            <ul className="divide-y divide-slate-100 dark:divide-slate-800 text-sm">
              {data.personBreakdown.map((p) => (
                <li key={p.personId} className="flex items-baseline justify-between gap-2 py-2">
                  <span className="text-slate-700 dark:text-slate-300">
                    {p.name}{" "}
                    <span className="text-xs text-slate-400 dark:text-slate-500">
                      · {p.sharedExpenseCount} shared
                    </span>
                  </span>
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
        <ChartFrame title="Groups">
          {data.groupBreakdown.length === 0 ? (
            <p className="rounded-xl bg-slate-50 dark:bg-slate-950 px-3 py-4 text-center text-xs text-slate-400 dark:text-slate-500">
              No group activity.
            </p>
          ) : (
            <ul className="divide-y divide-slate-100 dark:divide-slate-800 text-sm">
              {data.groupBreakdown.map((g) => (
                <li key={g.groupId} className="flex items-baseline justify-between gap-2 py-2">
                  <span className="text-slate-700 dark:text-slate-300">
                    {g.name}{" "}
                    <span className="text-xs text-slate-400 dark:text-slate-500">
                      · {g.expenseCount} expenses
                    </span>
                  </span>
                  <span className="text-right text-xs text-slate-500 dark:text-slate-400">
                    <span className="block font-medium tabular-nums text-slate-800 dark:text-slate-100">
                      {formatMoney(g.totalAmount)}
                    </span>
                    my share {formatMoney(g.myShare)} · paid {formatMoney(g.myPaid)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </ChartFrame>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="Outstanding balances" subtitle="Every nonzero direction">
          {data.outstandingBalances.length === 0 ? (
            <p className="rounded-xl bg-slate-50 dark:bg-slate-950 px-3 py-4 text-center text-xs text-slate-400 dark:text-slate-500">
              All square.
            </p>
          ) : (
            <ul className="divide-y divide-slate-100 dark:divide-slate-800 text-sm">
              {data.outstandingBalances.map((b, i) => (
                <li key={`${b.fromPersonId}-${b.toPersonId}-${i}`} className="flex items-center justify-between gap-2 py-2">
                  <span className="text-slate-600 dark:text-slate-400">
                    <span className="font-medium text-slate-800 dark:text-slate-100">
                      {b.fromPersonName}
                    </span>{" "}
                    →{" "}
                    <span className="font-medium text-slate-800 dark:text-slate-100">
                      {b.toPersonName}
                    </span>
                  </span>
                  <span className="font-medium tabular-nums text-slate-800 dark:text-slate-100">
                    {formatMoney(b.amount)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </ChartFrame>
        <AnalysisPanel title="Key insights">
          <InsightList insights={data.keyInsights} />
        </AnalysisPanel>
      </div>
    </div>
  );
}
