"use client";

import { useMemo, useState } from "react";
import { format, parseISO } from "date-fns";
import { Button } from "@/components/ui/Button";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { DEFAULT_PAGE_SIZE, PaginationBar } from "@/components/ui/PaginationBar";
import { RowActions, rowActionsCell } from "@/components/ui/RowActions";
import { SearchInput } from "@/components/ui/SearchInput";
import { Skeleton } from "@/components/ui/Skeleton";
import {
  useGetGroupsQuery,
  useGetSplitExpensesQuery,
} from "@/features/splits/splitsApi";
import { cn } from "@/lib/cn";
import { downloadCsv } from "@/lib/csv";
import { formatMoney } from "@/lib/money";
import type { SplitExpenseResponse, SplitParticipantResponse } from "@/types/api";

function formatPayers(participants: SplitParticipantResponse[]): string {
  const payers = participants.filter((p) => p.paidAmount > 0);
  if (payers.length === 0) return "no payer recorded";
  if (payers.length === 1) return `paid by ${payers[0].personName}`;
  if (payers.length === 2) {
    return `paid by ${payers[0].personName} & ${payers[1].personName}`;
  }
  return `paid by ${payers[0].personName} +${payers.length - 1}`;
}

export function ExpensesTab({
  month,
  onShiftMonth,
  groupFilter,
  onGroupFilterChange,
  onEdit,
  onDelete,
}: {
  month: string;
  onShiftMonth: (delta: number) => void;
  groupFilter: string;
  onGroupFilterChange: (v: string) => void;
  onEdit: (e: SplitExpenseResponse) => void;
  onDelete: (e: SplitExpenseResponse) => void;
}) {
  const [allMonths, setAllMonths] = useState(false);
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(1);

  const { data: groups = [] } = useGetGroupsQuery();
  const {
    currentData: expenses,
    isFetching,
    isError,
    error,
    refetch,
  } = useGetSplitExpensesQuery({
    month: allMonths ? undefined : month,
    groupId: groupFilter || undefined,
  });

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = expenses ?? [];
    const matched = q
      ? list.filter((e) => {
          const hay = [
            e.description ?? "",
            e.groupName ?? "",
            e.splitMethod,
            e.date,
            String(e.totalAmount),
            ...e.participants.map((p) => p.personName),
          ]
            .join(" ")
            .toLowerCase();
          return hay.includes(q);
        })
      : list;
    return [...matched].sort((a, b) => b.date.localeCompare(a.date));
  }, [expenses, search]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / DEFAULT_PAGE_SIZE));
  const safePage = Math.min(page, totalPages);
  const paged = filtered.slice(
    (safePage - 1) * DEFAULT_PAGE_SIZE,
    safePage * DEFAULT_PAGE_SIZE,
  );

  function exportCsv() {
    downloadCsv(
      `splits-expenses-${allMonths ? "all" : month}.csv`,
      [
        "Date",
        "Description",
        "Group",
        "Split Method",
        "Total Amount",
        "Paid By",
        "Participants",
      ],
      filtered.map((e) => [
        e.date,
        e.description ?? "",
        e.groupName ?? "",
        e.splitMethod,
        e.totalAmount,
        e.participants
          .filter((p) => p.paidAmount > 0)
          .map((p) => `${p.personName} (${p.paidAmount})`)
          .join("; "),
        e.participants
          .map((p) => `${p.personName}: share ${p.shareAmount}`)
          .join("; "),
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

        <select
          value={groupFilter}
          onChange={(e) => {
            onGroupFilterChange(e.target.value);
            setPage(1);
          }}
          className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 py-1.5 text-xs text-slate-600 dark:text-slate-400 cursor-pointer"
          aria-label="Filter by group"
        >
          <option value="">All groups</option>
          {groups.map((g) => (
            <option key={g.id} value={g.id}>
              {g.name}
            </option>
          ))}
        </select>

        <SearchInput
          value={search}
          onChange={(val) => {
            setSearch(val);
            setPage(1);
          }}
          placeholder="Search description, group, person…"
          ariaLabel="Search split expenses"
          className="w-full sm:w-56"
        />

        <Button
          type="button"
          size="sm"
          variant="secondary"
          disabled={filtered.length === 0}
          onClick={exportCsv}
          className="sm:ml-auto"
        >
          Export CSV
        </Button>
      </div>

      {isFetching ? (
        <div className="space-y-2">
          <Skeleton className="h-14 w-full rounded-xl" />
          <Skeleton className="h-14 w-full rounded-xl" />
        </div>
      ) : isError ? (
        <ErrorPanel error={error} onRetry={refetch} />
      ) : filtered.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 p-8 text-center text-sm text-slate-500 dark:text-slate-400">
          {search.trim()
            ? "No split expenses match your search."
            : "No split expenses for this period."}
        </div>
      ) : (
        <>
          <ul className="divide-y divide-slate-100 dark:divide-slate-800 overflow-hidden card rounded-2xl">
            {paged.map((e) => (
              <li key={e.id} className="py-3 pl-4 pr-2 text-sm sm:pr-4">
                <div className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-2.5 gap-y-1 sm:flex sm:gap-3">
                  <div className="contents sm:block sm:min-w-0 sm:flex-1">
                    <p className="col-start-1 row-start-1 truncate font-medium text-slate-800 dark:text-slate-100">
                      {e.description ?? e.groupName ?? "Split expense"}
                    </p>
                    <p className="col-start-1 row-start-2 self-start text-xs text-slate-400 sm:mt-0.5 dark:text-slate-500">
                      {e.date}
                      {e.groupName ? ` · ${e.groupName}` : ""} ·{" "}
                      {e.splitMethod.toLowerCase()} · {formatPayers(e.participants)}
                    </p>
                  </div>
                  <span className="col-start-2 row-start-1 shrink-0 text-right font-semibold tabular-nums text-slate-900 dark:text-slate-100">
                    {formatMoney(e.totalAmount)}
                  </span>
                  <RowActions
                    className={cn(rowActionsCell, "self-start max-sm:mt-[-0.375rem]")}
                    label={e.description ?? "split expense"}
                    onEdit={() => onEdit(e)}
                    onDelete={() => onDelete(e)}
                  />
                </div>
                <p className="mt-1.5 flex pr-2 sm:pr-0 flex-wrap gap-x-3 gap-y-0.5 text-xs text-slate-500 dark:text-slate-400">
                  {e.participants.map((p) => (
                    <span key={p.personId}>
                      {p.personName}:{" "}
                      <span className="tabular-nums">
                        share {formatMoney(p.shareAmount)}
                        {p.paidAmount > 0 ? ` · paid ${formatMoney(p.paidAmount)}` : ""}
                      </span>
                    </span>
                  ))}
                </p>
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
