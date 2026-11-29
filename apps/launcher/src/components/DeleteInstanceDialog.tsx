import { t } from "../i18n";
import { useEffect, useState } from "react";
import { Trash2 } from "lucide-react";
import { api, describe, errorText } from "../lib/api";
import { statusOf, useLauncher } from "../launcher";
import { Dialog } from "./Dialog";
import { InstanceIcon } from "./InstanceCard";
import { Button } from "./ui";

/** Asks before deleting an instance: its folder, worlds, mods and settings all go with it. */
export function DeleteInstanceDialog() {
  const { deleteFor, openDelete, instances, status, refresh, contentFor, openContent } = useLauncher();
  const inst = instances.find((i) => i.id === deleteFor) ?? null;
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setError(null);
    setBusy(false);
  }, [deleteFor]);

  const running = inst ? statusOf(status, inst.id).state !== "idle" : false;
  const close = () => openDelete(null);

  const remove = async () => {
    if (!inst) return;
    setBusy(true);
    setError(null);
    try {
      await api.deleteInstance(inst.id);
      // Leave its page if it was open.
      if (contentFor === inst.id) openContent(null);
      await refresh();
      close();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog
      open={!!inst}
      onClose={close}
      title={t("Delete instance")}
      footer={
        <>
          <Button variant="ghost" onClick={close}>
            {t("Cancel")}
          </Button>
          <button
            onClick={remove}
            disabled={busy || running}
            className="inline-flex h-9 items-center gap-2 rounded-full bg-danger px-4 text-[13px] font-medium text-white transition hover:opacity-90 disabled:opacity-50"
          >
            <Trash2 size={15} />
            {busy ? t("Deleting…") : t("Delete")}
          </button>
        </>
      }
    >
      {inst && (
        <div className="space-y-4">
          <div className="flex items-center gap-3">
            <InstanceIcon inst={inst} size={44} />
            <div className="min-w-0">
              <p className="truncate font-semibold">{inst.name}</p>
              <p className="truncate text-[12px] text-muted">{describe(inst)}</p>
            </div>
          </div>
          <p className="text-[13px] text-muted">
            {running
              ? t("Stop the game before deleting this instance.")
              : t("Its worlds, mods, resource packs and settings are deleted too. This can't be undone.")}
          </p>
          {error && <p className="text-[13px] text-danger">{error}</p>}
        </div>
      )}
    </Dialog>
  );
}
