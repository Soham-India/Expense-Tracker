"use client";

import { use, useState } from "react";
import Link from "next/link";
import { ChartIcon } from "@/components/icons";
import { PageHeader } from "@/components/layout/PageHeader";
import { ActualMonthlyReport } from "@/features/reports/ActualMonthlyReport";
import { ActualWeeklyReport } from "@/features/reports/ActualWeeklyReport";
import { IdealMonthlyReport } from "@/features/reports/IdealMonthlyReport";
import { IdealWeeklyReport } from "@/features/reports/IdealWeeklyReport";
import { isReportDomain, reportDomains } from "@/features/reports/reportsApi";
import { SplitsMonthlyReport } from "@/features/reports/SplitsMonthlyReport";
import { SplitsWeeklyReport } from "@/features/reports/SplitsWeeklyReport";
import { cn } from "@/lib/cn";
import { currentMonthStr, todayStr } from "@/lib/dates";
import type { ReportDomain } from "@/types/api";

type Period = "weekly" | "monthly";

const domainMeta: Record<
  ReportDomain,
  { label: string; accent: "ideal" | "actual" | "splits" }
> = {
  ideal: { label: "Ideal", accent: "ideal" },
  actual: { label: "Actual", accent: "actual" },
  splits: { label: "Splits", accent: "splits" },
};

const inputBox =
  "rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2 py-1 text-xs text-slate-700 dark:text-slate-300";

export default function ReportsPage({
  params,
}: {
  params: Promise<{ domain: string }>;
}) {
  const { domain: raw } = use(params);
  const [period, setPeriod] = useState<Period>("monthly");
  const [weekRef, setWeekRef] = useState(todayStr());
  const [monthRef, setMonthRef] = useState(currentMonthStr());

  if (!isReportDomain(raw)) {
    return (
      <div className="rounded-2xl border border-dashed border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 p-8 text-center">
        <p className="text-sm text-slate-600 dark:text-slate-400">
          Unknown report &quot;{raw}&quot;.
        </p>
        <div className="mt-3 flex justify-center gap-2">
          {reportDomains.map((d) => (
            <Link
              key={d}
              href={`/reports/${d}`}
              className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-1.5 text-sm text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800/50"
            >
              {domainMeta[d].label}
            </Link>
          ))}
        </div>
      </div>
    );
  }

  const domain = raw;
  const meta = domainMeta[domain];
  const ref = period === "weekly" ? weekRef : monthRef;

  return (
    <>
      <PageHeader
        title={`${meta.label} reports`}
        subtitle="Analysis of recorded data - insights are commentary, never new values."
        icon={<ChartIcon />}
        accent={meta.accent}
      />

      <div className="flex flex-wrap items-center gap-2">
        <div className="flex gap-1.5">
          {reportDomains.map((d) => (
            <Link
              key={d}
              href={`/reports/${d}`}
              className={cn(
                "rounded-lg border px-3 py-1.5 text-sm font-medium transition-colors",
                d === domain
                  ? "border-brand bg-brand text-brand-ink"
                  : "border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-600 dark:text-slate-400 hover:bg-slate-50 dark:hover:bg-slate-800/50",
              )}
            >
              {domainMeta[d].label}
            </Link>
          ))}
        </div>

        <div className="ml-auto flex flex-wrap items-center gap-2">
          <div className="flex rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 p-0.5">
            {(["weekly", "monthly"] as Period[]).map((p) => (
              <button
                key={p}
                onClick={() => setPeriod(p)}
                className={cn(
                  "rounded-md px-3 py-1 text-xs font-medium capitalize cursor-pointer",
                  period === p
                    ? "bg-brand text-brand-ink"
                    : "text-slate-500 dark:text-slate-400 hover:text-slate-800 dark:hover:text-slate-200",
                )}
              >
                {p}
              </button>
            ))}
          </div>
          {period === "weekly" ? (
            <label className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
              Week of
              <input
                type="date"
                value={weekRef}
                onChange={(e) => setWeekRef(e.target.value || todayStr())}
                className={inputBox}
              />
            </label>
          ) : (
            <label className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
              Month
              <input
                type="month"
                value={monthRef}
                onChange={(e) => setMonthRef(e.target.value || currentMonthStr())}
                className={inputBox}
              />
            </label>
          )}
        </div>
      </div>

      <div className="mt-5">
        {domain === "ideal" && period === "weekly" ? <IdealWeeklyReport refDate={ref} /> : null}
        {domain === "ideal" && period === "monthly" ? <IdealMonthlyReport month={ref} /> : null}
        {domain === "actual" && period === "weekly" ? <ActualWeeklyReport refDate={ref} /> : null}
        {domain === "actual" && period === "monthly" ? <ActualMonthlyReport month={ref} /> : null}
        {domain === "splits" && period === "weekly" ? <SplitsWeeklyReport refDate={ref} /> : null}
        {domain === "splits" && period === "monthly" ? <SplitsMonthlyReport month={ref} /> : null}
      </div>
    </>
  );
}
