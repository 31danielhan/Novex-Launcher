import { Boxes, Gamepad2, Swords } from "lucide-react";
import { Button, Card } from "../components/ui";
import { t } from "../i18n";
import { useLauncher } from "../launcher";
import { useApp } from "../store";

export function GuideScreen() {
  const openNewInstance = useLauncher((state) => state.openNewInstance);
  const setScreen = useApp((state) => state.setScreen);
  const chapters = [
    {
      icon: Gamepad2,
      title: "Start your first world",
      steps: [
        "On Home, select Play. Novex downloads the files it needs on the first launch.",
        "When Minecraft opens, choose Singleplayer, then Create New World. Pick Creative to build freely, or Survival to gather resources and stay alive.",
        "Use W, A, S and D to move, the mouse to look around, Space to jump, and E to open your inventory. Use Esc to pause.",
      ],
      action: "Go to Home",
      run: () => setScreen("home"),
    },
    {
      icon: Boxes,
      title: "Try mods in a separate game",
      steps: [
        "A mod changes the game. A mod loader, such as Fabric, Forge or NeoForge, lets Minecraft run mods.",
        "Choose New game and select the Minecraft version and loader listed on your mod's page. The new game keeps its own worlds and settings.",
        "Open Browse to find a mod or modpack. Install it into the matching game, then launch that game from Your games.",
      ],
      action: "New game",
      run: () => openNewInstance(true),
    },
    {
      icon: Swords,
      title: "Set up Novex Client",
      steps: [
        "Novex Client is an optional add-on with on-screen widgets and game settings. In More, open Novex Client and use Installations to install it on a supported modded game.",
        "Launch that game and enter a world. Press Right Shift to open the HUD editor. Choose Settings, then Setup.",
        "Choose Edit HUD to move widgets, or open an effect to change its settings. Press Esc to return to the game.",
      ],
      action: "Open Novex Client",
      run: () => setScreen("client"),
    },
  ];

  return (
    <div className="mx-auto max-w-3xl space-y-4">
      {chapters.map(({ icon: Icon, title, steps, action, run }) => (
        <Card key={title} className="p-5 sm:p-6">
          <div className="flex items-center gap-2.5">
            <Icon size={18} className="text-accent" aria-hidden />
            <h2 className="text-lg font-semibold">{t(title)}</h2>
          </div>
          <ol className="my-4 list-decimal space-y-2 pl-5 text-sm leading-relaxed text-muted">
            {steps.map((step) => <li key={step}>{t(step)}</li>)}
          </ol>
          <Button onClick={run}>{t(action)}</Button>
        </Card>
      ))}
    </div>
  );
}
