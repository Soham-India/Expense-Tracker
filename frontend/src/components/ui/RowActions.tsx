"use client";

import { cn } from "@/lib/cn";
import { PencilIcon, TrashIcon } from "@/components/icons";

/**
 * List-row layout shared by the transaction lists. Phones get a 2-row grid
 * (title + amount / meta + actions) so the description keeps its width;
 * from `sm` up it is the original single flex row. Pair with a
 * `grid-cols-[...]` class and place cells with col-start / row-start.
 */
export const rowGrid =
  "grid items-center gap-x-2.5 gap-y-1 py-3 pl-4 pr-2 text-sm sm:flex sm:gap-3 sm:pr-4";

/** Puts RowActions in the bottom-right cell of `rowGrid` on phones. */
export const rowActionsCell =
  "col-start-[-2] row-start-2 -my-2 justify-self-end";

/**
 * Edit / Delete controls for list rows. On phones they collapse to two
 * 36px icon buttons so the row's text keeps its width; from `sm` up they
 * read as the original compact text buttons.
 */
export function RowActions({
  onEdit,
  onDelete,
  deleteSlot,
  label,
  className,
}: {
  onEdit: () => void;
  onDelete?: () => void;
  /** rendered instead of the delete button (e.g. a "protected" note) */
  deleteSlot?: React.ReactNode;
  /** item name, used for the icon buttons' accessible labels */
  label?: string;
  className?: string;
}) {
  const base =
    "inline-flex items-center justify-center rounded-md text-xs font-medium cursor-pointer max-sm:size-9 sm:px-2 sm:py-1 [&_svg]:size-4";
  return (
    <div className={cn("flex shrink-0 items-center gap-0.5 sm:gap-1", className)}>
      <button
        onClick={onEdit}
        aria-label={label ? `Edit ${label}` : "Edit"}
        className={cn(
          base,
          "text-slate-500 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-slate-100",
        )}
      >
        <PencilIcon className="sm:hidden" />
        <span className="max-sm:sr-only">Edit</span>
      </button>
      {onDelete ? (
        <button
          onClick={onDelete}
          aria-label={label ? `Delete ${label}` : "Delete"}
          className={cn(
            base,
            "text-red-500 hover:bg-red-50 hover:text-red-700 dark:hover:bg-red-500/10 dark:hover:text-red-300",
          )}
        >
          <TrashIcon className="sm:hidden" />
          <span className="max-sm:sr-only">Delete</span>
        </button>
      ) : (
        deleteSlot
      )}
    </div>
  );
}
