"use client";

import { format, parseISO } from "date-fns";
import {
  CHART_COLORS,
  ChartFrame,
  MoneyBarChart,
  MoneyLineChart,
  PercentBars,
  Stat,
} from "@/components/charts/Charts";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { useGetActualMonthlyQuery } from "@/features/reports/reportsApi";
import {
  AnalysisPanel,
  dayLabel,
  InsightList,
  ReportLoading,
  ReportRow,
  shortMonthLabel,
  topCategoryTrends,
  trendPivot,
  withSharePercents,
} from "@/features/reports/ReportShared";
import { cn } from "@/lib/cn";
import { formatDateLabel } from "@/lib/dates";
import { formatMoney, formatMoneySigned } from "@/lib/money";

export function ActualMonthlyReport({ month }: { month: string }) {
  const {
    currentData: data,
    isFetching,
    isError,
    error,
    refetch,
  } = useGetActualMonthlyQuery({ ref: month });

  if (isFetching) return <ReportLoading rows={3} />;
  if (isError || !data) return <ErrorPanel error={error} onRetry={refetch} />;

  const o = data.cashFlowOverview;
  const tc = data.transactionCount;
  const topTrends = topCategoryTrends(data.categoryTrends, 6);

  return (
    <div className="space-y-4">
      <p className="text-xs text-slate-400 dark:text-slate-500">
        {format(parseISO(`${data.month}-01`), "MMMM yyyy")}
      </p>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Stat label="Money In" value={formatMoney(o.moneyIn)} tone="positive" />
        <Stat label="Money Out" value={formatMoney(o.moneyOut)} />
        <Stat
          label="Net Cash Flow"
          value={formatMoneySigned(o.netCashFlow)}
          tone={o.netCashFlow < 0 ? "negative" : "positive"}
        />
        <Stat
          label="Transactions"
          value={String(tc.total)}
          caption={`${tc.incoming} in · ${tc.outgoing} out · ${tc.transfers} transfers`}
        />
      </div>

      {!data.allStartingBalancesConfigured ? (
        <p className="rounded-xl border border-amber-200 dark:border-amber-500/30 bg-amber-50 dark:bg-amber-500/10 px-4 py-2.5 text-xs text-amber-700 dark:text-amber-300">
          Some accounts have no starting balance - account figures below are
          partial data.
        </p>
      ) : null}

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="Daily cash flow">
          <MoneyBarChart
            data={data.dailyCashFlow.map((d) => ({
              day: dayLabel(d.date),
              inflow: d.inflow,
              outflow: d.outflow,
            }))}
            xKey="day"
            series={[
              { key: "inflow", name: "In", color: CHART_COLORS.actual },
              { key: "outflow", name: "Out", color: CHART_COLORS.slate },
            ]}
          />
        </ChartFrame>
        <ChartFrame title="Cash flow trends" subtitle="Last 6 months">
          <MoneyLineChart
            data={data.cashFlowTrends.map((t) => ({
              month: shortMonthLabel(t.month),
              in: t.in,
              out: t.out,
              net: t.net,
            }))}
            xKey="month"
            series={[
              { key: "in", name: "In", color: CHART_COLORS.actual },
              { key: "out", name: "Out", color: CHART_COLORS.slate },
              { key: "net", name: "Net", color: CHART_COLORS.sky },
            ]}
          />
        </ChartFrame>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="Income analysis">
          <p className="mb-2 text-sm text-slate-600 dark:text-slate-400">
            Total {formatMoney(data.incomeAnalysis.total)} ·{" "}
            {data.incomeAnalysis.txnCount} entries · largest{" "}
            {formatMoney(data.incomeAnalysis.largest)}
            {data.incomeAnalysis.largestDescription
              ? ` (${data.incomeAnalysis.largestDescription})`
              : ""}
          </p>
          <PercentBars
            items={data.incomeAnalysis.byCategory.map((c) => ({
              name: c.name,
              amount: c.amount,
              percent: c.percentOfSide,
              extra: `${c.txnCount}×`,
            }))}
            color={CHART_COLORS.actual}
          />
        </ChartFrame>
        <ChartFrame title="Expense analysis">
          <p className="mb-2 text-sm text-slate-600 dark:text-slate-400">
            Total {formatMoney(data.expenseAnalysis.total)} ·{" "}
            {data.expenseAnalysis.txnCount} entries · largest{" "}
            {formatMoney(data.expenseAnalysis.largest)}
            {data.expenseAnalysis.largestDescription
              ? ` (${data.expenseAnalysis.largestDescription})`
              : ""}
          </p>
          <PercentBars
            items={data.expenseAnalysis.byCategory.map((c) => ({
              name: c.name,
              amount: c.amount,
              percent: c.percentOfSide,
              extra: `${c.txnCount}×`,
            }))}
            color={CHART_COLORS.slate}
          />
        </ChartFrame>
      </div>

      <ChartFrame
        title="Accounts"
        subtitle={
          data.balanceAsOf ? `Balances as of ${formatDateLabel(data.balanceAsOf)}` : undefined
        }
      >
        {data.accountAnalysis.length === 0 ? (
          <p className="rounded-xl bg-slate-50 dark:bg-slate-950 px-3 py-4 text-center text-xs text-slate-400 dark:text-slate-500">
            No accounts - transactions work without them.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[480px] whitespace-nowrap text-left text-xs">
              <thead>
                <tr className="text-slate-400 dark:text-slate-500">
                  <th className="pb-2 pr-3 font-medium uppercase tracking-wide">Account</th>
                  <th className="pb-2 pr-3 text-right font-medium uppercase tracking-wide">Inflow</th>
                  <th className="pb-2 pr-3 text-right font-medium uppercase tracking-wide">Outflow</th>
                  <th className="pb-2 pr-3 text-right font-medium uppercase tracking-wide">Net movement</th>
                  <th className="pb-2 text-right font-medium uppercase tracking-wide">Balance</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                {data.accountAnalysis.map((a) => (
                  <tr key={a.accountId}>
                    <td className="py-2 pr-3">
                      <span className="font-medium text-slate-800 dark:text-slate-100">
                        {a.name}
                      </span>{" "}
                      <span className="text-slate-400 dark:text-slate-500">
                        {a.accountType}
                      </span>
                    </td>
                    <td className="py-2 pr-3 text-right tabular-nums text-actual-700 dark:text-actual-300">
                      {formatMoney(a.totalInflow)}
                    </td>
                    <td className="py-2 pr-3 text-right tabular-nums text-slate-600 dark:text-slate-400">
                      {formatMoney(a.totalOutflow)}
                    </td>
                    <td className="py-2 pr-3 text-right tabular-nums text-slate-800 dark:text-slate-100">
                      {formatMoneySigned(a.netMovement)}
                    </td>
                    <td
                      className={cn(
                        "py-2 text-right tabular-nums",
                        a.currentBalance === null
                          ? "text-xs normal-case text-slate-400 dark:text-slate-500"
                          : "text-slate-900 dark:text-slate-100",
                      )}
                    >
                      {a.currentBalance === null
                        ? "not configured"
                        : formatMoney(a.currentBalance)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </ChartFrame>

      <div className="grid gap-4 lg:grid-cols-3">
        <ChartFrame title="By category" subtitle="Outgoing">
          <PercentBars
            items={data.categoryBreakdown.map((c) => ({
              name: c.name,
              amount: c.amount,
              percent: c.percentOfSide,
              extra: `${c.txnCount}×`,
            }))}
            color={CHART_COLORS.slate}
          />
        </ChartFrame>
        <ChartFrame title="By payment method" subtitle="Outgoing">
          <PercentBars
            items={withSharePercents(
              data.paymentMethodAnalysis.map((p) => ({
                name: p.method,
                amount: p.amount,
                extra: `${p.txnCount}×`,
              })),
            )}
            color={CHART_COLORS.sky}
          />
        </ChartFrame>
        <ChartFrame title="Largest transactions" subtitle="Top 5">
          {data.largestTransactions.length === 0 ? (
            <p className="rounded-xl bg-slate-50 dark:bg-slate-950 px-3 py-4 text-center text-xs text-slate-400 dark:text-slate-500">
              Nothing recorded.
            </p>
          ) : (
            <ul className="space-y-1.5 text-xs">
              {data.largestTransactions.map((t) => (
                <li key={t.id} className="flex items-baseline justify-between gap-2">
                  <span className="truncate text-slate-600 dark:text-slate-400">
                    {t.date} · {t.description ?? t.type}
                  </span>
                  <span className="shrink-0 font-medium tabular-nums text-slate-800 dark:text-slate-100">
                    {formatMoney(t.amount)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </ChartFrame>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="Category trends" subtitle="Top 6 outgoing · last 6 months">
          <MoneyLineChart
            data={trendPivot(topTrends)}
            xKey="month"
            series={topTrends.map((t, i) => ({
              key: t.category,
              name: t.category,
              color: Object.values(CHART_COLORS)[i % Object.keys(CHART_COLORS).length],
            }))}
          />
        </ChartFrame>
        <div className="space-y-4">
          <ChartFrame
            title="Previous month"
            subtitle={
              data.previousMonthComparison.monthToDate
                ? `Month to date (first ${data.previousMonthComparison.comparedDays} day${
                    data.previousMonthComparison.comparedDays === 1 ? "" : "s"
                  })`
                : "Full month comparison"
            }
          >
            <dl className="space-y-1.5 text-sm">
              <ReportRow
                label="Previous month"
                value={data.previousMonthComparison.previousMonth}
              />
              <ReportRow
                label="Money in"
                value={formatMoney(data.previousMonthComparison.previousIn)}
              />
              <ReportRow
                label="Money out"
                value={formatMoney(data.previousMonthComparison.previousOut)}
              />
              {data.previousMonthComparison.outDelta !== null ? (
                <ReportRow
                  label="Outflow difference"
                  value={formatMoneySigned(data.previousMonthComparison.outDelta)}
                />
              ) : null}
            </dl>
          </ChartFrame>
          <AnalysisPanel title="Key insights">
            <InsightList insights={data.keyInsights} />
          </AnalysisPanel>
        </div>
      </div>
    </div>
  );
}
