import { useEffect, useRef, useState } from "react";
import { ArrowUpCircle, Blocks, BookOpen, Boxes, Compass, Ellipsis, Gamepad2, House, Settings, Shirt, Swords, type LucideIcon } from "lucide-react";
import { t } from "../i18n";
import { statusOf, useLauncher } from "../launcher";
import { useApp, type Screen } from "../store";
import { LiquidTabs } from "./LiquidTabs";

const tabs: { id: Screen; label: string; icon: LucideIcon }[] = [
  { id: "home", label: "Home", icon: House },
  { id: "instances", label: "Your games", icon: Boxes },
  { id: "browse", label: "Browse", icon: Compass },
];

const morePages: typeof tabs = [
  { id: "guide", label: "Beginner's guide", icon: BookOpen },
  { id: "skins", label: "Skins", icon: Shirt },
  { id: "client", label: "Novex Client", icon: Swords },
  { id: "bedrock", label: "Bedrock", icon: Blocks },
  { id: "game", label: "Game settings", icon: Gamepad2 },
  { id: "updates", label: "Updates", icon: ArrowUpCircle },
  { id: "settings", label: "Settings", icon: Settings },
];

const tabStyle = "launcher-tab flex h-9 shrink-0 items-center gap-1.5 whitespace-nowrap rounded-full px-3 text-sm font-medium";

export function LauncherNavigation() {
  const { screen, setScreen } = useApp();
  const openContent = useLauncher((state) => state.openContent);
  const contentFor = useLauncher((state) => state.contentFor);
  const instances = useLauncher((state) => state.instances);
  const status = useLauncher((state) => state.status);
  const [expanded, setExpanded] = useState(false);
  const [animateMenu, setAnimateMenu] = useState(false);
  const menu = useRef<HTMLDivElement>(null);
  const toggle = useRef<HTMLButtonElement>(null);
  const active = instances.filter((inst) => statusOf(status, inst.id).state !== "idle");
  const moreSelected = morePages.some(({ id }) => id === screen);

  useEffect(() => {
    if (!expanded) return;
    const dismiss = (event: PointerEvent) => {
      if (!menu.current?.contains(event.target as Node)) setExpanded(false);
    };
    const escape = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      setAnimateMenu(false);
      setExpanded(false);
      toggle.current?.focus();
    };
    window.addEventListener("pointerdown", dismiss);
    window.addEventListener("keydown", escape);
    return () => {
      window.removeEventListener("pointerdown", dismiss);
      window.removeEventListener("keydown", escape);
    };
  }, [expanded]);

  const navigate = (id: Screen, instanceId: string | null = null) => {
    if (id === "instances") openContent(instanceId);
    setScreen(id);
    if (expanded) toggle.current?.focus();
    setExpanded(false);
  };

  return (
    <nav aria-label={t("Launcher navigation")} className="flex min-w-0 items-center gap-1">
      <div className="launcher-tabs min-w-0 overflow-x-auto">
        <LiquidTabs value={screen} className="launcher-liquid-tabs flex w-max items-center gap-1 px-1 py-1">
          {tabs.map(({ id, label, icon: Icon }) => {
            const selected = screen === id;
            const name = t(label);
            return (
              <button
                key={id}
                type="button"
                onClick={() => navigate(id)}
                aria-label={name}
                aria-current={selected ? "page" : undefined}
                title={name}
                data-selected={selected}
                className={tabStyle}
              >
                <Icon size={16} className="shrink-0" aria-hidden />
                <span className={selected ? undefined : "hidden min-[880px]:inline"}>{name}</span>
              </button>
            );
          })}
        </LiquidTabs>
      </div>
      <div ref={menu} data-pointer-motion={animateMenu} className="launcher-more relative shrink-0">
        <button
          ref={toggle}
          type="button"
          aria-label={t("More")}
          aria-expanded={expanded}
          aria-controls="launcher-more-pages"
          onClick={(event) => {
            setAnimateMenu(event.detail > 0);
            setExpanded(!expanded);
          }}
          data-selected={expanded || moreSelected}
          className={tabStyle}
        >
          <Ellipsis size={16} className="shrink-0" aria-hidden />
          <span className="hidden sm:inline">{t("More")}</span>
        </button>
        <div id="launcher-more-pages" aria-hidden={!expanded} className="launcher-more-panel glass-overlay hairline absolute left-0 top-full z-40 mt-2 max-h-[70vh] w-max min-w-40 max-w-64 overflow-y-auto rounded-xl border bg-surface p-1 shadow-xl">
          {morePages.map(({ id, label, icon: Icon }) => (
            <button
              key={id}
              type="button"
              tabIndex={expanded ? undefined : -1}
              aria-current={screen === id ? "page" : undefined}
              onClick={() => navigate(id)}
              className={`flex w-full items-center gap-2 rounded-lg px-3 py-2 text-left text-sm hover:bg-fg/5 ${screen === id ? "bg-accent/10" : ""}`}
            >
              <Icon size={16} className="shrink-0 text-muted" aria-hidden />
              {t(label)}
            </button>
          ))}
          {active.length > 0 && <p className="mt-1 border-t border-line/10 px-3 pb-1 pt-2 text-xs font-medium text-muted">{t("Active sessions")}</p>}
          {active.map((inst) => (
            <button
              key={inst.id}
              type="button"
              title={inst.name}
              tabIndex={expanded ? undefined : -1}
              aria-current={screen === "instances" && contentFor === inst.id ? "page" : undefined}
              onClick={() => navigate("instances", inst.id)}
              className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-left text-sm hover:bg-fg/5"
            >
              <span aria-hidden className={`size-2 shrink-0 rounded-full ${statusOf(status, inst.id).state === "running" ? "bg-success" : "bg-accent"}`} />
              <span className="truncate">{inst.name}</span>
            </button>
          ))}
        </div>
      </div>
    </nav>
  );
}
