/** Opens the New chat panel (people search + New group) from the header button or Ctrl+K. */

export const NEW_CHAT_EVENT = "messaging:new-chat";
const STORAGE_KEY = "messaging.openNewChat";

export function requestNewChat(): void {
  window.dispatchEvent(new Event(NEW_CHAT_EVENT));
}

/** When Ctrl+K is pressed off /chats, remember to open New chat after navigating there. */
export function rememberNewChat(): void {
  try {
    sessionStorage.setItem(STORAGE_KEY, "1");
  } catch {
    // Storage unavailable: the chats page simply will not auto-open.
  }
}

export function takeRememberedNewChat(): boolean {
  try {
    if (sessionStorage.getItem(STORAGE_KEY) === "1") {
      sessionStorage.removeItem(STORAGE_KEY);
      return true;
    }
  } catch {
    return false;
  }
  return false;
}
