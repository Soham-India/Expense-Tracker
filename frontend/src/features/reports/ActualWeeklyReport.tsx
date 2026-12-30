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
import { useGetActualWeeklyQuery } from "@/features/reports/reportsApi";
import {
  dayLabel,
  ReportLoading,
  withSharePercents,
} from "@/features/reports/ReportShared";
import { formatMoney, formatMoneySigned } from "@/lib/money";

export function ActualWeeklyReport({ refDate }: { refDate: string }) {
  const {
    currentData: data,
    isFetching,
    isError,
    error,
    refetch,
  } = useGetActualWeeklyQuery({ ref: refDate });

  if (isFetching) return <ReportLoading />;
  if (isError || !data) return <ErrorPanel error={error} onRetry={refetch} />;

  return (
    <div className="space-y-4">
      <p className="text-xs text-slate-400 dark:text-slate-500">
        Week {format(parseISO(data.weekStart), "d MMM")} –{" "}
        {format(parseISO(data.weekEnd), "d MMM yyyy")}
      </p>
      <div className="grid gap-4 sm:grid-cols-3">
        <Stat label="Money In" value={formatMoney(data.moneyIn)} tone="positive" />
        <Stat label="Money Out" value={formatMoney(data.moneyOut)} />
        <Stat
          label="Net Cash Flow"
          value={formatMoneySigned(data.netCashFlow)}
          tone={data.netCashFlow < 0 ? "negative" : "positive"}
        />
      </div>

      <ChartFrame title="Daily cash flow" subtitle="Transfers excluded from flows">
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

      <div className="grid gap-4 lg:grid-cols-3">
        <ChartFrame title="Income by category">
          <PercentBars
            items={withSharePercents(
              data.incomeBreakdown.map((c) => ({
                name: c.name,
                amount: c.amount,
                extra: `${c.txnCount}×`,
              })),
            )}
            color={CHART_COLORS.actual}
          />
        </ChartFrame>
        <ChartFrame title="Expenses by category">
          <PercentBars
            items={withSharePercents(
              data.expenseBreakdown.map((c) => ({
                name: c.name,
                amount: c.amount,
                extra: `${c.txnCount}×`,
              })),
            )}
            color={CHART_COLORS.slate}
          />
        </ChartFrame>
        <ChartFrame title="By payment method" subtitle="Outgoing">
          <PercentBars
            items={withSharePercents(
              data.paymentMethodBreakdown.map((c) => ({
                name: c.method,
                amount: c.amount,
                extra: `${c.txnCount}×`,
              })),
            )}
            color={CHART_COLORS.sky}
          />
        </ChartFrame>
      </div>
    </div>
  );
}
