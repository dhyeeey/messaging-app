"use client";

import { useCallback, useEffect, useSyncExternalStore } from "react";
import { stringCodec, useLocalStorage } from "@/lib/storage";
import { DARK_QUERY, THEME_STORAGE_KEY } from "@/lib/theme-script";

export type Theme = "light" | "dark";
export type ThemePreference = Theme | "system";

const preferenceCodec = stringCodec<ThemePreference>(["light", "dark", "system"]);

function subscribeSystem(onChange: () => void): () => void {
  const media = window.matchMedia(DARK_QUERY);
  media.addEventListener("change", onChange);
  return () => media.removeEventListener("change", onChange);
}

function systemTheme(): Theme {
  return window.matchMedia(DARK_QUERY).matches ? "dark" : "light";
}

/**
 * The theme in effect plus the stored preference ("system" follows the OS). Shared by every open tab:
 * changing it in one tab switches all of them.
 */
export function useTheme(): {
  theme: Theme;
  preference: ThemePreference;
  setPreference: (preference: ThemePreference) => void;
  toggle: () => void;
} {
  const [preference, setPreference] = useLocalStorage<ThemePreference>(THEME_STORAGE_KEY, "system", preferenceCodec);
  const system = useSyncExternalStore(subscribeSystem, systemTheme, () => "light" as Theme);
  const theme = preference === "system" ? system : preference;
  const toggle = useCallback(() => setPreference(theme === "dark" ? "light" : "dark"), [theme, setPreference]);
  return { theme, preference, setPreference, toggle };
}

/** Keeps the `dark` class on <html> in step with the preference (including changes from other tabs). */
export function ThemeSync() {
  const { theme } = useTheme();
  useEffect(() => {
    document.documentElement.classList.toggle("dark", theme === "dark");
  }, [theme]);
  return null;
}
