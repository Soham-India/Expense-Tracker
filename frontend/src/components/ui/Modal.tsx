"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useId,
  useMemo,
  useRef,
  useState,
} from "react";
import { createPortal } from "react-dom";
import { AnimatePresence, motion } from "framer-motion";
import { Button } from "@/components/ui/Button";
import { cn } from "@/lib/cn";
import { XIcon } from "@/components/icons";
import { useDialogFocus } from "@/lib/useDialogFocus";
import { useMounted } from "@/lib/useMounted";

interface ModalContextValue {
  setDirty: (dirty: boolean) => void;
}

const ModalContext = createContext<ModalContextValue | null>(null);

/**
 * Form components inside a <Modal> call this with react-hook-form's
 * `isDirty` so closing via backdrop, Escape, or X warns before discarding.
 */
export function useModalDirty(isDirty: boolean) {
  const ctx = useContext(ModalContext);
  useEffect(() => {
    if (!ctx) return;
    ctx.setDirty(isDirty);
    return () => ctx.setDirty(false);
  }, [ctx, isDirty]);
}

export interface ModalProps {
  open: boolean;
  onClose: () => void;
  title: string;
  subtitle?: string;
  /** max width utility class, e.g. "sm:max-w-md" */
  width?: string;
  /** Optional override to warn before discarding on dismiss. */
  dirty?: boolean;
  children: React.ReactNode;
}

/**
 * Shared dialog shell:
 * - Portaled to document.body so fixed overlays never get trapped inside
 *   blurred/transformed ancestors such as the desktop Sidebar (flaw U13).
 * - Focus-trapped with Escape handling and focus restoration (flaw U2).
 * - Warns before discarding unsaved form input when closing via backdrop,
 *   Escape, or the close button (flaw U8).
 */
export function Modal({
  open,
  onClose,
  title,
  subtitle,
  width = "sm:max-w-lg",
  dirty: dirtyProp = false,
  children,
}: ModalProps) {
  const mounted = useMounted();
  const titleId = useId();
  const subtitleId = useId();
  const dialogRef = useRef<HTMLDivElement>(null);
  const [formDirty, setFormDirty] = useState(false);
  const [confirmDiscard, setConfirmDiscard] = useState(false);

  const isDirty = dirtyProp || formDirty;
  const showDiscardPrompt = open && confirmDiscard;

  const attachDialogRef = useCallback(
    (node: HTMLDivElement | null) => {
      dialogRef.current = node;
      if (!node || !open) return;
      queueMicrotask(() => {
        if (node.isConnected && !node.contains(document.activeElement)) {
          node.focus({ preventScroll: true });
        }
      });
    },
    [open],
  );

  const attemptClose = useCallback(() => {
    if (isDirty) {
      setConfirmDiscard(true);
      return;
    }
    setConfirmDiscard(false);
    onClose();
  }, [isDirty, onClose]);

  const confirmAndDiscard = useCallback(() => {
    setConfirmDiscard(false);
    setFormDirty(false);
    onClose();
  }, [onClose]);

  useDialogFocus(open, dialogRef, attemptClose);

  const ctxValue = useMemo<ModalContextValue>(
    () => ({ setDirty: setFormDirty }),
    [],
  );

  if (!mounted) return null;

  return createPortal(
    <>
      <AnimatePresence
        mode="wait"
        onExitComplete={() => {
          setConfirmDiscard(false);
          setFormDirty(false);
        }}
      >
        {open ? (
          <motion.div
            key="modal-overlay"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.15 }}
            className="fixed inset-0 z-50 flex items-end justify-center bg-slate-950/50 p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] backdrop-blur-md sm:items-center sm:p-4"
            onClick={attemptClose}
            role="presentation"
          >
            <motion.div
              ref={attachDialogRef}
              tabIndex={-1}
              data-dialog-root="true"
              data-dialog-active={open ? "true" : "false"}
              initial={{ opacity: 0, y: 24, scale: 0.98 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, y: 24, scale: 0.98 }}
              transition={{ duration: 0.18 }}
              role="dialog"
              aria-modal="true"
              aria-labelledby={titleId}
              aria-describedby={subtitle ? subtitleId : undefined}
              onClick={(e) => e.stopPropagation()}
              className={cn(
                "max-h-[92dvh] w-full overflow-y-auto rounded-2xl border border-slate-200 bg-white shadow-[var(--shadow-lg)] focus:outline-none dark:border-slate-700/70 dark:bg-slate-900",
                width,
              )}
            >
              <div className="sticky top-0 z-10 flex items-start justify-between gap-3 border-b border-slate-100 bg-white/95 px-4 py-4 sm:px-5 backdrop-blur dark:border-slate-800 dark:bg-slate-900/95">
                <div>
                  <h2
                    id={titleId}
                    className="font-display text-base font-semibold text-slate-900 dark:text-slate-100"
                  >
                    {title}
                  </h2>
                  {subtitle ? (
                    <p
                      id={subtitleId}
                      className="mt-0.5 text-xs text-slate-500 dark:text-slate-400"
                    >
                      {subtitle}
                    </p>
                  ) : null}
                </div>
                <button
                  type="button"
                  onClick={attemptClose}
                  className="-m-1 rounded-lg p-2.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700 cursor-pointer dark:hover:bg-slate-800 dark:hover:text-slate-300"
                  aria-label="Close"
                >
                  <XIcon className="size-4" />
                </button>
              </div>
              <div className="px-4 py-4 sm:px-5">
                <ModalContext.Provider value={ctxValue}>
                  {children}
                </ModalContext.Provider>
              </div>
            </motion.div>
          </motion.div>
        ) : null}
      </AnimatePresence>

      {showDiscardPrompt ? (
        <DiscardChangesPrompt
          open={showDiscardPrompt}
          onCancel={() => setConfirmDiscard(false)}
          onDiscard={confirmAndDiscard}
        />
      ) : null}
    </>,
    document.body,
  );
}

function DiscardChangesPrompt({
  open,
  onCancel,
  onDiscard,
}: {
  open: boolean;
  onCancel: () => void;
  onDiscard: () => void;
}) {
  const titleId = useId();
  const panelRef = useRef<HTMLDivElement>(null);
  useDialogFocus(open, panelRef, onCancel);

  return (
    <div
      className="fixed inset-0 z-[60] flex items-end justify-center bg-slate-950/60 p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] backdrop-blur-sm sm:items-center sm:p-4"
      onClick={onCancel}
      role="presentation"
    >
      <div
        ref={panelRef}
        tabIndex={-1}
        data-dialog-root="true"
        data-dialog-active="true"
        role="alertdialog"
        aria-modal="true"
        aria-labelledby={titleId}
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-sm rounded-2xl border border-slate-200 bg-white p-5 shadow-[var(--shadow-lg)] focus:outline-none dark:border-slate-700/70 dark:bg-slate-900"
      >
        <h3
          id={titleId}
          className="font-display text-base font-semibold text-slate-900 dark:text-slate-100"
        >
          Discard unsaved changes?
        </h3>
        <p className="mt-1.5 text-sm text-slate-600 dark:text-slate-400">
          You have entered changes that haven&apos;t been saved yet.
        </p>
        <div className="mt-5 flex justify-end gap-2">
          <Button type="button" variant="secondary" onClick={onCancel}>
            Keep editing
          </Button>
          <Button type="button" variant="danger" onClick={onDiscard}>
            Discard
          </Button>
        </div>
      </div>
    </div>
  );
}
