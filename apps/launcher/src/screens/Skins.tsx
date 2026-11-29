import { t } from "../i18n";
import { useCallback, useEffect, useState } from "react";
import { open, save } from "@tauri-apps/plugin-dialog";
import {
  Check,
  Download,
  FilePlus2,
  Footprints,
  Loader2,
  Paintbrush,
  Search,
  Shirt,
  Trash2,
  Upload,
  UserRound,
} from "lucide-react";
import { Badge, Button, Card, Segmented, cx } from "../components/ui";
import { SkinPreview } from "../components/SkinPreview";
import { SkinEditor } from "../components/SkinEditor";
import { inputClass } from "../components/Dialog";
import { useLauncher } from "../launcher";
import { api, errorText, inTauri, type LibrarySkin, type SkinData } from "../lib/api";
import { blankSkin, frontView } from "../lib/skin";

type Tab = "mine" | "find" | "edit";

/** The skin on screen, and where it came from. */
interface Selected extends SkinData {
  label: string;
  /** The library entry it was opened from, if any. */
  id?: string;
}

function Thumb({ png, slim }: { png: string; slim: boolean }) {
  const [src, setSrc] = useState<string | null>(null);
  useEffect(() => {
    let alive = true;
    frontView(png, slim)
      .then((s) => alive && setSrc(s))
      .catch(() => {});
    return () => {
      alive = false;
    };
  }, [png, slim]);
  return src ? (
    <img src={src} alt="" className="h-24 w-12 [image-rendering:pixelated]" />
  ) : (
    <span className="h-24 w-12" />
  );
}

export function SkinsScreen() {
  const { accounts, activeAccount, openAccounts } = useLauncher();
  const account = accounts.find((a) => a.uuid === activeAccount) ?? null;
  const [tab, setTab] = useState<Tab>("mine");
  const [selected, setSelected] = useState<Selected | null>(null);
  const [current, setCurrent] = useState<SkinData | null>(null);
  const [library, setLibrary] = useState<LibrarySkin[]>([]);
  const [query, setQuery] = useState("");
  const [found, setFound] = useState<(SkinData & { name: string }) | null>(null);
  const [searching, setSearching] = useState(false);
  const [walking, setWalking] = useState(false);
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadLibrary = useCallback(() => {
    if (inTauri) api.skinLibrary().then(setLibrary).catch(() => {});
  }, []);

  useEffect(() => {
    loadLibrary();
    if (!inTauri) return;
    api
      .skinCurrent()
      .then((s) => {
        setCurrent(s);
        if (s) setSelected((prev) => prev ?? { ...s, label: t("Current skin") });
      })
      .catch(() => {});
  }, [loadLibrary, activeAccount]);

  const run = async (fn: () => Promise<void>) => {
    setError(null);
    setNote(null);
    try {
      await fn();
    } catch (e) {
      setError(errorText(e));
    }
  };

  const uploadFile = () =>
    run(async () => {
      const path = await open({ multiple: false, filters: [{ name: t("Skin"), extensions: ["png"] }] });
      if (typeof path !== "string") return;
      const png = await api.skinReadFile(path);
      const name = path.split(/[\\/]/).pop()?.replace(/\.png$/i, "") ?? t("Skin");
      setSelected({ png, slim: selected?.slim ?? false, label: name });
      setNote(t("Opened {name}. Save it to your skins or use it now.", { name }));
    });

  const search = () =>
    run(async () => {
      const name = query.trim();
      if (!name) return;
      setSearching(true);
      setFound(null);
      try {
        const s = await api.skinLookup(name);
        if (!s) {
          setError(t("{name} has no skin, or there's no player with that name.", { name }));
          return;
        }
        setFound({ ...s, name });
        setSelected({ ...s, label: name });
      } finally {
        setSearching(false);
      }
    });

  const saveToLibrary = () =>
    run(async () => {
      if (!selected) return;
      const entry = await api.skinLibraryAdd(selected.label, selected.png, selected.slim);
      setSelected({ ...selected, id: entry.id });
      loadLibrary();
      setNote(t("Saved to your skins."));
    });

  const apply = () =>
    run(async () => {
      if (!selected) return;
      setBusy(true);
      try {
        setNote(t(await api.skinApply(selected.png, selected.slim)));
        setCurrent({ png: selected.png, slim: selected.slim });
      } finally {
        setBusy(false);
      }
    });

  const exportFile = () =>
    run(async () => {
      if (!selected) return;
      const path = await save({ defaultPath: `${selected.label}.png`, filters: [{ name: t("Skin"), extensions: ["png"] }] });
      if (!path) return;
      await api.skinWriteFile(path, selected.png);
      setNote(t("Saved the skin file."));
    });

  const remove = (id: string) =>
    run(async () => {
      await api.skinLibraryRemove(id);
      if (selected?.id === id) setSelected(current ? { ...current, label: t("Current skin") } : null);
      loadLibrary();
    });

  const isCurrent = !!selected && !!current && selected.png === current.png && selected.slim === current.slim;

  return (
    <div className="grid gap-4 lg:grid-cols-[minmax(280px,380px)_1fr]">
      {/* The 3D preview and what to do with the skin. */}
      <Card className="flex flex-col gap-4 p-5 lg:sticky lg:top-0 lg:self-start">
        <div className="flex items-center justify-between gap-2">
          <div className="min-w-0">
            <p className="truncate font-semibold">{selected?.label ?? t("No skin")}</p>
            <p className="text-[12px] text-muted">
              {account
                ? t("For {name} ({kind})", {
                    name: account.name,
                    kind: account.kind === "microsoft" ? "Microsoft" : t("Offline"),
                  })
                : t("No account yet")}
            </p>
          </div>
          {isCurrent && <Badge tone="success">{t("Wearing")}</Badge>}
        </div>
        <div className="relative h-[380px] overflow-hidden rounded-xl bg-gradient-to-b from-fg/[0.06] to-fg/[0.02]">
          {selected ? (
            <SkinPreview png={selected.png} slim={selected.slim} walking={walking} className="h-full w-full" />
          ) : (
            <div className="grid h-full place-items-center text-[13px] text-muted">
              <span className="flex flex-col items-center gap-2">
                <Shirt size={24} />
                {inTauri ? t("Pick a skin to see it here.") : t("Available in the desktop app.")}
              </span>
            </div>
          )}
          <button
            type="button"
            onClick={() => setWalking((w) => !w)}
            aria-pressed={walking}
            title={walking ? t("Stand still") : t("Walk")}
            className="absolute right-3 top-3 grid h-8 w-8 place-items-center rounded-full bg-black/30 text-white backdrop-blur transition hover:bg-black/45"
          >
            <Footprints size={15} />
          </button>
        </div>
        {selected && (
          <>
            <Segmented
              value={selected.slim ? "slim" : "classic"}
              onChange={(v) => setSelected({ ...selected, slim: v === "slim" })}
              options={[
                { value: "classic", label: t("Classic arms") },
                { value: "slim", label: t("Slim arms") },
              ]}
            />
            <div className="grid grid-cols-2 gap-2">
              <Button
                variant="primary"
                icon={busy ? Loader2 : Check}
                className="col-span-2"
                disabled={!account || busy || isCurrent}
                onClick={apply}
              >
                {isCurrent ? t("Wearing this skin") : busy ? t("Changing skin…") : t("Use this skin")}
              </Button>
              <Button icon={FilePlus2} onClick={saveToLibrary} disabled={!!selected.id}>
                {selected.id ? t("Saved") : t("Save to my skins")}
              </Button>
              <Button icon={Download} onClick={exportFile}>
                {t("Export")}
              </Button>
            </div>
          </>
        )}
        {!account && (
          <Button icon={UserRound} onClick={() => openAccounts(true)}>
            {t("Add an account")}
          </Button>
        )}
        {note && <p className="text-[12px] text-muted">{note}</p>}
        {error && <p className="text-[12px] text-danger">{error}</p>}
      </Card>

      {/* Where skins come from. */}
      <Card className="flex min-w-0 flex-col gap-4 p-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <Segmented<Tab>
            value={tab}
            onChange={setTab}
            options={[
              { value: "mine", label: t("My skins") },
              { value: "find", label: t("Find a player") },
              { value: "edit", label: t("Editor") },
            ]}
          />
          <div className="flex gap-2">
            <Button
              icon={Paintbrush}
              onClick={() => {
                setSelected({ png: blankSkin(), slim: false, label: t("New skin") });
                setTab("edit");
              }}
            >
              {t("New skin")}
            </Button>
            <Button icon={Upload} onClick={uploadFile}>
              {t("Open a skin file")}
            </Button>
          </div>
        </div>

        {tab === "mine" && (
          <div className="grid grid-cols-[repeat(auto-fill,minmax(112px,1fr))] gap-3">
            {current && (
              <button
                type="button"
                onClick={() => setSelected({ ...current, label: t("Current skin") })}
                className={cx(
                  "hairline group flex flex-col items-center gap-2 rounded-xl border p-3 transition hover:bg-fg/[0.04]",
                  selected?.label === t("Current skin") && !selected.id && "border-accent ring-1 ring-accent",
                )}
              >
                <Thumb png={current.png} slim={current.slim} />
                <span className="text-[12px] font-medium">{t("Current skin")}</span>
              </button>
            )}
            {library.map((s) => (
              <div
                key={s.id}
                className={cx(
                  "hairline group relative flex flex-col items-center gap-2 rounded-xl border p-3 transition hover:bg-fg/[0.04]",
                  selected?.id === s.id && "border-accent ring-1 ring-accent",
                )}
              >
                <button
                  type="button"
                  className="flex flex-col items-center gap-2"
                  onClick={() => setSelected({ png: s.png, slim: s.slim, label: s.name, id: s.id })}
                >
                  <Thumb png={s.png} slim={s.slim} />
                  <span className="w-full truncate text-center text-[12px] font-medium">{s.name}</span>
                </button>
                <button
                  type="button"
                  aria-label={t("Remove {name}", { name: s.name })}
                  onClick={() => remove(s.id)}
                  className="absolute right-1.5 top-1.5 grid h-7 w-7 place-items-center rounded-md text-muted opacity-0 transition hover:bg-danger/10 hover:text-danger group-hover:opacity-100"
                >
                  <Trash2 size={14} />
                </button>
              </div>
            ))}
            {!current && library.length === 0 && (
              <p className="col-span-full py-10 text-center text-[13px] text-muted">
                {t("No skins yet. Open a skin file, find a player's skin, or make one in the editor.")}
              </p>
            )}
          </div>
        )}

        {tab === "find" && (
          <div className="space-y-4">
            <form
              className="flex gap-2"
              onSubmit={(e) => {
                e.preventDefault();
                search();
              }}
            >
              <div className="relative flex-1">
                <Search size={14} className="absolute left-3 top-1/2 -translate-y-1/2 text-muted" />
                <input
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                  placeholder={t("Player name")}
                  maxLength={16}
                  spellCheck={false}
                  className={cx(inputClass, "pl-9")}
                />
              </div>
              <Button variant="primary" type="submit" icon={searching ? Loader2 : Search} disabled={!query.trim() || searching}>
                {t("Find")}
              </Button>
            </form>
            <p className="text-[12px] text-muted">
              {t("Look up any Minecraft player's skin by name, then preview it, save it or wear it.")}
            </p>
            {found && (
              <button
                type="button"
                onClick={() => setSelected({ png: found.png, slim: found.slim, label: found.name })}
                className="hairline flex items-center gap-4 rounded-xl border p-3 text-left transition hover:bg-fg/[0.04]"
              >
                <Thumb png={found.png} slim={found.slim} />
                <span>
                  <span className="block font-medium">{found.name}</span>
                  <span className="text-[12px] text-muted">{found.slim ? t("Slim arms") : t("Classic arms")}</span>
                </span>
              </button>
            )}
          </div>
        )}

        {tab === "edit" &&
          (selected ? (
            <SkinEditor
              png={selected.png}
              slim={selected.slim}
              onChange={(png) =>
                setSelected((s) =>
                  s ? { ...s, png, id: undefined, label: s.label.endsWith(t(" (edited)")) ? s.label : s.label + t(" (edited)") } : s,
                )
              }
            />
          ) : (
            <p className="py-10 text-center text-[13px] text-muted">
              <Paintbrush size={20} className="mx-auto mb-2" />
              {t("Pick or open a skin first, then edit it here.")}
            </p>
          ))}
      </Card>
    </div>
  );
}
