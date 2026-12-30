/**
 * Color theme definitions sourced from Soham-India/design-assets.
 * Each theme provides a full CSS variable set (--bg, --surface, --text, etc.)
 * for both light and dark modes. The active theme is applied by setting
 * `data-theme="<id>"` on <html>.
 */

export interface ColorTheme {
  id: string;
  displayName: string;
  description: string;
  /** Representative swatch colors for the theme picker preview. */
  swatch: string[];
  /** Which modes the theme supports — most support both. */
  modes: ("light" | "dark")[];
}

export const COLOR_THEMES: readonly ColorTheme[] = [
  {
    id: "midnight",
    displayName: "Midnight",
    description: "Deep navy blues with icy accents — a premium finance app aesthetic.",
    swatch: ["#060d1b", "#3b82f6", "#38bdf8", "#7a8ba8", "#e8edf5"],
    modes: ["light", "dark"],
  },
  {
    id: "nord",
    displayName: "Nord",
    description: "Cool arctic blues and grays. Calm, professional, low-friction.",
    swatch: ["#2e3440", "#516f93", "#596f86", "#88c0d0", "#eceff4"],
    modes: ["light", "dark"],
  },
  {
    id: "dracula",
    displayName: "Dracula",
    description: "The iconic dark palette — purple, pink and neon pastels on midnight.",
    swatch: ["#282a36", "#bd93f9", "#ff79c6", "#8be9fd", "#50fa7b"],
    modes: ["light", "dark"],
  },
  {
    id: "ember",
    displayName: "Ember",
    description: "Warm terracotta, amber and dusty rose on cream or charred brown.",
    swatch: ["#201a17", "#b15837", "#986724", "#b15462", "#faf6f1"],
    modes: ["light", "dark"],
  },
  {
    id: "forest",
    displayName: "Forest",
    description: "Deep pine greens, sage and earthy ochre. Grounded and organic.",
    swatch: ["#131a14", "#35753f", "#607855", "#8f6b28", "#f4f7f1"],
    modes: ["light", "dark"],
  },
  {
    id: "ocean",
    displayName: "Ocean",
    description: "Airy teals, cyans and deep-sea blues. Fresh and modern.",
    swatch: ["#0b1d26", "#0e7490", "#2563a8", "#077d93", "#f2f9fb"],
    modes: ["light", "dark"],
  },
  {
    id: "mono",
    displayName: "Mono",
    description: "Pure grayscale with sharp corners and monospace display type.",
    swatch: ["#0a0a0a", "#111111", "#454545", "#8f8f8f", "#fafafa"],
    modes: ["light", "dark"],
  },
  {
    id: "cyberpunk",
    displayName: "Cyberpunk",
    description: "Dark-only blueprint aesthetic — abyss blacks, neon-blue glow, icy accents.",
    swatch: ["#050b14", "#0088ff", "#a8c8ff", "#d5e0ff", "#8ba0b8"],
    modes: ["dark"],
  },
  {
    id: "coffee",
    displayName: "Coffee",
    description: "Warm café neutrals — cream, caramel and espresso brown. Cozy and inviting.",
    swatch: ["#1a1410", "#8b5e34", "#926a2f", "#95674f", "#faf6f0"],
    modes: ["light", "dark"],
  },
  {
    id: "high-contrast",
    displayName: "High-Contrast",
    description: "Accessibility-first with WCAG AAA-grade color pairs and bold hues.",
    swatch: ["#ffffff", "#0033cc", "#660099", "#b30000", "#000000"],
    modes: ["light", "dark"],
  },
  {
    id: "terminal",
    displayName: "Terminal",
    description: "Phosphor-green on black with amber accents — retro CRT hacker aesthetic.",
    swatch: ["#050805", "#00ff41", "#ffb000", "#7dffce", "#4a9e5c"],
    modes: ["dark"],
  },
  {
    id: "rose",
    displayName: "Rose",
    description: "Soft rose, lavender and peach pastels. Gentle, friendly and warm.",
    swatch: ["#241a20", "#b15274", "#836699", "#9d6354", "#fdf5f7"],
    modes: ["light", "dark"],
  },
  {
    id: "dusk",
    displayName: "Dusk",
    description: "Twilight indigo and soft lavender with an amber horizon glow.",
    swatch: ["#14121f", "#5d55b8", "#9a90e8", "#e8a869", "#f7f6fb"],
    modes: ["light", "dark"],
  },
  {
    id: "sakura",
    displayName: "Sakura",
    description: "Cherry-blossom pinks, plum and peach. Soft, romantic — spring at first bloom.",
    swatch: ["#241a1f", "#b75077", "#8865a0", "#9e654d", "#fff7f9"],
    modes: ["light", "dark"],
  },
  {
    id: "desert",
    displayName: "Desert",
    description: "Sun-baked sand, terracotta and ochre. Warm, open — a canyon at noon.",
    swatch: ["#211a12", "#a85b37", "#8a6b26", "#89694f", "#faf3e7"],
    modes: ["light", "dark"],
  },
  {
    id: "aurora",
    displayName: "Aurora",
    description: "Polar night teal and violet with ice-blue shimmer. Electric and luminous.",
    swatch: ["#0d1b1e", "#1c806e", "#7a5fb8", "#34799c", "#f2faf6"],
    modes: ["light", "dark"],
  },
  {
    id: "matcha",
    displayName: "Matcha",
    description: "Whisked green tea, rice-gold and red bean. Calm, natural and balanced.",
    swatch: ["#1b2118", "#537d36", "#83712f", "#a75e52", "#f6f9f0"],
    modes: ["light", "dark"],
  },
  {
    id: "slate",
    displayName: "Slate",
    description: "Cool slate blues and grays with a copper spark. Quiet, precise and modern.",
    swatch: ["#16191d", "#4a6b8a", "#5f6b7a", "#94665b", "#f5f7f9"],
    modes: ["light", "dark"],
  },
] as const;

export type ColorThemeId = (typeof COLOR_THEMES)[number]["id"];

export const DARK_ONLY_THEME_IDS: readonly string[] = COLOR_THEMES.filter(
  (t) => t.modes.length === 1 && t.modes[0] === "dark",
).map((t) => t.id);

export function isDarkOnlyTheme(id: string | null | undefined): boolean {
  return !!id && DARK_ONLY_THEME_IDS.includes(id);
}
