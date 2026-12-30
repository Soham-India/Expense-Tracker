"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useSyncExternalStore,
  type ReactNode,
} from "react";
import { DARK_ONLY_THEME_IDS, isDarkOnlyTheme } from "@/lib/colorThemes";

export type Theme = "light" | "dark" | "system";
export type ResolvedTheme = "light" | "dark";

const STORAGE_KEY = "expense-tracker:theme";
const COLOR_THEME_KEY = "expense-tracker:color-theme";

/** Out-of-the-box look: Midnight, dark. Users' saved choices always win. */
export const DEFAULT_COLOR_THEME = "midnight";
const DEFAULT_MODE: Theme = "dark";

/**
 * Blocking script for the root layout <head>. Applies the stored (or system)
 * theme class before first paint so there is no flash of the wrong theme.
 * Also forces dark mode for dark-only color themes (flaw U9).
 * Must stay in sync with STORAGE_KEY, COLOR_THEME_KEY and the resolution logic below.
 */
export const themeInitScript = `(function(){try{var ct=localStorage.getItem(${JSON.stringify(
  COLOR_THEME_KEY,
)})||${JSON.stringify(DEFAULT_COLOR_THEME)};document.documentElement.setAttribute("data-theme",ct);var darkOnly=${JSON.stringify(
  DARK_ONLY_THEME_IDS,
)};var t=localStorage.getItem(${JSON.stringify(
  STORAGE_KEY,
)})||${JSON.stringify(DEFAULT_MODE)};var d=darkOnly.indexOf(ct)!==-1||t==="dark"||(t!=="light"&&window.matchMedia("(prefers-color-scheme: dark)").matches);var c=document.documentElement.classList;d?c.add("dark"):c.remove("dark")}catch(e){}})();`;

interface ThemeContextValue {
  theme: Theme;
  resolvedTheme: ResolvedTheme;
  isDarkForced: boolean;
  setTheme: (theme: Theme) => void;
  /** The active color theme id (falls back to DEFAULT_COLOR_THEME). */
  colorTheme: string | null;
  setColorTheme: (id: string | null) => void;
}

const ThemeContext = createContext<ThemeContextValue | null>(null);

// ---------------------------------------------------------------------------
// External store: the persisted theme choice (localStorage + cross-tab sync).
// ---------------------------------------------------------------------------

let cachedTheme: Theme | null = null;
const listeners = new Set<() => void>();

function readStored(): Theme {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw === "light" || raw === "dark" || raw === "system") return raw;
  } catch {
    // storage unavailable (private mode etc.) - fall back to the default
  }
  return DEFAULT_MODE;
}

function notify() {
  cachedTheme = null;
  listeners.forEach((l) => l());
}

function subscribe(cb: () => void): () => void {
  listeners.add(cb);
  const onStorage = (e: StorageEvent) => {
    if (e.key === STORAGE_KEY) notify();
  };
  const media = window.matchMedia("(prefers-color-scheme: dark)");
  media.addEventListener("change", notify);
  window.addEventListener("storage", onStorage);
  return () => {
    listeners.delete(cb);
    media.removeEventListener("change", notify);
    window.removeEventListener("storage", onStorage);
  };
}

function getSnapshot(): Theme {
  if (cachedTheme === null) cachedTheme = readStored();
  return cachedTheme;
}

function getServerSnapshot(): Theme {
  return DEFAULT_MODE;
}

// ---------------------------------------------------------------------------
// External store: the OS-level dark preference.
// ---------------------------------------------------------------------------

const systemDarkSubscribe = (cb: () => void) => {
  const media = window.matchMedia("(prefers-color-scheme: dark)");
  media.addEventListener("change", cb);
  return () => media.removeEventListener("change", cb);
};

const getSystemDark = () =>
  window.matchMedia("(prefers-color-scheme: dark)").matches;

const getSystemDarkServer = () => false;

// ---------------------------------------------------------------------------
// External store: the persisted color theme choice.
// ---------------------------------------------------------------------------

let cachedColorTheme: string | null | undefined = undefined; // undefined = not yet read
const colorListeners = new Set<() => void>();

function readColorTheme(): string | null {
  try {
    return localStorage.getItem(COLOR_THEME_KEY) || DEFAULT_COLOR_THEME;
  } catch {
    return DEFAULT_COLOR_THEME;
  }
}

function notifyColor() {
  cachedColorTheme = undefined;
  colorListeners.forEach((l) => l());
}

function colorSubscribe(cb: () => void): () => void {
  colorListeners.add(cb);
  const onStorage = (e: StorageEvent) => {
    if (e.key === COLOR_THEME_KEY) notifyColor();
  };
  window.addEventListener("storage", onStorage);
  return () => {
    colorListeners.delete(cb);
    window.removeEventListener("storage", onStorage);
  };
}

function getColorSnapshot(): string | null {
  if (cachedColorTheme === undefined) cachedColorTheme = readColorTheme();
  return cachedColorTheme;
}

function getColorServerSnapshot(): string | null {
  return DEFAULT_COLOR_THEME;
}

export function ThemeProvider({ children }: { children: ReactNode }) {
  const theme = useSyncExternalStore(
    subscribe,
    getSnapshot,
    getServerSnapshot,
  );
  const systemDark = useSyncExternalStore(
    systemDarkSubscribe,
    getSystemDark,
    getSystemDarkServer,
  );
  const colorTheme = useSyncExternalStore(
    colorSubscribe,
    getColorSnapshot,
    getColorServerSnapshot,
  );

  const isDarkForced = isDarkOnlyTheme(colorTheme);
  const resolvedTheme: ResolvedTheme = isDarkForced
    ? "dark"
    : theme === "system"
      ? systemDark
        ? "dark"
        : "light"
      : theme;

  // Sync React state to the external system (<html> class).
  useEffect(() => {
    document.documentElement.classList.toggle("dark", resolvedTheme === "dark");
  }, [resolvedTheme]);

  // Sync color theme to <html> data-theme attribute.
  useEffect(() => {
    if (colorTheme) {
      document.documentElement.setAttribute("data-theme", colorTheme);
    } else {
      document.documentElement.removeAttribute("data-theme");
    }
  }, [colorTheme]);

  const setTheme = useCallback((next: Theme) => {
    cachedTheme = next;
    try {
      localStorage.setItem(STORAGE_KEY, next);
    } catch {
      // ignore persistence failures
    }
    listeners.forEach((l) => l());
  }, []);

  const setColorTheme = useCallback((id: string | null) => {
    cachedColorTheme = id;
    try {
      if (id) {
        localStorage.setItem(COLOR_THEME_KEY, id);
      } else {
        localStorage.removeItem(COLOR_THEME_KEY);
      }
    } catch {
      // ignore persistence failures
    }
    colorListeners.forEach((l) => l());
  }, []);

  const value = useMemo(
    () => ({
      theme,
      resolvedTheme,
      isDarkForced,
      setTheme,
      colorTheme,
      setColorTheme,
    }),
    [theme, resolvedTheme, isDarkForced, setTheme, colorTheme, setColorTheme],
  );

  return (
    <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>
  );
}

export function useTheme(): ThemeContextValue {
  const ctx = useContext(ThemeContext);
  if (!ctx) throw new Error("useTheme must be used within a ThemeProvider");
  return ctx;
}
