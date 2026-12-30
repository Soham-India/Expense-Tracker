"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { Skeleton } from "@/components/ui/Skeleton";
import { toast } from "@/components/ui/toast";
import {
  useAddGroupMemberMutation,
  useGetGroupsQuery,
  useGetPeopleQuery,
  useRemoveGroupMemberMutation,
} from "@/features/splits/splitsApi";
import { getApiError } from "@/lib/apiError";
import { cn } from "@/lib/cn";
import type { GroupResponse } from "@/types/api";

export function GroupsTab({
  onEdit,
  onDelete,
  onViewExpenses,
}: {
  onEdit: (g: GroupResponse) => void;
  onDelete: (g: GroupResponse) => void;
  onViewExpenses: (groupId: string) => void;
}) {
  const {
    data: groups = [],
    isLoading,
    isError,
    error,
    refetch,
  } = useGetGroupsQuery();
  const { data: people = [] } = useGetPeopleQuery();
  const [addMember, { isLoading: adding }] = useAddGroupMemberMutation();
  const [removeMember] = useRemoveGroupMemberMutation();
  const [memberPick, setMemberPick] = useState<Record<string, string>>({});

  const activePeople = people.filter((p) => !p.archived);

  async function onAdd(g: GroupResponse) {
    const personId = memberPick[g.id];
    if (!personId) return;
    try {
      await addMember({ groupId: g.id, body: { personId } }).unwrap();
      setMemberPick((m) => ({ ...m, [g.id]: "" }));
      toast.success("Member added");
    } catch (err) {
      toast.error(getApiError(err).message);
    }
  }

  async function onRemove(g: GroupResponse, personId: string) {
    try {
      await removeMember({ groupId: g.id, personId }).unwrap();
      toast.success("Member removed");
    } catch (err) {
      toast.error(getApiError(err).message);
    }
  }

  if (isLoading) {
    return (
      <div className="grid gap-4 sm:grid-cols-2">
        <Skeleton className="h-40 rounded-xl" />
        <Skeleton className="h-40 rounded-xl" />
      </div>
    );
  }

  if (isError) {
    return <ErrorPanel error={error} onRetry={refetch} />;
  }

  if (groups.length === 0) {
    return (
      <div className="rounded-2xl border border-dashed border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 p-8 text-center text-sm text-slate-500 dark:text-slate-400">
        No groups yet - create one to organize shared expenses (optional).
      </div>
    );
  }

  return (
    <div className="grid gap-4 sm:grid-cols-2">
      {groups.map((g) => {
        const candidates = activePeople.filter(
          (p) => !g.members.some((m) => m.personId === p.id),
        );
        return (
          <div
            key={g.id}
            className={cn(
              "rounded-2xl border bg-white dark:bg-slate-900 p-4",
              g.status === "ARCHIVED"
                ? "border-slate-200 dark:border-slate-800 opacity-70"
                : "border-slate-200 dark:border-slate-800",
            )}
          >
            <div className="flex items-start justify-between gap-2">
              <div className="min-w-0">
                <p className="truncate text-sm font-semibold text-slate-800 dark:text-slate-100">
                  {g.name}
                </p>
                {g.description ? (
                  <p className="mt-0.5 line-clamp-2 text-xs text-slate-500 dark:text-slate-400">
                    {g.description}
                  </p>
                ) : null}
              </div>
              <span
                className={cn(
                  "shrink-0 rounded-full px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide",
                  g.status === "ACTIVE"
                    ? "bg-splits-50 dark:bg-splits-500/10 text-splits-700 dark:text-splits-300"
                    : "bg-slate-100 dark:bg-slate-800 text-slate-500 dark:text-slate-400",
                )}
              >
                {g.status}
              </span>
            </div>

            <div className="mt-3 flex flex-wrap gap-1.5">
              {g.members.length === 0 ? (
                <span className="text-xs text-slate-400 dark:text-slate-500">
                  No members yet
                </span>
              ) : (
                g.members.map((m) => (
                  <span
                    key={m.personId}
                    className="inline-flex items-center gap-1 rounded-full bg-slate-100 dark:bg-slate-800 py-0.5 pl-2.5 pr-1 text-xs text-slate-700 dark:text-slate-300"
                  >
                    {m.personName}
                    {m.self ? " (you)" : ""}
                    <button
                      type="button"
                      onClick={() => onRemove(g, m.personId)}
                      aria-label={`Remove ${m.personName}`}
                      className="rounded-full px-1 text-slate-400 dark:text-slate-500 hover:bg-slate-200 dark:hover:bg-slate-700 hover:text-slate-700 dark:hover:text-slate-300 cursor-pointer"
                    >
                      ×
                    </button>
                  </span>
                ))
              )}
            </div>

            {g.status === "ACTIVE" && candidates.length > 0 ? (
              <div className="mt-3 flex gap-2">
                <select
                  value={memberPick[g.id] ?? ""}
                  onChange={(e) =>
                    setMemberPick((m) => ({ ...m, [g.id]: e.target.value }))
                  }
                  className="min-w-0 flex-1 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2 py-1.5 text-xs text-slate-600 dark:text-slate-400 cursor-pointer"
                  aria-label={`Add member to ${g.name}`}
                >
                  <option value="">Add member…</option>
                  {candidates.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.self ? "You" : p.name}
                    </option>
                  ))}
                </select>
                <Button
                  size="sm"
                  variant="secondary"
                  loading={adding}
                  disabled={!memberPick[g.id]}
                  onClick={() => onAdd(g)}
                >
                  Add
                </Button>
              </div>
            ) : null}

            <div className="mt-3 flex gap-3 border-t border-slate-100 dark:border-slate-800 pt-2.5 text-xs">
              <button
                type="button"
                onClick={() => onEdit(g)}
                className="font-medium text-slate-500 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 cursor-pointer"
              >
                Edit
              </button>
              <button
                type="button"
                onClick={() => onDelete(g)}
                className="font-medium text-red-500 hover:text-red-700 dark:hover:text-red-300 cursor-pointer"
              >
                Delete
              </button>
              <button
                type="button"
                onClick={() => onViewExpenses(g.id)}
                className="ml-auto font-medium text-splits-700 dark:text-splits-300 hover:underline cursor-pointer"
              >
                View expenses
              </button>
            </div>
          </div>
        );
      })}
    </div>
  );
}
