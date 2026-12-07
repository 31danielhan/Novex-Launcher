import { WhatsNew } from "./Updates";
import { t } from "../i18n";
import { useEffect, useRef, useState, type ReactNode } from "react";
import {
  Activity,
  Boxes,
  Check,
  Clock3,
  Copy,
  FolderOpen,
  Maximize2,
  Plus,
  Settings2,
  type LucideIcon,
} from "lucide-react";
import { useApp } from "../store";
import { selectedInstance, statusOf, useLauncher } from "../launcher";
import { api, describe, errorText, timeAgo, type Instance, type InstanceFolder } from "../lib/api";
import { Badge, Button, Card, cx } from "../components/ui";
import { InstanceIcon, ProgressBar } from "../components/InstanceCard";
import { VersionArt } from "../components/VersionArt";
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

function SelectedInstance({ inst }: { inst: Instance }) {
  const status = useLauncher((state) => statusOf(state.status, inst.id));
  const openContent = useLauncher((state) => state.openContent);
  const setScreen = useApp((state) => state.setScreen);

  return (
    <Card className="overflow-hidden">
      <VersionArt version={inst.version} className="h-44" />
      <div className="p-5">
        <div className="flex items-center gap-3">
          <InstanceIcon inst={inst} />
          <div className="min-w-0 flex-1">
            <h2 className="truncate text-xl font-semibold" title={inst.name}>{inst.name}</h2>
            <p className="truncate text-sm text-muted">{describe(inst)}</p>
          </div>
          <Button
            icon={Settings2}
            className="shrink-0"
            onClick={() => {
              openContent(inst.id);
              setScreen("instances");
            }}
          >
            {t("Manage")}
          </Button>
        </div>
        <div className="mt-4 flex flex-wrap items-center gap-x-4 gap-y-2 text-xs text-muted">
          <span role="status" className="flex items-center gap-2">
            <span aria-hidden className={cx("size-2 rounded-full", status.state === "idle" ? "bg-muted/50" : status.state === "running" ? "bg-success" : "bg-accent")} />
            {t(status.state === "running" ? "Running" : status.state === "launching" ? "Launching" : "Ready to play")}
          </span>
          {inst.lastPlayed ? <span>{t("Last played {time}", { time: timeAgo(inst.lastPlayed) })}</span> : null}
        </div>
        <ProgressBar s={status} />
      </div>
    </Card>
  );
}

function DashboardStat({ label, value, icon: Icon, highlighted }: {
  label: string;
  value: string;
  icon: LucideIcon;
  highlighted?: boolean;
}) {
  return (
    <div className={cx("rounded-xl border border-line/10 px-4 py-3", highlighted ? "bg-accent/10" : "bg-surface/60")}>
      <div className="flex items-center gap-2 text-sm font-medium text-muted">
        <Icon size={16} className={highlighted ? "text-accent" : undefined} aria-hidden />
        <span>{label}</span>
      </div>
      <div className="mt-2 text-2xl font-semibold tabular-nums tracking-tight">{value}</div>
    </div>
  );
}

function InstanceList({ current }: { current: Instance }) {
  const { instances, status, select, openContent } = useLauncher();
  const setScreen = useApp((state) => state.setScreen);
  return (
    <section aria-labelledby="home-instances" className="min-w-0">
      <div className="mb-3 flex items-center justify-between gap-2">
        <h2 id="home-instances" className="text-sm font-semibold">{t("Instances")}</h2>
        <button
          type="button"
          className="rounded-md text-xs font-medium text-accent hover:underline"
          onClick={() => {
            openContent(null);
            setScreen("instances");
          }}
        >
          {t("View all")}
        </button>
      </div>
      <Card className="divide-y divide-line/10">
        {instances.map((inst) => {
          const selected = inst.id === current.id;
          const state = statusOf(status, inst.id).state;
          return (
            <button
              key={inst.id}
              aria-pressed={selected}
              onClick={() => select(inst.id)}
              onContextMenu={(event) => {
                event.preventDefault();
                useLauncher.getState().openDelete(inst.id);
              }}
              className={cx(
                "dashboard-instance-row relative flex w-full items-center gap-3 py-2 pl-4 pr-10 text-left first:rounded-t-xl last:rounded-b-xl focus-visible:z-10",
                selected ? "bg-accent/10" : "hover:bg-fg/5",
              )}
            >
              <InstanceIcon inst={inst} size={32} />
              <span className="min-w-0 flex-1">
                <span className="block truncate text-sm font-medium">{inst.name}</span>
                <span className="block truncate text-xs text-muted">{describe(inst)}</span>
              </span>
              {state !== "idle" && (
                <Badge tone="success">{t(state === "running" ? "Running" : "Launching")}</Badge>
              )}
              <Check size={16} className="dashboard-instance-check pointer-events-none absolute right-4 top-1/2 -mt-2 text-accent" aria-hidden />
            </button>
          );
        })}
      </Card>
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

function Welcome() {
  const openNewInstance = useLauncher((s) => s.openNewInstance);
  return (
    <Card className="flex items-center justify-between gap-4 p-6">
      <div>
        <p className="text-[17px] font-semibold">{t("Welcome to Novex")}</p>
        <p className="mt-1 text-[13px] text-muted">{t("Create an instance to pick a version, then hit play.")}</p>
      </div>
      <Button variant="primary" icon={Plus} onClick={() => openNewInstance(true)}>
        {t("New instance")}
      </Button>
    </Card>
  );
}

export function HomeScreen() {
  const current = useLauncher(selectedInstance);
  const instances = useLauncher((state) => state.instances);
  const status = useLauncher((state) => state.status);
  const active = instances.filter((inst) => statusOf(status, inst.id).state !== "idle").length;
  const time = instances.reduce((total, inst) => total + inst.playTimeSecs, 0);

  return (
    <div className="flex flex-col gap-5">
      <h1 className="text-3xl font-semibold tracking-tight">{t("Overview")}</h1>
      {current ? (
        <>
          <div className="grid grid-cols-3 gap-3">
            <DashboardStat icon={Boxes} label={t("Instances")} value={String(instances.length)} highlighted />
            <DashboardStat icon={Activity} label={t("Active sessions")} value={String(active)} />
            <DashboardStat icon={Clock3} label={t("Play time")} value={playTime(time)} />
          </div>
          <div className="grid gap-4 md:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
            <section className="min-w-0" aria-labelledby="home-selected">
              <h2 id="home-selected" className="mb-3 text-sm font-semibold">{t("Selected instance")}</h2>
              <SelectedInstance inst={current} />
            </section>
            <InstanceList current={current} />
          </div>
        </>
      ) : (
        <Welcome />
      )}
      <WhatsNew compact />
    </div>
  );
}
