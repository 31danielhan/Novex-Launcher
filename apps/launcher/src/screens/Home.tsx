import { WhatsNew } from "./Updates";
import { t } from "../i18n";
import { useEffect, useRef, useState, type ReactNode } from "react";
import {
  Check,
  Copy,
  FolderOpen,
  Maximize2,
  Plus,
  Settings2,
} from "lucide-react";
import { useApp } from "../store";
import { selectedInstance, statusOf, useLauncher } from "../launcher";
import { api, describe, errorText, timeAgo, type Instance, type InstanceFolder } from "../lib/api";
import { Badge, Button, Card, cx } from "../components/ui";
import { InstanceIcon, PlayButton, ProgressBar } from "../components/InstanceCard";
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
  const status = useLauncher((s) => s.status);
  const openContent = useLauncher((s) => s.openContent);
  const setScreen = useApp((s) => s.setScreen);

  return (
    <Card className="overflow-hidden">
      <div className="grid md:grid-cols-[minmax(0,1fr)_minmax(180px,36%)]">
        <div className="flex min-w-0 flex-col items-start p-6">
          <div className="flex w-full min-w-0 items-center gap-3">
            <InstanceIcon inst={inst} />
            <div className="min-w-0">
              <h2 className="truncate text-2xl font-semibold">{inst.name}</h2>
              <p className="truncate text-sm text-muted">{describe(inst)}</p>
            </div>
          </div>
          {inst.lastPlayed ? (
            <p className="mt-3 text-xs text-muted">{t("Last played {time}", { time: timeAgo(inst.lastPlayed) })}</p>
          ) : null}
          <div className="mt-5 flex flex-wrap gap-2">
            <PlayButton inst={inst} large />
            <Button
              icon={Settings2}
              className="h-10"
              onClick={() => {
                openContent(inst.id);
                setScreen("instances");
              }}
            >
              {t("Manage")}
            </Button>
          </div>
          <div className="w-full">
            <ProgressBar s={statusOf(status, inst.id)} />
          </div>
        </div>
        <VersionArt version={inst.version} className="min-h-36 border-t border-line/10 md:border-l md:border-t-0" />
      </div>
    </Card>
  );
}

function InstanceList({ current }: { current: Instance }) {
  const { instances, status, select } = useLauncher();
  return (
    <section aria-labelledby="home-instances">
      <h2 id="home-instances" className="mb-3 text-sm font-semibold">{t("Instances")}</h2>
      <Card className="divide-y divide-line/10">
        {instances.map((inst) => {
          const selected = inst.id === current.id;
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
                "relative flex w-full items-center gap-3 px-4 py-2 text-left first:rounded-t-xl last:rounded-b-xl focus-visible:z-10",
                selected ? "bg-accent/10" : "hover:bg-fg/5",
              )}
            >
              <InstanceIcon inst={inst} size={32} />
              <span className="min-w-0 flex-1">
                <span className="block truncate text-sm font-medium">{inst.name}</span>
                <span className="block truncate text-xs text-muted">{describe(inst)}</span>
              </span>
              {statusOf(status, inst.id).state === "running" && <Badge tone="success">{t("Running")}</Badge>}
              {selected && <Check size={16} className="shrink-0 text-accent" aria-hidden />}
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

  return (
    <div className="flex flex-col gap-6">
      <WhatsNew compact />
      {current ? (
        <>
          <SelectedInstance inst={current} />
          <InstanceList current={current} />
        </>
      ) : (
        <Welcome />
      )}
    </div>
  );
}
