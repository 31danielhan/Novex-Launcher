import { t } from "../i18n";
import { useCallback, useEffect, useState } from "react";
import { Boxes, Download, Loader2, Plus, RefreshCw, Square, Swords, Trash2 } from "lucide-react";
import { Badge, Button, Card, EmptyState, PageHeader, Segmented } from "../components/ui";
import { InstanceIcon } from "../components/InstanceCard";
import { selectedInstance, statusOf, useLauncher } from "../launcher";
import { api, describe, errorText, inTauri, type ClientStatus, type Instance, type LoaderKind } from "../lib/api";
import { InstanceClientOptions, OptionTabs } from "./GameSettings";
import { useApp } from "../store";
import { ClientTutorial } from "../components/ClientSetup";

const clientViews = ["Setup", "Client settings", "Installations"] as const;

/** What installing the client adds with it, matching companions() in client.rs. With the
 * performance mods turned off, only what's needed comes along. */
export function companions(loader: LoaderKind, performanceMods: boolean | null = null) {
  if (performanceMods === false) {
    if (loader === "fabric" || loader === "quilt") return t("Fabric API");
    if (loader === "ornithe") return t("Pylon");
    return null;
  }
  if (loader === "fabric" || loader === "quilt") return t("Fabric API, Sodium and other performance mods");
  if (loader === "ornithe") return t("Pylon and other performance mods");
  if (loader === "forge") return t("Embeddium and other performance mods where available");
  return t("Sodium and other performance mods where available");
}

function ClientRow({ inst, onChange }: { inst: Instance; onChange: () => void }) {
  const { setError, kill } = useLauncher();
  const state = useLauncher((s) => statusOf(s.status, inst.id).state);
  const [status, setStatus] = useState<ClientStatus | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    if (inTauri) api.clientStatus(inst.id).then(setStatus).catch((e) => setError(errorText(e)));
  }, [inst.id, setError]);
  useEffect(load, [load]);

  const run = async (fn: () => Promise<ClientStatus>) => {
    setBusy(true);
    try {
      setStatus(await fn());
      onChange();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const installed = !!status?.enabled;
  const stopped = state === "idle";
  const small = "h-8 px-3 text-[12px]";

  return (
    <div className="flex items-center gap-3 rounded-lg px-2 py-2.5 hover:bg-fg/[0.04]">
      <InstanceIcon inst={inst} size={40} />
      <div className="min-w-0 flex-1">
        <p className="truncate text-[13px] font-medium">{inst.name}</p>
        <p className="truncate text-[12px] text-muted" title={status?.unsupported ?? undefined}>
          {status?.unsupported && !installed
            ? status.unsupported
            : installed
              ? describe(inst)
              : (() => {
                  const mods = companions(inst.loader, inst.performanceMods ?? null);
                  return mods ? t("Also installs {mods}.", { mods }) : describe(inst);
                })()}
        </p>
      </div>
      {busy && <Loader2 size={15} className="animate-spin text-muted" />}
      {state === "running" && <Badge tone="success">{t("Running")}</Badge>}
      {status?.outdated ? (
        <Badge tone="success">{t("Update available")}</Badge>
      ) : (
        installed && <Badge>{t("Installed")}</Badge>
      )}
      {state === "running" && (
        <Button icon={Square} className={small} onClick={() => kill(inst.id)}>
          {t("Close")}
        </Button>
      )}
      {status?.outdated && (
        <Button
          variant="primary"
          icon={RefreshCw}
          className={small}
          disabled={busy || !stopped}
          onClick={() => run(() => api.clientUpdate(inst.id))}
        >
          {t("Update")}
        </Button>
      )}
      {installed ? (
        <Button
          icon={Trash2}
          className={small}
          disabled={busy || !stopped}
          onClick={() => run(() => api.clientSetEnabled(inst.id, false))}
        >
          {t("Uninstall")}
        </Button>
      ) : (
        !status?.unsupported && (
          <Button
            variant="primary"
            icon={Download}
            className={small}
            disabled={!status || busy || !stopped}
            onClick={() => run(() => api.clientSetEnabled(inst.id, true))}
          >
            {t("Install")}
          </Button>
        )
      )}
    </div>
  );
}

export function ClientScreen() {
  const { instances, openNewInstance } = useLauncher();
  const selected = useLauncher(selectedInstance);
  const [scope, setScope] = useState<string | null>(null);
  const [view, setView] = useState<(typeof clientViews)[number]>("Setup");
  const pending = useApp((state) => state.pendingSearch);
  const [revision, setRevision] = useState(0);
  const instance = instances.find((entry) => entry.id === scope) ?? selected;

  useEffect(() => {
    if (pending?.target === "client") setView("Client settings");
  }, [pending]);

  if (!instances.length) {
    return (
      <div className="flex flex-col gap-4">
        <EmptyState
          icon={Swords}
          title={t("No instances yet")}
          body={t("Novex Client runs on Fabric, Quilt, Ornithe, NeoForge and Forge instances, from 1.8.9 to 26.3.")}
          action={
            <Button variant="primary" icon={Plus} onClick={() => openNewInstance(true)}>
              {t("New instance")}
            </Button>
          }
        />
        <ClientTutorial />
      </div>
    );
  }

  return (
    <>
      <PageHeader subtitle={t("Configure the in-game HUD and modules for each Minecraft instance.")} />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <Segmented value={view} options={clientViews.map((value) => ({ value, label: t(value) }))} onChange={setView} />
        {view !== "Installations" && (
          <select
            aria-label={t("Client settings source")}
            value={view === "Client settings" && scope === "" ? "" : instance?.id ?? ""}
            onChange={(event) => setScope(event.target.value)}
            className="hairline max-w-64 rounded-lg border bg-surface px-3 py-2 text-sm text-fg"
          >
            {instances.map((entry) => <option key={entry.id} value={entry.id}>{entry.name}</option>)}
            {view === "Client settings" && <option value="">{t("Launcher presets")}</option>}
          </select>
        )}
      </div>

      {view === "Installations" ? (
        <Card className="p-5">
          <div className="mb-2 flex items-center gap-2">
            <Boxes size={16} className="text-muted" />
            <h2 className="display text-lg font-semibold">{t("Instances")}</h2>
          </div>
          <div className="-mx-2 flex flex-col">
            {instances.map((entry) => (
              <ClientRow key={entry.id} inst={entry} onChange={() => setRevision((value) => value + 1)} />
            ))}
          </div>
        </Card>
      ) : view === "Client settings" && scope === "" ? <OptionTabs kind="client" /> : instance && (
        <InstanceClientOptions
          key={instance.id}
          instance={instance}
          revision={revision}
          setup={view === "Setup"}
          onManageInstallations={() => setView("Installations")}
        />
      )}
    </>
  );
}
