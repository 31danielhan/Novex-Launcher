const pending = new Map<string, Promise<unknown>>();
export const launcherSettingsKey = "launcher";

export function instanceSettingsKey(id: string) {
  return `instance/${id}`;
}

/** Order writes per settings file, even when the editor unmounts. */
export function writeSettings<T>(key: string, write: () => Promise<T>): Promise<T> {
  const previous = pending.get(key);
  const next = previous ? previous.then(write, write) : write();
  pending.set(key, next);
  const clear = () => {
    if (pending.get(key) === next) pending.delete(key);
  };
  void next.then(clear, clear);
  return next;
}

/** Reading settings or starting a game must see all edits that were already submitted. */
export async function flushSettings(...keys: string[]) {
  for (;;) {
    const writes = keys.map((key) => pending.get(key)).filter((write) => write !== undefined);
    if (!writes.length) return;
    await Promise.all(writes);
  }
}
