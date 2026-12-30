"use client";

import { format, parseISO } from "date-fns";
import { Skeleton } from "@/components/ui/Skeleton";
import { money, sumMoney } from "@/lib/money";

export function ReportLoading({ rows = 2 }: { rows?: number }) {
  return (
    <div className="space-y-3">
      <div className="grid gap-4 sm:grid-cols-3">
        {[0, 1, 2].map((i) => (
          <Skeleton key={i} className="h-20 rounded-2xl" />
        ))}
      </div>
      {Array.from({ length: rows }).map((_, i) => (
        <Skeleton key={i} className="h-56 rounded-2xl" />
      ))}
    </div>
  );
}

export function dayLabel(date: string): string {
  return format(parseISO(date), "EEE d");
}

export function shortMonthLabel(ym: string): string {
  return format(parseISO(`${ym}-01`), "MMM");
}

/** Analysis panel - visually distinct from recorded values (PRD §31/§33). */
export function AnalysisPanel({
  title,
  children,
}: {
  title: string;
  children: React.ReactNode;
}) {
  return (
    <section className="rounded-2xl border border-amber-200 dark:border-amber-500/30 bg-amber-50/60 dark:bg-amber-500/10 p-4">
      <p className="text-xs font-semibold uppercase tracking-wide text-amber-700 dark:text-amber-300">
        {title} · analysis, not recorded values
      </p>
      <div className="mt-2">{children}</div>
    </section>
  );
}

export function InsightList({ insights }: { insights: string[] }) {
  if (insights.length === 0) {
    return (
      <p className="text-xs text-slate-500 dark:text-slate-400">
        Insights appear once there is enough history.
      </p>
    );
  }
  return (
    <ul className="list-inside list-disc space-y-1 text-sm text-slate-700 dark:text-slate-300">
      {insights.map((s, i) => (
        <li key={i}>{s}</li>
      ))}
    </ul>
  );
}

export function HighLow({
  highest,
  lowest,
  extra,
}: {
  highest: string | null;
  lowest: string | null;
  extra?: { label: string; value: string | null }[];
}) {
  return (
    <div className="flex flex-wrap gap-2 text-xs">
      {highest ? (
        <span className="rounded-full bg-red-50 dark:bg-red-500/10 px-2.5 py-1 text-red-700 dark:text-red-300">
          Highest: {highest}
        </span>
      ) : null}
      {lowest ? (
        <span className="rounded-full bg-actual-50 dark:bg-actual-500/10 px-2.5 py-1 text-actual-700 dark:text-actual-300">
          Lowest: {lowest}
        </span>
      ) : null}
      {extra?.map((e) =>
        e.value ? (
          <span
            key={e.label}
            className="rounded-full bg-slate-100 dark:bg-slate-800 px-2.5 py-1 text-slate-600 dark:text-slate-400"
          >
            {e.label}: {e.value}
          </span>
        ) : null,
      )}
      {!highest && !lowest ? (
        <span className="text-slate-400 dark:text-slate-500">
          No spending recorded in this period.
        </span>
      ) : null}
    </div>
  );
}

export function ReportRow({
  label,
  value,
  caption,
}: {
  label: string;
  value: string;
  caption?: string;
}) {
  return (
    <div className="flex items-baseline justify-between gap-2">
      <dt className="text-xs font-medium uppercase tracking-wide text-slate-400 dark:text-slate-500">
        {label}
      </dt>
      <dd className="text-right">
        <span className="font-semibold tabular-nums text-slate-900 dark:text-slate-100">
          {value}
        </span>
        {caption ? (
          <span className="block text-[11px] font-normal text-slate-400 dark:text-slate-500">
            {caption}
          </span>
        ) : null}
      </dd>
    </div>
  );
}

/**
 * Adds share-of-total percentages so PercentBars always draws proportional
 * fills when an endpoint omits percentages (review flaw U11).
 */
export function withSharePercents<
  T extends { name: string; amount: number; extra?: string },
>(items: T[]): Array<T & { percent: number }> {
  const total = sumMoney(items.map((it) => it.amount));
  return items.map((it) => ({
    ...it,
    percent: total.gt(0)
      ? money(it.amount).div(total).times(100).toNumber()
      : 0,
  }));
}

export interface CategoryTrend {
  category: string;
  months: { month: string; outgoing: number }[];
}

/**
 * Ranks category trends by 6-month total descending (alphabetical tiebreak)
 * instead of slicing alphabetically (review flaw U11).
 */
export function topCategoryTrends(
  trends: CategoryTrend[],
  limit = 6,
): CategoryTrend[] {
  return [...trends]
    .sort((a, b) => {
      const totalA = sumMoney(a.months.map((m) => m.outgoing));
      const totalB = sumMoney(b.months.map((m) => m.outgoing));
      const cmp = totalB.comparedTo(totalA);
      return cmp !== 0 ? cmp : a.category.localeCompare(b.category);
    })
    .slice(0, limit);
}

/** {category, months:[{month,outgoing}]}[] → [{month, [cat]: value}] */
export function trendPivot(
  trends: CategoryTrend[],
): Array<Record<string, string | number>> {
  const byMonth = new Map<string, Record<string, string | number>>();
  for (const t of trends) {
    for (const m of t.months) {
      const row = byMonth.get(m.month) ?? { month: shortMonthLabel(m.month) };
      row[t.category] = m.outgoing;
      byMonth.set(m.month, row);
    }
  }
  return [...byMonth.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([, row]) => row);
}
