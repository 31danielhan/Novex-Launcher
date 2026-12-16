import { t } from "./i18n";
import { useApp } from "./store";
import { create } from "zustand";
import { listen } from "@tauri-apps/api/event";
import { open } from "@tauri-apps/plugin-dialog";
import { api, errorText, inTauri, type Account, type AppUpdate, type Instance, type Source } from "./lib/api";

import { flushSettings, instanceSettingsKey, launcherSettingsKey } from "./lib/settingsWrites";

export type Status =
  | { state: "idle" }
  | { state: "launching"; stage: string; done: number; total: number }
  | { state: "running" };

export type LaunchFailure =
  | { kind: "launch"; stage: string; message: string }
  | { kind: "exit"; code: number };

export interface PackProgress {
  title: string;
  stage: string;
  done: number;
  total: number;
}

/** An update ready to apply: the app itself, or just the interface. */
function waitUntilOnline(): Promise<void> {
  if (navigator.onLine) return Promise.resolve();
  return new Promise((resolve) => {
    const resume = () => {
      window.removeEventListener("online", resume);
      resolve();
    };
    window.addEventListener("online", resume);
    if (navigator.onLine) resume();
  });
}

export type Available =
  | { kind: "app"; update: AppUpdate }
  | { kind: "ui"; version: string };

/** An update worth telling the player about. `instance` opens that instance's page. */
export interface Alert {
  key: string;
  text: string;
  action?: { label: string; run: "update" } | { label: string; instance: string };
}

interface InstanceUpdates {
  content: number | null;
  client: boolean | null;
}

const MAX_LOG_LINES = 5000;
const SEEN_VERSION_KEY = "novex.seenVersion";
const SELECTED_KEY = "novex.selectedInstance";

function readSelected(): string | null {
  try {
    return localStorage.getItem(SELECTED_KEY);
  } catch {
    return null;
  }
}
const IDLE: Status = { state: "idle" };
const launchAttempts = new Map<string, symbol>();
const requestedStops = new Set<string>();

interface LauncherState {
  instances: Instance[];
  accounts: Account[];
  activeAccount: string | null;
  offlineAllowed: boolean;
  status: Record<string, Status>;
  launchFailures: Record<string, LaunchFailure | undefined>;
  logs: Record<string, string[]>;
  error: string | null;
  alerts: Alert[];
  dismissAlert: (key: string) => void;
  checkContentUpdates: () => Promise<void>;
  instanceUpdates: Record<string, InstanceUpdates | undefined>;
  checkingContentUpdates: boolean;
  /** Success messages, shown like errors but not in red. */
  notice: string | null;
  /** The modpack being installed, if any. */
  pack: PackProgress | null;
  /** Instance shown on Home; may name a deleted instance, so read it via `selectedInstance`. */
  selected: string | null;
  /** Instance that Browse installs into. */
  browseTarget: string | null;
  /** Instance whose page is open on the Instances screen. */
  contentFor: string | null;
  available: Available | null;
  checkingUpdate: boolean;
  /** Bytes downloaded while an update installs; `null` when idle. */
  updating: { downloaded: number; total: number | null } | null;
  accountsOpen: boolean;
  newInstanceOpen: boolean;
  copySetupFrom: string | null;
  importFiles: string[];
  contentRevision: number;
  firstGameSetup: "checking" | "creating" | "version-error" | "create-error" | null;
  /** The instance the delete dialog asks about, if it's open. */
  deleteFor: string | null;
  logsFor: string | null;

  refresh: () => Promise<void>;
  refreshAccounts: () => Promise<void>;
  launch: (id: string, options?: { showSession?: boolean }) => Promise<void>;
  playFirstGame: () => Promise<void>;
  kill: (id: string) => Promise<void>;
  installModpack: (source: Source, projectId: string, versionId: string | null, title: string) => Promise<boolean>;
  importModpack: () => Promise<void>;
  importModpackFile: (path: string) => Promise<boolean>;
  pickImportFiles: () => Promise<void>;
  reviewImportFiles: (paths: string[]) => void;
  localContentChanged: () => void;
  checkForUpdates: (manual?: boolean) => Promise<void>;
  applyUpdate: () => Promise<void>;
  setError: (e: string | null) => void;
  setNotice: (n: string | null) => void;
  setBrowseTarget: (id: string | null) => void;
  select: (id: string) => void;
  openContent: (id: string | null) => void;
  openAccounts: (open: boolean) => void;
  openNewInstance: (open: boolean, copySetupFrom?: string) => void;
  openDelete: (id: string | null) => void;
  openLogs: (id: string | null) => void;
}

export const useLauncher = create<LauncherState>((set, get) => ({
  instances: [],
  accounts: [],
  activeAccount: null,
  offlineAllowed: false,
  status: {},
  launchFailures: {},
  logs: {},
  error: null,
  alerts: [],
  instanceUpdates: {},
  checkingContentUpdates: false,
  dismissAlert: (key) => {
    dismissed.add(key);
    set((s) => ({ alerts: s.alerts.filter((a) => a.key !== key) }));
  },
  checkContentUpdates: async () => {
    if (get().checkingContentUpdates || !inTauri) return;
    set({ checkingContentUpdates: true });
    try {
      for (const inst of get().instances) {
        const [content, client] = await Promise.all([
          api.contentUpdates(inst.id).catch(() => null),
          api.clientStatus(inst.id).catch(() => null),
        ]);
        const count = (content?.length ?? 0) + (client?.outdated ? 1 : 0);
        // Keyed by what's new, so a dismissed alert returns only when more updates appear.
        const key = `content/${inst.id}/${content?.map((u) => u.versionId).sort().join() ?? ""}/${!!client?.outdated}`;
        const text = t(count === 1 ? "1 update for {name}." : "{count} updates for {name}.", { count, name: inst.name });
        set((s) => {
          const others = s.alerts.filter((a) => !a.key.startsWith(`content/${inst.id}/`));
          return {
            instanceUpdates: { ...s.instanceUpdates, [inst.id]: { content: content?.length ?? null, client: client?.outdated ?? null } },
            alerts:
              count && !dismissed.has(key)
                ? [...others, { key, text, action: { label: t("View"), instance: inst.id } }]
                : others,
          };
        });
      }
    } finally {
      set({ checkingContentUpdates: false });
    }
  },
  notice: null,
  pack: null,
  selected: readSelected(),
  browseTarget: null,
  contentFor: null,
  available: null,
  checkingUpdate: false,
  updating: null,
  accountsOpen: false,
  newInstanceOpen: false,
  copySetupFrom: null,
  importFiles: [],
  contentRevision: 0,
  firstGameSetup: null,
  deleteFor: null,
  logsFor: null,

  refresh: async () => {
    if (!inTauri) return;
    try {
      set({ instances: await api.instances() });
    } catch (e) {
      set({ error: errorText(e) });
    }
  },

  refreshAccounts: async () => {
    if (!inTauri) return;
    try {
      const v = await api.accounts();
      set({ accounts: v.accounts, activeAccount: v.active, offlineAllowed: v.offlineAllowed });
    } catch (e) {
      set({ error: errorText(e) });
    }
  },

  playFirstGame: async () => {
    const state = get();
    if (state.firstGameSetup === "checking" || state.firstGameSetup === "creating" || state.pack) return;
    if (!state.activeAccount) {
      set({ accountsOpen: true });
      return;
    }
    set({ firstGameSetup: "checking" });
    try {
      const latest = (await api.versions()).find((version) => version.type === "release");
      if (!latest) throw new Error("No Minecraft release found");
      set({ firstGameSetup: "creating" });
      const inst = await api.createInstance(`Minecraft ${latest.id}`, latest.id, "vanilla", null);
      set((s) => ({ instances: [inst, ...s.instances.filter((i) => i.id !== inst.id)], firstGameSetup: null }));
      get().select(inst.id);
      await get().launch(inst.id, { showSession: false });
    } catch {
      set({ firstGameSetup: get().firstGameSetup === "creating" ? "create-error" : "version-error" });
    }
  },

  launch: async (id, { showSession = true } = {}) => {
    if (statusOf(get().status, id).state !== "idle") return;
    if (!get().activeAccount) {
      set({ accountsOpen: true });
      return;
    }
    const attempt = Symbol();
    launchAttempts.set(id, attempt);
    set((s) => ({
      status: { ...s.status, [id]: { state: "launching", stage: "Checking your settings", done: 0, total: 0 } },
      launchFailures: { ...s.launchFailures, [id]: undefined },
      logs: { ...s.logs, [id]: [] },
      ...(showSession ? { contentFor: id } : {}),
    }));
    if (showSession) useApp.getState().setScreen("instances");
    try {
      await flushSettings(launcherSettingsKey, instanceSettingsKey(id));
      await api.launch(id);
      if (launchAttempts.get(id) !== attempt) return;
      set((s) => statusOf(s.status, id).state === "launching"
        ? { status: { ...s.status, [id]: { state: "running" } } }
        : s);
      get().refresh();
    } catch (e) {
      if (launchAttempts.get(id) !== attempt) return;
      set((s) => {
        const status = statusOf(s.status, id);
        if (status.state !== "launching") return s;
        return {
          status: { ...s.status, [id]: IDLE },
          launchFailures: {
            ...s.launchFailures,
            [id]: { kind: "launch", stage: status.stage, message: errorText(e) },
          },
        };
      });
    } finally {
      if (launchAttempts.get(id) === attempt) launchAttempts.delete(id);
    }
  },

  kill: async (id) => {
    if (statusOf(get().status, id).state !== "running" || requestedStops.has(id)) return;
    requestedStops.add(id);
    try {
      await api.kill(id);
    } catch (e) {
      requestedStops.delete(id);
      set({ error: errorText(e) });
    }
  },

  installModpack: async (source, projectId, versionId, title) => {
    if (get().pack) {
      set({ error: t("Wait for the current modpack to finish installing.") });
      return false;
    }
    set({ pack: { title, stage: "Starting", done: 0, total: 0 } });
    try {
      finishPack(await api.installModpack(source, projectId, versionId, title));
      return true;
    } catch (e) {
      set({ error: errorText(e) });
      return false;
    } finally {
      set({ pack: null });
      get().refresh();
    }
  },

  importModpack: async () => {
    if (get().pack) {
      set({ error: t("Wait for the current modpack to finish installing.") });
      return;
    }
    const path = await open({
      title: t("Import a modpack"),
      filters: [{ name: t("Modpacks"), extensions: ["mrpack", "zip"] }],
    });
    if (typeof path === "string") await get().importModpackFile(path);
  },

  importModpackFile: async (path) => {
    if (get().pack) return false;
    set({ pack: { title: path.split(/[\\/]/).pop() ?? t("Modpack"), stage: "Starting", done: 0, total: 0 } });
    try {
      const installed = await api.importModpack(path);
      finishPack(installed);
      await get().refresh();
      get().select(installed.instance.id);
      return true;
    } catch (e) {
      set({ error: errorText(e) });
      return false;
    } finally {
      set({ pack: null });
    }
  },

  pickImportFiles: async () => {
    try {
      const paths = await open({
        title: t("Import Minecraft files"),
        multiple: true,
        filters: [{ name: t("Minecraft add-ons"), extensions: ["jar", "litemod", "mrpack", "zip"] }],
      });
      if (paths) get().reviewImportFiles(Array.isArray(paths) ? paths : [paths]);
    } catch (e) {
      set({ error: errorText(e) });
    }
  },

  reviewImportFiles: (paths) => set({ importFiles: [...new Set(paths)] }),
  localContentChanged: () => set((s) => ({ contentRevision: s.contentRevision + 1 })),

  checkForUpdates: async (manual = false) => {
    if (get().checkingUpdate || get().updating || (!navigator.onLine && !manual)) return;
    set({ checkingUpdate: true });
    try {
      if (!navigator.onLine) {
        set({ notice: t("Waiting for an internet connection to check for updates.") });
        await waitUntilOnline();
        set({ notice: null });
      }
      // Full launcher releases take priority over the interface channel.
      const app = await api.checkAppUpdate();
      if (app) {
        set({ available: { kind: "app", update: app } });
        return notifyUpdate(t("Novex {version} is available.", { version: app.version }), `app/${app.version}`);
      }
      set((state) => ({
        available: state.available?.kind === "app" ? null : state.available,
        alerts: state.alerts.filter((alert) => !alert.key.startsWith("app/")),
      }));
      const ui = await api.checkUiUpdate();
      set((state) => ({
        available: ui ? { kind: "ui", version: ui.version } : null,
        alerts: state.alerts.filter((alert) => alert.key.startsWith("content/")),
      }));
      if (ui) notifyUpdate(t("A new interface ({version}) is available.", { version: ui.version }), `ui/${ui.version}`);
      if (manual && !ui) set({ notice: t("Novex is up to date.") });
    } catch (e) {
      if (manual) set({ error: errorText(e) });
    } finally {
      set({ checkingUpdate: false });
    }
  },

  applyUpdate: async () => {
    const a = get().available;
    if (!a || get().updating || get().checkingUpdate) return;
    set({ updating: { downloaded: 0, total: null } });
    for (;;) {
      if (!navigator.onLine) {
        set({ notice: t("Waiting for an internet connection to resume the update.") });
        await waitUntilOnline();
        set({ notice: null });
      }
      try {
        if (a.kind === "app") {
          await api.installAppUpdate();
        } else {
          await api.installUiUpdate();
          window.location.reload();
        }
        return;
      } catch (e) {
        if (!navigator.onLine) continue;
        set({ error: errorText(e), updating: null });
        return;
      }
    }
  },

  setError: (error) => set({ error }),
  setNotice: (notice) => set({ notice }),
  setBrowseTarget: (browseTarget) => set({ browseTarget }),
  select: (selected) => {
    try {
      localStorage.setItem(SELECTED_KEY, selected);
    } catch {
      // Non-fatal: Home just falls back to the last played instance.
    }
    set({ selected });
  },
  openContent: (contentFor) => set({ contentFor }),
  openAccounts: (accountsOpen) => set({ accountsOpen }),
  openNewInstance: (newInstanceOpen, copySetupFrom) => set({ newInstanceOpen, copySetupFrom: copySetupFrom ?? null }),
  openDelete: (deleteFor) => set({ deleteFor }),
  openLogs: (logsFor) => set({ logsFor }),
}));

const dismissed = new Set<string>();

function notifyUpdate(text: string, key: string) {
  if (dismissed.has(key)) return;
  useLauncher.setState((s) => ({
    alerts: [
      ...s.alerts.filter((a) => a.key.startsWith("content/")),
      { key, text, action: { label: t("Update"), run: "update" } },
    ],
  }));
}

/** Says so once after the launcher or its interface changed version. */
async function announceUpdated() {
  const info = await api.updateInfo().catch(() => null);
  if (!info) return;
  const version = info.uiVersion ?? info.appVersion;
  try {
    const seen = localStorage.getItem(SEEN_VERSION_KEY);
    localStorage.setItem(SEEN_VERSION_KEY, version);
    if (seen && seen !== version) useLauncher.setState({ notice: t("Novex updated to {version}.", { version }) });
  } catch {
    // Storage can be unavailable; the message just doesn't show.
  }
}

function finishPack({ instance, skipped }: { instance: Instance; skipped: string[] }) {
  useLauncher.setState({
    notice: skipped.length
      ? t("{name} is installed, but {count} file(s) must be downloaded by hand from CurseForge: {files}.", {
          name: instance.name,
          count: skipped.length,
          files: skipped.join(", "),
        })
      : t("{name} is installed and ready to play.", { name: instance.name }),
  });
}

/** The instance Home shows: the chosen one, else the most recently played. */
export const selectedInstance = (s: Pick<LauncherState, "instances" | "selected">): Instance | undefined =>
  s.instances.find((i) => i.id === s.selected) ?? s.instances[0];

export const statusOf = (s: Record<string, Status>, id: string): Status => s[id] ?? IDLE;

let started = false;

/** Loads initial data and subscribes to backend events. Safe to call more than once. */
export async function initLauncher() {
  if (started || !inTauri) return;
  started = true;
  const { refresh, refreshAccounts } = useLauncher.getState();

  await listen<{ instanceId: string; stage: string; done: number; total: number }>(
    "launch-progress",
    ({ payload: p }) =>
      useLauncher.setState((s) => statusOf(s.status, p.instanceId).state === "launching" ? ({
        status: {
          ...s.status,
          [p.instanceId]: { state: "launching", stage: p.stage, done: p.done, total: p.total },
        },
      }) : s),
  );

  await listen<{ downloaded: number; total: number | null }>("app-update-progress", ({ payload }) =>
    useLauncher.setState({ updating: payload }),
  );

  await listen<PackProgress>("modpack-progress", ({ payload }) =>
    useLauncher.setState({ pack: payload }),
  );

  await listen<{ instanceId: string; line: string }>("game-log", ({ payload: p }) =>
    useLauncher.setState((s) => {
      const lines = (s.logs[p.instanceId] ?? []).concat(p.line.split("\n"));
      return {
        logs: { ...s.logs, [p.instanceId]: lines.slice(-MAX_LOG_LINES) },
      };
    }),
  );

  await listen<{ instanceId: string; code: number | null }>("game-exited", ({ payload: p }) => {
    const stoppedByPlayer = requestedStops.delete(p.instanceId);
    useLauncher.setState((s) => ({
      status: { ...s.status, [p.instanceId]: IDLE },
      launchFailures: !stoppedByPlayer && p.code !== null && p.code !== 0
        ? { ...s.launchFailures, [p.instanceId]: { kind: "exit", code: p.code } }
        : s.launchFailures,
    }));
    refresh();
  });

  // Tells the backend this interface started fine, so a downloaded one is kept.
  api.uiBootOk().catch(() => {});

  await Promise.all([refresh(), refreshAccounts()]);
  const running = await api.running().catch(() => [] as string[]);
  useLauncher.setState((s) => ({
    status: {
      ...s.status,
      ...Object.fromEntries(running.map((id) => [id, { state: "running" } as Status])),
    },
  }));

  void announceUpdated();
  const { checkForUpdates, checkContentUpdates } = useLauncher.getState();
  void checkForUpdates();
  void checkContentUpdates();
}
