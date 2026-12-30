"use client";

import { useEffect, useMemo } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import { Modal, useModalDirty } from "@/components/ui/Modal";
import { Button } from "@/components/ui/Button";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { Input, Select, Textarea } from "@/components/ui/Field";
import { Skeleton } from "@/components/ui/Skeleton";
import { toast } from "@/components/ui/toast";
import {
  useCreateSettlementMutation,
  useGetPeopleQuery,
  useUpdateSettlementMutation,
} from "@/features/splits/splitsApi";
import { useGetActualTransactionsQuery } from "@/features/actual/actualApi";
import { getApiError } from "@/lib/apiError";
import { todayStr } from "@/lib/dates";
import { money } from "@/lib/money";
import { useIdempotencyKey } from "@/lib/useIdempotencyKey";
import { amountSchema, blankToUndefined, dateSchema } from "@/lib/validation";
import type { MonthString } from "@/lib/dates";
import type { SettlementResponse } from "@/types/api";

const schema = z
  .object({
    fromPersonId: z.string().min(1, "Pick who paid"),
    toPersonId: z.string().min(1, "Pick who received"),
    amount: amountSchema,
    date: dateSchema,
    note: z.string().max(255, "Max 255 characters"),
    actualTransactionId: z.string(),
  })
  .refine((v) => v.fromPersonId !== v.toPersonId, {
    message: "From and to must be different people",
    path: ["toPersonId"],
  });

type Values = z.infer<typeof schema>;

export interface SettlementFormDialogProps {
  open: boolean;
  onClose: () => void;
  /** Edit mode: PUT (with version) instead of POST. */
  settlement?: SettlementResponse;
  /** Default the payer/payee direction, e.g. from a balance row. */
  defaultFromPersonId?: string;
  defaultToPersonId?: string;
  defaultAmount?: number;
}

export function SettlementFormDialog({
  open,
  onClose,
  settlement,
  defaultFromPersonId,
  defaultToPersonId,
  defaultAmount,
}: SettlementFormDialogProps) {
  return (
    <Modal
      open={open}
      onClose={onClose}
      title={settlement ? "Edit settlement" : "Record settlement"}
      subtitle="Recorded as stated - it never creates an Actual transaction unless you link one."
      width="sm:max-w-md"
    >
      <SettlementFormBody
        open={open}
        onClose={onClose}
        settlement={settlement}
        defaultFromPersonId={defaultFromPersonId}
        defaultToPersonId={defaultToPersonId}
        defaultAmount={defaultAmount}
      />
    </Modal>
  );
}

function SettlementFormBody({
  open,
  onClose,
  settlement,
  defaultFromPersonId,
  defaultToPersonId,
  defaultAmount,
}: {
  open: boolean;
  onClose: () => void;
  settlement?: SettlementResponse;
  defaultFromPersonId?: string;
  defaultToPersonId?: string;
  defaultAmount?: number;
}) {
  const {
    data: people = [],
    isLoading: peopleLoading,
    isError: peopleError,
    error: peopleErr,
    refetch: refetchPeople,
  } = useGetPeopleQuery(!!settlement);
  const [createSettlement, { isLoading: creating }] = useCreateSettlementMutation();
  const [updateSettlement, { isLoading: updating }] = useUpdateSettlementMutation();
  const isLoading = creating || updating;
  const { keyFor, resetKey } = useIdempotencyKey();

  const buildDefaults = (): Values => ({
    fromPersonId: settlement?.fromPersonId ?? defaultFromPersonId ?? "",
    toPersonId: settlement?.toPersonId ?? defaultToPersonId ?? "",
    amount:
      settlement?.amount != null
        ? String(settlement.amount)
        : defaultAmount != null && defaultAmount > 0
          ? String(defaultAmount)
          : "",
    date: settlement?.date ?? todayStr(),
    note: settlement?.note ?? "",
    actualTransactionId: settlement?.actualTransactionId ?? "",
  });

  const {
    register,
    handleSubmit,
    setError,
    watch,
    reset,
    formState: { errors, isDirty },
  } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: buildDefaults(),
  });

  // M4: Always reset form state on open or when the target person/settlement/people change.
  useEffect(() => {
    if (!open || peopleLoading) return;
    reset({
      fromPersonId: settlement?.fromPersonId ?? defaultFromPersonId ?? "",
      toPersonId: settlement?.toPersonId ?? defaultToPersonId ?? "",
      amount:
        settlement?.amount != null
          ? String(settlement.amount)
          : defaultAmount != null && defaultAmount > 0
            ? String(defaultAmount)
            : "",
      date: settlement?.date ?? todayStr(),
      note: settlement?.note ?? "",
      actualTransactionId: settlement?.actualTransactionId ?? "",
    });
    resetKey();
  }, [open, peopleLoading, settlement, defaultFromPersonId, defaultToPersonId, defaultAmount, reset, resetKey]);

  useModalDirty(isDirty);

  // Linking an Actual transaction is explicit and optional (§3.5).
  const date = watch("date");
  const linkMonth: MonthString | undefined = useMemo(
    () => (/^\d{4}-\d{2}/.test(date) ? date.slice(0, 7) : undefined),
    [date],
  );
  const { data: monthTxns = [] } = useGetActualTransactionsQuery(
    { month: linkMonth },
    { skip: !linkMonth },
  );

  // The list only holds the settlement month, so name a link from another month (M5).
  const linkedId = watch("actualTransactionId");
  const linkedElsewhere = !!linkedId && !monthTxns.some((t) => t.id === linkedId);

  const selectablePeople = useMemo(
    () =>
      people.filter(
        (p) =>
          !p.archived ||
          p.id === settlement?.fromPersonId ||
          p.id === settlement?.toPersonId,
      ),
    [people, settlement],
  );

  async function onSubmit(values: Values) {
    try {
      const data = {
        fromPersonId: values.fromPersonId,
        toPersonId: values.toPersonId,
        amount: money(values.amount).toNumber(),
        date: values.date,
        note: blankToUndefined(values.note),
        actualTransactionId: blankToUndefined(values.actualTransactionId),
        version: settlement?.version,
      };
      if (settlement) {
        await updateSettlement({ id: settlement.id, body: data }).unwrap();
        toast.success("Settlement updated");
      } else {
        await createSettlement({
          data,
          idempotencyKey: keyFor(data),
        }).unwrap();
        resetKey();
        toast.success("Settlement recorded");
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

  if (peopleError) {
    return <ErrorPanel error={peopleErr} onRetry={refetchPeople} />;
  }

  if (peopleLoading) {
    return (
      <div className="space-y-3">
        <Skeleton className="h-10 w-full" />
        <Skeleton className="h-10 w-full" />
        <Skeleton className="h-16 w-full" />
      </div>
    );
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
      <div className="grid gap-4 sm:grid-cols-2">
        <Select label="From (paid)" error={errors.fromPersonId?.message} {...register("fromPersonId")}>
          <option value="">Select</option>
          {selectablePeople.map((p) => (
            <option key={p.id} value={p.id}>
              {p.self ? "You" : p.name}
              {p.archived ? " (archived)" : ""}
            </option>
          ))}
        </Select>
        <Select label="To (received)" error={errors.toPersonId?.message} {...register("toPersonId")}>
          <option value="">Select</option>
          {selectablePeople.map((p) => (
            <option key={p.id} value={p.id}>
              {p.self ? "You" : p.name}
              {p.archived ? " (archived)" : ""}
            </option>
          ))}
        </Select>
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Input
          label="Amount"
          inputMode="decimal"
          placeholder="0.00"
          required
          error={errors.amount?.message}
          {...register("amount")}
        />
        <Input
          label="Date"
          type="date"
          required
          error={errors.date?.message}
          {...register("date")}
        />
      </div>
      <Textarea
        label="Note (optional)"
        maxLength={255}
        error={errors.note?.message}
        {...register("note")}
      />
      <Select
        label="Link an Actual transaction (optional)"
        hint="Only when the money movement is already recorded in Actual."
        error={errors.actualTransactionId?.message}
        {...register("actualTransactionId")}
      >
        <option value="">Not linked</option>
        {linkedElsewhere ? (
          <option value={linkedId}>Linked transaction (another month)</option>
        ) : null}
        {monthTxns.map((t) => (
          <option key={t.id} value={t.id}>
            {t.date} · {t.description ?? t.type} · {t.amount}
          </option>
        ))}
      </Select>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="secondary" onClick={onClose}>
          Cancel
        </Button>
        <Button type="submit" loading={isLoading}>
          {settlement ? "Save changes" : "Record settlement"}
        </Button>
      </div>
    </form>
  );
}
