import { useEffect, useRef, useState } from "react";
import { Check, Copy, Loader2, LogIn, Trash2, UserPlus } from "lucide-react";
import { openUrl } from "@tauri-apps/plugin-opener";
import { api, errorText, type Account, type DeviceCode } from "../lib/api";
import { useLauncher } from "../launcher";
import { Dialog, inputClass } from "./Dialog";
import { Badge, Button, cx } from "./ui";
import { t } from "../i18n";

const faces = new Map<string, Promise<string | null>>();

const avatarCacheKey = (name: string) => `novex.avatar.${name.toLowerCase()}`;

function cachedFace(name: string): string | null {
  try {
    const face = localStorage.getItem(avatarCacheKey(name));
    return face?.startsWith("data:image/png;base64,") ? face : null;
  } catch {
    return null;
  }
}

/** The face and hat layer cut from a skin, as an 8x8 image. */
function drawFace(base64: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const skin = new Image();
    skin.onerror = reject;
    skin.onload = () => {
      const canvas = document.createElement("canvas");
      canvas.width = canvas.height = 8;
      const g = canvas.getContext("2d");
      if (!g) return reject(new Error("no canvas"));
      g.drawImage(skin, 8, 8, 8, 8, 0, 0, 8, 8);
      g.drawImage(skin, 40, 8, 8, 8, 0, 0, 8, 8);
      resolve(canvas.toDataURL());
    };
    skin.src = `data:image/png;base64,${base64}`;
  });
}

/** Cut from the same skin the game gets, so the two always match. Null if the name has none. */
function faceOf(name: string): Promise<string | null> {
  let face = faces.get(name);
  if (!face) {
    face = api
      .accountSkin(name)
      .then((skin) => (skin ? drawFace(skin) : null))
      .then((image) => {
        try {
          if (image) localStorage.setItem(avatarCacheKey(name), image);
          else localStorage.removeItem(avatarCacheKey(name));
        } catch {
          // Display the fetched face even when WebView storage is unavailable.
        }
        return image;
      })
      .catch(() => {
        faces.delete(name);
        return cachedFace(name);
      });
    faces.set(name, face);
  }
  return face;
}

export function Avatar({ account, size = 32 }: { account: Account; size?: number }) {
  const [face, setFace] = useState(() => ({ name: account.name, src: cachedFace(account.name) }));
  const [failedSrc, setFailedSrc] = useState<string | null>(null);

  useEffect(() => {
    let current = true;
    faceOf(account.name).then((src) => {
      if (current) setFace({ name: account.name, src });
    });
    return () => {
      current = false;
    };
  }, [account.name]);

  const src = face.name === account.name ? face.src : cachedFace(account.name);
  if (src && src !== failedSrc) {
    return (
      <img
        src={src}
        alt=""
        width={size}
        height={size}
        onError={() => setFailedSrc(src)}
        className="shrink-0 rounded-[6px] [image-rendering:pixelated]"
      />
    );
  }
  return (
    <span
      className="grid shrink-0 place-items-center rounded-full bg-gradient-to-br from-fg/15 to-fg/5 font-semibold uppercase text-fg"
      style={{ width: size, height: size, fontSize: size * 0.42 }}
    >
      {account.name[0]}
    </span>
  );
}

/** Same rules as the backend, so the form can say what's wrong before submitting. */
function offlineNameProblem(name: string, accounts: Account[]): string | null {
  if (!/^[A-Za-z0-9_]{3,16}$/.test(name)) return t("Use 3–16 letters, numbers or underscores.");
  const taken = accounts.find((a) => a.name.toLowerCase() === name.toLowerCase());
  if (taken?.kind === "microsoft") return t("That name belongs to your Microsoft account.");
  if (taken) return t("You already have an offline account with that name.");
  return null;
}

function SignIn({
  another,
  onDone,
  onCancel,
}: {
  /** Whether a Microsoft account is already added, so this one should be a different one. */
  another: boolean;
  onDone: (account: Account) => void;
  onCancel: () => void;
}) {
  const [code, setCode] = useState<DeviceCode | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [linkCopied, setLinkCopied] = useState(false);
  const finish = useRef(onDone);
  useEffect(() => { finish.current = onDone; }, [onDone]);

  useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const c = await api.authStart();
        if (!alive) return;
        setCode(c);
        const account = await api.authFinish(c);
        if (alive) finish.current(account);
      } catch (e) {
        if (alive) setError(errorText(e));
      }
    })();
    return () => {
      alive = false;
      api.authCancel().catch(() => {});
    };
  }, []);

  const copyLink = async () => {
    if (!code) return;
    try {
      await navigator.clipboard.writeText(code.verificationUri);
      setLinkCopied(true);
    } catch {
      // Clipboard can be blocked; the link is the usual microsoft.com/link.
    }
  };

  const copyAndOpen = async () => {
    if (!code) return;
    try {
      await navigator.clipboard.writeText(code.userCode);
      setCopied(true);
    } catch {
      // Clipboard can be blocked; the code is still on screen.
    }
    await openUrl(code.verificationUri);
  };

  if (error) {
    return (
      <div className="space-y-4">
        <p className="rounded bg-danger/10 px-3 py-2.5 text-[13px] text-danger">{error}</p>
        <Button onClick={onCancel}>{t("Back")}</Button>
      </div>
    );
  }

  return (
    <div className="space-y-5 text-center">
      {code ? (
        <>
          <p className="text-[13px] text-muted">
            {t("Open the Microsoft sign-in page and enter this code:")}
          </p>
          <p className="select-text font-mono text-3xl font-semibold tracking-[0.2em]">
            {code.userCode}
          </p>
          <Button variant="primary" icon={copied ? Check : Copy} onClick={copyAndOpen}>
            {copied ? t("Copied — opening browser") : t("Copy code & open browser")}
          </Button>
          <p className="flex items-center justify-center gap-2 text-[12px] text-muted">
            <Loader2 size={14} className="animate-spin" /> {t("Waiting for you to finish signing in…")}
          </p>
          {another && (
            <div className="rounded-lg bg-fg/[0.04] p-3 text-left text-[12px] text-muted">
              <p>
                {t("Adding a different account? If the browser signs you in automatically, choose \"Use another account\" on the Microsoft page, or open the link in a private window.")}
              </p>
              <button type="button" onClick={copyLink} className="mt-1.5 font-medium text-accent hover:underline">
                {linkCopied ? t("Link copied") : t("Copy link for a private window")}
              </button>
            </div>
          )}
        </>
      ) : (
        <p className="flex items-center justify-center gap-2 py-6 text-[13px] text-muted">
          <Loader2 size={16} className="animate-spin" /> {t("Contacting Microsoft…")}
        </p>
      )}
      <Button variant="ghost" onClick={onCancel}>
        {t("Cancel")}
      </Button>
    </div>
  );
}

export function AccountsDialog() {
  const { accountsOpen, openAccounts, accounts, activeAccount, refreshAccounts } =
    useLauncher();
  const [signingIn, setSigningIn] = useState(false);
  const [offlineName, setOfflineName] = useState("");
  const [confirmRemove, setConfirmRemove] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const microsoft = accounts.filter((a) => a.kind === "microsoft");
  const trimmedName = offlineName.trim();
  const nameProblem = offlineNameProblem(trimmedName, accounts);
  // Too short is only worth saying once the name could be finished; bad characters right away.
  const showNameProblem =
    !!nameProblem && (trimmedName.length >= 3 || /[^A-Za-z0-9_]/.test(trimmedName));

  const run = async (fn: () => Promise<unknown>) => {
    setError(null);
    try {
      await fn();
      await refreshAccounts();
    } catch (e) {
      setError(errorText(e));
    }
  };

  const close = () => {
    setSigningIn(false);
    setNotice(null);
    setConfirmRemove(null);
    openAccounts(false);
  };

  const microsoftOption = (
    <div className={cx("space-y-2", accounts.length > 0 && "hairline border-t pt-4")}>
      {microsoft.length > 0 ? (
        <p className="text-[12px] font-medium text-muted">
          {t("Microsoft accounts ({n})", { n: microsoft.length })}
        </p>
      ) : (
        <p className="text-[13px] leading-relaxed text-muted">
          {t("Use the Microsoft account that owns Minecraft: Java Edition. This lets you use your Minecraft profile and join online servers.")}
        </p>
      )}
      <Button
        variant={accounts.length === 0 ? "primary" : undefined}
        icon={LogIn}
        className="w-full"
        onClick={() => {
          setNotice(null);
          setSigningIn(true);
        }}
      >
        {microsoft.length > 0 ? t("Add another Microsoft account") : t("Sign in with Microsoft")}
      </Button>
    </div>
  );

  return (
    <Dialog open={accountsOpen} onClose={close} title={t(accounts.length === 0 ? "Choose an account" : "Accounts")}>
      {signingIn ? (
        <SignIn
          another={microsoft.length > 0}
          onDone={(account) => {
            if (accounts.length === 0) {
              void refreshAccounts().then(close);
              return;
            }
            const already = accounts.some((a) => a.uuid === account.uuid);
            setNotice(
              already
                ? t("{name} was already added, so it was just refreshed. To add a different account, choose \"Use another account\" on the Microsoft page.", { name: account.name })
                : t("Added {name}. It's now the active account.", { name: account.name }),
            );
            setSigningIn(false);
            refreshAccounts();
          }}
          onCancel={() => setSigningIn(false)}
        />
      ) : (
        <div className="space-y-4">
          {accounts.length > 0 && (
            <ul className="space-y-1">
              {accounts.map((a) => {
                const active = a.uuid === activeAccount;
                if (confirmRemove === a.uuid) {
                  return (
                    <li key={a.uuid} className="flex items-center gap-3 rounded bg-danger/10 px-2 py-2">
                      <Avatar account={a} />
                      <span className="flex-1 text-[13px]">
                        {t("Remove {name}? You'll have to sign in again.", { name: a.name })}
                      </span>
                      <Button variant="ghost" onClick={() => setConfirmRemove(null)}>
                        {t("Cancel")}
                      </Button>
                      <button
                        onClick={() => {
                          setConfirmRemove(null);
                          run(() => api.removeAccount(a.uuid));
                        }}
                        className="h-9 rounded-full bg-danger px-4 text-[13px] font-medium text-white transition hover:opacity-90"
                      >
                        {t("Remove")}
                      </button>
                    </li>
                  );
                }
                return (
                  <li
                    key={a.uuid}
                    className={cx(
                      "group flex items-center gap-3 rounded px-2 py-2 transition",
                      active ? "bg-accent/10" : "hover:bg-fg/5",
                    )}
                  >
                    <button
                      className="flex flex-1 items-center gap-3 text-left"
                      onClick={() => run(() => api.selectAccount(a.uuid))}
                    >
                      <Avatar account={a} />
                      <span className="flex-1">
                        <span className="block font-medium">{a.name}</span>
                        <span className="text-[12px] text-muted">
                          {a.kind === "microsoft" ? "Microsoft" : t("Offline")}
                        </span>
                      </span>
                      {active && <Badge>{t("Active")}</Badge>}
                    </button>
                    <button
                      aria-label={t("Remove {name}", { name: a.name })}
                      onClick={() =>
                        a.kind === "microsoft"
                          ? setConfirmRemove(a.uuid)
                          : run(() => api.removeAccount(a.uuid))
                      }
                      className="grid h-8 w-8 place-items-center rounded text-muted opacity-0 transition hover:bg-danger/10 hover:text-danger group-hover:opacity-100"
                    >
                      <Trash2 size={15} />
                    </button>
                  </li>
                );
              })}
            </ul>
          )}

          {accounts.length === 0 && microsoftOption}

          <details open={accounts.length > 0 || undefined} className="hairline space-y-2 border-t pt-3">
            <summary className="w-fit cursor-pointer rounded-md text-sm font-medium text-muted hover:text-fg">{t("Play offline")}</summary>
            <form
              className="flex gap-2"
              onSubmit={(e) => {
                e.preventDefault();
                if (nameProblem) return;
                void run(async () => {
                  await api.addOffline(offlineName.trim());
                  setOfflineName("");
                  if (accounts.length === 0) close();
                });
              }}
            >
              <input
                aria-label={t("Player name")}
                value={offlineName}
                onChange={(e) => setOfflineName(e.target.value)}
                placeholder={t("Player name")}
                maxLength={16}
                spellCheck={false}
                className={inputClass}
              />
              <Button icon={UserPlus} type="submit" disabled={!!nameProblem}>
                {t("Add profile")}
              </Button>
            </form>
            {showNameProblem ? (
              <p className="text-[12px] text-danger">{nameProblem}</p>
            ) : (
              <p className="text-[12px] text-muted">
                {t("Choose a player name for singleplayer or local multiplayer. Most online servers require Microsoft sign-in.")}
              </p>
            )}
          </details>

          {accounts.length > 0 && microsoftOption}

          {notice && <p className="text-[13px] text-muted">{notice}</p>}
          {error && <p className="text-[13px] text-danger">{error}</p>}
        </div>
      )}
    </Dialog>
  );
}
