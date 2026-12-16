import { WhatsNew } from "./Updates";
import { t } from "../i18n";
import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import {
  Check,
  ArrowRight,
  BookOpen,
  Copy,
  ChevronDown,
  Loader2,
  Play,
  FolderInput,
  FolderOpen,
  LogIn,
  Maximize2,
  Plus,
  Settings2,
} from "lucide-react";
import { useApp } from "../store";
import { selectedInstance, statusOf, useLauncher } from "../launcher";
import { api, describe, errorText, timeAgo, type Instance, type InstanceFolder } from "../lib/api";
import { gamePhase, phaseLabel } from "../lib/phase";
import { Badge, Button, Card } from "../components/ui";
import { InstanceIcon, PlayButton, ProgressBar } from "../components/InstanceCard";
import { LaunchRecovery } from "../components/LaunchRecovery";
import { lineClass } from "../components/LogsDialog";

export function playTime(secs: number) {
  const h = secs / 3600;
  if (h >= 10) return `${Math.round(h)}h`;
  if (h >= 1) return `${h.toFixed(1).replace(/\.0$/, "")}h`;
  return `${Math.round(secs / 60)}m`;
}

export function FolderButton({
  inst,
  sub,
  icon: Icon,
  children,
}: {
  inst: Instance;
  sub?: InstanceFolder;
  icon: typeof FolderOpen;
  children: ReactNode;
}) {
  const setError = useLauncher((s) => s.setError);
  const open = async () => {
    try {
      await api.openPath(await api.instanceFolder(inst.id, sub));
    } catch (e) {
      setError(errorText(e));
    }
  };
  return (
    <Button icon={Icon} onClick={open} className="h-8 px-3 text-[12px]">
      {children}
    </Button>
  );
}

// Patch releases and numbered prereleases share the same Home banner.
const homeArtwork = import.meta.glob<string>("../assets/home-artwork/*.jpg", {
  eager: true,
  import: "default",
});

function SelectedInstance({ inst }: { inst: Instance }) {
  const status = useLauncher((state) => statusOf(state.status, inst.id));
  const failure = useLauncher((state) => state.launchFailures[inst.id]);
  const activeAccount = useLauncher((state) => state.activeAccount);
  const phase = useLauncher((state) => gamePhase(status, state.logs[inst.id]));
  const openContent = useLauncher((state) => state.openContent);
  const setScreen = useApp((state) => state.setScreen);

  const family = inst.version.split(/[.-]/, 2).join(".");
  const artwork = homeArtwork[`../assets/home-artwork/${family}.jpg`];

  const firstLaunch = !inst.lastPlayed && status.state === "idle" && !failure;
  const showStatus = !!phase || !!failure || !activeAccount;

  return (
    <section
      aria-label={t("Selected instance")}
      className="home-feature"
      data-version-family={family}
      style={artwork ? { "--home-artwork": `url("${artwork}")` } as CSSProperties : undefined}
    >
      <div className="home-feature-content">
        <div className="flex min-w-0 items-center gap-3">
          <InstanceIcon inst={inst} />
          <div className="min-w-0">
            <p className="text-xs text-muted">{inst.loader === "vanilla" ? t("Java Edition") : describe(inst)}</p>
            <h2 className="break-words font-display text-3xl font-semibold leading-tight sm:text-5xl">{inst.name}</h2>
          </div>
        </div>
        {showStatus && status.state !== "launching" && (
          <p role="status" className="mt-3 text-sm text-muted">
            {t(phase ? phaseLabel[phase] : failure ? "Needs attention" : "Account needed")}
          </p>
        )}
        {!showStatus && inst.lastPlayed && (
          <p className="mt-3 text-sm text-muted">{t("Last played {time}", { time: timeAgo(inst.lastPlayed) })}</p>
        )}
        {firstLaunch && (
          <p className="mt-3 max-w-sm text-sm leading-relaxed text-muted">
            {t("Once Minecraft opens, choose Singleplayer to start your first world.")}
          </p>
        )}
        <div className="mt-5 flex flex-wrap items-center gap-2">
          <PlayButton inst={inst} showSession={false} />
          <Button
            variant="ghost"
            icon={Settings2}
            onClick={() => {
              openContent(inst.id);
              setScreen("instances");
            }}
          >
            {t("Manage")}
          </Button>
        </div>
        <ProgressBar s={status} />
        <LaunchRecovery key={inst.id} inst={inst} />
      </div>
    </section>
  );
}

function GameList({ current }: { current: Instance }) {
  const instances = useLauncher((state) => state.instances);
  const select = useLauncher((state) => state.select);
  const openNewInstance = useLauncher((state) => state.openNewInstance);

  return (
    <section aria-label={t("Your games")} className="home-library">
      <div className="home-library-games">
        {instances.map((inst) => (
          <button
            type="button"
            key={inst.id}
            aria-pressed={inst.id === current.id}
            aria-label={inst.name}
            title={inst.name}
            onClick={() => select(inst.id)}
            className="home-game"
          >
            <InstanceIcon inst={inst} size={34} />
          </button>
        ))}
      </div>
      <button
        type="button"
        className="home-game home-new-game"
        aria-label={t("New game")}
        title={t("New game")}
        onClick={() => openNewInstance(true)}
      >
        <Plus size={20} aria-hidden />
      </button>
    </section>
  );
}

/** The selected instance's game output: live while it runs, else the end of its last log file. */
export function LogPanel({ inst }: { inst: Instance }) {
  const live = useLauncher((s) => s.logs[inst.id]);
  const state = useLauncher((s) => statusOf(s.status, inst.id).state);
  const openLogs = useLauncher((s) => s.openLogs);
  const [saved, setSaved] = useState<string[]>([]);
  const [copied, setCopied] = useState(false);
  const scroller = useRef<HTMLDivElement>(null);

  // Re-read the file when switching instances and when the game stops.
  useEffect(() => {
    if (state !== "idle") return;
    let alive = true;
    api
      .latestLog(inst.id)
      .then((l) => alive && setSaved(l))
      .catch(() => alive && setSaved([]));
    return () => {
      alive = false;
    };
  }, [inst.id, state]);

  const lines = live?.length ? live : saved;
  const source = t(live?.length ? (state === "running" ? "Live" : "This session") : "Last session");

  useEffect(() => {
    const el = scroller.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [lines.length, inst.id]);

  const copy = () => {
    navigator.clipboard
      .writeText(lines.join("\n"))
      .then(() => {
        setCopied(true);
        setTimeout(() => setCopied(false), 1500);
      })
      .catch(() => {});
  };

  return (
    <Card className="flex min-h-0 flex-1 flex-col p-5">
      <div className="mb-3 flex items-center gap-2">
        <h2 className="font-semibold">{t("Logs")}</h2>
        {lines.length > 0 && <Badge tone={state === "running" ? "success" : "neutral"}>{source}</Badge>}
        <div className="flex-1" />
        <Button variant="ghost" icon={copied ? Check : Copy} className="h-8 px-3 text-[12px]" onClick={copy} disabled={!lines.length}>
          {t(copied ? "Copied" : "Copy")}
        </Button>
        <Button variant="ghost" icon={Maximize2} className="h-8 px-3 text-[12px]" onClick={() => openLogs(inst.id)}>
          {t("Expand")}
        </Button>
      </div>
      <div
        ref={scroller}
        className="h-72 select-text overflow-auto rounded-lg bg-raised p-3 font-mono text-[11px] leading-relaxed"
      >
        {lines.length === 0 ? (
          <p className="text-muted">{t("No logs yet. Press Play and the game's output shows up here.")}</p>
        ) : (
          lines.slice(-400).map((l, i) => (
            <div key={i} className={`whitespace-pre-wrap break-all ${lineClass(l)}`}>
              {l}
            </div>
          ))
        )}
      </div>
    </Card>
  );
}

export function FirstGame() {
  const { activeAccount, playFirstGame, firstGameSetup, openNewInstance, importModpack, pack } = useLauncher();
  const busy = firstGameSetup === "checking" || firstGameSetup === "creating";
  const failed = firstGameSetup === "version-error" || firstGameSetup === "create-error";
  const label = busy ? t("Getting Minecraft ready…")
    : !activeAccount ? t("Choose an account") : failed ? t("Try again") : t("Play Minecraft");

  return (
    <section className="home-feature home-welcome" aria-labelledby="first-game-title">
      <div className="home-feature-content">
        <h2 id="first-game-title" className="text-balance text-3xl font-semibold leading-tight sm:text-4xl">
          {t("Play Minecraft for the first time")}
        </h2>
        <p className="mt-3 max-w-sm text-sm leading-relaxed text-muted">
          {t(activeAccount
            ? "Novex will get the latest Java Edition release ready for you. The first download can take a few minutes."
            : "Choose an account, and Novex will help you start your first Minecraft world.")}
        </p>
        <Button
          variant="primary"
          icon={busy ? undefined : activeAccount ? Play : LogIn}
          className="mt-5"
          disabled={busy || !!pack}
          onClick={playFirstGame}
        >
          {busy && <Loader2 size={16} className="motion-safe:animate-spin" aria-hidden />}
          {label}
        </Button>
        {busy && <p role="status" className="sr-only">{label}</p>}
        {failed && (
          <p role="alert" className="mt-3 text-sm text-danger">
            {t(firstGameSetup === "version-error"
              ? "Couldn't load Minecraft versions. Check your connection and try again."
              : "Couldn't save the Minecraft setup. Check your available disk space and try again.")}
          </p>
        )}
        <details className="mt-5 text-sm text-muted">
          <summary className="home-setup-options w-fit cursor-pointer rounded-md">
            <ChevronDown size={15} aria-hidden />
            {t("More setup options")}
          </summary>
          <div className="mt-2 flex flex-wrap gap-1">
            <Button variant="ghost" icon={Settings2} onClick={() => openNewInstance(true)} disabled={busy}>
              {t("Choose a version or mods")}
            </Button>
            <Button variant="ghost" icon={FolderInput} onClick={importModpack} disabled={busy || !!pack}>
              {t("Import a modpack")}
            </Button>
          </div>
        </details>
      </div>
    </section>
  );
}

export function HomeScreen() {
  const current = useLauncher(selectedInstance);
  const setScreen = useApp((state) => state.setScreen);

  return (
    <div className="flex flex-col gap-6">
      <h1 className="sr-only">{t("Home")}</h1>
      {current ? (
        <>
          <div className="home-showcase">
            <GameList current={current} />
            <SelectedInstance inst={current} />
          </div>
          <Button icon={BookOpen} className="self-start" onClick={() => setScreen("guide")}>
            {t("Beginner's guide")}
            <ArrowRight size={14} aria-hidden />
          </Button>
          <WhatsNew compact />
        </>
      ) : <FirstGame />}
    </div>
  );
}
