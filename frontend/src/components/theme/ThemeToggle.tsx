"use client";

import { MonitorIcon, MoonIcon, SunIcon } from "@/components/icons";
import { useMounted } from "@/lib/useMounted";
import { cn } from "@/lib/cn";
import { useTheme, type Theme } from "./ThemeProvider";

const ORDER: Theme[] = ["light", "dark", "system"];

const LABELS: Record<Theme, string> = {
  light: "Light theme",
  dark: "Dark theme",
  system: "Follow system theme",
};

/** Cycles light -> dark -> system. Locks to dark for dark-only color themes. */
export function ThemeToggle({ className }: { className?: string }) {
  const mounted = useMounted();
  const { theme, isDarkForced, setTheme } = useTheme();

  const current: Theme = mounted ? theme : "system";
  const Icon =
    isDarkForced || current === "dark"
      ? MoonIcon
      : current === "light"
        ? SunIcon
        : MonitorIcon;

  const disabled = !mounted || isDarkForced;
  const label = isDarkForced
    ? "Dark mode required by the active color theme"
    : LABELS[current];

  return (
    <button
      onClick={() =>
        setTheme(ORDER[(ORDER.indexOf(current) + 1) % ORDER.length])
      }
      disabled={disabled}
      title={label}
      aria-label={
        isDarkForced
          ? label
          : `Theme: ${LABELS[current]}. Click to change.`
      }
      className={cn(
        "rounded-lg p-2 text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700",
        "dark:text-slate-500 dark:hover:bg-slate-800 dark:hover:text-slate-300",
        "cursor-pointer disabled:cursor-not-allowed disabled:hover:bg-transparent disabled:hover:text-slate-400 dark:disabled:hover:text-slate-500",
        !mounted && "opacity-0",
        isDarkForced && "opacity-60",
        className,
      )}
    >
      <Icon className="size-4" />
    </button>
  );
}
