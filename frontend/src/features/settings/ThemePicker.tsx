"use client";

import {
  DEFAULT_COLOR_THEME,
  useTheme,
} from "@/components/theme/ThemeProvider";
import { COLOR_THEMES, isDarkOnlyTheme } from "@/lib/colorThemes";
import { useMounted } from "@/lib/useMounted";
import { Select } from "@/components/ui/Field";

/**
 * Color-theme picker for the Settings page.
 * Dark-only themes automatically engage dark mode when selected (flaw U9).
 */
export function ThemePicker() {
  const mounted = useMounted();
  const { colorTheme, setColorTheme, isDarkForced } = useTheme();

  const activeId = colorTheme ?? DEFAULT_COLOR_THEME;
  const selectedTheme = COLOR_THEMES.find((t) => t.id === activeId) ?? null;

  const activeSwatch = selectedTheme
    ? selectedTheme.swatch
    : ["#060d1b", "#3b82f6", "#38bdf8", "#7a8ba8", "#e8edf5"];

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
          value={activeId}
          onChange={(e) => {
            setColorTheme(e.target.value);
          }}
          aria-label="Select Color Theme"
        >
          {COLOR_THEMES.map((t) => {
            const darkOnly = isDarkOnlyTheme(t.id);
            return (
              <option key={t.id} value={t.id}>
                {t.displayName} {darkOnly ? "(Dark only)" : ""}
              </option>
            );
          })}
        </Select>

        {mounted && isDarkForced ? (
          <p className="text-xs text-slate-500 dark:text-slate-400">
            Dark mode is automatically forced for {selectedTheme?.displayName ?? "this theme"}.
          </p>
        ) : null}

        {/* Swatch strip preview for currently selected theme */}
        <div
          className={`flex h-6 w-full overflow-hidden rounded-md border border-slate-200 opacity-0 transition-opacity dark:border-slate-700 ${mounted ? "opacity-100" : ""}`}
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
