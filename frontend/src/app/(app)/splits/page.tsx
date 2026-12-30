"use client";

import { useState } from "react";
import { addMonths, format, parseISO, subMonths } from "date-fns";
import { PlusIcon, UsersIcon } from "@/components/icons";
import { PageHeader } from "@/components/layout/PageHeader";
import { Button } from "@/components/ui/Button";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { Modal } from "@/components/ui/Modal";
import { toast } from "@/components/ui/toast";
import {
  useDeleteGroupMutation,
  useDeleteSettlementMutation,
  useDeleteSplitExpenseMutation,
} from "@/features/splits/splitsApi";
import { BalancesTab } from "@/features/splits/BalancesTab";
import { ExpensesTab } from "@/features/splits/ExpensesTab";
import { GroupFormDialog } from "@/features/splits/GroupFormDialog";
import { GroupsTab } from "@/features/splits/GroupsTab";
import { SettlementFormDialog } from "@/features/splits/SettlementFormDialog";
import { SettlementsTab } from "@/features/splits/SettlementsTab";
import { SplitExpenseEditor } from "@/features/splits/SplitExpenseEditor";
import { getApiError } from "@/lib/apiError";
import { cn } from "@/lib/cn";
import { currentMonthStr, defaultDateForMonth } from "@/lib/dates";
import { formatMoney } from "@/lib/money";
import type { GroupResponse, SettlementResponse, SplitExpenseResponse } from "@/types/api";

type Tab = "expenses" | "balances" | "groups" | "settlements";

const tabs: Array<{ id: Tab; label: string }> = [
  { id: "expenses", label: "Expenses" },
  { id: "balances", label: "Balances" },
  { id: "groups", label: "Groups" },
  { id: "settlements", label: "Settlements" },
];

export default function SplitsPage() {
  const [tab, setTab] = useState<Tab>("expenses");
  const [month, setMonth] = useState(currentMonthStr());
  const [groupFilter, setGroupFilter] = useState("");
  const [expenseCreateOpen, setExpenseCreateOpen] = useState(false);
  const [editingExpense, setEditingExpense] = useState<SplitExpenseResponse | null>(null);
  const [deletingExpense, setDeletingExpense] = useState<SplitExpenseResponse | null>(null);
  const [settlementOpen, setSettlementOpen] = useState(false);
  const [settlementDefaults, setSettlementDefaults] = useState<{
    from?: string;
    to?: string;
    amount?: number;
  }>({});
  const [editingSettlement, setEditingSettlement] = useState<SettlementResponse | null>(null);
  const [deletingSettlement, setDeletingSettlement] = useState<SettlementResponse | null>(null);
  const [groupCreateOpen, setGroupCreateOpen] = useState(false);
  const [editingGroup, setEditingGroup] = useState<GroupResponse | null>(null);
  const [deletingGroup, setDeletingGroup] = useState<GroupResponse | null>(null);

  function shiftMonth(delta: number) {
    const base = parseISO(`${month}-01`);
    setMonth(format(delta > 0 ? addMonths(base, 1) : subMonths(base, 1), "yyyy-MM"));
  }

  function openSettlement(from?: string, to?: string, amount?: number) {
    setSettlementDefaults({ from, to, amount });
    setSettlementOpen(true);
  }

  return (
    <>
      <PageHeader
        title="Splits"
        subtitle="Obligations between people - recorded as stated, settled explicitly."
        icon={<UsersIcon />}
        accent="splits"
        actions={
          <>
            <Button onClick={() => setExpenseCreateOpen(true)} className="max-sm:w-full">
              <PlusIcon className="size-4" /> Expense
            </Button>
            <Button variant="secondary" onClick={() => openSettlement()} className="max-sm:w-full">
              Settlement
            </Button>
            <Button variant="secondary" onClick={() => setGroupCreateOpen(true)} className="max-sm:w-full">
              New group
            </Button>
          </>
        }
      />

      <div
        className="flex gap-1 overflow-x-auto card rounded-xl p-1 [scrollbar-width:none] sm:gap-1.5"
        role="tablist"
      >
        {tabs.map((t) => (
          <button
            key={t.id}
            role="tab"
            aria-selected={tab === t.id}
            onClick={() => setTab(t.id)}
            className={cn(
              "shrink-0 grow whitespace-nowrap rounded-lg px-3 py-2 text-sm font-medium transition-colors cursor-pointer sm:basis-0 sm:py-1.5",
              tab === t.id
                ? "bg-splits-50 dark:bg-splits-500/10 text-splits-700 dark:text-splits-300"
                : "text-slate-500 dark:text-slate-400 hover:bg-slate-50 dark:hover:bg-slate-800/50",
            )}
          >
            {t.label}
          </button>
        ))}
      </div>

      <div className="mt-5">
        {tab === "expenses" ? (
          <ExpensesTab
            month={month}
            onShiftMonth={shiftMonth}
            groupFilter={groupFilter}
            onGroupFilterChange={setGroupFilter}
            onEdit={setEditingExpense}
            onDelete={setDeletingExpense}
          />
        ) : null}
        {tab === "balances" ? (
          <BalancesTab onSettle={openSettlement} />
        ) : null}
        {tab === "groups" ? (
          <GroupsTab
            onEdit={setEditingGroup}
            onDelete={setDeletingGroup}
            onViewExpenses={(groupId) => {
              setGroupFilter(groupId);
              setTab("expenses");
            }}
          />
        ) : null}
        {tab === "settlements" ? (
          <SettlementsTab
            month={month}
            onShiftMonth={shiftMonth}
            onRecord={() => openSettlement()}
            onEdit={setEditingSettlement}
            onDelete={setDeletingSettlement}
          />
        ) : null}
      </div>

      {/* Expense create/edit */}
      <Modal
        open={expenseCreateOpen}
        onClose={() => setExpenseCreateOpen(false)}
        title="Add split expense"
        subtitle="The server computes every share - recorded as stated."
        width="sm:max-w-2xl"
      >
        <SplitExpenseEditor
          prefill={{ date: defaultDateForMonth(month) }}
          onSuccess={() => setExpenseCreateOpen(false)}
        />
      </Modal>
      <Modal
        open={!!editingExpense}
        onClose={() => setEditingExpense(null)}
        title="Edit split expense"
        subtitle="Editing replaces all participants and re-splits."
        width="sm:max-w-2xl"
      >
        {editingExpense ? (
          <SplitExpenseEditor
            key={editingExpense.id}
            expense={editingExpense}
            onSuccess={() => setEditingExpense(null)}
          />
        ) : null}
      </Modal>

      {/* Delete expense */}
      <DeleteExpenseDialog
        expense={deletingExpense}
        onClose={() => setDeletingExpense(null)}
      />

      {/* Settlement create/edit/delete */}
      <SettlementFormDialog
        open={settlementOpen}
        onClose={() => setSettlementOpen(false)}
        defaultFromPersonId={settlementDefaults.from}
        defaultToPersonId={settlementDefaults.to}
        defaultAmount={settlementDefaults.amount}
      />
      <SettlementFormDialog
        key={editingSettlement?.id ?? "edit-settlement"}
        open={!!editingSettlement}
        onClose={() => setEditingSettlement(null)}
        settlement={editingSettlement ?? undefined}
      />
      <DeleteSettlementDialog
        settlement={deletingSettlement}
        onClose={() => setDeletingSettlement(null)}
      />

      {/* Group create/edit/delete */}
      <GroupFormDialog
        open={groupCreateOpen}
        onClose={() => setGroupCreateOpen(false)}
      />
      <GroupFormDialog
        key={editingGroup?.id ?? "none"}
        open={!!editingGroup}
        onClose={() => setEditingGroup(null)}
        group={editingGroup ?? undefined}
      />
      <DeleteGroupDialog
        group={deletingGroup}
        onClose={() => setDeletingGroup(null)}
      />
    </>
  );
}

function DeleteExpenseDialog({
  expense,
  onClose,
}: {
  expense: SplitExpenseResponse | null;
  onClose: () => void;
}) {
  const [deleteExpense, { isLoading }] = useDeleteSplitExpenseMutation();
  async function onConfirm() {
    if (!expense) return;
    try {
      await deleteExpense(expense.id).unwrap();
      toast.success("Split expense deleted");
      onClose();
    } catch (err) {
      toast.error(getApiError(err).message);
    }
  }
  return (
    <ConfirmDialog
      open={!!expense}
      onClose={onClose}
      onConfirm={onConfirm}
      loading={isLoading}
      title="Delete split expense?"
      message={`"${expense?.description ?? "This expense"}" (${formatMoney(expense?.totalAmount ?? 0)}) and all its shares will be removed. This cannot be undone.`}
    />
  );
}

function DeleteSettlementDialog({
  settlement,
  onClose,
}: {
  settlement: SettlementResponse | null;
  onClose: () => void;
}) {
  const [deleteSettlement, { isLoading }] = useDeleteSettlementMutation();
  async function onConfirm() {
    if (!settlement) return;
    try {
      await deleteSettlement(settlement.id).unwrap();
      toast.success("Settlement deleted");
      onClose();
    } catch (err) {
      toast.error(getApiError(err).message);
    }
  }
  return (
    <ConfirmDialog
      open={!!settlement}
      onClose={onClose}
      onConfirm={onConfirm}
      loading={isLoading}
      title="Delete settlement?"
      message={`Settlement from ${settlement?.fromPersonName ?? ""} to ${settlement?.toPersonName ?? ""} (${formatMoney(settlement?.amount ?? 0)}) will be removed and balances recalculated.`}
    />
  );
}

function DeleteGroupDialog({
  group,
  onClose,
}: {
  group: GroupResponse | null;
  onClose: () => void;
}) {
  const [deleteGroup, { isLoading }] = useDeleteGroupMutation();
  async function onConfirm() {
    if (!group) return;
    try {
      await deleteGroup(group.id).unwrap();
      toast.success("Group deleted");
      onClose();
    } catch (err) {
      toast.error(getApiError(err).message);
      onClose();
    }
  }
  return (
    <ConfirmDialog
      open={!!group}
      onClose={onClose}
      onConfirm={onConfirm}
      loading={isLoading}
      title="Delete group?"
      message={`"${group?.name}" will be removed. Groups with expenses cannot be deleted - archive instead.`}
    />
  );
}
