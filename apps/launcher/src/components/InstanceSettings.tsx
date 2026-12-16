import { t } from "../i18n";
import { useEffect, useState } from "react";
import { Copy, Trash2 } from "lucide-react";
import { api, errorText, inTauri, loaderLabels, type GraphicsBackend, type Instance, type InstancePatch } from "../lib/api";
import { statusOf, useLauncher } from "../launcher";
import { Field, inputClass } from "./Dialog";
import { LoaderVersionSelect } from "./LoaderVersionSelect";
import { Button, Card, Toggle } from "./ui";

const EMPTY: InstancePatch = {
  name: "",
  loaderVersion: null,
  memoryMb: null,
  javaPath: null,
  jvmArgs: null,
};

/** Name, loader, memory and Java for one instance, plus duplicating or deleting it. */
export function InstanceSettings({ inst }: { inst: Instance }) {
  const { refresh, setNotice, status } = useLauncher();
  const running = statusOf(status, inst.id).state !== "idle";
  const graphics = /^(\d+)\.(\d+)(?:\.\d+)?$/.exec(inst.version);
  const supportsGraphics = graphics !== null &&
    (Number(graphics[1]) > 26 || (Number(graphics[1]) === 26 && Number(graphics[2]) >= 2));
  const [patch, setPatch] = useState<InstancePatch>(EMPTY);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  // Older instances never chose: their performance mods come with Novex Client, and always on Ornithe.
  const [clientOn, setClientOn] = useState(false);
  useEffect(() => {
    if (inst.performanceMods == null && inTauri) api.clientStatus(inst.id).then((s) => setClientOn(s.enabled)).catch(() => {});
  }, [inst.id, inst.performanceMods]);
  const performanceMods = patch.performanceMods ?? inst.performanceMods ?? (inst.loader === "ornithe" || clientOn);

  useEffect(() => {
    setError(null);
    setPatch({
      name: inst.name,
      loaderVersion: inst.loaderVersion ?? null,
      memoryMb: inst.memoryMb ?? null,
      javaPath: inst.javaPath ?? null,
      jvmArgs: inst.jvmArgs ?? null,
    });
    // Reset only when a different instance opens, not on every list refresh.
  }, [inst.id]);

  const run = async (fn: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    try {
      await fn();
      await refresh();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const set = (p: Partial<InstancePatch>) => setPatch((s) => ({ ...s, ...p }));
  const memory = patch.memoryMb ?? 4096;

  return (
    <Card className="p-5">
      <div className="space-y-4">
        <Field label={t("Name")}>
          <input value={patch.name} onChange={(e) => set({ name: e.target.value })} className={inputClass} />
        </Field>

        {inst.loader !== "vanilla" && (
          <Field label={t("{loader} version (Minecraft {version})", { loader: loaderLabels[inst.loader], version: inst.version })}>
            <LoaderVersionSelect
              kind={inst.loader}
              game={inst.version}
              value={patch.loaderVersion}
              onChange={(v) => set({ loaderVersion: v })}
            />
          </Field>
        )}

        <div>
          <div className="mb-1.5 flex items-center justify-between">
            <span className="text-[12px] font-medium text-muted">{t("Custom memory")}</span>
            <Toggle
              label={t("Custom memory")}
              checked={patch.memoryMb !== null}
              onChange={(on) => set({ memoryMb: on ? memory : null })}
            />
          </div>
          {patch.memoryMb !== null ? (
            <div className="flex items-center gap-3">
              <input
                type="range"
                min={1024}
                max={16384}
                step={512}
                value={memory}
                onChange={(e) => set({ memoryMb: Number(e.target.value) })}
                className="flex-1 accent-[rgb(var(--accent))]"
                aria-label={t("Memory")}
              />
              <span className="w-14 text-right text-[13px] font-medium">
                {(memory / 1024).toFixed(1).replace(/\.0$/, "")} GB
              </span>
            </div>
          ) : (
            <p className="text-[12px] text-muted">{t("Uses the global setting.")}</p>
          )}
        </div>

        <div className="flex items-center justify-between gap-4">
          <div>
            <p className="text-[12px] font-medium text-muted">{t("Launcher presets")}</p>
            <p className="text-[12px] text-muted">{t("Apply saved Game Settings and Novex Client presets to this instance once.")}</p>
          </div>
          <Button disabled={busy || running} onClick={() => run(async () => {
            await api.applyGamePresets(inst.id);
            setNotice(t("Launcher presets applied."));
          })}>
            {t("Apply presets")}
          </Button>
        </div>

        {inst.loader !== "vanilla" && (
          <div className="flex items-center justify-between gap-4">
            <div>
              <p className="text-[12px] font-medium text-muted">{t("Performance mods")}</p>
              <p className="text-[12px] text-muted">
                {t("OneClient's set, installed on the next launch. Turning this off doesn't remove ones already installed.")}
              </p>
            </div>
            <Toggle
              label={t("Performance mods")}
              checked={performanceMods}
              onChange={(on) => set({ performanceMods: on })}
            />
          </div>
        )}

        {supportsGraphics && (
          <Field label={t("Graphics API")}>
            <select
              aria-label={t("Graphics API")}
              className={inputClass}
              disabled={running || !inst.graphicsBackend}
              value={patch.graphicsBackend ?? inst.graphicsBackend ?? "default"}
              onChange={(e) => set({ graphicsBackend: e.target.value as GraphicsBackend })}
            >
              <option value="default">{t("Default")}</option>
              <option value="opengl">{t("Prefer OpenGL")}</option>
              <option value="vulkan">{t("Prefer Vulkan (Experimental)")}</option>
            </select>
            {!inst.graphicsBackend && (
              <p className="mt-1 text-[12px] text-muted">{t("Launch this instance once to initialize its graphics settings.")}</p>
            )}
          </Field>
        )}

        <Field label={t("Java executable")}>
          <input
            value={patch.javaPath ?? ""}
            onChange={(e) => set({ javaPath: e.target.value || null })}
            placeholder={t("Global setting")}
            className={inputClass}
            spellCheck={false}
          />
        </Field>
        <Field label={t("JVM arguments")}>
          <input
            value={patch.jvmArgs ?? ""}
            onChange={(e) => set({ jvmArgs: e.target.value || null })}
            placeholder={t("Global setting")}
            className={`${inputClass} font-mono`}
            spellCheck={false}
          />
        </Field>

        {error && <p className="text-[13px] text-danger">{error}</p>}

        <div className="flex items-center gap-2 pt-2">
          <Button variant="ghost" icon={Copy} disabled={busy} onClick={() => run(() => api.cloneInstance(inst.id))}>
            {t("Duplicate")}
          </Button>
          <Button variant="ghost" icon={Copy} disabled={busy} onClick={() => useLauncher.getState().openNewInstance(true, inst.id)}>
            {t("Copy setup")}
          </Button>
          <Button
            variant="ghost"
            icon={Trash2}
            disabled={busy}
            onClick={() => useLauncher.getState().openDelete(inst.id)}
          >
            {t("Delete")}
          </Button>
          <div className="flex-1" />
          <Button
            variant="primary"
            disabled={busy}
            onClick={() => run(async () => {
              await api.updateInstance(inst.id, patch);
              set({ graphicsBackend: undefined });
              setNotice("Saved.");
            })}
          >
            {t("Save")}
          </Button>
        </div>
      </div>
    </Card>
  );
}
