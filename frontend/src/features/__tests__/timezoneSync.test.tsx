import { beforeEach, expect, it, vi } from "vitest";
import { render } from "@testing-library/react";
import { TimezoneSync } from "@/features/auth/TimezoneSync";
import { browserTimeZone } from "@/lib/dates";

const mocks = vi.hoisted(() => ({
  user: undefined as { timezone: string | null } | undefined,
  update: vi.fn(),
}));

vi.mock("@/features/auth/authApi", () => ({
  useMeQuery: () => ({ data: mocks.user }),
  useUpdateTimezoneMutation: () => [mocks.update],
}));

beforeEach(() => mocks.update.mockReset());

it("reports the browser zone once for an account without one (M9)", () => {
  mocks.user = { timezone: null };
  const { rerender } = render(<TimezoneSync />);
  mocks.user = { timezone: null };
  rerender(<TimezoneSync />);
  expect(mocks.update).toHaveBeenCalledTimes(1);
  expect(mocks.update).toHaveBeenCalledWith({ timezone: browserTimeZone() });
});

it("never overwrites a saved zone, including UTC, and waits for the user to load", () => {
  mocks.user = undefined;
  const { rerender } = render(<TimezoneSync />);
  mocks.user = { timezone: "UTC" };
  rerender(<TimezoneSync />);
  expect(mocks.update).not.toHaveBeenCalled();
});
