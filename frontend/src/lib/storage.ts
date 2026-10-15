import { useCallback, useRef, useSyncExternalStore } from "react";

/**
 * Reactive localStorage: every read/write goes through this module, so a write in this tab notifies its
 * subscribers directly and writes in other tabs arrive through the browser's `storage` event. Storage can be
 * unavailable (disabled, private mode, quota); values then live in memory for this tab only.
 */

export interface Codec<T> {
  /** Returns undefined for a value that is missing or not valid (e.g. written by an older version). */
  parse: (raw: string) => T | undefined;
  serialize: (value: T) => string;
}

/** Stores plain strings unchanged, optionally restricted to {@code allowed}. */
export function stringCodec<T extends string>(allowed?: readonly T[]): Codec<T> {
  return {
    parse: (raw) => (!allowed || (allowed as readonly string[]).includes(raw) ? (raw as T) : undefined),
    serialize: (value) => value,
  };
}

/** JSON values; {@code guard} rejects values of the wrong shape. */
export function jsonCodec<T>(guard?: (value: unknown) => value is T): Codec<T> {
  return {
    parse: (raw) => {
      try {
        const value: unknown = JSON.parse(raw);
        return !guard || guard(value) ? (value as T) : undefined;
      } catch {
        return undefined;
      }
    },
    serialize: (value) => JSON.stringify(value),
  };
}

const memory = new Map<string, string>();
const listeners = new Map<string, Set<() => void>>();
let bridged = false;

function notify(key: string | null): void {
  if (key === null) {
    listeners.forEach((set) => set.forEach((listener) => listener()));
  } else {
    listeners.get(key)?.forEach((listener) => listener());
  }
}

/** One `storage` listener for the whole app; it fires only for writes made by other tabs. */
function bridgeOtherTabs(): void {
  if (bridged || typeof window === "undefined") {
    return;
  }
  bridged = true;
  window.addEventListener("storage", (event) => {
    if (event.storageArea === window.localStorage) {
      notify(event.key);
    }
  });
}

export function readRaw(key: string): string | null {
  if (memory.has(key)) {
    return memory.get(key) ?? null;
  }
  try {
    return window.localStorage.getItem(key);
  } catch {
    return memory.get(key) ?? null;
  }
}

export function readLocal<T>(key: string, codec: Codec<T>): T | undefined {
  const raw = readRaw(key);
  return raw === null ? undefined : codec.parse(raw);
}

export function writeLocal<T>(key: string, value: T, codec: Codec<T>): void {
  const raw = codec.serialize(value);
  try {
    window.localStorage.setItem(key, raw);
    memory.delete(key);
  } catch {
    memory.set(key, raw);
  }
  notify(key);
}

export function removeLocal(key: string): void {
  memory.delete(key);
  try {
    window.localStorage.removeItem(key);
  } catch {
    // Storage unavailable: the in-memory copy was the only one.
  }
  notify(key);
}

export function subscribeLocal(key: string, listener: () => void): () => void {
  bridgeOtherTabs();
  let set = listeners.get(key);
  if (!set) {
    set = new Set();
    listeners.set(key, set);
  }
  set.add(listener);
  return () => {
    set.delete(listener);
    if (set.size === 0) {
      listeners.delete(key);
    }
  };
}

/**
 * A localStorage value shared by every component and tab. The parsed value is cached per raw string, so
 * object values keep the same reference until the stored text changes (required by useSyncExternalStore).
 */
export function useLocalStorage<T>(
  key: string,
  fallback: T,
  codec: Codec<T>,
): [T, (next: T | ((previous: T) => T)) => void, () => void] {
  const cache = useRef<{ key: string; raw: string | null; value: T } | null>(null);

  const getSnapshot = useCallback((): T => {
    const raw = readRaw(key);
    const cached = cache.current;
    if (cached && cached.key === key && cached.raw === raw) {
      return cached.value;
    }
    const value = raw === null ? fallback : (codec.parse(raw) ?? fallback);
    cache.current = { key, raw, value };
    return value;
  }, [key, fallback, codec]);

  const subscribe = useCallback((onChange: () => void) => subscribeLocal(key, onChange), [key]);
  const value = useSyncExternalStore(subscribe, getSnapshot, () => fallback);

  const setValue = useCallback(
    (next: T | ((previous: T) => T)) => {
      const previous = readLocal(key, codec) ?? fallback;
      const resolved = typeof next === "function" ? (next as (previous: T) => T)(previous) : next;
      writeLocal(key, resolved, codec);
    },
    [key, fallback, codec],
  );
  const remove = useCallback(() => removeLocal(key), [key]);

  return [value, setValue, remove];
}
