"use client";

import { useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { Button } from "@/components/ui/Button";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { Input, Select } from "@/components/ui/Field";
import { Modal } from "@/components/ui/Modal";
import { Skeleton } from "@/components/ui/Skeleton";
import { toast } from "@/components/ui/toast";
import {
  useDeleteUserAccountMutation,
  useMeQuery,
  useUpdateTimezoneMutation,
} from "@/features/auth/authApi";
import { getApiError } from "@/lib/apiError";
import { browserTimeZone, formatDateLabel } from "@/lib/dates";
import { useAppDispatch, useAppSelector } from "@/store/hooks";
import { apiSlice } from "@/store/api/apiSlice";
import { logout, setUser } from "@/store/slices/authSlice";

const FALLBACK_TIMEZONES = [
  "UTC",
  "Asia/Kolkata",
  "America/New_York",
  "America/Chicago",
  "America/Los_Angeles",
  "Europe/London",
  "Europe/Berlin",
  "Asia/Singapore",
  "Asia/Tokyo",
  "Australia/Sydney",
];

function availableTimezones(current?: string | null): string[] {
  let supported: string[] = [];
  try {
    if (typeof Intl !== "undefined" && typeof Intl.supportedValuesOf === "function") {
      supported = Intl.supportedValuesOf("timeZone");
    }
  } catch {
    supported = [];
  }
  const set = new Set<string>([
    ...FALLBACK_TIMEZONES,
    browserTimeZone(),
    ...(current ? [current] : []),
    ...supported,
  ]);
  return [...set].sort((a, b) => a.localeCompare(b));
}

export function AccountDataSection() {
  const router = useRouter();
  const dispatch = useAppDispatch();
  const token = useAppSelector((s) => s.auth.token);
  const { data: user, isLoading, isError, error, refetch } = useMeQuery();
  const [updateTimezone, { isLoading: savingTimezone }] = useUpdateTimezoneMutation();
  const [deleteAccount, { isLoading: deleting }] = useDeleteUserAccountMutation();

  const [selectedTimezone, setSelectedTimezone] = useState<string | null>(null);
  const [exporting, setExporting] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [confirmText, setConfirmText] = useState("");

  const currentTimezone = selectedTimezone ?? user?.timezone ?? browserTimeZone();
  const timezoneOptions = useMemo(
    () => availableTimezones(user?.timezone),
    [user?.timezone],
  );

  async function handleSaveTimezone() {
    if (!currentTimezone) return;
    try {
      const updated = await updateTimezone({ timezone: currentTimezone }).unwrap();
      dispatch(setUser(updated));
      setSelectedTimezone(null);
      toast.success(`Time zone updated to ${updated.timezone}`);
    } catch (err) {
      toast.error(getApiError(err).message);
    }
  }

  async function handleExportCsv() {
    if (!token || exporting) return;
    setExporting(true);
    try {
      const response = await fetch("/api/export/csv", {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (!response.ok) {
        if (response.status === 401) {
          dispatch(logout());
          dispatch(apiSlice.util.resetApiState());
          router.replace("/login");
          return;
        }
        throw new Error(`Export failed (HTTP ${response.status})`);
      }
      const blob = await response.blob();
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = "expense-tracker-export.csv";
      document.body.appendChild(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
      toast.success("Financial archive exported");
    } catch (err) {
      toast.error(
        err instanceof Error ? err.message : "Could not export data",
      );
    } finally {
      setExporting(false);
    }
  }

  async function handleDeleteAccount(e: React.FormEvent) {
    e.preventDefault();
    if (confirmText.trim() !== "DELETE") return;
    try {
      await deleteAccount().unwrap();
      dispatch(logout());
      dispatch(apiSlice.util.resetApiState());
      toast.success("Your account and data have been permanently deleted");
      router.replace("/login");
    } catch (err) {
      toast.error(getApiError(err).message);
    }
  }

  return (
    <section aria-label="Data and account" className="space-y-4">
      <div>
        <h2 className="text-sm font-semibold text-slate-800 dark:text-slate-100">
          Account & Data
        </h2>
        <p className="text-xs text-slate-400 dark:text-slate-500">
          Export your complete financial archive as CSV or permanently close
          your account.
        </p>
      </div>

      {isLoading ? (
        <Skeleton className="h-28 w-full rounded-2xl" />
      ) : isError ? (
        <ErrorPanel error={error} onRetry={refetch} />
      ) : (
        <div className="card rounded-2xl p-4 sm:p-5 space-y-4">
          {user ? (
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 dark:border-slate-800 pb-3">
              <div>
                <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                  {user.displayName}
                </p>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  {user.email}
                </p>
              </div>
              <p className="text-xs text-slate-400 dark:text-slate-500">
                Member since {formatDateLabel(user.createdAt.slice(0, 10))}
              </p>
            </div>
          ) : null}

          <div className="flex flex-wrap items-end justify-between gap-3 border-b border-slate-100 dark:border-slate-800 pb-4">
            <div className="min-w-0 flex-1">
              <Select
                label="Time zone"
                hint="Controls what counts as today for balances, projections, and report defaults."
                value={currentTimezone}
                onChange={(e) => setSelectedTimezone(e.target.value)}
              >
                {timezoneOptions.map((tz) => (
                  <option key={tz} value={tz}>
                    {tz}
                  </option>
                ))}
              </Select>
            </div>
            <Button
              type="button"
              variant="secondary"
              size="sm"
              loading={savingTimezone}
              disabled={!user || currentTimezone === user.timezone}
              onClick={handleSaveTimezone}
            >
              Save time zone
            </Button>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="min-w-0">
              <p className="text-sm font-medium text-slate-800 dark:text-slate-100">
                Export all data (CSV)
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                Includes categories, accounts, Ideal entries, Actual
                transactions, splits, settlements, and recurring templates.
              </p>
            </div>
            <Button
              type="button"
              variant="secondary"
              size="sm"
              loading={exporting}
              onClick={handleExportCsv}
            >
              Export CSV
            </Button>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 border-t border-red-100 dark:border-red-900/40 pt-4">
            <div className="min-w-0">
              <p className="text-sm font-medium text-red-600 dark:text-red-400">
                Delete account
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                Permanently deletes your account and every financial record.
                Export a backup first — this cannot be undone.
              </p>
            </div>
            <Button
              type="button"
              variant="danger"
              size="sm"
              onClick={() => {
                setConfirmText("");
                setDeleteOpen(true);
              }}
            >
              Delete account
            </Button>
          </div>
        </div>
      )}

      <Modal
        open={deleteOpen}
        onClose={() => !deleting && setDeleteOpen(false)}
        title="Delete your account?"
        subtitle="All accounts, transactions, splits, categories, and settings will be permanently erased."
        width="sm:max-w-md"
      >
        <form onSubmit={handleDeleteAccount} className="space-y-4">
          <Input
            label='Type "DELETE" to confirm permanent removal'
            value={confirmText}
            onChange={(e) => setConfirmText(e.target.value)}
            placeholder="DELETE"
            autoComplete="off"
            autoFocus
          />
          <div className="flex justify-end gap-2">
            <Button
              type="button"
              variant="secondary"
              disabled={deleting}
              onClick={() => setDeleteOpen(false)}
            >
              Cancel
            </Button>
            <Button
              type="submit"
              variant="danger"
              loading={deleting}
              disabled={confirmText.trim() !== "DELETE"}
            >
              Permanently delete
            </Button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
