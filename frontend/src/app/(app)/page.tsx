"use client";

import Link from "next/link";
import {
  ArrowDownIcon,
  ArrowUpIcon,
  ChartIcon,
  ChevronRightIcon,
  CompareIcon,
  InfoIcon,
  PlusIcon,
  SwapIcon,
  TargetIcon,
  UsersIcon,
} from "@/components/icons";
import { Button } from "@/components/ui/Button";
import { Skeleton } from "@/components/ui/Skeleton";
import { useGetDashboardQuery } from "@/features/dashboard/dashboardApi";
import { getApiError } from "@/lib/apiError";
import { currentMonthStr, formatMonthLabel } from "@/lib/dates";
import { formatMoney, formatMoneySigned } from "@/lib/money";
import { cn } from "@/lib/cn";
import { useAppDispatch, useAppSelector } from "@/store/hooks";
import { selectUser } from "@/store/slices/authSlice";
import { openQuickAdd, openStartMonth } from "@/store/slices/uiSlice";
import type { DashboardResponse } from "@/types/api";

export default function DashboardPage() {
  const dispatch = useAppDispatch();
  const month = currentMonthStr();
  const { data, isLoading, isError, error } = useGetDashboardQuery(month);
  const user = useAppSelector((s) => selectUser(s.auth));
  const firstName = user?.displayName?.trim().split(/\s+/)[0];

  return (
    <>
      <section className="mb-6 grid gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,440px)] lg:items-stretch">
        <div className="flex flex-col justify-between gap-5 py-1">
          <div>
            <p className="text-sm text-slate-500 dark:text-slate-400">
              {greeting()}
              {firstName ? (
                <>
                  , <span className="text-slate-800 dark:text-slate-200">{firstName}</span>
                </>
              ) : null}
            </p>
            <h1 className="mt-1 font-display text-3xl font-semibold tracking-tight text-slate-900 sm:text-4xl dark:text-slate-100">
              {formatMonthLabel(data?.month ?? month)}
            </h1>
            <p className="mt-2 max-w-md text-sm text-slate-500 dark:text-slate-400">
              Your three systems at a glance. Detailed reports live on each
              system&apos;s own page.
            </p>
          </div>
          <div className="grid grid-cols-3 gap-2 sm:flex sm:flex-wrap">
            <Button
              onClick={() => dispatch(openQuickAdd({ domain: "ideal" }))}
              className="whitespace-nowrap py-3 max-sm:px-2"
            >
              <PlusIcon className="size-4" /> Quick add
            </Button>
            <Link href="/compare" className={secondaryLink}>
              <CompareIcon className="size-4" /> Compare
            </Link>
            <Link href="/reports/ideal" className={secondaryLink}>
              <ChartIcon className="size-4" /> Reports
            </Link>
          </div>
        </div>

        {data ? (
          <BalanceCard data={data} />
        ) : isLoading ? (
          <Skeleton className="h-52 w-full rounded-3xl" />
        ) : null}
      </section>

      {isLoading ? <DashboardSkeleton /> : null}

      {isError ? (
        <div className="rounded-xl border border-red-200 dark:border-red-500/30 bg-red-50 dark:bg-red-500/10 px-4 py-3 text-sm text-red-700 dark:text-red-300">
          {getApiError(error).message}
        </div>
      ) : null}

      {data ? (
        <>
          <HintBanner hints={data.hints} />

          <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
            <IdealCard data={data} />
            <ActualCard data={data} />
            <SplitsCard data={data} />
          </div>

          <div className="mt-6 grid grid-cols-1 gap-4 lg:grid-cols-3">
            <RecentSection
              title="Recent Ideal"
              icon={<TargetIcon className="size-4 text-ideal-600 dark:text-ideal-400" />}
              emptyText="No Ideal entries yet - plan your month."
              onOpen={() => dispatch(openQuickAdd({ domain: "ideal" }))}
              openLabel="Add Ideal entry"
            >
              {data.recents.ideal.map((t) => (
                <RecentRow
                  key={t.id}
                  onClick={() =>
                    dispatch(
                      openQuickAdd({
                        domain: "ideal",
                        prefill: {
                          ideal: {
                            type: t.type,
                            amount: t.amount,
                            categoryId: t.categoryId ?? undefined,
                            subcategoryId: t.subcategoryId ?? undefined,
                            description: t.description ?? undefined,
                            date: t.date,
                            notes: t.notes ?? undefined,
                          },
                        },
                      }),
                    )
                  }
                >
                  <span className="flex-1 truncate">
                    {t.description ?? t.categoryName ?? "Ideal entry"}
                  </span>
                  <span
                    className={cn(
                      "font-medium tabular-nums",
                      t.type === "INCOMING"
                        ? "text-ideal-700 dark:text-ideal-300"
                        : "text-slate-700 dark:text-slate-300",
                    )}
                  >
                    {t.type === "INCOMING"
                      ? formatMoneySigned(t.amount)
                      : `-${formatMoney(t.amount)}`}
                  </span>
                </RecentRow>
              ))}
            </RecentSection>

            <RecentSection
              title="Recent Actual"
              icon={<ArrowUpIcon className="size-4 text-actual-600 dark:text-actual-400" />}
              emptyText="No transactions yet - accounts are optional."
              onOpen={() => dispatch(openQuickAdd({ domain: "actual" }))}
              openLabel="Record transaction"
            >
              {data.recents.actual.map((t) => (
                <RecentRow
                  key={t.id}
                  onClick={() =>
                    dispatch(
                      openQuickAdd({
                        domain: "actual",
                        prefill: {
                          actual: {
                            type: t.type,
                            amount: t.amount,
                            categoryId: t.categoryId ?? undefined,
                            subcategoryId: t.subcategoryId ?? undefined,
                            accountId: t.accountId ?? undefined,
                            transferToAccountId:
                              t.transferToAccountId ?? undefined,
                            paymentMethod: t.paymentMethod ?? undefined,
                            description: t.description ?? undefined,
                            date: t.date,
                            notes: t.notes ?? undefined,
                          },
                        },
                      }),
                    )
                  }
                >
                  {t.type === "TRANSFER" ? (
                    <SwapIcon className="size-3.5 shrink-0 text-slate-400 dark:text-slate-500" />
                  ) : null}
                  <span className="flex-1 truncate">
                    {t.description ??
                      t.categoryName ??
                      (t.type === "TRANSFER"
                        ? `${t.accountName ?? "Account"} → ${t.transferToAccountName ?? "Account"}`
                        : "Transaction")}
                  </span>
                  <span
                    className={cn(
                      "font-medium tabular-nums",
                      t.type === "INCOMING"
                        ? "text-actual-700 dark:text-actual-300"
                        : "text-slate-700 dark:text-slate-300",
                    )}
                  >
                    {t.type === "INCOMING"
                      ? formatMoneySigned(t.amount)
                      : `-${formatMoney(t.amount)}`}
                  </span>
                </RecentRow>
              ))}
            </RecentSection>

            <RecentSection
              title="Recent Splits"
              icon={<UsersIcon className="size-4 text-splits-600 dark:text-splits-400" />}
              emptyText="No split expenses yet."
              onOpen={() => dispatch(openQuickAdd({ domain: "splits" }))}
              openLabel="Add split expense"
            >
              {data.recents.splits.map((t) => (
                <RecentRow
                  key={t.id}
                  onClick={() =>
                    dispatch(
                      openQuickAdd({
                        domain: "splits",
                        prefill: {
                          splits: {
                            groupId: t.groupId ?? undefined,
                            createdByPersonId: t.createdByPersonId,
                            description: t.description ?? undefined,
                            totalAmount: t.totalAmount,
                            date: t.date,
                            participants: t.participants.map((p) => ({
                              personId: p.personId,
                              paidAmount: p.paidAmount,
                            })),
                          },
                        },
                      }),
                    )
                  }
                >
                  <span className="flex-1 truncate">
                    {t.description ?? t.groupName ?? "Split expense"}
                  </span>
                  <span className="font-medium tabular-nums text-slate-700 dark:text-slate-300">
                    {formatMoney(t.totalAmount)}
                  </span>
                </RecentRow>
              ))}
            </RecentSection>
          </div>
        </>
      ) : null}
    </>
  );
}

const secondaryLink =
  "inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white/70 justify-center whitespace-nowrap px-4 py-3 text-sm max-sm:px-2 font-medium text-slate-700 transition-colors hover:border-slate-300 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-800/40 dark:text-slate-300 dark:hover:bg-slate-800";

function greeting(): string {
  const h = new Date().getHours();
  if (h < 5) return "Working late";
  if (h < 12) return "Good morning";
  if (h < 17) return "Good afternoon";
  return "Good evening";
}

// ---------------------------------------------------------------------------
// Balance card - the month's real money movement (Actual system)
// ---------------------------------------------------------------------------

function BalanceCard({ data }: { data: DashboardResponse }) {
  const { moneyIn, moneyOut, netCashFlow, txnCount } = data.actual;
  const total = moneyIn + moneyOut;
  const inShare = total > 0 ? (moneyIn / total) * 100 : 50;
  return (
    <Link
      href="/actual"
      className="hero-surface group relative isolate flex flex-col justify-between overflow-hidden rounded-3xl p-5 sm:p-6 shadow-[var(--shadow-glow,var(--shadow-lg))] transition-transform hover:-translate-y-0.5"
    >
      {/* soft arcs, echoing the split-coin mark */}
      <svg
        viewBox="0 0 200 200"
        className="pointer-events-none absolute -right-16 -top-20 -z-10 size-72 text-snow/10"
        aria-hidden="true"
      >
        <circle cx="100" cy="100" r="70" fill="none" stroke="currentColor" strokeWidth="1" />
        <circle cx="100" cy="100" r="96" fill="none" stroke="currentColor" strokeWidth="1" />
      </svg>

      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="text-xs font-medium uppercase tracking-[0.14em] text-snow/60">
            Net cash flow
          </p>
          <p className="mt-2 break-all font-display text-[clamp(1.75rem,9vw,2.25rem)] font-semibold leading-tight tabular-nums tracking-tight sm:text-[44px]">
            {formatMoneySigned(netCashFlow)}
          </p>
          <p className="mt-1 text-xs text-snow/60">
            {txnCount} transaction{txnCount === 1 ? "" : "s"} this month
          </p>
        </div>
        <span className="shrink-0 rounded-full border border-snow/20 bg-snow/10 px-2.5 py-1 text-[11px] font-medium backdrop-blur">
          Actual
        </span>
      </div>

      <div className="mt-6">
        <div className="flex h-1.5 overflow-hidden rounded-full bg-snow/15">
          <div
            className="rounded-full bg-snow"
            style={{ width: `${inShare}%` }}
          />
        </div>
        <div className="mt-3 grid grid-cols-2 gap-3">
          <Flow label="Money in" value={moneyIn} icon={<ArrowDownIcon />} />
          <Flow label="Money out" value={moneyOut} icon={<ArrowUpIcon />} dim />
        </div>
      </div>
    </Link>
  );
}

function Flow({
  label,
  value,
  icon,
  dim,
}: {
  label: string;
  value: number;
  icon: React.ReactNode;
  dim?: boolean;
}) {
  return (
    <div className="flex min-w-0 items-center gap-2 rounded-2xl bg-snow/10 px-2.5 py-2.5 backdrop-blur sm:gap-2.5 sm:px-3">
      <span
        className={cn(
          "flex size-8 shrink-0 items-center justify-center rounded-xl max-[420px]:hidden [&_svg]:size-4",
          dim ? "bg-snow/10 text-snow/80" : "bg-snow text-[#0c1f5c]",
        )}
      >
        {icon}
      </span>
      <div className="min-w-0">
        <p className="text-[11px] text-snow/60">{label}</p>
        <p className="truncate text-sm font-semibold tabular-nums">
          {formatMoney(value)}
        </p>
      </div>
    </div>
  );
}

// ---------------------------------------------------------------------------
// System cards
// ---------------------------------------------------------------------------

function CardShell({
  href,
  label,
  icon,
  accentChip,
  headline,
  children,
}: {
  href: string;
  label: string;
  icon: React.ReactNode;
  accentChip: string;
  headline: { label: string; value: string; tone?: "danger"; caption?: string };
  children: React.ReactNode;
}) {
  return (
    <Link
      href={href}
      className="group card flex min-w-0 flex-col rounded-2xl p-4 sm:p-5 transition-[transform,border-color] hover:-translate-y-0.5 hover:border-brand/40"
    >
      <div className="flex items-center justify-between">
        <span className="flex items-center gap-2.5">
          <span
            className={cn(
              "flex size-9 shrink-0 items-center justify-center rounded-xl [&_svg]:size-[18px]",
              accentChip,
            )}
          >
            {icon}
          </span>
          <span className="text-sm font-semibold text-slate-800 dark:text-slate-100">
            {label}
          </span>
        </span>
        <ChevronRightIcon className="size-4 text-slate-400 transition-transform group-hover:translate-x-0.5 dark:text-slate-500" />
      </div>
      <div className="mt-5">
        <p className="text-xs text-slate-500 dark:text-slate-400">{headline.label}</p>
        <p
          className={cn(
            "mt-1 font-display text-2xl font-semibold tabular-nums tracking-tight text-slate-900 dark:text-slate-100",
            headline.tone === "danger" && "text-red-600 dark:text-red-400",
          )}
        >
          {headline.value}
        </p>
        {headline.caption ? (
          <p className="mt-0.5 text-[11px] text-slate-400 dark:text-slate-500">
            {headline.caption}
          </p>
        ) : null}
      </div>
      <dl className="mt-4 space-y-2 border-t border-slate-200/70 pt-4 dark:border-slate-700/60">
        {children}
      </dl>
    </Link>
  );
}

function Row({
  label,
  value,
  valueClass,
  caption,
}: {
  label: string;
  value: string;
  valueClass?: string;
  caption?: string;
}) {
  return (
    <div>
      <div className="flex items-baseline justify-between gap-2">
        <dt className="text-xs text-slate-500 dark:text-slate-400">
          {label}
        </dt>
        <dd
          className={cn(
            "text-sm font-medium tabular-nums text-slate-800 dark:text-slate-200",
            valueClass,
          )}
        >
          {value}
        </dd>
      </div>
      {caption ? <p className="mt-0.5 text-[11px] text-slate-400 dark:text-slate-500">{caption}</p> : null}
    </div>
  );
}

function IdealCard({ data }: { data: DashboardResponse }) {
  const ideal = data.ideal;
  return (
    <CardShell
      href="/ideal"
      label="Ideal"
      icon={<TargetIcon />}
      accentChip="bg-ideal-50 dark:bg-ideal-500/15 text-ideal-600 dark:text-ideal-300"
      headline={
        ideal.overBudget
          ? {
              label: "Over budget by",
              value: formatMoney(ideal.overBudgetAmount),
              tone: "danger",
              caption: "A planning value - not a bank balance.",
            }
          : {
              label: "Budget remaining",
              value: formatMoney(ideal.budgetRemaining),
              caption: "A planning value - not a bank balance.",
            }
      }
    >
      <Row label="Total incoming" value={formatMoney(ideal.totalIncoming)} />
      <Row
        label="Utilization"
        value={
          ideal.utilizationPercent === null
            ? "N/A"
            : `${ideal.utilizationPercent.toFixed(1)}%`
        }
      />
    </CardShell>
  );
}

function ActualCard({ data }: { data: DashboardResponse }) {
  const actual = data.actual;
  return (
    <CardShell
      href="/actual"
      label="Actual"
      icon={<ArrowUpIcon />}
      accentChip="bg-actual-50 dark:bg-actual-500/15 text-actual-600 dark:text-actual-300"
      headline={{
        label: "Spent this month",
        value: formatMoney(actual.moneyOut),
        caption: `${actual.txnCount} transaction${actual.txnCount === 1 ? "" : "s"}`,
      }}
    >
      <Row label="Money in" value={formatMoney(actual.moneyIn)} />
      <Row
        label="Net cash flow"
        value={formatMoneySigned(actual.netCashFlow)}
        valueClass={actual.netCashFlow < 0 ? "text-red-600 dark:text-red-400" : undefined}
      />
    </CardShell>
  );
}

function SplitsCard({ data }: { data: DashboardResponse }) {
  const splits = data.splits;
  return (
    <CardShell
      href="/splits"
      label="Splits"
      icon={<UsersIcon />}
      accentChip="bg-splits-50 dark:bg-splits-500/15 text-splits-600 dark:text-splits-300"
      headline={{
        label: "Net balance",
        value: formatMoneySigned(splits.netBalance),
        tone: splits.netBalance < 0 ? "danger" : undefined,
        caption:
          splits.netBalance < 0
            ? "You owe more than you're owed."
            : splits.netBalance > 0
              ? "Others owe you more than you owe."
              : "All square.",
      }}
    >
      <Row label="You owe" value={formatMoney(splits.youOwe)} />
      <Row label="Owed to you" value={formatMoney(splits.owedToYou)} />
    </CardShell>
  );
}

// ---------------------------------------------------------------------------
// Hints (§35 empty states)
// ---------------------------------------------------------------------------

function HintBanner({ hints }: { hints: DashboardResponse["hints"] }) {
  const dispatch = useAppDispatch();
  if (!hints.needsIdealMonth && !hints.hasNoPeople && !hints.hasNoAccounts) {
    return null;
  }
  return (
    <div className="mb-4 flex flex-wrap items-center gap-x-4 gap-y-2 card rounded-xl px-4 py-3 text-sm">
      {hints.needsIdealMonth ? (
        <span className="flex flex-wrap items-center gap-x-2 gap-y-1.5 text-slate-600 dark:text-slate-400">
          <TargetIcon className="size-4 text-ideal-600 dark:text-ideal-400" />
          Start your month to begin planning.
          <Button size="sm" onClick={() => dispatch(openStartMonth())}>
            Start your month
          </Button>
        </span>
      ) : null}
      {hints.hasNoPeople ? (
        <span className="flex flex-wrap items-center gap-x-2 gap-y-1.5 text-slate-600 dark:text-slate-400">
          <UsersIcon className="size-4 text-splits-600 dark:text-splits-400" />
          Add people to start splitting expenses.
          <Link
            href="/people"
            className="font-medium text-splits-700 dark:text-splits-300 hover:underline"
          >
            Add a person
          </Link>
        </span>
      ) : null}
      {hints.hasNoAccounts ? (
        <span className="flex flex-wrap items-center gap-x-2 gap-y-1.5 text-slate-500 dark:text-slate-400">
          <InfoIcon className="size-4 text-slate-400 dark:text-slate-500" />
          Accounts are optional - you can record transactions without them.
        </span>
      ) : null}
    </div>
  );
}

// ---------------------------------------------------------------------------
// Recents
// ---------------------------------------------------------------------------

function RecentSection({
  title,
  icon,
  emptyText,
  openLabel,
  onOpen,
  children,
}: {
  title: string;
  icon: React.ReactNode;
  emptyText: string;
  openLabel: string;
  onOpen: () => void;
  children: React.ReactNode;
}) {
  const hasItems = Array.isArray(children) ? children.length > 0 : !!children;
  return (
    <section className="card min-w-0 rounded-2xl p-4 sm:p-5">
      <div className="mb-3 flex items-center justify-between gap-2">
        <h2 className="flex items-center gap-2 font-display text-sm font-semibold text-slate-800 dark:text-slate-100">
          {icon}
          {title}
        </h2>
        <button
          onClick={onOpen}
          className="-my-1 flex shrink-0 items-center gap-1 rounded-md px-2 py-2 text-xs font-medium text-slate-500 dark:text-slate-400 hover:bg-brand-subtle hover:text-brand dark:hover:bg-brand/15 cursor-pointer"
        >
          <PlusIcon className="size-3.5" />
          {openLabel}
        </button>
      </div>
      {hasItems ? (
        <div className="space-y-1">{children}</div>
      ) : (
        <p className="rounded-xl border border-dashed border-slate-200 px-3 py-6 text-center text-xs text-slate-400 dark:border-slate-700/70 dark:text-slate-500">
          {emptyText}
        </p>
      )}
    </section>
  );
}

function RecentRow({
  onClick,
  children,
}: {
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      onClick={onClick}
      title="Reuse in Quick Add"
      className="flex w-full items-center gap-2 rounded-xl px-2.5 py-2 text-left text-sm text-slate-700 dark:text-slate-300 transition-colors hover:bg-slate-50 dark:hover:bg-slate-800/50 cursor-pointer"
    >
      {children}
    </button>
  );
}

// ---------------------------------------------------------------------------
// Loading skeleton
// ---------------------------------------------------------------------------

function DashboardSkeleton() {
  return (
    <div aria-busy>
      <div className="mb-4">
        <Skeleton className="h-12 w-full rounded-xl" />
      </div>
      <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
        {[0, 1, 2].map((i) => (
          <div key={i} className="card rounded-2xl p-5">
            <div className="flex items-center justify-between">
              <Skeleton className="size-9 rounded-xl" />
              <Skeleton className="h-4 w-14" />
            </div>
            <div className="mt-4 space-y-3">
              <Skeleton className="h-4 w-full" />
              <Skeleton className="h-4 w-3/4" />
              <Skeleton className="h-4 w-1/2" />
            </div>
          </div>
        ))}
      </div>
      <div className="mt-6 grid grid-cols-1 gap-4 lg:grid-cols-3">
        {[0, 1, 2].map((i) => (
          <div key={i} className="card rounded-2xl p-5">
            <Skeleton className="mb-3 h-4 w-28" />
            <div className="space-y-2">
              <Skeleton className="h-8 w-full" />
              <Skeleton className="h-8 w-full" />
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
