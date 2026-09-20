"use client";

import { useTheme } from "@/components/theme/ThemeProvider";
import { COLOR_THEMES } from "@/lib/colorThemes";
import { useMounted } from "@/lib/useMounted";
import { Select } from "@/components/ui/Field";

/**
 * Color-theme picker for the Settings page.
 * Uses a dropdown select for compactness, plus a small preview swatch of the active theme.
 */
export function ThemePicker() {
  const mounted = useMounted();
  const { colorTheme, setColorTheme, resolvedTheme } = useTheme();

  const selectedTheme = colorTheme
    ? COLOR_THEMES.find((t) => t.id === colorTheme)
    : null;

  const activeSwatch = selectedTheme
    ? selectedTheme.swatch
    : ["#0f172a", "#475569", "#64748b", "#94a3b8", "#f8fafc"];

  return (
    <section>
      <div className="mb-4">
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
          Color Theme
        </h2>
        <p className="mt-0.5 text-sm text-slate-500 dark:text-slate-400">
          Choose a color palette for the app. Works with light, dark &amp; system mode.
        </p>
      </div>

      <div className="flex max-w-sm flex-col gap-3">
        <Select
          disabled={!mounted}
          value={colorTheme || "default"}
          onChange={(e) => {
            const val = e.target.value;
            setColorTheme(val === "default" ? null : val);
          }}
          aria-label="Select Color Theme"
        >
          <option value="default">Default (Slate)</option>
          {COLOR_THEMES.map((t) => {
            const isDarkOnly = t.modes.length === 1 && t.modes[0] === "dark";
            const isIncompatible = isDarkOnly && resolvedTheme === "light";
            return (
              <option key={t.id} value={t.id} disabled={isIncompatible}>
                {t.displayName} {isDarkOnly ? "(Dark only)" : ""}
              </option>
            );
          })}
        </Select>

        {/* Swatch strip preview for currently selected theme */}
        <div 
          className={`flex h-6 w-full overflow-hidden rounded-md border border-slate-200 opacity-0 transition-opacity dark:border-slate-700 ${mounted ? 'opacity-100' : ''}`}
          aria-hidden="true"
        >
          {activeSwatch.map((color, i) => (
            <div
              key={i}
              className="flex-1"
              style={{ backgroundColor: color }}
            />
          ))}
        </div>
      </div>
    </section>
  );
}

