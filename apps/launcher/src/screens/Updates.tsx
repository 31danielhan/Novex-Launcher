import { ArrowRight, RefreshCw } from "lucide-react";
import { Card, Button } from "../components/ui";
import { useApp } from "../store";
import { t } from "../i18n";
import { UpdateControls, useSettings } from "./Settings";
import { useLauncher } from "../launcher";

export function WhatsNew({ compact = false }: { compact?: boolean }) {
  const setScreen = useApp((state) => state.setScreen);
  if (compact) {
    return (
      <section className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 border-b border-line/10 pb-2">
        <div className="flex flex-wrap items-baseline gap-x-3">
          <h2 className="text-sm font-semibold">{t("What's new")}</h2>
          <p className="text-xs text-muted">{t("Client themes, HUD updates, and menu sounds.")}</p>
        </div>
        <Button variant="ghost" icon={ArrowRight} onClick={() => setScreen("updates")}>{t("View updates")}</Button>
      </section>
    );
  }
  return (
    <Card className="p-4">
      <h2 className="text-sm font-semibold">{t("What's new")}</h2>
      <ul className="mt-2 list-disc space-y-1 pl-4 text-[13px] text-muted">
        <li>{t("HUD widgets animate in, and potion effects have distinct icons.")}</li>
        <li>{t("Pick a client theme to change the menu and title-screen background.")}</li>
        <li>{t("Choose Thocky, Creamy, or Clacky sounds for hovering and scrolling.")}</li>
        <li>{t("Target Health has been removed from the HUD.")}</li>
      </ul>
    </Card>
  );
}

export function UpdatesScreen() {
  const settings = useSettings();
  const { instances, instanceUpdates, checkingContentUpdates, checkContentUpdates, openContent } = useLauncher();
  const setScreen = useApp((state) => state.setScreen);
  return (
    <div className="mx-auto flex max-w-3xl flex-col gap-4">
      <section className="space-y-2" aria-labelledby="launcher-updates">
        <h2 id="launcher-updates" className="text-sm font-semibold">{t("Launcher updates")}</h2>
        <UpdateControls {...settings} />
      </section>
      <Card className="p-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold">{t("Game add-on updates")}</h2>
            <p className="mt-1 text-[13px] text-muted">
              {t("Review available updates for Novex Client, mods, and packs in each Minecraft setup.")}
            </p>
          </div>
          <Button icon={RefreshCw} onClick={checkContentUpdates} disabled={!instances.length || checkingContentUpdates}>
            {t(checkingContentUpdates ? "Checking…" : "Check add-ons")}
          </Button>
        </div>
        {!instances.length && <p className="mt-3 text-sm text-muted">{t("Set up Minecraft to see its add-on updates here.")}</p>}
        {instances.length > 0 && (
          <ul className="mt-3 divide-y divide-line/10 border-t border-line/10">
            {instances.map((inst) => {
              const result = instanceUpdates[inst.id];
              const summary = result ? [
                result.content === null
                  ? t("Mods and packs could not be checked")
                  : t("Updates for mods and packs: {count}", { count: result.content }),
                result.client === null
                  ? t("Novex Client could not be checked")
                  : t(result.client ? "Novex Client update available" : "Novex Client has no update"),
              ].join(" · ") : t(checkingContentUpdates ? "Checking…" : "Updates haven't been checked yet.");
              return (
                <li key={inst.id} className="flex flex-wrap items-center justify-between gap-2 py-3">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium" title={inst.name}>{inst.name}</p>
                    <p className="text-xs text-muted">{summary}</p>
                  </div>
                  <Button
                    variant="ghost"
                    icon={ArrowRight}
                    onClick={() => {
                      openContent(inst.id);
                      setScreen("instances");
                    }}
                  >
                    {t("Manage")}
                  </Button>
                </li>
              );
            })}
          </ul>
        )}
      </Card>
      <WhatsNew />
    </div>
  );
}
