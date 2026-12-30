import { describe, expect, it } from "vitest";
import { renderHook } from "@testing-library/react";
import { getApiError } from "@/lib/apiError";
import { buildCsv } from "@/lib/csv";
import {
  defaultDateForMonth,
  currentMonthStr,
  isValidDateString,
  isValidMonthString,
  todayStr,
} from "@/lib/dates";
import {
  formatBalanceOrNull,
  formatMoney,
  formatMoneySigned,
  formatPercent,
  money,
  sumMoney,
} from "@/lib/money";
import { useIdempotencyKey } from "@/lib/useIdempotencyKey";
import {
  amountSchema,
  blankToUndefined,
  dateSchema,
  SIGNED_AMOUNT_PATTERN,
} from "@/lib/validation";

describe("money helpers", () => {
  it("performs exact decimal math without float drift", () => {
    expect(sumMoney([0.1, 0.2]).toNumber()).toBe(0.3);
    expect(money("1234.56").times(2).toFixed(2)).toBe("2469.12");
  });

  it("formats INR values, signs, percentages, and null balances per §6.6", () => {
    expect(formatMoney(1234.5)).toContain("1,234.50");
    expect(formatMoneySigned(500)).toMatch(/^\+/);
    expect(formatMoneySigned(-500)).toMatch(/^-/);
    expect(formatPercent(null)).toBe("N/A");
    expect(formatPercent(42.56, 1)).toBe("42.6%");
    expect(formatBalanceOrNull(null)).toEqual({
      text: "balance not configured",
      configured: false,
    });
    expect(formatBalanceOrNull(0).configured).toBe(true);
  });
});

describe("date helpers", () => {
  it("validates yyyy-MM-dd and yyyy-MM strictly", () => {
    expect(isValidDateString("2026-08-19")).toBe(true);
    expect(isValidDateString("2026-02-30")).toBe(false);
    expect(isValidDateString("19-08-2026")).toBe(false);
    expect(isValidMonthString("2026-08")).toBe(true);
    expect(isValidMonthString("2026-13")).toBe(false);
  });

  it("clamps non-current month defaults safely (Feb has 28 days)", () => {
    expect(defaultDateForMonth("2026-02")).toBe("2026-02-15");
    expect(defaultDateForMonth(null)).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });
});

describe("csv export helper", () => {
  it("prefixes formula triggers on text cells and escapes commas/quotes", () => {
    const csv = buildCsv(
      ["Name", "Amount", "Note"],
      [["=cmd", -45, 'Lunch, "team"']],
    );
    expect(csv.startsWith("\uFEFF")).toBe(true);
    expect(csv).toContain("'=cmd,-45,\"Lunch, \"\"team\"\"\"");
  });
});

describe("apiError normalizer", () => {
  it("extracts backend status, message, and fieldErrors (including 409 conflicts)", () => {
    const parsed = getApiError({
      status: 409,
      data: {
        status: 409,
        message: "Record was modified in another session",
        fieldErrors: { name: "Conflict" },
      },
    });
    expect(parsed.status).toBe(409);
    expect(parsed.message).toBe("Record was modified in another session");
    expect(parsed.fieldErrors).toEqual({ name: "Conflict" });
  });

  it("handles FETCH_ERROR cleanly", () => {
    expect(getApiError({ status: "FETCH_ERROR" }).message).toContain(
      "Cannot reach the server",
    );
  });
});

describe("validation schemas", () => {
  it("rejects zero, >2 decimals, or >12 integer digits and validates signed amounts (M8, M17)", () => {
    expect(amountSchema.safeParse("0").success).toBe(false);
    expect(amountSchema.safeParse("12.345").success).toBe(false);
    expect(amountSchema.safeParse("1000000000000").success).toBe(false);
    expect(amountSchema.safeParse("1000000000000.00").success).toBe(false);
    expect(amountSchema.safeParse("999999999999.99").success).toBe(true);
    expect(amountSchema.safeParse("99.95").success).toBe(true);
    expect(SIGNED_AMOUNT_PATTERN.test("-2500.50")).toBe(true);
    expect(SIGNED_AMOUNT_PATTERN.test("-1000000000000")).toBe(false);
    expect(SIGNED_AMOUNT_PATTERN.test("-12.345")).toBe(false);
    expect(dateSchema.safeParse("2026-08-31").success).toBe(true);
    expect(dateSchema.safeParse("2026-08-32").success).toBe(false);
    expect(blankToUndefined("   ")).toBeUndefined();
    expect(blankToUndefined(" note ")).toBe("note");
  });

  it("formats todayStr and currentMonthStr in explicit user timezone (M9)", () => {
    expect(todayStr("Asia/Kolkata")).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    expect(currentMonthStr("America/New_York")).toMatch(/^\d{4}-\d{2}$/);
  });
});

describe("useIdempotencyKey hook", () => {
  it("reuses key for identical payload retries and rotates on payload change or reset", () => {
    const { result } = renderHook(() => useIdempotencyKey());
    const key1 = result.current.keyFor({ amount: 100 });
    const keyRetry = result.current.keyFor({ amount: 100 });
    expect(keyRetry).toBe(key1);

    const keyChanged = result.current.keyFor({ amount: 200 });
    expect(keyChanged).not.toBe(key1);

    result.current.resetKey();
    const keyAfterReset = result.current.keyFor({ amount: 200 });
    expect(keyAfterReset).not.toBe(keyChanged);
  });
});
