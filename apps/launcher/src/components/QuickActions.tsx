import { FileText, FolderOpen, Loader2, Play, Plus, Square, type LucideIcon } from "lucide-react";
import { t } from "../i18n";
import { selectedInstance, statusOf, useLauncher } from "../launcher";
import { api, errorText } from "../lib/api";
import { useApp } from "../store";
import { cx } from "./ui";

function Action({ icon: Icon, label, tooltip, disabled, primary, busy, onClick }: {
  icon: LucideIcon;
  label: string;
  tooltip?: string;
  disabled?: boolean;
  primary?: boolean;
  busy?: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      title={tooltip ?? label}
      aria-label={tooltip ?? label}
      disabled={disabled}
      onClick={onClick}
      className="launcher-quick-action group flex w-full flex-col items-center gap-1 rounded-lg text-xs text-muted disabled:opacity-50"
    >
      <span className={cx(
        "launcher-quick-icon grid size-10 place-items-center rounded-full",
        primary ? "bg-accent text-accent-fg group-enabled:group-hover:brightness-110" : "bg-surface/70 text-fg group-enabled:group-hover:bg-surface",
      )}>
        <Icon size={17} className={busy ? "motion-safe:animate-spin" : undefined} aria-hidden />
      </span>
      <span aria-hidden>{label}</span>
    </button>
  );
}

export function QuickActions() {
  const screen = useApp((state) => state.screen);
  const inst = useLauncher((state) =>
    (screen === "instances" ? state.instances.find((entry) => entry.id === state.contentFor) : undefined)
    ?? selectedInstance(state),
  );
  const status = useLauncher((state) => inst ? statusOf(state.status, inst.id) : null);
  const { launch, kill, openNewInstance, openLogs, setError } = useLauncher();
  const launching = status?.state === "launching";
  const running = status?.state === "running";
  const openFolder = async () => {
    if (!inst) return;
    try {
      await api.openPath(await api.instanceFolder(inst.id));
    } catch (error) {
      setError(errorText(error));
    }
  };

  if (!inst) return null;

  return (
    <aside aria-label={inst ? t("Quick actions for {name}", { name: inst.name }) : t("Quick actions")}
      className="flex w-[4.5rem] shrink-0 flex-col items-center gap-4 overflow-y-auto py-5 pl-3 pr-2">
      <Action
        icon={launching ? Loader2 : Play}
        label={t(launching ? "Starting" : "Play")}
        tooltip={inst ? t(launching ? "Starting {name}" : "Play {name}", { name: inst.name }) : undefined}
        busy={launching}
        primary={!!inst && status?.state === "idle"}
        disabled={!inst || status?.state !== "idle"}
        onClick={() => { void launch(inst.id, { showSession: screen !== "home" }); }}
      />
      <Action
        icon={Square}
        label={t("Stop")}
        tooltip={inst ? t("Stop {name}", { name: inst.name }) : undefined}
        primary={running}
        disabled={!running}
        onClick={() => { if (inst) void kill(inst.id); }}
      />
      <Action icon={Plus} label={t("New")} tooltip={t("New instance")} primary={!inst} onClick={() => openNewInstance(true)} />
      <Action icon={FolderOpen} label={t("Folder")} tooltip={inst ? t("Open folder for {name}", { name: inst.name }) : undefined}
        disabled={!inst} onClick={openFolder} />
      <Action icon={FileText} label={t("Logs")} tooltip={inst ? t("View logs for {name}", { name: inst.name }) : undefined}
        disabled={!inst} onClick={() => { if (inst) openLogs(inst.id); }} />
    </aside>
  );
}
