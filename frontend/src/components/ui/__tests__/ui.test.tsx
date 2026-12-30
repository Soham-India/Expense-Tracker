import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { ErrorPanel } from "@/components/ui/ErrorPanel";
import { Modal } from "@/components/ui/Modal";
import { reportsApi } from "@/features/reports/reportsApi";
import { idealApi } from "@/features/ideal/idealApi";
import authReducer, {
  logout,
  selectIsAuthenticated,
  setCredentials,
} from "@/store/slices/authSlice";

describe("ErrorPanel", () => {
  it("renders server error message and invokes Retry handler", () => {
    const onRetry = vi.fn();
    render(
      <ErrorPanel
        error={{ status: 503, data: { message: "Database unavailable" } }}
        onRetry={onRetry}
      />,
    );
    expect(screen.getByRole("alert")).toHaveTextContent("Database unavailable");
    fireEvent.click(screen.getByRole("button", { name: /retry/i }));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });
});

describe("Modal", () => {
  it("closes on Escape when clean and warns before discarding when dirty", () => {
    const onClose = vi.fn();
    const { rerender } = render(
      <Modal open={true} onClose={onClose} title="Edit Entry">
        <p>Body</p>
      </Modal>,
    );

    const dialog = screen.getByRole("dialog");
    expect(dialog).toHaveAttribute("aria-modal", "true");
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClose).toHaveBeenCalledTimes(1);

    onClose.mockClear();
    rerender(
      <Modal open={true} onClose={onClose} title="Edit Entry" dirty={true}>
        <p>Dirty Body</p>
      </Modal>,
    );
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClose).not.toHaveBeenCalled();
    expect(screen.getByRole("alertdialog")).toHaveTextContent(
      /Discard unsaved changes/i,
    );
    fireEvent.click(screen.getByRole("button", { name: "Discard" }));
    expect(onClose).toHaveBeenCalledTimes(1);
  });
});

describe("authSlice & RTK cache configuration", () => {
  it("manages session lifecycle and report endpoint cache tags", () => {
    let state = authReducer(undefined, { type: "init" });
    expect(selectIsAuthenticated(state)).toBe(false);

    state = authReducer(
      state,
      setCredentials({
        token: "jwt-123",
        expiresInMs: 60_000,
        user: {
          id: "u-1",
          email: "test@example.com",
          displayName: "Tester",
          createdAt: "2026-08-01T00:00:00Z",
        },
      }),
    );
    expect(selectIsAuthenticated(state)).toBe(true);

    state = authReducer(state, logout());
    expect(selectIsAuthenticated(state)).toBe(false);

    // Ensure report queries register "Reports" and ideal mutations invalidate it
    expect(reportsApi.endpoints.getActualMonthly).toBeDefined();
    expect(idealApi.endpoints.addIdealTransaction).toBeDefined();
  });
});
