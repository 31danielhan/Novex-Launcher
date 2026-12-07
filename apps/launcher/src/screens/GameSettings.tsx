import { useEffect, useRef, useState } from "react";
import { t } from "../i18n";
import { statusOf, useLauncher } from "../launcher";
import { useApp } from "../store";
import { api, errorText, inTauri, type Instance, type Settings } from "../lib/api";
import {
  allPages,
  keyBinds,
  keyBinds18,
  keyLabel,
  onOff,
  pages18,
  shown18,
  type GameOption,
  type OptionValue,
} from "../lib/gameOptions";
import { useKeyCapture } from "../lib/useKeyCapture";
import { clientPages, moduleOptions } from "../lib/clientOptions";
import { Button, Segmented, cx } from "../components/ui";
import { ClientSetup } from "../components/ClientSetup";
import { useSettings } from "./Settings";

type Options = Record<string, OptionValue>;
type SetOption = (id: string, value: OptionValue | null) => void;
type Edition = "all" | "1.8";
type Kind = "game" | "client";

const FPS_BOOST: Options = {
  graphics: "fast",
  renderDistance: 8,
  simulationDistance: 5,
  maxFps: 260,
  enableVsync: false,
  renderClouds: "false",
  particles: 2,
  entityShadows: false,
  entityDistanceScaling: 75,
  biomeBlendRadius: 0,
};

const BATTERY_SAVER: Options = {
  ...FPS_BOOST,
  maxFps: 60,
  enableVsync: true,
};

/**
 * Settings shared by every instance: Minecraft's options, or Novex Client's. All versions goes to
 * every instance; 1.8 wins over it on versions before 1.9, and anything left alone there uses the
 * All versions value. Options never set keep each instance's own value.
 */
export function OptionTabs({ kind }: { kind: Kind }) {
  const [edition, setEdition] = useState<Edition>("all");
  return (
    <>
      <div className="mb-4 flex justify-center">
        <Segmented
          value={edition}
          onChange={(v) => setEdition(v as Edition)}
          options={[
            { value: "all", label: t("All versions") },
            { value: "1.8", label: "1.8" },
          ]}
        />
      </div>
      <PresetPanel key={edition} kind={kind} edition={edition} />
    </>
  );
}

export function GameSettingsScreen() {
  return <OptionTabs kind="game" />;
}

interface InstanceOptions {
  values: Options;
  locked: boolean;
  set: SetOption;
  preview: (id: string, value: OptionValue) => void;
}

export function InstanceClientOptions({ instance, revision, setup = false, onManageInstallations }: {
  instance: Instance;
  revision: number;
  setup?: boolean;
  onManageInstallations?: () => void;
}) {
  const stopped = useLauncher((s) => statusOf(s.status, instance.id).state === "idle");
  const setError = useLauncher((s) => s.setError);
  const [values, setValues] = useState<Options | null>();
  const [readError, setReadError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const writing = useRef(false);
  const request = useRef(0);
  const previous = useRef<Options>({});
  const id = instance.id;

  useEffect(() => {
    let active = true;
    const refresh = async () => {
      if (writing.current) return;
      const current = ++request.current;
      try {
        const loaded = await api.clientOptions(id);
        if (!active || current !== request.current) return;
        previous.current = loaded ?? {};
        setValues(loaded);
        setReadError(null);
      } catch (error) {
        if (active && current === request.current) setReadError(errorText(error));
      }
    };
    void refresh();
    window.addEventListener("focus", refresh);
    const timer = stopped ? undefined : window.setInterval(refresh, 2000);
    return () => {
      active = false;
      window.removeEventListener("focus", refresh);
      window.clearInterval(timer);
    };
  }, [id, revision, stopped]);

  const set: SetOption = async (key, value) => {
    if (writing.current || !stopped) return;
    writing.current = true;
    request.current++;
    setSaving(true);
    try {
      const saved = await api.setClientOption(id, key, value);
      previous.current = saved;
      setValues(saved);
    } catch (error) {
      setValues(previous.current);
      setError(errorText(error));
    } finally {
      writing.current = false;
      setSaving(false);
    }
  };

  const message = readError ?? t(values === undefined ? "Loading…" : values === null
    ? "Novex Client is not installed on this instance."
    : stopped ? "Settings saved by this instance." : "Close Minecraft to edit these settings in the launcher.");
  const locked = !values || !stopped || saving || !!readError;
  const preview = (key: string, value: OptionValue) => setValues((current) => current ? { ...current, [key]: value } : current);

  return (
    <>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2 text-sm text-muted">
        <p role="status">{message}</p>
        {values === null && onManageInstallations && (
          <Button onClick={onManageInstallations}>{t("Manage installations")}</Button>
        )}
      </div>
      {setup ? (
        <ClientSetup
          instance={instance}
          values={values ?? {}}
          locked={locked}
          set={set}
          renderOption={(option) => (
            <Card
              key={option.id}
              option={option}
              value={values?.[option.id]}
              isSet={values?.[option.id] !== undefined}
              readOnly={locked}
              set={set}
              preview={preview}
            />
          )}
        />
      ) : values && <Panel
        kind="client"
        edition={/^1\.8(?:\.|$)/.test(instance.version) ? "1.8" : "all"}
        instanceOptions={{
          values,
          locked,
          set,
          preview,
        }}
      />}
    </>
  );
}

function PresetPanel({ kind, edition }: { kind: Kind; edition: Edition }) {
  const settings = useSettings();
  return <Panel kind={kind} edition={edition} settings={settings} />;
}

function Panel({ kind, edition, settings, instanceOptions }: {
  kind: Kind;
  edition: Edition;
  settings?: ReturnType<typeof useSettings>;
  instanceOptions?: InstanceOptions;
}) {
  const { s, save, setS } = settings ?? {};
  const legacy = edition === "1.8";
  const game = kind === "game";
  const pages = game ? (legacy ? pages18 : allPages) : clientPages(legacy);
  const binds = legacy ? keyBinds18 : keyBinds;
  const [section, setSection] = useState(pages[0].id);
  /** The client module whose options are open, by id. */
  const [open, setOpen] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const pending = useApp((a) => a.pendingSearch);

  useEffect(() => {
    if (pending?.target !== kind) return;
    setQuery(pending.query);
    useApp.getState().setPendingSearch(null);
  }, [pending, kind]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setOpen(null);
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open]);

  if (!s && !instanceOptions) return <p className="py-10 text-center text-[13px] text-muted">{t("Available in the desktop app.")}</p>;

  const base = game ? "gameOptions" : "clientOptions";
  const field = legacy ? (game ? "gameOptionsLegacy" : "clientOptionsLegacy") : base;
  const own: Options = instanceOptions?.values ?? s?.[field] ?? {};
  const shared: Options = legacy ? (s?.[base] ?? {}) : {};
  const write = (next: Options) => { if (s) save?.({ ...s, [field]: next }); };
  const set: SetOption = (id, value) => {
    if (instanceOptions) {
      if (!instanceOptions.locked) instanceOptions.set(id, value);
      return;
    }
    const next = { ...own };
    if (value === null) delete next[id];
    else next[id] = value;
    write(next);
  };
  const preview = (id: string, value: OptionValue) => {
    if (instanceOptions) {
      if (!instanceOptions.locked) instanceOptions.preview(id, value);
    } else if (s) {
      setS?.({ ...s, [field]: { ...own, [id]: value } });
    }
  };
  const value = (id: string) => own[id] ?? shown18(id, shared[id]);

  const page = pages.find((p) => p.id === section);
  const optionsOf = (o: GameOption) => (game ? [] : (moduleOptions[o.id] ?? []));
  const ids = page
    ? page.options.flatMap((o) => [o.id, ...optionsOf(o).map((x) => x.id)])
    : binds.flatMap((c) => c.binds.map((b) => b.id));
  const opened = page?.options.find((o) => o.id === open);
  const q = query.trim().toLowerCase();
  const found = q
    ? pages
        .flatMap((p) => p.options.flatMap((o) => [o, ...optionsOf(o)]))
        .filter((o) => t(o.label).toLowerCase().includes(q) || o.label.toLowerCase().includes(q))
    : [];
  const resetSection = () => write(Object.fromEntries(Object.entries(own).filter(([id]) => !ids.includes(id))));
  const applyVideoPreset = (values: Options) => {
    const preset = Object.fromEntries(Object.entries(values).filter(([id]) => ids.includes(id)));
    write({ ...own, ...preset });
  };
  const nav = (id: string, label: string) => (
    <button key={id} className={cx(section === id && "nvx-on")} onClick={() => { setSection(id); setOpen(null); }}>
      {label}
    </button>
  );

  return (
    <div className="nvx-panel mx-auto max-w-4xl">
      <header className="nvx-head">
        <span className="nvx-logo">N</span>
        <span className="font-semibold">Novex</span>
        <span className="nvx-version">{legacy ? "1.8" : t("All versions")}</span>
        <input
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder={t("Search settings")}
          aria-label={t("Search settings")}
          spellCheck={false}
          className="nvx-search ml-auto"
        />
        {!instanceOptions && section !== "template" && (
          <button className="nvx-ghost" onClick={resetSection}>
            {t("Reset section")}
          </button>
        )}
      </header>
      <div className="flex min-h-[460px]">
        <nav className="nvx-side">
          {pages.map((p) => nav(p.id, t(p.title)))}
          {game && nav("keys", t("Key Binds"))}
          {game && !legacy && nav("template", t("Copy from Instance"))}
        </nav>
        <main key={`${section}/${open}`} className="min-w-0 flex-1 p-4">
          {game && section === "video" && !q && (
            <div className="mb-4 flex flex-wrap items-center gap-2">
              <button type="button" className="nvx-ghost" onClick={() => applyVideoPreset(FPS_BOOST)}>{t("Apply FPS Boost")}</button>
              <button type="button" className="nvx-ghost" onClick={() => applyVideoPreset(BATTERY_SAVER)}>{t("Battery Saver")}</button>
              <p className="basis-full text-xs text-muted">{t("Battery Saver saves a 60 FPS cap and lighter graphics. Apply presets in Instance Settings to use it.")}</p>
            </div>
          )}
          {q ? (
            found.length ? (
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {found.map((o) => (
                  <Card key={o.id} option={o} value={value(o.id)} isSet={own[o.id] !== undefined} readOnly={instanceOptions?.locked} set={set} preview={preview} />
                ))}
              </div>
            ) : (
              <p className="nvx-note mt-0">{t("Nothing matches “{query}”.", { query })}</p>
            )
          ) : section === "template" ? (
            s && setS && <Template s={s} setS={setS} />
          ) : opened ? (
            <>
              <button className="nvx-ghost mb-3" onClick={() => setOpen(null)}>
                ← {t(page!.title)}
              </button>
              <h3 className="mb-3 text-[15px] font-semibold">{t(opened.label)}</h3>
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {[opened, ...optionsOf(opened)].map((o) => (
                  <Card key={o.id} option={o} value={value(o.id)} isSet={own[o.id] !== undefined} readOnly={instanceOptions?.locked} set={set} preview={preview} />
                ))}
              </div>
            </>
          ) : page ? (
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
              {page.options.map((o) => (
                <Card
                  key={o.id}
                  option={o}
                  value={value(o.id)}
                  isSet={own[o.id] !== undefined}
                  readOnly={instanceOptions?.locked}
                  set={set}
                  preview={preview}
                  onOpen={optionsOf(o).length ? () => setOpen(o.id) : undefined}
                />
              ))}
            </div>
          ) : (
            <Keys binds={binds} own={own} shared={shared} set={set} />
          )}
          {!instanceOptions && !q && section !== "template" && (
            <p className="nvx-note">
              {!game
                ? legacy
                  ? t("Used on 1.8 instances, over the All versions page. Anything you leave alone comes from there. Right-click to reset.")
                  : t("Apply this preset from the settings of an instance with Novex Client.")
                : legacy
                ? t("Used on 1.8 instances, over the All versions page. Anything you leave alone comes from there. Right-click to reset.")
                : t("Apply this preset from the settings of the instance you want to change.")}
            </p>
          )}
        </main>
      </div>
    </div>
  );
}

function Card({
  option: o,
  value,
  isSet,
  readOnly,
  set,
  preview,
  onOpen,
}: {
  option: GameOption;
  value: OptionValue | undefined;
  isSet: boolean;
  readOnly?: boolean;
  set: SetOption;
  preview: (id: string, v: OptionValue) => void;
  /** Opens the option's own page, for client modules that have one. */
  onOpen?: () => void;
}) {
  const reset = (e: React.MouseEvent) => {
    e.preventDefault();
    if (!readOnly) set(o.id, null);
  };
  const name = (
    <>
      {t(o.label)}
      {o.since && <span className="nvx-since">{o.since}+</span>}
    </>
  );
  const head = onOpen ? (
    <button className={cx("nvx-name nvx-open w-full", isSet && "nvx-set")} onClick={onOpen}>
      {name}
      <span className="nvx-more">{t("Options")} ›</span>
    </button>
  ) : (
    <p className={cx("nvx-name", isSet && "nvx-set")}>{name}</p>
  );

  if (o.kind === "toggle") {
    const on = typeof value === "boolean" ? value : o.def;
    return (
      <div className="nvx-card" onContextMenu={reset}>
        {head}
        <button className={on ? "nvx-state nvx-enabled" : "nvx-state nvx-disabled"} disabled={readOnly} onClick={() => set(o.id, !on)}>
          {on ? t("ENABLED") : t("DISABLED")}
        </button>
      </div>
    );
  }
  if (o.kind === "slider") {
    const v = typeof value === "number" ? value : o.def;
    return (
      <div className="nvx-card" onContextMenu={reset}>
        {head}
        <div className="nvx-range">
          <span>{t(o.show(v))}</span>
          <input
            type="range"
            disabled={readOnly}
            min={o.min}
            max={o.max}
            step={o.step}
            value={v}
            aria-label={t(o.label)}
            style={{ "--at": `${((v - o.min) / (o.max - o.min)) * 100}%` } as React.CSSProperties}
            onChange={(e) => preview(o.id, Number(e.target.value))}
            onPointerUp={(e) => set(o.id, Number((e.target as HTMLInputElement).value))}
            onKeyUp={(e) => set(o.id, Number((e.target as HTMLInputElement).value))}
          />
        </div>
      </div>
    );
  }
  if (o.id === "lang") {
    const current = value ?? o.def;
    return (
      <div className="nvx-card sm:col-span-2 lg:col-span-3" onContextMenu={reset}>
        {head}
        <div className="grid grid-cols-1 gap-1.5 p-2 sm:grid-cols-2 lg:grid-cols-3">
          {o.values.map(([code, name]) => (
            <button key={String(code)} className={cx("nvx-key", current === code && "nvx-on")} onClick={() => set(o.id, code)}>
              {t(String(name))}
            </button>
          ))}
        </div>
      </div>
    );
  }
  const i = Math.max(0, o.values.findIndex(([x]) => x === (value ?? o.def)));
  return (
    <div className="nvx-card" onContextMenu={reset}>
      {head}
      <button
        className="nvx-state nvx-cycle"
        disabled={readOnly}
        onClick={(e) => set(o.id, o.values[(i + (e.shiftKey ? o.values.length - 1 : 1)) % o.values.length][0])}
      >
        {t(String(o.values[i][1]))}
      </button>
    </div>
  );
}

function Keys({
  binds,
  own,
  shared,
  set,
}: {
  binds: typeof keyBinds;
  own: Options;
  shared: Options;
  set: SetOption;
}) {
  const all = binds.flatMap((c) => c.binds);
  const keyOf = (id: string, def: string) => String(own[id] ?? shared[id] ?? def);
  const [waiting, setWaiting] = useKeyCapture((id, key) => {
    const bind = all.find((b) => b.id === id)!;
    // Back to the game's own key means "not set by the launcher".
    set(id, key === bind.def && own[id] === undefined && shared[id] === undefined ? null : key);
  });
  const used = new Map<string, number>();
  for (const b of all) {
    const k = keyOf(b.id, b.def);
    if (k !== "key.keyboard.unknown") used.set(k, (used.get(k) ?? 0) + 1);
  }

  return (
    <>
      {binds.map((cat) => (
        <section key={cat.category} className="mb-4">
          <h3 className="nvx-group">{t(cat.category)}</h3>
          {cat.binds.map((b) => {
            const k = keyOf(b.id, b.def);
            return (
              <div key={b.id} className="nvx-row" onContextMenu={(e) => (e.preventDefault(), set(b.id, null))}>
                <span className={cx("nvx-bind", own[b.id] !== undefined && "nvx-set")}>
                  {t(b.label)}
                  {b.since && <span className="nvx-since">{b.since}+</span>}
                </span>
                <button
                  className={cx("nvx-key", waiting === b.id && "nvx-on", (used.get(k) ?? 0) > 1 && waiting !== b.id && "nvx-clash")}
                  onClick={() => setWaiting(b.id)}
                >
                  {waiting === b.id ? `> ${t(keyLabel(k))} <` : t(keyLabel(k))}
                </button>
              </div>
            );
          })}
        </section>
      ))}
    </>
  );
}

/** Copy one instance's whole setup (every option and keybind, and optionally mod settings) to new ones. */
function Template({ s, setS }: { s: Settings; setS: (s: Settings) => void }) {
  const { instances, setError, setNotice } = useLauncher();
  const [from, setFrom] = useState(instances[0]?.id ?? "");
  const [config, setConfig] = useState(true);
  const tpl = s.template;
  const inst = instances.find((i) => i.id === from);

  const use = async () => {
    if (!inst || !inTauri) return;
    try {
      setS(await api.setTemplate(inst.id, config));
      setNotice(t("Saved {name}'s settings as a template.", { name: inst.name }));
    } catch (e) {
      setError(errorText(e));
    }
  };

  return (
    <div className="mx-auto grid max-w-md gap-2">
      <p className="nvx-note mb-2 mt-0">
        {t(
          "When you apply presets to a fresh instance, this template supplies its initial game settings. Template keybinds must use the same format as the instance.",
        )}
      </p>
      {tpl && (
        <button className="nvx-key" onClick={async () => setS(await api.clearTemplate())}>
          {t("Stop using {name}", { name: tpl.name })}
        </button>
      )}
      {instances.length > 0 ? (
        <>
          <button
            className="nvx-key"
            onClick={() => setFrom(instances[(instances.findIndex((i) => i.id === from) + 1) % instances.length].id)}
          >
            {t("Instance")}: {inst?.name ?? "—"} ({inst?.version})
          </button>
          <button className="nvx-key" onClick={() => setConfig(!config)}>
            {t("Include mod settings")}: {t(onOff(config))}
          </button>
          <button className="nvx-key nvx-on" onClick={use}>
            {tpl ? t("Replace template") : t("Use as template")}
          </button>
        </>
      ) : (
        <p className="nvx-note">{t("Create and play an instance first.")}</p>
      )}
    </div>
  );
}
