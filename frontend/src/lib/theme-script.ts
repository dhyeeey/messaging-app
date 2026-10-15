export const THEME_STORAGE_KEY = "messaging.theme";
export const DARK_QUERY = "(prefers-color-scheme: dark)";

/** Runs in <head> before the first paint so the page never flashes the wrong theme. */
export const THEME_INIT_SCRIPT = `try{var t=localStorage.getItem("${THEME_STORAGE_KEY}");if(t==="dark"||((!t||t==="system")&&matchMedia("${DARK_QUERY}").matches))document.documentElement.classList.add("dark")}catch(e){}`;
