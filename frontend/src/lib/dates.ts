import {
  format,
  isValid,
  parseISO,
} from "date-fns";

export type DateString = string; // yyyy-MM-dd
export type MonthString = string; // yyyy-MM

export function browserTimeZone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC";
  } catch {
    return "UTC";
  }
}

export function todayStr(timeZone?: string): DateString {
  if (timeZone) {
    try {
      return new Intl.DateTimeFormat("en-CA", {
        timeZone,
        year: "numeric",
        month: "2-digit",
        day: "2-digit",
      }).format(new Date());
    } catch {
      // Fall back to local date when the stored zone is unrecognized.
    }
  }
  return format(new Date(), "yyyy-MM-dd");
}

export function currentMonthStr(timeZone?: string): MonthString {
  return todayStr(timeZone).slice(0, 7);
}

export function isValidDateString(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  return isValid(parseISO(value));
}

export function isValidMonthString(value: string): boolean {
  if (!/^\d{4}-\d{2}$/.test(value)) return false;
  return isValid(parseISO(`${value}-01`));
}

/** "2026-08-12" -> "12 Aug 2026" */
export function formatDateLabel(value: DateString): string {
  const d = parseISO(value);
  return isValid(d) ? format(d, "dd MMM yyyy") : value;
}

/** "2026-08" -> "August 2026" */
export function formatMonthLabel(value: MonthString): string {
  const d = parseISO(`${value}-01`);
  return isValid(d) ? format(d, "MMMM yyyy") : value;
}

/**
 * Default transaction date when creating an entry in `month`:
 * today when `month` is the current month (or null), otherwise the 15th
 * (clamped to the month's length for non-current months).
 */
export function defaultDateForMonth(month: MonthString | null): DateString {
  if (!month || month === currentMonthStr()) {
    return todayStr();
  }
  const [y, m] = month.split("-").map(Number);
  if (!y || !m) return todayStr();
  const days = new Date(y, m, 0).getDate();
  return `${month}-${String(Math.min(15, days)).padStart(2, "0")}`;
}
