import { RemoteIcon } from "./RemoteIcon";
import { t } from "../i18n";
import { Loader2, Play, Square, Trash2 } from "lucide-react";
import { describe, loaderLabels, timeAgo, type Instance } from "../lib/api";
import { statusOf, useLauncher, type Status } from "../launcher";
import { Button, Card, cx } from "./ui";
import fabricIcon from "../assets/fabric.png";
import forgeIcon from "../assets/forge.png";
import neoforgeIcon from "../assets/neoforge.png";
import quiltIcon from "../assets/quilt.svg";
import vanillaIcon from "../assets/vanilla.svg";

// Soft gradient per loader, like product thumbnails.
const loaderTint: Record<Instance["loader"], string> = {
  vanilla: "from-emerald-300 to-lime-200 text-emerald-900",
  fabric: "from-amber-200 to-orange-100 text-amber-900",
  quilt: "from-fuchsia-300 to-violet-200 text-fuchsia-900",
  ornithe: "from-sky-300 to-cyan-100 text-sky-900",
  forge: "from-slate-400 to-slate-200 text-slate-900",
  neoforge: "from-orange-300 to-rose-200 text-orange-900",
};

// Each loader's own logo. Forge's is pale, so it's darkened to show on its tile.
const loaderIcon: Record<Instance["loader"], { src: string; className?: string }> = {
  vanilla: { src: vanillaIcon, className: "[image-rendering:pixelated]" },
  fabric: { src: fabricIcon, className: "[image-rendering:pixelated]" },
  quilt: { src: quiltIcon },
  // Ornithe is Fabric Loader for old versions.
  ornithe: { src: fabricIcon, className: "[image-rendering:pixelated]" },
  forge: { src: forgeIcon, className: "brightness-[0.3]" },
  neoforge: { src: neoforgeIcon, className: "[image-rendering:pixelated]" },
};

export function InstanceIcon({ inst, size = 44 }: { inst: Instance; size?: number }) {
  const icon = inst.modpack?.iconUrl;
  const fallback = (
    <div
      className={cx(
        "slot grid shrink-0 place-items-center rounded-lg bg-gradient-to-br font-display font-bold",
        loaderTint[inst.loader],
      )}
      style={{ width: size, height: size, fontSize: size * 0.25 }}
    >
      <img
        src={loaderIcon[inst.loader].src}
        alt={loaderLabels[inst.loader]}
        draggable={false}
        className={cx("object-contain", loaderIcon[inst.loader].className)}
        style={{ width: size * 0.66, height: size * 0.66 }}
      />
    </div>
  );
  return icon ? <RemoteIcon key={icon} url={icon} size={size} fallback={fallback} /> : fallback;
}

const launchStages: Record<string, string> = {
  "Preparing version": "Checking the Minecraft version",
  "Downloading Java": "Downloading Java",
  "Downloading Minecraft": "Downloading Minecraft",
  "Downloading libraries": "Downloading files Minecraft needs",
  "Downloading assets": "Downloading textures and sounds",
  "Checking performance mods": "Checking performance mods",
  Starting: "Starting Minecraft",
};

export function launchStage(stage: string) {
  return t(launchStages[stage] ?? stage);
}

export function progressLabel(s: Status) {
  if (s.state !== "launching") return "";
  return s.total > 0
    ? `${launchStage(s.stage)} · ${Math.round(Math.min(1, s.done / s.total) * 100)}%`
    : `${launchStage(s.stage)}…`;
}

export function PlayButton({ inst, large, showSession = true }: { inst: Instance; large?: boolean; showSession?: boolean }) {
  const { status, launchFailures, activeAccount, launch, kill } = useLauncher();
  const s = statusOf(status, inst.id);
  const size = large ? "h-10 px-6" : "h-8 px-3";
  if (s.state === "running") {
    return (
      <Button icon={Square} onClick={() => kill(inst.id)} className={size}>
        {t("Stop")}
      </Button>
    );
  }
  if (s.state === "launching") {
    return (
      <Button variant="primary" disabled className={size}>
        <Loader2 size={16} className="motion-safe:animate-spin" />
        {t("Launching")}
      </Button>
    );
  }
  return (
    <Button variant="primary" icon={Play} onClick={() => launch(inst.id, { showSession })} className={size}>
      {t(!activeAccount ? "Sign in to play" : launchFailures[inst.id] ? "Retry" : "Play")}
    </Button>
  );
}

export function ProgressBar({ s }: { s: Status }) {
  if (s.state !== "launching") return null;
  const progress = s.total > 0 ? Math.max(0, Math.min(1, s.done / s.total)) : null;
  return (
    <div className="mt-3">
      <div
        role="progressbar"
        aria-label={launchStage(s.stage)}
        aria-valuenow={progress === null ? undefined : Math.round(progress * 100)}
        className="slot h-1.5 overflow-hidden rounded-sm bg-fg/10"
      >
        <div
          key={progress === null ? "pending" : s.stage}
          className={cx(
            "h-full bg-success",
            progress === null ? "w-1/3 motion-safe:animate-pulse" : "launcher-progress-fill w-full origin-left",
          )}
          style={progress === null ? undefined : { transform: `scaleX(${progress})` }}
        />
      </div>
      <p className="mt-1.5 text-[12px] text-muted" role="status">{launchStage(s.stage)}…</p>
      {progress !== null && (
        <p aria-hidden className="text-[11px] tabular-nums text-muted">
          {t("{percent}% of this step", { percent: Math.round(progress * 100) })}
        </p>
      )}
    </div>
  );
}

export function InstanceCard({ inst }: { inst: Instance }) {
  const { status, openContent, openDelete } = useLauncher();
  const s = statusOf(status, inst.id);

  return (
    <Card className="relative flex flex-col p-4 hover:border-accent/30">
      <button
        onClick={() => openContent(inst.id)}
        onContextMenu={(e) => {
          e.preventDefault();
          openDelete(inst.id);
        }}
        aria-label={`Open ${inst.name}`}
        className="absolute inset-0 rounded-xl"
      />
      <div className="pointer-events-none relative flex items-center gap-3">
        <InstanceIcon inst={inst} size={40} />
        <div className="min-w-0 flex-1">
          <p className="truncate font-semibold">{inst.name}</p>
          <p className="truncate text-xs text-muted">
            {describe(inst)} · {s.state === "running" ? t("Running") : timeAgo(inst.lastPlayed)}
          </p>
        </div>
        <div className="pointer-events-auto">
          <PlayButton inst={inst} />
        </div>
        <button
          onClick={() => openDelete(inst.id)}
          aria-label={t("Delete {name}", { name: inst.name })}
          title={t("Delete")}
          className="pointer-events-auto relative z-10 grid h-8 w-8 shrink-0 place-items-center rounded-md text-muted hover:bg-danger/10 hover:text-danger"
        >
          <Trash2 size={15} />
        </button>
      </div>
      <div className="relative">
        <ProgressBar s={s} />
      </div>
    </Card>
  );
}
