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
import { useGetIdealMonthlyQuery } from "@/features/reports/reportsApi";
import {
  AnalysisPanel,
  dayLabel,
  HighLow,
  InsightList,
  ReportLoading,
  ReportRow,
  topCategoryTrends,
  trendPivot,
  withSharePercents,
} from "@/features/reports/ReportShared";
import { formatMoney, formatMoneySigned, formatPercent } from "@/lib/money";

export function IdealMonthlyReport({ month }: { month: string }) {
  const {
    currentData: data,
    isFetching,
    isError,
    error,
    refetch,
  } = useGetIdealMonthlyQuery({ ref: month });

  if (isFetching) return <ReportLoading rows={3} />;
  if (isError || !data) return <ErrorPanel error={error} onRetry={refetch} />;

  const topTrends = topCategoryTrends(data.categoryTrends, 6);

  return (
    <div className="space-y-4">
      <p className="text-xs text-slate-400 dark:text-slate-500">
        {format(parseISO(`${data.month}-01`), "MMMM yyyy")}
      </p>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Stat label="Total Incoming" value={formatMoney(data.overview.totalIncoming)} />
        <Stat label="Total Outgoing" value={formatMoney(data.overview.totalOutgoing)} />
        <Stat
          label="Budget Remaining"
          value={
            data.overview.overBudget
              ? `Over Budget ${formatMoney(data.overview.budgetRemaining)}`
              : formatMoney(data.overview.budgetRemaining)
          }
          tone={data.overview.overBudget ? "negative" : "default"}
          caption="Planning value - never a bank balance."
        />
        <Stat
          label="Utilization"
          value={formatPercent(data.overview.utilizationPercent)}
          tone={data.overview.utilizationPercent === null ? "muted" : "default"}
        />
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        <ChartFrame title="Daily spending" className="lg:col-span-2">
          <MoneyBarChart
            data={data.dailySpending.map((d) => ({
              day: dayLabel(d.date),
              amount: d.amount,
            }))}
            xKey="day"
            series={[{ key: "amount", name: "Spent", color: CHART_COLORS.ideal }]}
          />
        </ChartFrame>
        <div className="space-y-4">
          <ChartFrame title="Incoming analysis">
            <dl className="space-y-1.5 text-sm">
              <ReportRow
                label="Starting incoming"
                value={formatMoney(data.incomingAnalysis.startingIncoming)}
              />
              <ReportRow
                label="Additional incoming"
                value={formatMoney(data.incomingAnalysis.additionalIncoming)}
              />
              <ReportRow
                label="Entries"
                value={String(data.incomingAnalysis.incomingCount)}
              />
              <ReportRow
                label="Largest"
                value={formatMoney(data.incomingAnalysis.largestIncoming)}
                caption={data.incomingAnalysis.largestIncomingDescription ?? undefined}
              />
            </dl>
          </ChartFrame>
          <ChartFrame title="Over budget check" subtitle="Neutral by design">
            {data.overBudgetAnalysis.overBudget ? (
              <p className="text-sm text-slate-700 dark:text-slate-300">
                Crossed on {data.overBudgetAnalysis.crossedOn ?? "an unknown date"} ·
                over by {formatMoney(data.overBudgetAnalysis.overBudgetAmount)}
              </p>
            ) : (
              <p className="text-sm text-slate-500 dark:text-slate-400">
                Not over budget this month.
              </p>
            )}
          </ChartFrame>
        </div>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="Weekly buckets" subtitle="Monday-start weeks">
          <MoneyBarChart
            data={data.weeklySpending.map((w) => ({
              week: format(parseISO(w.weekStart), "d MMM"),
              amount: w.amount,
            }))}
            xKey="week"
            series={[{ key: "amount", name: "Spent", color: CHART_COLORS.ideal }]}
          />
        </ChartFrame>
        <ChartFrame title="Category trends" subtitle="Top 6 categories · last 6 months">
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
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="By category">
          <PercentBars
            items={data.categoryBreakdown.map((c) => ({
              name: c.name,
              amount: c.amount,
              percent: c.percentOfMonth,
              extra: `${c.txnCount} txn${c.txnCount === 1 ? "" : "s"}`,
            }))}
            color={CHART_COLORS.ideal}
          />
        </ChartFrame>
        <div className="space-y-4">
          <ChartFrame title="Subcategories">
            <PercentBars
              items={withSharePercents(
                data.subcategoryBreakdown.map((s) => ({
                  name: `${s.categoryName} / ${s.subcategoryName}`,
                  amount: s.amount,
                })),
              )}
              color={CHART_COLORS.ideal}
            />
          </ChartFrame>
          <ChartFrame title="Spending frequency">
            <PercentBars
              items={withSharePercents(
                data.spendingFrequency.map((f) => ({
                  name: f.name,
                  amount: f.total,
                  extra: `${f.txnCount}×`,
                })),
              )}
              color={CHART_COLORS.slate}
            />
          </ChartFrame>
        </div>
      </div>

      <HighLow
        highest={
          data.highestSpendingDay
            ? `${dayLabel(data.highestSpendingDay.date)} (${formatMoney(data.highestSpendingDay.amount)})`
            : null
        }
        lowest={
          data.lowestSpendingDay
            ? `${dayLabel(data.lowestSpendingDay.date)} (${formatMoney(data.lowestSpendingDay.amount)})`
            : null
        }
      />

      <AnalysisPanel title="Burn rate & projection">
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="text-sm text-slate-700 dark:text-slate-300">
            <p>
              Used {formatPercent(data.burnRate.usedPercent, 0)} of the month&apos;s
              money vs {formatPercent(data.burnRate.elapsedPercent, 0)} of days
              elapsed —{" "}
              <span className="font-semibold">{data.burnRate.verdict}</span>.
            </p>
          </div>
          <div className="text-sm text-slate-700 dark:text-slate-300">
            <p className="font-medium text-slate-800 dark:text-slate-100">
              {data.projection.isFullMonthActual
                ? "Month-end outgoing (full month)"
                : "Projected month-end outgoing"}
            </p>
            {data.projection.projectedMonthEndOutgoing === null ? (
              <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                Hidden early in the month — projection appears from day 4 once enough pace data exists.
              </p>
            ) : (
              <>
                <p className="mt-0.5 text-lg font-bold tabular-nums">
                  {formatMoney(data.projection.projectedMonthEndOutgoing)}
                </p>
                {!data.projection.isFullMonthActual ? (
                  <p className="text-xs text-amber-700 dark:text-amber-300">
                    A projection from repeated spending so far. One-off bills and planned entries count once.
                  </p>
                ) : null}
              </>
            )}
          </div>
        </div>
      </AnalysisPanel>

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="Previous month comparison" subtitle={
            data.previousMonthComparison.monthToDate
              ? `Outgoing for the first ${data.previousMonthComparison.comparedDays} day${
                  data.previousMonthComparison.comparedDays === 1 ? "" : "s"
                } of each month`
              : "Full month comparison"
          }>
          <dl className="space-y-1.5 text-sm">
            <ReportRow
              label="Previous month"
              value={data.previousMonthComparison.previousMonth}
            />
            <ReportRow
              label="Previous incoming (full month)"
              value={formatMoney(data.previousMonthComparison.previousIncoming)}
            />
            <ReportRow
              label="Previous outgoing"
              value={formatMoney(data.previousMonthComparison.previousOutgoing)}
            />
            <ReportRow
              label="Outgoing change"
              value={`${formatMoneySigned(data.previousMonthComparison.outgoingDelta)}${
                data.previousMonthComparison.outgoingDeltaPercent != null
                  ? ` (${data.previousMonthComparison.outgoingDeltaPercent.toFixed(1)}%)`
                  : ""
              }`}
            />
          </dl>
        </ChartFrame>
        <AnalysisPanel title="Key insights">
          <InsightList insights={data.keyInsights} />
        </AnalysisPanel>
      </div>
    </div>
  );
}
