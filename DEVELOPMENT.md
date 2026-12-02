# Developing Novex Launcher

## Requirements

- Node.js 20+ and Rust (stable)
- **macOS:** Xcode Command Line Tools
- **Windows:** Microsoft C++ Build Tools and WebView2, which is already on Windows 11
- **Linux:** `libwebkit2gtk-4.1-dev libappindicator3-dev librsvg2-dev libdbus-1-dev pkg-config patchelf`

## Develop

```bash
cd apps/launcher
npm ci
npm run tauri dev
```

`npm run dev` alone opens the UI in a browser without the Rust backend.

## Microsoft sign-in setup

1. Register an app at [Azure Portal → App registrations](https://portal.azure.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade). For supported account types, choose **Personal Microsoft accounts only**.
2. Under **Authentication**, set **Allow public client flows** to **Yes** (sign-in uses the device-code flow).
3. Apply for Minecraft API access for that app ID: <https://aka.ms/mce-reviewappid>. Until Mojang approves it, the final step of sign-in fails.
Novex's own approved client ID is built in (`DEFAULT_CLIENT_ID` in `apps/launcher/src-tauri/src/auth/msa.rs`), so sign-in works without any setup. A client ID isn't a secret. To use your own app instead, set `NOVEX_MSA_CLIENT_ID` when running or building:

```bash
NOVEX_MSA_CLIENT_ID=<your-client-id> npm run tauri dev
```

Several Microsoft accounts can be added; click one in Accounts to switch.

## CurseForge

A CurseForge key can be set in the launcher or supplied as `NOVEX_CURSEFORGE_API_KEY` when running or building it. Official CI can use a secret of the same name. Modrinth works without it. Some CurseForge files must be downloaded manually because their authors restrict third-party launcher downloads.

## Novex Client development

The shared Java HUD and menu live in `apps/client/core`. Each target under `apps/client/versions` supplies the Minecraft and loader adapter.

From `apps/client`, run `./build-all.sh` to build and copy all JARs into the launcher. Pass a target such as `fabric-1.21.11` to build one. Use `./boot-check.sh <target>` for a title-screen smoke test or `./gradlew runClientGameTest` from a supported modern Fabric adapter to test the HUD. Builds need JDK 21 and JDK 25 or newer. Gradle provisions JDK 8 for the legacy target.

## Loader support

| Loader | Versions | Status on macOS (Apple Silicon) |
|---|---|---|
| Fabric | 1.14+, and 1.3–1.13.2 through Legacy Fabric | Tested on 26.3 and 1.8.9 |
| Quilt | Whatever Quilt publishes | Tested on 1.21.1. Quilt has no build that runs on 26.3 yet |
| Forge | 1.13+ via the installer's processors; 1.12.2 and older via `versionInfo` | Tested on 26.3, 1.20.1 and 1.8.9 |
| NeoForge | 1.20.2+ | Tested on 26.3 |

**Old Forge on macOS:** Forge 1.12.2 and older gets two special cases on macOS:

- It launches **without** `-XstartOnFirstThread`. Otherwise Forge's launchwrapper leaves the OpenGL context on the wrong thread and startup fails with `glCheckFramebufferStatus returned unknown status:0`.
- It uses [Legacy Fabric's LWJGL 2 fork](https://maven.legacyfabric.net/) instead of Mojang's LWJGL 2.9.2. Without the first-thread flag, 2.9.2 randomly crashes while creating the window (SIGSEGV in `MacOSXContextImplementation.setView`).

Vanilla and Fabric keep the flag and Mojang's libraries.

## Launch smoke test

Downloads a version into a scratch folder, launches it with an offline account, and checks that it reaches the title screen and is still running after the given number of seconds:

```bash
cd apps/launcher/src-tauri
cargo run --example launch -- latest /tmp/novex-smoke 90
```

Add a loader (`fabric`, `quilt`, `forge`, `neoforge`) and optionally a loader version. Without a version it uses the recommended or newest stable build:

```bash
cargo run --example launch -- 1.20.1 /tmp/novex-smoke 90 forge
```

Set `NOVEX_JVM_ARGS` to try extra JVM flags, or `NOVEX_JAVA` to use a specific Java binary.

The `content` example drives search, installs and modpacks from the command line (see the top of `examples/content.rs`). Launch what it created with:

```bash
cargo run --example launch -- instance:<id> /tmp/novex-smoke 90
```

## Build installers

```bash
cd apps/launcher
npm run tauri build
```

| OS | Output |
|---|---|
| Windows | NSIS `.exe` (per-user), `.msi` |
| macOS | `.app`, `.dmg` |
| Linux | `.AppImage`, `.deb`, `.rpm` |

## Updates and release signing

Push a `v*` tag that matches the app version to run the installer workflow. It verifies the signed updater packages for all supported platforms before publishing the GitHub release. Keep the updater private key backed up. CI uses `TAURI_SIGNING_PRIVATE_KEY` and, when needed, `TAURI_SIGNING_PRIVATE_KEY_PASSWORD`. The public key in `apps/launcher/src-tauri/tauri.conf.json` must match.

GitHub Actions builds use their own repository. Local release builds use the official repository unless `NOVEX_UPDATE_REPO=owner/name` is set. For a test feed, set `NOVEX_UPDATE_ENDPOINT` or `NOVEX_UI_MANIFEST_URL`. Packages still need a valid signature.

A `ui-v*` tag runs the interface-only workflow. A downloaded UI must be newer than the embedded UI and match `apps/launcher/src-tauri/ui-api`. Bump the API number for incompatible command changes. For macOS signing and notarization, see the optional Apple secrets in [the release workflow](.github/workflows/release.yml).

## Icons

`apps/launcher/app-icon.png` is a placeholder. To swap it, replace the file and regenerate every size:

```bash
npm run tauri icon app-icon.png
```

## Credits

- [OpenAI Codex](https://github.com/codex) contributed logo concepts and produced the Novex launcher and client showcase videos.
- [OneLauncher / OneClient](https://github.com/Polyfrost/OneLauncher) by Polyfrost (GPL-3.0): design reference for the launcher and the in-game menu, the source of the Poly theme (colours, radii and motion from its PolyGlass themes), and of the performance mods installed with Novex Client (picked from its performance bundles). Code taken from it is marked in the source files it appears in.
- [OneConfig](https://github.com/Polyfrost/OneConfig) by Polyfrost (LGPL-3.0 with Additional Terms, used here under the GPL-3.0): the in-game menu's colours, radii, layout, cards, switches and page animation are adapted from its interface code.
- [Ornithe](https://ornithemc.net) (Fabric Loader for old versions) runs the 1.8.9 Ornithe build. Its 1.8.9 launch profile comes from Polyfrost's metadata server, the same one OneClient uses, which runs the game on Java 25 with [Legacy Fabric](https://legacyfabric.net)'s LWJGL 2. The 1.8.9 Ornithe build compiles against names made by joining Ornithe's Calamus intermediary with MCP stable 22.
- 1.8.9 performance mods, downloaded from their authors' Modrinth or GitHub pages when Novex Client is installed: [Pylon](https://modrinth.com/mod/pylon) (LWJGL 3), [Slipstream](https://modrinth.com/mod/slipstream), [Exploint](https://modrinth.com/mod/exploint), [Async Logger](https://modrinth.com/mod/asynclogger), [Legacy Dynamic FPS](https://modrinth.com/mod/dynamic-fps), [Windows Priority Boost](https://modrinth.com/mod/windows-priority-boost), Polyfrost's [Argentum, Argentum Extras, Cera](https://github.com/Polyfrost/Argentum) and [Sarcio](https://github.com/Polyfrost/Sarcio), and [SoundFix](https://github.com/saadndm/soundfix). Novex doesn't ship any of them.
- [Monocraft](https://github.com/IdreesInc/Monocraft) by Idrees Hassan (SIL Open Font License 1.1): the Minecraft theme's font.
- [Poppins](https://github.com/itfoundry/Poppins) by Indian Type Foundry (SIL Open Font License 1.1): the launcher's Poly theme font.
- [Inter](https://github.com/rsms/inter) by Rasmus Andersson (SIL Open Font License 1.1): the in-game menu font.
- [WalksyLib](https://github.com/Walksy/WalksyLib) by Walksy (MIT): the style the in-game menu follows (frosted panel, grouped rows, blue switches, pill controls).
- [Lucide](https://lucide.dev) (ISC License): the in-game menu's line icons, shipped as a font cut down to the icons Novex uses.
- [mediaremote-adapter](https://github.com/ungive/mediaremote-adapter): the idea behind the Now playing module's macOS helper (`apps/client/tools/now-playing`), which reads what's playing by loading a small library into `/usr/bin/perl`. Novex's helper is its own code.
- [Latite](https://github.com/LatiteClient/Latite): the Bedrock client Novex can download and load on Windows. Novex doesn't ship it.
- [Eclipse Temurin](https://adoptium.net) by Adoptium: Java for computers Mojang has none for, downloaded when needed.
- Version backgrounds: screenshots by Xbox México and Xbox MENA from Wikimedia Commons, CC BY 3.0.

Novex is not affiliated with or endorsed by Mojang, Microsoft or Polyfrost.
