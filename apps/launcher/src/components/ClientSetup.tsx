import { useState, type CSSProperties, type ReactNode } from "react";
import { Activity, Crosshair, Download, Gauge, Keyboard, Mouse, Radio, Scan, Shield, Sparkles } from "lucide-react";
import { t, tNode } from "../i18n";
import { clientPages, moduleOptions } from "../lib/clientOptions";
import type { GameOptions, Instance } from "../lib/api";
import type { GameOption } from "../lib/gameOptions";
import { Button, Card, Segmented, Toggle, cx } from "./ui";
import { VersionArt } from "./VersionArt";

const effects = ["motionBlur", "cameraStabilize", "hitboxes"];
const tabs = ["Effects", "HUD"] as const;
const hudModules = clientPages(false).find((page) => page.id === "hud")!.options
  .filter((option) => option.id !== "titleButton");
const gameplay = clientPages(false).find((page) => page.id === "gameplay")!.options;
const hudStyle = clientPages(false).find((page) => page.id === "style")!.options;
const hudDefaults = Object.fromEntries(hudModules.map((option) => [option.id, option.def]));

function color(value: GameOptions[string] | undefined, fallback: number) {
  return `#${(typeof value === "number" ? value : fallback).toString(16).padStart(6, "0")}`;
}

function HudPreview({ version, values }: { version: string; values: GameOptions }) {
  const [demo, setDemo] = useState(false);
  const enabled = (id: string) => values[id] ?? hudDefaults[id];
  const numeric = (id: string, fallback: number) => typeof values[id] === "number" ? values[id] as number : fallback;
  const widget = (id: string, children: ReactNode) => enabled(id) && (
    <div className="client-preview-widget" style={{ fontSize: `${0.625 * Math.min(numeric(`hudSize.${id}`, 1), 1.8)}rem` }}>
      {children}
    </div>
  );
  const camera = {
    "--client-preview-sway": `${values.cameraStabilize ? 2.6 * (1 - numeric("cameraStabilizeStrength", 50) / 100) : 2.6}deg`,
    filter: demo && values.motionBlur ? `blur(${numeric("motionBlurStrength", 50) / 40}px)` : undefined,
  } as CSSProperties;
  const plate = values.hudPlates === false ? 0 : numeric("hudPlateOpacity", 40) / 100;

  return (
    <Card className="w-full min-w-0 overflow-hidden">
      <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3">
        <h3 className="text-sm font-semibold">{t("In-game preview")}</h3>
        <Button className="h-8 px-2 text-xs" icon={Activity} aria-pressed={demo} onClick={() => setDemo(!demo)}>
          {t(demo ? "Stop camera demo" : "Preview camera movement")}
        </Button>
      </div>
      <figure className="m-0">
        <div
          className="relative isolate aspect-video min-h-60 overflow-hidden bg-black text-white"
          role="img"
          aria-label={t("Illustrated preview of the selected HUD and effects")}
          style={{
            "--client-preview-plate": `rgb(9 15 21 / ${plate})`,
            color: color(values.hudTextColor, 0xf2f4f5),
            textShadow: values.hudShadow ? "0 1px 2px #000" : undefined,
          } as CSSProperties}
        >
          <div className={cx("absolute -inset-3", demo && "client-preview-camera")} style={camera} aria-hidden>
            <div className="absolute inset-0">
              <VersionArt version={version} className="h-full" />
            </div>
            <div className="absolute inset-0 bg-gradient-to-b from-black/30 via-transparent to-black/50" />
            <div className="absolute left-1/2 top-1/2 h-20 w-10 -translate-x-1/2 -translate-y-1/2 drop-shadow-lg">
              <div className="absolute left-2 top-1 h-5 w-6 bg-stone-300 shadow-[inset_-4px_0_#a8a29e]" />
              <div className="absolute left-1 top-6 h-7 w-8 bg-teal-600 shadow-[inset_-5px_0_#115e59]" />
              <div className="absolute bottom-1 left-2 h-6 w-2.5 bg-indigo-800" />
              <div className="absolute bottom-1 right-2 h-6 w-2.5 bg-indigo-900" />
              {values.hitboxes === true && (
                <div className="absolute inset-0 border-2" data-preview-hitbox style={{
                  borderColor: color(values.hitboxColor, 0xffffff),
                  opacity: numeric("hitboxOpacity", 100) / 100,
                }} />
              )}
            </div>
          </div>
          <Crosshair size={15} className="absolute left-1/2 top-1/2 -translate-x-1/2 -translate-y-1/2 text-white" aria-hidden />
          <div className="absolute left-3 top-3 flex flex-col items-start gap-1">
            {widget("fps", <><Gauge size={13} aria-hidden /> 144 FPS</>)}
            {widget("cps", <><Mouse size={13} aria-hidden /> 4 | 2 CPS</>)}
            {widget("ping", <><Radio size={13} aria-hidden /> 24 ms</>)}
            {widget("minimap", <span className="grid size-9 place-items-center rounded bg-gradient-to-br from-emerald-700 via-lime-800 to-sky-700 font-semibold">N</span>)}
          </div>
          <div className="absolute right-3 top-3 flex flex-col items-end gap-1">
            {widget("keybinds", <><Keyboard size={13} aria-hidden /> {t("Right Shift")}</>)}
            {widget("effects", <><Sparkles size={13} aria-hidden /> {t("Speed")} 0:28</>)}
            {widget("keystrokes", <span className="font-mono">W A S D</span>)}
          </div>
          <div className="absolute bottom-3 left-3 flex flex-col items-start gap-1">
            {widget("coordinates", "128 X · 64 Y · −256 Z")}
            {widget("armor", <><Shield size={13} aria-hidden /> 84%</>)}
            {widget("music", <span>♪ {t("Now playing")}</span>)}
          </div>
        </div>
        <figcaption className="px-4 py-3 text-xs text-muted">
          {t("Illustrated preview. Your world, HUD positions and camera effects may look different in game.")}
        </figcaption>
      </figure>
    </Card>
  );
}

export function ClientSetup({ instance, values, locked, set, renderOption }: {
  instance: Instance;
  values: GameOptions;
  locked: boolean;
  set: (id: string, value: boolean) => void;
  renderOption: (option: GameOption) => ReactNode;
}) {
  const [section, setSection] = useState<(typeof tabs)[number]>("Effects");
  return (
    <div className="grid gap-4 md:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
      <div className="flex min-w-0 flex-col gap-4">
        <HudPreview version={instance.version} values={values} />
        <ClientTutorial />
      </div>
      <Card className="client-setup-controls min-w-0 self-start p-4">
        <Segmented value={section} options={tabs.map((value) => ({ value, label: t(value) }))} onChange={setSection} />
        <div className="mt-3 divide-y divide-line/10">
          {(section === "Effects" ? gameplay.filter((option) => effects.includes(option.id)) : hudModules).map((option) => {
            const enabled = (values[option.id] ?? option.def) === true;
            return (
              <div key={option.id} className="py-2">
                <div className="flex min-h-8 items-center justify-between gap-3 text-sm">
                  <span>{t(option.label)}</span>
                  <Toggle label={t(option.label)} checked={enabled} disabled={locked} onChange={(on) => set(option.id, on)} />
                </div>
                {enabled && moduleOptions[option.id]?.length > 0 && (
                  <div className="mt-2 grid gap-2">
                    {moduleOptions[option.id].map(renderOption)}
                  </div>
                )}
              </div>
            );
          })}
        </div>
        {section === "HUD" && (
          <details className="mt-3 text-sm">
            <summary className="cursor-pointer font-medium">{t("HUD Style")}</summary>
            <div className="mt-2 grid gap-2">{hudStyle.map(renderOption)}</div>
          </details>
        )}
      </Card>
    </div>
  );
}

export function ClientTutorial() {
  return (
    <Card className="p-4">
      <h3 className="mb-3 text-sm font-semibold">{t("How to use Novex Client")}</h3>
      <ol className="grid gap-3 sm:grid-cols-2">
        <li className="flex gap-2">
          <Download size={17} className="mt-0.5 shrink-0 text-accent" aria-hidden />
          <div>
            <p className="text-sm font-medium">{t("Install and launch")}</p>
            <p className="text-xs text-muted">{t("Use Installations to add Novex Client to your instance, then launch Minecraft.")}</p>
          </div>
        </li>
        <li className="flex gap-2">
          <Keyboard size={17} className="mt-0.5 shrink-0 text-accent" aria-hidden />
          <div>
            <p className="text-sm font-medium">{t("Open the HUD editor")}</p>
            <p className="text-xs text-muted">{tNode("Press {key} in Minecraft. You can also use the Novex Client button on the title screen.", { key: <kbd>{t("Right Shift")}</kbd> })}</p>
          </div>
        </li>
        <li className="flex gap-2">
          <Scan size={17} className="mt-0.5 shrink-0 text-accent" aria-hidden />
          <div>
            <p className="text-sm font-medium">{t("Arrange your widgets")}</p>
            <p className="text-xs text-muted">{t("Drag a widget to move it. Drag a corner or scroll over it to resize it.")}</p>
          </div>
        </li>
        <li className="flex gap-2">
          <Activity size={17} className="mt-0.5 shrink-0 text-accent" aria-hidden />
          <div>
            <p className="text-sm font-medium">{t("Configure modules")}</p>
            <p className="text-xs text-muted">{t("Open Settings in the HUD editor to adjust modules. Press Esc to return to the game.")}</p>
          </div>
        </li>
      </ol>
    </Card>
  );
}
