"""Validate the draft updater manifest and packages before publishing a release."""
import base64
import json
import subprocess
import sys
import tempfile
from pathlib import Path

TARGETS = {
    "darwin-aarch64": ".app.tar.gz",
    "darwin-x86_64": ".app.tar.gz",
    "windows-aarch64": "-setup.exe",
    "windows-x86_64": "-setup.exe",
    "linux-aarch64": ".AppImage",
    "linux-x86_64": ".AppImage",
    "linux-aarch64-appimage": ".AppImage",
    "linux-x86_64-appimage": ".AppImage",
    "linux-aarch64-deb": ".deb",
    "linux-x86_64-deb": ".deb",
    "linux-aarch64-rpm": ".rpm",
    "linux-x86_64-rpm": ".rpm",
}


def verify(repo, tag, directory):
    def download(name):
        subprocess.run(
            ["gh", "release", "download", tag, "-R", repo, "--pattern", name, "--dir", directory],
            check=True,
        )
        return directory / name

    config = json.loads(Path("apps/launcher/src-tauri/tauri.conf.json").read_text())
    key = directory / "updater.pub"
    key.write_bytes(base64.b64decode(config["plugins"]["updater"]["pubkey"], validate=True))
    manifest = json.loads(download("latest.json").read_text())
    if manifest["version"] != tag.removeprefix("v"):
        raise ValueError("The updater manifest version does not match the release tag.")

    platforms = manifest["platforms"]
    prefix = f"https://github.com/{repo}/releases/download/{tag}/"
    verified = {}
    for target in TARGETS.keys() | platforms.keys():
        entry = platforms[target]
        url = entry["url"]
        name = url.removeprefix(prefix)
        if not url.startswith(prefix) or not name or Path(name).name != name or name in {".", ".."}:
            raise ValueError(f"{target}: package URL must point to an asset on this release.")
        if target in TARGETS and not name.endswith(TARGETS[target]):
            raise ValueError(f"{target}: unexpected package type for {name}.")

        signature = base64.b64decode(entry["signature"], validate=True)
        if name in verified:
            if verified[name] != signature:
                raise ValueError(f"{target}: conflicting signatures for {name}.")
            continue
        package = download(name)
        sig = directory / "verify.minisig"
        sig.write_bytes(signature)
        subprocess.run(["minisign", "-Vm", package, "-x", sig, "-p", key], check=True)
        verified[name] = signature
    print(f"Verified {len(verified)} signed packages for {len(platforms)} updater targets.")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as directory:
        verify(*sys.argv[1:], Path(directory))
