import { t } from "../i18n";
import { FolderInput, Plus } from "lucide-react";
import { useLauncher } from "../launcher";
import { Button, PageHeader } from "../components/ui";
import { InstanceCard } from "../components/InstanceCard";
import { InstancePage } from "../components/InstancePage";
import { FirstGame } from "./Home";

export function InstancesScreen() {
  const { instances, openNewInstance, pickImportFiles, pack, contentFor } = useLauncher();
  const open = instances.find((i) => i.id === contentFor);
  if (open) return <InstancePage key={open.id} inst={open} />;
  if (!instances.length) return <FirstGame />;

  const create = (
    <Button variant="primary" icon={Plus} onClick={() => openNewInstance(true)}>
      {t("New instance")}
    </Button>
  );

  return (
    <>
      <PageHeader
        subtitle={t("Each instance has its own version, worlds, mods and settings.")}
        actions={
          <>
            <Button
              variant="ghost"
              icon={FolderInput}
              onClick={pickImportFiles}
              disabled={!!pack}
              title={t("Import Minecraft files")}
            >
              {t("Import")}
            </Button>
            {create}
          </>
        }
      />
      <div className="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-3">
        {instances.map((i) => (
          <InstanceCard key={i.id} inst={i} />
        ))}
      </div>
    </>
  );
}
