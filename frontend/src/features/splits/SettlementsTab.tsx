"use client";

import { useMemo, useState } from "react";
import { format, parseISO } from "date-fns";
import { PlusIcon } from "@/components/icons";
import { Button } from "@/components/ui/Button";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { DEFAULT_PAGE_SIZE, PaginationBar } from "@/components/ui/PaginationBar";
import { SearchInput } from "@/components/ui/SearchInput";
import { Skeleton } from "@/components/ui/Skeleton";
import { useGetSettlementsQuery } from "@/features/splits/splitsApi";
import { cn } from "@/lib/cn";
import { downloadCsv } from "@/lib/csv";
import { formatMoney } from "@/lib/money";

export function SettlementsTab({
  month,
  onShiftMonth,
  onRecord,
}: {
  month: string;
  onShiftMonth: (delta: number) => void;
  onRecord: () => void;
}) {
  const [allMonths, setAllMonths] = useState(false);
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(1);

  const {
    currentData: settlements,
    isFetching,
    isError,
    error,
    refetch,
  } = useGetSettlementsQuery({ month: allMonths ? undefined : month });

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = settlements ?? [];
    const matched = q
      ? list.filter((s) => {
          const hay = [
            s.fromPersonName,
            s.toPersonName,
            s.note ?? "",
            s.date,
            String(s.amount),
          ]
            .join(" ")
            .toLowerCase();
          return hay.includes(q);
        })
      : list;
    return [...matched].sort((a, b) => b.date.localeCompare(a.date));
  }, [settlements, search]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / DEFAULT_PAGE_SIZE));
  const safePage = Math.min(page, totalPages);
  const paged = filtered.slice(
    (safePage - 1) * DEFAULT_PAGE_SIZE,
    safePage * DEFAULT_PAGE_SIZE,
  );

  function exportCsv() {
    downloadCsv(
      `splits-settlements-${allMonths ? "all" : month}.csv`,
      ["Date", "From", "To", "Amount", "Note", "Linked Actual Transaction ID"],
      filtered.map((s) => [
        s.date,
        s.fromPersonName,
        s.toPersonName,
        s.amount,
        s.note ?? "",
        s.actualTransactionId ?? "",
      ]),
    );
  }

  return (
    <>
      <div className="mb-3 flex flex-wrap items-center gap-2.5">
        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={() => {
              setPage(1);
              onShiftMonth(-1);
            }}
            disabled={allMonths}
            aria-label="Previous month"
            className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 py-1.5 text-sm text-slate-600 dark:text-slate-400 hover:bg-slate-50 dark:hover:bg-slate-800/50 disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
          >
            ‹
          </button>
          <span className="min-w-36 text-center text-sm font-semibold text-slate-800 dark:text-slate-100">
            {allMonths ? "All months" : format(parseISO(`${month}-01`), "MMMM yyyy")}
          </span>
          <button
            type="button"
            onClick={() => {
              setPage(1);
              onShiftMonth(1);
            }}
            disabled={allMonths}
            aria-label="Next month"
            className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 py-1.5 text-sm text-slate-600 dark:text-slate-400 hover:bg-slate-50 dark:hover:bg-slate-800/50 disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
          >
            ›
          </button>
        </div>

        <button
          type="button"
          onClick={() => {
            setAllMonths((v) => !v);
            setPage(1);
          }}
          aria-pressed={allMonths}
          className={cn(
            "rounded-lg border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer",
            allMonths
              ? "border-splits-500 bg-splits-50 dark:bg-splits-500/10 text-splits-700 dark:text-splits-300"
              : "border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-600 dark:text-slate-400 hover:bg-slate-50 dark:hover:bg-slate-800/50",
          )}
        >
          All months
        </button>

        <SearchInput
          value={search}
          onChange={(val) => {
            setSearch(val);
            setPage(1);
          }}
          placeholder="Search person, note…"
          ariaLabel="Search settlements"
          className="w-full sm:w-52"
        />

        <div className="flex items-center gap-2 sm:ml-auto">
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={filtered.length === 0}
            onClick={exportCsv}
          >
            Export CSV
          </Button>
          <Button type="button" size="sm" variant="secondary" onClick={onRecord}>
            <PlusIcon className="size-3.5" /> Record settlement
          </Button>
        </div>
      </div>

      {isFetching ? (
        <div className="space-y-2">
          <Skeleton className="h-12 w-full rounded-xl" />
          <Skeleton className="h-12 w-full rounded-xl" />
        </div>
      ) : isError ? (
        <ErrorPanel error={error} onRetry={refetch} />
      ) : filtered.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 p-8 text-center text-sm text-slate-500 dark:text-slate-400">
          {search.trim()
            ? "No settlements match your search."
            : "No settlements this month."}
        </div>
      ) : (
        <>
          <ul className="divide-y divide-slate-100 dark:divide-slate-800 overflow-hidden card rounded-2xl">
            {paged.map((s) => (
              <li key={s.id} className="flex items-center gap-3 px-4 py-3 text-sm">
                <span aria-hidden className="text-slate-400 dark:text-slate-500">
                  ⇄
                </span>
                <div className="min-w-0 flex-1">
                  <p className="truncate text-slate-800 dark:text-slate-100">
                    <span className="font-medium">{s.fromPersonName}</span>
                    <span className="text-slate-400 dark:text-slate-500"> paid </span>
                    <span className="font-medium">{s.toPersonName}</span>
                  </p>
                  <p className="mt-0.5 text-xs text-slate-400 dark:text-slate-500">
                    {s.date}
                    {s.note ? ` · ${s.note}` : ""}
                    {s.actualTransactionId ? " · linked to Actual" : ""}
                  </p>
                </div>
                <span className="shrink-0 font-semibold tabular-nums text-slate-900 dark:text-slate-100">
                  {formatMoney(s.amount)}
                </span>
              </li>
            ))}
          </ul>
          <PaginationBar
            page={safePage}
            totalItems={filtered.length}
            onPageChange={setPage}
          />
        </>
      )}
    </>
  );
}
