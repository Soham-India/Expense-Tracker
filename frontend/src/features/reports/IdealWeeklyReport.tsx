"use client";

import { format, parseISO } from "date-fns";
import {
  CHART_COLORS,
  ChartFrame,
  MoneyBarChart,
  PercentBars,
  Stat,
} from "@/components/charts/Charts";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { useGetIdealWeeklyQuery } from "@/features/reports/reportsApi";
import {
  dayLabel,
  HighLow,
  ReportLoading,
} from "@/features/reports/ReportShared";
import { formatMonthLabel } from "@/lib/dates";
import { formatMoney, formatPercent } from "@/lib/money";

export function IdealWeeklyReport({ refDate }: { refDate: string }) {
  const {
    currentData: data,
    isFetching,
    isError,
    error,
    refetch,
  } = useGetIdealWeeklyQuery({ ref: refDate });

  if (isFetching) return <ReportLoading />;
  if (isError || !data) return <ErrorPanel error={error} onRetry={refetch} />;

  const weekLabel = `${format(parseISO(data.weekStart), "d MMM")} – ${format(parseISO(data.weekEnd), "d MMM yyyy")}`;
  const budgetMonthLabel = formatMonthLabel(data.budgetMonth ?? refDate.slice(0, 7));

  return (
    <div className="space-y-4">
      <p className="text-xs text-slate-400 dark:text-slate-500">Week {weekLabel}</p>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Stat label="Ideal Incoming" value={formatMoney(data.idealIncoming)} />
        <Stat label="Ideal Outgoing" value={formatMoney(data.idealOutgoing)} />
        <Stat
          label={`Budget Used (${budgetMonthLabel})`}
          value={formatPercent(data.monthBudgetUsedPercent)}
        />
        <Stat
          label={`Budget Remaining (${budgetMonthLabel})`}
          value={
            data.monthBudgetRemaining < 0
              ? `Over Budget ${formatMoney(-data.monthBudgetRemaining)}`
              : formatMoney(data.monthBudgetRemaining)
          }
          tone={data.monthBudgetRemaining < 0 ? "negative" : "default"}
          caption="A planning value - never a bank balance."
        />
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartFrame title="Daily spending" subtitle="Zeros included">
          <MoneyBarChart
            data={data.dailySpending.map((d) => ({
              day: dayLabel(d.date),
              amount: d.amount,
            }))}
            xKey="day"
            series={[{ key: "amount", name: "Spent", color: CHART_COLORS.ideal }]}
          />
        </ChartFrame>
        <ChartFrame title="By category" subtitle="Share of the week">
          <PercentBars
            items={data.categoryBreakdown.map((c) => ({
              name: c.name,
              amount: c.amount,
              percent: c.percentOfWeek,
            }))}
            color={CHART_COLORS.ideal}
          />
        </ChartFrame>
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
        extra={[
          { label: "Highest category", value: data.highestCategory },
          { label: "Lowest category", value: data.lowestCategory },
          { label: "Most frequent", value: data.mostFrequentCategory },
        ]}
      />
    </div>
  );
}
