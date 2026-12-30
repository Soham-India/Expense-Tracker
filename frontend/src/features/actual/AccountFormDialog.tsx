"use client";

import { useForm } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import { Modal, useModalDirty } from "@/components/ui/Modal";
import { Button } from "@/components/ui/Button";
import { Input, Select } from "@/components/ui/Field";
import { toast } from "@/components/ui/toast";
import {
  useCreateAccountMutation,
  useUpdateAccountMutation,
} from "@/features/actual/actualApi";
import { getApiError } from "@/lib/apiError";
import { money } from "@/lib/money";
import { useIdempotencyKey } from "@/lib/useIdempotencyKey";
import { SIGNED_AMOUNT_PATTERN } from "@/lib/validation";
import type { AccountResponse, AccountType } from "@/types/api";

const accountTypes: AccountType[] = ["BANK", "CASH", "UPI", "CARD", "OTHER"];

const createSchema = z.object({
  name: z.string().min(1, "Name is required").max(80, "Max 80 characters"),
  accountType: z.enum(["BANK", "CASH", "UPI", "CARD", "OTHER"]),
  startingBalance: z
    .string()
    .refine(
      (v) => v === "" || SIGNED_AMOUNT_PATTERN.test(v),
      "Use up to 12 digits and 2 decimals (negatives allowed)",
    ),
  archived: z.boolean(),
});

type Values = z.infer<typeof createSchema>;

export interface AccountFormDialogProps {
  open: boolean;
  onClose: () => void;
  /** When set the dialog PUTs (edit/archive) instead of POSTs. */
  account?: AccountResponse;
}

export function AccountFormDialog({ open, onClose, account }: AccountFormDialogProps) {
  return (
    <Modal
      open={open}
      onClose={onClose}
      title={account ? "Edit account" : "Add account"}
      subtitle="Accounts are optional - transactions work without them."
      width="sm:max-w-md"
    >
      <AccountFormBody onClose={onClose} account={account} />
    </Modal>
  );
}

function AccountFormBody({
  onClose,
  account,
}: {
  onClose: () => void;
  account?: AccountResponse;
}) {
  const [createAccount, { isLoading: creating }] = useCreateAccountMutation();
  const [updateAccount, { isLoading: updating }] = useUpdateAccountMutation();
  const isLoading = creating || updating;
  const { keyFor, resetKey } = useIdempotencyKey();

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isDirty },
  } = useForm<Values>({
    resolver: zodResolver(createSchema),
    defaultValues: {
      name: account?.name ?? "",
      accountType: account?.accountType ?? "BANK",
      startingBalance:
        account?.startingBalance != null ? String(account.startingBalance) : "",
      archived: account?.archived ?? false,
    },
  });

  useModalDirty(isDirty);

  async function onSubmit(values: Values) {
    const startingBalance = values.startingBalance
      ? money(values.startingBalance).toNumber()
      : null;
    try {
      if (account) {
        await updateAccount({
          id: account.id,
          body: {
            name: values.name,
            accountType: values.accountType,
            startingBalance,
            archived: values.archived,
            version: account.version,
          },
        }).unwrap();
        toast.success("Account updated");
      } else {
        const data = {
          name: values.name,
          accountType: values.accountType,
          startingBalance:
            values.startingBalance !== ""
              ? money(values.startingBalance).toNumber()
              : undefined,
        };
        await createAccount({
          data,
          idempotencyKey: keyFor(data),
        }).unwrap();
        resetKey();
        toast.success("Account created");
      }
      onClose();
    } catch (err) {
      const info = getApiError(err);
      if (info.fieldErrors) {
        for (const [field, message] of Object.entries(info.fieldErrors)) {
          setError(field as keyof Values, { message });
        }
      }
      toast.error(info.message);
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
      <Input
        label="Name"
        required
        maxLength={80}
        placeholder="e.g. HDFC Savings"
        autoFocus
        error={errors.name?.message}
        {...register("name")}
      />
      <Select
        label="Account type"
        error={errors.accountType?.message}
        {...register("accountType")}
      >
        {accountTypes.map((t) => (
          <option key={t} value={t}>
            {t}
          </option>
        ))}
      </Select>
      <Input
        label="Starting balance (optional)"
        inputMode="text"
        placeholder="e.g. 10000 or -2500"
        hint="Negatives allowed (e.g. card debt or overdrawn). Current balance stays hidden until set."
        error={errors.startingBalance?.message}
        {...register("startingBalance")}
      />
      {account ? (
        <label className="flex cursor-pointer items-center gap-2.5 rounded-lg border border-slate-200 dark:border-slate-800 px-3 py-2.5 text-sm">
          <input
            type="checkbox"
            className="size-4 accent-actual-600"
            {...register("archived")}
          />
          <span className="text-slate-700 dark:text-slate-300">
            Archived
            <span className="ml-1.5 text-xs text-slate-400 dark:text-slate-500">
              (hidden from the bar; history kept)
            </span>
          </span>
        </label>
      ) : null}
      <div className="flex justify-end gap-2">
        <Button type="button" variant="secondary" onClick={onClose}>
          Cancel
        </Button>
        <Button type="submit" loading={isLoading}>
          {account ? "Save" : "Create account"}
        </Button>
      </div>
    </form>
  );
}
