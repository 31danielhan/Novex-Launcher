import { t } from "./i18n";
import { useEffect, useRef, useState } from "react";
import { ArrowUpCircle, CheckCircle2, Loader2, UserRound, X } from "lucide-react";
import logo from "./assets/logo.svg";
import { LauncherNavigation } from "./components/LauncherNavigation";
import { QuickActions } from "./components/QuickActions";
import { GlobalSearch } from "./components/GlobalSearch";
import { AccountsDialog, Avatar } from "./components/AccountsDialog";
import { FileImport } from "./components/FileImport";
import { NewInstanceDialog } from "./components/NewInstanceDialog";
import { DeleteInstanceDialog } from "./components/DeleteInstanceDialog";
import { LogsDialog } from "./components/LogsDialog";
import { progressLabel } from "./components/InstanceCard";
import { cx } from "./components/ui";
import { useApp, type Screen } from "./store";
import { languages, resolveLanguage } from "./i18n";
import { initLauncher, selectedInstance, useLauncher } from "./launcher";
import { HomeScreen } from "./screens/Home";
import { InstancesScreen } from "./screens/Instances";
import { BrowseScreen } from "./screens/Browse";
import { ClientScreen } from "./screens/Client";
import { BedrockScreen } from "./screens/Bedrock";
import { SkinsScreen } from "./screens/Skins";
import { UpdatesScreen } from "./screens/Updates";
import { SettingsScreen } from "./screens/Settings";
import { GuideScreen } from "./screens/Guide";
import { GameSettingsScreen } from "./screens/GameSettings";

const titles: Record<Screen, string> = {
  home: "Home",
  instances: "Your games",
  browse: "Browse",
  skins: "Skins",
  client: "Novex Client",
  bedrock: "Bedrock",
  game: "Game settings",
  settings: "Settings",
  updates: "Updates",
  guide: "Beginner's guide",
};

const screens: Record<Screen, () => JSX.Element> = {
  home: HomeScreen,
  instances: InstancesScreen,
  browse: BrowseScreen,
  skins: SkinsScreen,
  client: ClientScreen,
  bedrock: BedrockScreen,
  game: GameSettingsScreen,
  settings: SettingsScreen,
  updates: UpdatesScreen,
  guide: GuideScreen,
};

function TopBar() {
  const { accounts, activeAccount, openAccounts } = useLauncher();
  const active = accounts.find((a) => a.uuid === activeAccount);
  const name = active?.name;

  return (
    <header data-tauri-drag-region className="launcher-header relative z-30 flex shrink-0 items-center gap-3 px-6 py-3">
      <div data-tauri-drag-region className="flex shrink-0 items-center gap-2">
        <img src={logo} alt="" draggable={false} className="pointer-events-none size-6" />
        <span className="pointer-events-none text-base font-semibold">Novex</span>
      </div>
      <LauncherNavigation />
      <div data-tauri-drag-region className="min-w-0 flex-1 self-stretch" />
      <div className="flex shrink-0 items-center gap-2">
        <UpdateButton />
        <GlobalSearch />
        <button
          type="button"
          onClick={() => openAccounts(true)}
          aria-label={name ?? t("Sign in")}
          title={name ?? t("Sign in")}
          className="glass-control grid size-9 shrink-0 place-items-center rounded-full bg-surface/70 text-muted transition-colors hover:bg-surface hover:text-fg"
        >
          {active ? <Avatar key={active.uuid} account={active} size={22} /> : <UserRound size={17} />}
        </button>
      </div>
    </header>
  );
}

function UpdateButton() {
  const { available, updating, checkingUpdate, applyUpdate } = useLauncher();
  if (!available) return null;
  const label =
    available.kind === "app"
      ? t("Update to {version}", { version: available.update.version })
      : t("New interface {version}", { version: available.version });
  const pct =
    updating?.total ? Math.round((updating.downloaded / updating.total) * 100) : null;
  return (
    <button
      onClick={applyUpdate}
      disabled={!!updating || checkingUpdate}
      title={
        available.kind === "app"
          ? t("Downloads the update, then restarts Novex")
          : t("Downloads the new interface and reloads it")
      }
      aria-label={updating ? t("Updating") : label}
      className="flex h-9 min-w-9 shrink-0 items-center justify-center gap-2 whitespace-nowrap rounded-full bg-success/10 px-2.5 text-xs font-medium text-success transition-colors hover:bg-success/15 disabled:cursor-wait"
    >
      {updating ? <Loader2 size={15} className="animate-spin" /> : <ArrowUpCircle size={15} />}
      <span className="hidden xl:inline">
        {updating ? `${t("Updating")}${pct !== null ? ` ${pct}%` : "…"}` : label}
      </span>
    </button>
  );
}

function StatusBar() {
  const screen = useApp((s) => s.screen);
  const current = useLauncher(selectedInstance);
  const { alerts, dismissAlert, applyUpdate, openContent, contentFor, status, instances, error, setError, notice, setNotice, pack } = useLauncher();
  const visible = screen === "home" ? current?.id : screen === "instances" ? contentFor : null;
  const launching = Object.entries(status).find(([id, s]) => id !== visible && s.state === "launching");
  const name = launching && instances.find((i) => i.id === launching[0])?.name;

  return (
    <div className="pointer-events-none fixed bottom-4 right-4 z-40 flex max-w-sm flex-col items-end gap-2">
      {alerts.map((a) => (
        <div key={a.key} className="glass hairline pointer-events-auto flex animate-[fade_150ms_ease-out] items-center gap-3 rounded-xl border bg-surface px-4 py-3 shadow-xl">
          <ArrowUpCircle size={16} className="shrink-0 text-success" />
          <p className="select-text text-[13px]">{a.text}</p>
          {a.action && (
            <button
              className="shrink-0 text-[13px] font-semibold text-accent hover:underline"
              onClick={() => {
                const action = a.action!;
                dismissAlert(a.key);
                if ("run" in action) void applyUpdate();
                else {
                  openContent(action.instance);
                  useApp.getState().setScreen("instances");
                }
              }}
            >
              {a.action.label}
            </button>
          )}
          <button aria-label={t("Dismiss")} onClick={() => dismissAlert(a.key)} className="text-muted hover:text-fg">
            <X size={14} />
          </button>
        </div>
      ))}
      {error && (
        <div className="glass hairline pointer-events-auto flex animate-[slide-in_220ms_cubic-bezier(0.2,0.8,0.2,1)] items-start gap-3 rounded-xl border bg-surface px-4 py-3 shadow-xl">
          <p className="select-text text-[13px] text-danger">{error}</p>
          <button
            aria-label={t("Dismiss")}
            onClick={() => setError(null)}
            className="text-muted hover:text-fg"
          >
            <X size={14} />
          </button>
        </div>
      )}
      {notice && (
        <div className="glass hairline pointer-events-auto flex animate-[slide-in_220ms_cubic-bezier(0.2,0.8,0.2,1)] items-start gap-3 rounded-xl border bg-surface px-4 py-3 shadow-xl">
          <CheckCircle2 size={16} className="mt-0.5 shrink-0 text-success" />
          <p className="select-text text-[13px]">{notice}</p>
          <button aria-label={t("Dismiss")} onClick={() => setNotice(null)} className="text-muted hover:text-fg">
            <X size={14} />
          </button>
        </div>
      )}
      {pack && (
        <div className="glass hairline w-72 animate-[slide-in_220ms_cubic-bezier(0.2,0.8,0.2,1)] rounded-xl border bg-surface px-4 py-3 shadow-xl">
          <div className="flex items-center gap-2 text-[12px]">
            <Loader2 size={14} className="shrink-0 animate-spin text-muted" />
            <span className="truncate font-medium">{pack.title}</span>
          </div>
          <div className="slot mt-2 h-1.5 overflow-hidden rounded-sm bg-fg/10">
            <div
              className={pack.total ? "h-full bg-success transition-all" : "h-full w-1/3 animate-pulse bg-success"}
              style={pack.total ? { width: `${(pack.done / pack.total) * 100}%` } : undefined}
            />
          </div>
          <p className="mt-1.5 truncate text-[11px] text-muted">
            {t(pack.stage)}
            {pack.total > 0 && ` · ${pack.done}/${pack.total}`}
          </p>
        </div>
      )}
      {launching && (
        <button
          type="button"
          className="glass hairline pointer-events-auto rounded-lg border bg-surface px-3 py-2 text-left text-[12px] shadow-lg hover:bg-raised"
          onClick={() => {
            openContent(launching[0]);
            useApp.getState().setScreen("instances");
          }}
        >
          <span className="font-medium">{name}</span>
          <span className="text-muted"> · {progressLabel(launching[1])}</span>
        </button>
      )}
    </div>
  );
}

/** First launch: pick a language. It stays changeable in Settings. */
function LanguagePicker() {
  const setLanguage = useApp((s) => s.setLanguage);
  const language = useApp((s) => s.language);
  const [open, setOpen] = useState(() => {
    try {
      return localStorage.getItem("novex.language") === null;
    } catch {
      return false;
    }
  });
  if (!open) return null;
  const current = resolveLanguage(language);
  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-black/50 p-6">
      <div className="glass hairline w-full max-w-md rounded-xl border bg-surface p-6 shadow-xl">
        <h2 className="display text-[20px] font-semibold">{t("Choose your language")}</h2>
        <p className="mb-4 mt-1 text-[13px] text-muted">{t("You can change this later in Settings.")}</p>
        <div className="grid grid-cols-2 gap-2">
          {languages.map((l) => (
            <button
              key={l.value}
              onClick={() => {
                setLanguage(l.value);
                setOpen(false);
              }}
              className={cx(
                "h-10 rounded-lg border px-3 text-left text-[13px] font-medium transition hover:bg-fg/5",
                l.value === current ? "border-accent" : "hairline",
              )}
            >
              {l.label}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}

export default function App() {
  const screen = useApp((s) => s.screen);
  // t() reads the language when called, so the shell remounts when it changes.
  const language = useApp((s) => s.language);
  const Current = screens[screen];
  const [ready, setReady] = useState(false);
  const startup = useRef<Promise<void> | null>(null);

  useEffect(() => {
    startup.current ??= initLauncher().catch((error) => useLauncher.getState().setError(String(error)));
    let active = true;
    void startup.current.then(() => { if (active) setReady(true); });
    return () => { active = false; };
  }, []);

  return (
    <div className="flex h-full flex-col">
      <div className="backdrop" aria-hidden />
      <TopBar key={language} />
      <div className="flex min-h-0 flex-1">
        {ready && screen === "instances" && <QuickActions />}
        <main key={language} className="min-w-0 flex-1 overflow-y-auto">
          <div key={screen} className="mx-auto max-w-6xl px-6 pb-8 pt-4">
            {screen !== "home" && (
              <h1 className="mb-5 text-2xl font-semibold tracking-tight">{t(titles[screen])}</h1>
            )}
            {ready ? <Current /> : <p role="status" className="text-sm text-muted">{t("Loading…")}</p>}
          </div>
        </main>
      </div>
      <StatusBar />
      <AccountsDialog />
      {ready && <FileImport />}
      <NewInstanceDialog />
      <DeleteInstanceDialog />
      <LogsDialog />
      {ready && <LanguagePicker />}
    </div>
  );
}
