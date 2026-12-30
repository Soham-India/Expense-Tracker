"use client";

import { Button } from "@/components/ui/Button";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { Skeleton } from "@/components/ui/Skeleton";
import {
  useGetBalancesQuery,
  useGetPeopleQuery,
} from "@/features/splits/splitsApi";
import { cn } from "@/lib/cn";
import { formatMoney, formatMoneySigned } from "@/lib/money";

export function BalancesTab({
  onSettle,
}: {
  onSettle: (from?: string, to?: string, amount?: number) => void;
}) {
  const {
    data: balances,
    isLoading,
    isError,
    error,
    refetch,
  } = useGetBalancesQuery();
  const { data: people = [] } = useGetPeopleQuery();
  const self = people.find((p) => p.self);

  if (isLoading) {
    return (
      <div className="space-y-3">
        <Skeleton className="h-24 w-full rounded-xl" />
        <Skeleton className="h-40 w-full rounded-xl" />
      </div>
    );
  }
  if (isError || !balances) {
    return <ErrorPanel error={error} onRetry={refetch} />;
  }

  return (
    <div className="space-y-5">
      <div className="grid gap-4 sm:grid-cols-3">
        <StatCard label="You Owe" value={formatMoney(balances.youOwe)} tone="owe" />
        <StatCard label="Owed To You" value={formatMoney(balances.owedToYou)} tone="owed" />
        <StatCard
          label="Net"
          value={formatMoneySigned(balances.netBalance)}
          tone={balances.netBalance < 0 ? "owe" : "owed"}
          caption="as of today, without future-dated entries"
        />
      </div>

      <section>
        <h2 className="mb-2 text-sm font-semibold text-slate-800 dark:text-slate-100">
          Per person
        </h2>
        {balances.people.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 p-8 text-center text-sm text-slate-500 dark:text-slate-400">
            No balances with anyone - all square.
          </div>
        ) : (
          <ul className="divide-y divide-slate-100 dark:divide-slate-800 overflow-hidden card rounded-2xl">
            {balances.people.map((p) => (
              <li key={p.personId} className="flex items-center gap-2 px-4 py-3 text-sm sm:gap-3">
                <span className="min-w-0 flex-1 truncate font-medium text-slate-800 dark:text-slate-100">
                  {p.personName}
                </span>
                <span
                  className={cn(
                    "shrink-0 whitespace-nowrap text-xs",
                    p.amount > 0
                      ? "text-red-600 dark:text-red-400"
                      : "text-actual-700 dark:text-actual-300",
                  )}
                >
                  {p.amount > 0
                    ? `you owe ${formatMoney(p.amount)}`
                    : `owes you ${formatMoney(-p.amount)}`}
                </span>
                <Button
                  size="sm"
                  variant="secondary"
                  onClick={() =>
                    p.amount > 0
                      ? onSettle(self?.id, p.personId, p.amount)
                      : onSettle(p.personId, self?.id, -p.amount)
                  }
                >
                  Settle
                </Button>
              </li>
            ))}
          </ul>
        )}
      </section>

      {balances.pairs.length > 0 ? (
        <section>
          <h2 className="mb-2 text-sm font-semibold text-slate-800 dark:text-slate-100">
            All directions
          </h2>
          <ul className="divide-y divide-slate-100 dark:divide-slate-800 overflow-hidden card rounded-2xl">
            {balances.pairs.map((p, i) => (
              <li
                key={`${p.fromPersonId}-${p.toPersonId}-${i}`}
                className="flex min-w-0 items-center gap-2 px-4 py-2.5 text-sm text-slate-600 dark:text-slate-400"
              >
                <span className="min-w-0 truncate font-medium text-slate-800 dark:text-slate-100">
                  {p.fromPersonName}
                </span>
                <span aria-hidden>→</span>
                <span className="min-w-0 truncate font-medium text-slate-800 dark:text-slate-100">
                  {p.toPersonName}
                </span>
                <span className="ml-auto shrink-0 pl-2 font-semibold tabular-nums">
                  {formatMoney(p.amount)}
                </span>
              </li>
            ))}
          </ul>
        </section>
      ) : null}
    </div>
  );
}

function StatCard({
  label,
  value,
  tone,
  caption,
}: {
  label: string;
  value: string;
  tone: "owe" | "owed";
  caption?: string;
}) {
  return (
    <div className="card rounded-2xl p-5">
      <p className="text-xs font-medium uppercase tracking-wide text-slate-400 dark:text-slate-500">
        {label}
      </p>
      <p
        className={cn(
          "mt-1 text-xl font-bold tabular-nums",
          tone === "owe"
            ? "text-red-600 dark:text-red-400"
            : "text-actual-700 dark:text-actual-300",
        )}
      >
        {value}
      </p>
      {caption ? (
        <p className="mt-0.5 text-[11px] text-slate-400 dark:text-slate-500">
          {caption}
        </p>
      ) : null}
    </div>
  );
}
