import { useEffect, useState } from "react";
import { getCurrentWebview } from "@tauri-apps/api/webview";
import { Download, FilePlus2 } from "lucide-react";
import { t } from "../i18n";
import { api, describe, errorText, inTauri, type ContentKind } from "../lib/api";
import { useApp } from "../store";
import { selectedInstance, statusOf, useLauncher } from "../launcher";
import { Dialog, Field, inputClass } from "./Dialog";
import { Button } from "./ui";

type ImportFile = {
  path: string;
  kind?: ContentKind;
  error?: string;
  imported?: boolean;
};

const kinds: Record<ContentKind, string> = {
  mod: "Mod",
  modpack: "Modpack",
  resourcepack: "Resource pack",
  shader: "Shader pack",
};

export function FileImport() {
  const { importFiles, reviewImportFiles, instances, contentFor, newInstanceOpen, openNewInstance } = useLauncher();
  const selected = useLauncher(selectedInstance);
  const screen = useApp((s) => s.screen);
  const status = useLauncher((s) => s.status);
  const [dragging, setDragging] = useState(false);
  const [files, setFiles] = useState<ImportFile[] | null>(null);
  const [targetId, setTargetId] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!inTauri) return;
    let disposed = false;
    let unlisten: (() => void) | undefined;
    getCurrentWebview().onDragDropEvent(({ payload }) => {
      if (disposed) return;
      const reviewing = useLauncher.getState().importFiles.length > 0;
      if (payload.type === "enter") setDragging(!reviewing);
      if (payload.type === "leave" || payload.type === "drop") setDragging(false);
      if (payload.type === "drop" && !reviewing && payload.paths.length) {
        reviewImportFiles(payload.paths);
      }
    }).then((cleanup) => {
      if (disposed) cleanup();
      else unlisten = cleanup;
    }).catch((error) => console.warn("File drop unavailable:", error));
    return () => {
      disposed = true;
      unlisten?.();
    };
  }, [reviewImportFiles]);

  useEffect(() => {
    if (!importFiles.length) return;
    let active = true;
    setFiles(null);
    setTargetId("");
    void Promise.all(importFiles.map(async (path): Promise<ImportFile> => {
      try {
        return { path, kind: await api.inspectContentFile(path) };
      } catch (e) {
        return { path, error: errorText(e) };
      }
    })).then((results) => { if (active) setFiles(results); });
    return () => { active = false; };
  }, [importFiles]);

  const pending = (files ?? []).filter((file) => file.kind && !file.imported);
  const standalone = pending.some((file) => file.kind !== "modpack");
  const includesMods = pending.some((file) => file.kind === "mod");
  const targets = instances.filter((inst) => !includesMods || inst.loader !== "vanilla");
  const defaultTarget = (screen === "instances" ? contentFor : null) ?? selected?.id;
  const target = targets.find((inst) => inst.id === targetId)
    ?? targets.find((inst) => inst.id === defaultTarget)
    ?? targets[0];
  const targetRunning = target && statusOf(status, target.id).state !== "idle";
  const canImport = pending.length > 0 && (!standalone || (!!target && !targetRunning));

  const close = () => {
    if (!busy) reviewImportFiles([]);
  };

  const run = async () => {
    if (!canImport || busy || !files) return;
    setBusy(true);
    const launcher = useLauncher.getState();
    const next = [...files];
    let count = 0;
    let localCount = 0;
    try {
      for (const file of pending) {
        const index = next.indexOf(file);
        try {
          if (file.kind === "modpack") {
            if (!await launcher.importModpackFile(file.path)) {
              throw new Error(useLauncher.getState().error ?? t("Wait for the current modpack to finish installing."));
            }
          } else if (target) {
            await api.importContentFile(target.id, file.path);
            localCount++;
          }
          next[index] = { ...file, imported: true, error: undefined };
          count++;
        } catch (e) {
          next[index] = { ...file, error: errorText(e) };
        }
      }
      if (localCount) launcher.localContentChanged();
      setFiles(next);
      if (next.every((file) => file.imported)) reviewImportFiles([]);
      if (count && localCount) launcher.setNotice(t("Imported {count} files.", { count }));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      {dragging && (
        <div className="pointer-events-none fixed inset-0 z-[60] grid place-items-center bg-black/45 p-6">
          <div className="glass grid justify-items-center gap-3 rounded-2xl border border-accent bg-surface p-8 text-center shadow-xl">
            <Download size={28} className="text-accent" aria-hidden />
            <p className="text-lg font-semibold">{t("Drop Minecraft files here")}</p>
            <p className="text-sm text-muted">{t("Mods, resource packs, shaders and modpacks")}</p>
          </div>
        </div>
      )}
      <Dialog
        open={!!importFiles.length && !newInstanceOpen}
        onClose={close}
        title={t("Import Minecraft files")}
        footer={
          <>
            <Button variant="ghost" onClick={close} disabled={busy}>{t("Close")}</Button>
            <Button variant="primary" onClick={() => void run()} disabled={!canImport || busy}>
              {t(busy ? "Importing…" : "Import files")}
            </Button>
          </>
        }
      >
        {!files && <p role="status" className="text-sm text-muted">{t("Checking files…")}</p>}
        {files && (
          <ul className="divide-y divide-fg/10">
            {files.map((file) => (
              <li key={file.path} className="py-2 text-sm">
                <p className="break-all font-medium">{file.path.split(/[\\/]/).pop() ?? file.path}</p>
                {file.kind && <p className="text-xs text-muted">{t(file.imported ? "Imported" : kinds[file.kind])}</p>}
                {file.error && <p role="alert" className="text-xs text-danger">{file.error}</p>}
              </li>
            ))}
          </ul>
        )}
        {pending.some((file) => file.kind === "modpack") && (
          <p className="mt-3 text-xs text-muted">{t("Each modpack imports as a new instance.")}</p>
        )}
        {standalone && (
          <div className="mt-4">
            {target ? (
              <Field label={t("Import into")}>
                <select className={inputClass} value={target.id} disabled={busy} onChange={(e) => setTargetId(e.target.value)}>
                  {targets.map((inst) => (
                    <option key={inst.id} value={inst.id}>{inst.name} · {describe(inst)}</option>
                  ))}
                </select>
              </Field>
            ) : (
              <Button icon={FilePlus2} onClick={() => openNewInstance(true)}>{t("Create an instance")}</Button>
            )}
            {!target && includesMods && <p className="mt-2 text-xs text-muted">{t("Mods need an instance with a mod loader.")}</p>}
            {targetRunning && <p className="mt-2 text-xs text-muted">{t("Stop this instance before importing files.")}</p>}
          </div>
        )}
      </Dialog>
    </>
  );
}
