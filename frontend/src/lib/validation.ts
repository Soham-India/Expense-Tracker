import { z } from "zod";
import { isValidDateString } from "@/lib/dates";
import { moneyOrZero } from "@/lib/money";

export const AMOUNT_PATTERN = /^\d{1,12}(\.\d{1,2})?$/;
export const SIGNED_AMOUNT_PATTERN = /^-?\d{1,12}(\.\d{1,2})?$/;

/**
 * Money arrives at the API as a JSON number with up to 12 integer digits
 * and 2 decimals (matching server @Digits(integer=12, fraction=2)).
 * Forms keep amounts as strings (no float input quirks) and convert
 * through decimal.js on submit.
 */
export const amountSchema = z
  .string()
  .min(1, "Amount is required")
  .regex(AMOUNT_PATTERN, "Use up to 12 digits and 2 decimals")
  // Zod still runs this when the checks above fail, so skip malformed text.
  .refine(
    (v) => !AMOUNT_PATTERN.test(v) || moneyOrZero(v).greaterThan(0),
    "Must be greater than 0",
  );

export const dateSchema = z
  .string()
  .min(1, "Date is required")
  .refine(isValidDateString, "Use format yyyy-MM-dd");

/** "" -> undefined so optional IDs/notes are omitted from request bodies. */
export function blankToUndefined(v: string | undefined): string | undefined {
  const trimmed = v?.trim();
  return trimmed ? trimmed : undefined;
}
