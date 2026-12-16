import { CircleAlert, Copy, FileText } from "lucide-react";
import { useState } from "react";
import { t } from "../i18n";
import { useLauncher, type LaunchFailure } from "../launcher";
import { loaderLabels, type Instance } from "../lib/api";
import { launchStage } from "./InstanceCard";
import { Button } from "./ui";

export function LaunchRecovery({ inst }: { inst: Instance }) {
  const failure = useLauncher((s) => s.launchFailures[inst.id]);
  return failure ? <RecoveryActions inst={inst} failure={failure} /> : null;
}

function RecoveryActions({ inst, failure }: { inst: Instance; failure: LaunchFailure }) {
  const openAccounts = useLauncher((s) => s.openAccounts);
  const openLogs = useLauncher((s) => s.openLogs);
  const [clipboard, setClipboard] = useState<"copied" | "failed" | null>(null);
  const signIn = failure.kind === "launch" && failure.stage === "Signing in";
  const title = t(failure.kind === "exit" ? "Minecraft closed unexpectedly" : "Minecraft couldn't start");
  const detail = failure.kind === "exit"
    ? t("Exit code {code}", { code: failure.code })
    : t("Step that failed: {step}", { step: launchStage(failure.stage) });

  const copySummary = async () => {
    try {
      const summary = [
        "Novex Launcher",
        `Minecraft ${inst.version} · ${loaderLabels[inst.loader]} ${inst.loaderVersion ?? ""}`.trim(),
        failure.kind === "exit" ? `Exit code: ${failure.code}` : `Launch step: ${failure.stage}`,
      ];
      // Share basic version and failure information without copying account data or log lines.
      await navigator.clipboard.writeText(summary.join("\n"));
      setClipboard("copied");
    } catch {
      setClipboard("failed");
    }
  };

  return (
    <div className="relative mt-4 rounded-lg border border-danger/25 bg-danger/5 p-3">
      <div role="status" className="flex gap-2">
        <CircleAlert size={16} className="mt-0.5 shrink-0 text-danger" aria-hidden />
        <div className="min-w-0">
          <p className="text-sm font-medium">{title}</p>
          <p className="mt-0.5 break-words text-xs text-muted">{detail}</p>
        </div>
      </div>
      <div className="mt-2 flex flex-wrap items-center gap-1">
        {signIn && <Button variant="ghost" onClick={() => openAccounts(true)}>{t("Accounts")}</Button>}
        <Button variant="ghost" icon={FileText} onClick={() => openLogs(inst.id)}>{t("View logs")}</Button>
        <Button variant="ghost" icon={Copy} onClick={copySummary}>{t("Copy diagnostic summary")}</Button>
      </div>
      {clipboard && <p role="status" className="mt-1 text-xs text-muted">
        {t(clipboard === "copied" ? "Diagnostic summary copied" : "Couldn't copy to clipboard.")}
      </p>}
      {failure.kind === "launch" && (
        <details className="mt-1 text-xs text-muted">
          <summary className="w-fit cursor-pointer">{t("Technical details")}</summary>
          <p className="mt-1 select-text whitespace-pre-wrap break-all">{failure.message}</p>
        </details>
      )}
    </div>
  );
}
