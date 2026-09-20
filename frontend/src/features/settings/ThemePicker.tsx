"use client";

import { CheckIcon } from "@/components/icons";
import { useTheme } from "@/components/theme/ThemeProvider";
import { COLOR_THEMES } from "@/lib/colorThemes";
import { cn } from "@/lib/cn";
import { useMounted } from "@/lib/useMounted";

/**
 * Color-theme picker for the Settings page.
 * Displays a grid of theme cards with 5-color swatches.
 * "Default" uses the app's original slate palette (no data-theme).
 */
export function ThemePicker() {
  const mounted = useMounted();
  const { colorTheme, setColorTheme, resolvedTheme } = useTheme();

  return (
    <section>
      <div className="mb-4">
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
          Color Theme
        </h2>
        <p className="mt-0.5 text-sm text-slate-500 dark:text-slate-400">
          Choose a color palette for the app. Works with light, dark &amp; system
          mode.
        </p>
      </div>

      <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
        {/* Default (no color theme) */}
        <ThemeCard
          name="Default"
          description="The original slate palette."
          swatch={["#0f172a", "#475569", "#64748b", "#94a3b8", "#f8fafc"]}
          active={mounted && colorTheme === null}
          onClick={() => setColorTheme(null)}
          disabled={!mounted}
        />

        {/* All design-assets themes */}
        {COLOR_THEMES.map((t) => {
          const isDarkOnly = t.modes.length === 1 && t.modes[0] === "dark";
          const isIncompatible = isDarkOnly && resolvedTheme === "light";

          return (
            <ThemeCard
              key={t.id}
              name={t.displayName}
              description={t.description}
              swatch={t.swatch}
              active={mounted && colorTheme === t.id}
              onClick={() => setColorTheme(t.id)}
              disabled={!mounted || isIncompatible}
              badge={isDarkOnly ? "Dark only" : undefined}
            />
          );
        })}
      </div>
    </section>
  );
}

function ThemeCard({
  name,
  description,
  swatch,
  active,
  onClick,
  disabled,
  badge,
}: {
  name: string;
  description: string;
  swatch: string[];
  active: boolean;
  onClick: () => void;
  disabled: boolean;
  badge?: string;
}) {
  return (
    <button
      onClick={onClick}
      disabled={disabled}
      title={description}
      className={cn(
        "group relative flex flex-col gap-2.5 rounded-xl border p-3 text-left transition-all cursor-pointer",
        "hover:shadow-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-slate-400",
        active
          ? "border-slate-900 bg-slate-100 shadow-sm dark:border-slate-100 dark:bg-slate-800/60"
          : "border-slate-200 bg-white hover:border-slate-300 dark:border-slate-700 dark:bg-slate-900 dark:hover:border-slate-600",
        disabled && !active && "opacity-50 cursor-not-allowed",
      )}
    >
      {/* Active check */}
      {active && (
        <span className="absolute right-2 top-2 flex size-5 items-center justify-center rounded-full bg-slate-900 text-white dark:bg-slate-100 dark:text-slate-900">
          <CheckIcon className="size-3" />
        </span>
      )}

      {/* Swatch strip */}
      <div className="flex h-7 w-full overflow-hidden rounded-lg">
        {swatch.map((color, i) => (
          <div
            key={i}
            className="flex-1 first:rounded-l-lg last:rounded-r-lg"
            style={{ backgroundColor: color }}
          />
        ))}
      </div>

      {/* Label */}
      <div className="min-w-0">
        <div className="flex items-center gap-1.5">
          <span className="truncate text-sm font-medium text-slate-900 dark:text-slate-100">
            {name}
          </span>
          {badge && (
            <span className="shrink-0 rounded-full bg-slate-200 px-1.5 py-0.5 text-[10px] font-medium text-slate-600 dark:bg-slate-700 dark:text-slate-300">
              {badge}
            </span>
          )}
        </div>
        <p className="mt-0.5 line-clamp-2 text-xs text-slate-500 dark:text-slate-400">
          {description}
        </p>
      </div>
    </button>
  );
}
