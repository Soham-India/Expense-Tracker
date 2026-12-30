"use client";

import { useEffect, useId, useInsertionEffect, useRef } from "react";

/**
 * Module-level stack of currently open dialog IDs so nested dialogs
 * (e.g. a discard confirmation over a form modal) handle Escape and
 * Tab-trapping strictly on the topmost dialog, and body scroll stays locked
 * until the last dialog closes.
 */
const dialogStack: string[] = [];
let savedBodyOverflow: string | null = null;

const FOCUSABLE_SELECTOR = [
  "a[href]",
  "button:not([disabled])",
  "input:not([disabled]):not([type='hidden'])",
  "select:not([disabled])",
  "textarea:not([disabled])",
  "[tabindex]:not([tabindex='-1'])",
].join(", ");

function getFocusableElements(container: HTMLElement): HTMLElement[] {
  return Array.from(container.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR)).filter(
    (el) => {
      if (el.closest("[inert]")) return false;
      const style = window.getComputedStyle(el);
      if (style.display === "none" || style.visibility === "hidden") return false;
      return el.getClientRects().length > 0;
    },
  );
}

/**
 * Manages dialog stacking, Escape-to-close, body scroll lock, Tab focus
 * trapping, initial focus placement, and focus restoration on close.
 */
export function useDialogFocus(
  open: boolean,
  containerRef: React.RefObject<HTMLElement | null>,
  onEscape: () => void,
) {
  const id = useId();
  const onEscapeRef = useRef(onEscape);
  useEffect(() => {
    onEscapeRef.current = onEscape;
  }, [onEscape]);

  // autoFocus fields take focus before regular effects run, so the opener has
  // to be recorded earlier. Insertion effects run ahead of that focus call.
  const openerRef = useRef<Element | null>(null);
  useInsertionEffect(() => {
    if (open) openerRef.current = document.activeElement;
  }, [open]);

  useEffect(() => {
    if (!open) return;

    const opener = containerRef.current?.contains(document.activeElement)
      ? openerRef.current
      : document.activeElement;
    const previouslyFocused = opener instanceof HTMLElement ? opener : null;

    if (dialogStack.length === 0) {
      savedBodyOverflow = document.body.style.overflow;
      document.body.style.overflow = "hidden";
    }
    dialogStack.push(id);

    const frame = requestAnimationFrame(() => {
      const container = containerRef.current;
      if (!container) return;
      if (!container.contains(document.activeElement)) {
        container.focus({ preventScroll: true });
      }
    });

    function onKeyDown(e: KeyboardEvent) {
      if (dialogStack[dialogStack.length - 1] !== id) return;
      const container = containerRef.current;
      if (!container) return;

      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        onEscapeRef.current();
        return;
      }

      if (e.key === "Tab") {
        const focusables = getFocusableElements(container);
        if (focusables.length === 0) {
          e.preventDefault();
          container.focus({ preventScroll: true });
          return;
        }
        const first = focusables[0];
        const last = focusables[focusables.length - 1];
        const active = document.activeElement as HTMLElement | null;

        if (e.shiftKey) {
          if (!active || active === first || !container.contains(active)) {
            e.preventDefault();
            last.focus();
          }
        } else {
          if (!active || active === last || !container.contains(active)) {
            e.preventDefault();
            first.focus();
          }
        }
      }
    }

    document.addEventListener("keydown", onKeyDown, true);

    return () => {
      cancelAnimationFrame(frame);
      document.removeEventListener("keydown", onKeyDown, true);

      const idx = dialogStack.lastIndexOf(id);
      if (idx !== -1) dialogStack.splice(idx, 1);

      if (dialogStack.length === 0 && savedBodyOverflow !== null) {
        document.body.style.overflow = savedBodyOverflow;
        savedBodyOverflow = null;
      }

      if (previouslyFocused && previouslyFocused.isConnected) {
        const parentDialog = previouslyFocused.closest("[data-dialog-root]");
        const parentStillOpen =
          !parentDialog ||
          parentDialog.getAttribute("data-dialog-active") === "true";
        if (parentStillOpen) {
          previouslyFocused.focus({ preventScroll: true });
        }
      }
    };
  }, [open, id, containerRef]);
}
