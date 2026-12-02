import { ArrowRight } from "lucide-react";
import { Card, Button } from "../components/ui";
import { useApp } from "../store";
import { t } from "../i18n";
import { UpdateControls, useSettings } from "./Settings";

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
  return (
    <div className="mx-auto flex max-w-3xl flex-col gap-4">
      <UpdateControls {...settings} />
      <WhatsNew />
    </div>
  );
}
