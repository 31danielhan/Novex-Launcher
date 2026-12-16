//! Instances: a game version, an optional mod loader, per-instance overrides and a private
//! game directory.

use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};
use tauri::State;

use crate::content::Source;
use crate::error::{msg, Result};
use crate::game_options::{self, GraphicsBackend};
use crate::loaders::LoaderKind;
use crate::platform::{now_secs, Paths};
use crate::settings::Settings;
use crate::AppState;

pub(crate) mod setup;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Instance {
    pub id: String,
    pub name: String,
    pub version: String,
    #[serde(default)]
    pub loader: LoaderKind,
    #[serde(default)]
    pub loader_version: Option<String>,
    pub created: u64,
    #[serde(default)]
    pub last_played: Option<u64>,
    #[serde(default)]
    pub play_time_secs: u64,
    /// Overrides of the global settings; `None` means "use global".
    #[serde(default)]
    pub memory_mb: Option<u32>,
    #[serde(default)]
    pub java_path: Option<String>,
    #[serde(default)]
    pub jvm_args: Option<String>,
    /// Set when the instance was installed from a modpack.
    #[serde(default)]
    pub modpack: Option<ModpackRef>,
    /// Write the launcher's game settings into this instance before it launches.
    #[serde(default = "yes")]
    pub use_game_options: bool,
    /// Install the performance mods (OneClient's set: Sodium, Lithium…, or Pylon, Argentum… on
    /// Ornithe). `None`, for instances from before this was a choice, means they come with Novex
    /// Client, and always on Ornithe.
    #[serde(default)]
    pub performance_mods: Option<bool>,
    /// Current graphics preference from Minecraft or Polydium, shown on the settings screen.
    #[serde(default, skip_deserializing, skip_serializing_if = "Option::is_none")]
    pub graphics_backend: Option<GraphicsBackend>,
}

fn yes() -> bool {
    true
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ModpackRef {
    /// `None` for packs imported from a file.
    pub source: Option<Source>,
    pub project_id: Option<String>,
    pub version_id: Option<String>,
    pub version: String,
    pub icon_url: Option<String>,
}

impl Instance {
    pub fn effective_settings(&self, global: &Settings) -> Settings {
        Settings {
            max_memory_mb: self.memory_mb.unwrap_or(global.max_memory_mb),
            java_path: self.java_path.clone().or_else(|| global.java_path.clone()),
            jvm_args: self
                .jvm_args
                .clone()
                .unwrap_or_else(|| global.jvm_args.clone()),
            ..global.clone()
        }
    }
}

/// Fields the settings dialog can change.
#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InstancePatch {
    pub name: String,
    pub loader_version: Option<String>,
    pub memory_mb: Option<u32>,
    pub java_path: Option<String>,
    pub jvm_args: Option<String>,
    #[serde(default)]
    pub use_game_options: Option<bool>,
    #[serde(default)]
    pub performance_mods: Option<bool>,
    #[serde(default)]
    pub graphics_backend: Option<GraphicsBackend>,
}

pub fn dir(paths: &Paths, id: &str) -> PathBuf {
    paths.instances().join(id)
}

pub fn game_dir(paths: &Paths, id: &str) -> PathBuf {
    dir(paths, id).join("minecraft")
}

fn valid_id(id: &str) -> bool {
    !id.is_empty()
        && id
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_')
}

pub fn load(paths: &Paths, id: &str) -> Result<Instance> {
    if !valid_id(id) {
        return Err(msg("Invalid instance id."));
    }
    let bytes = std::fs::read(dir(paths, id).join("instance.json"))
        .map_err(|_| msg("Instance not found."))?;
    Ok(serde_json::from_slice(&bytes)?)
}

pub fn save(paths: &Paths, inst: &Instance) -> Result<()> {
    let d = dir(paths, &inst.id);
    std::fs::create_dir_all(&d)?;
    std::fs::write(d.join("instance.json"), serde_json::to_vec_pretty(inst)?)?;
    Ok(())
}

/// Readable folder names: "My World" → "my-world", "my-world-2", …
fn unique_id(paths: &Paths, name: &str) -> String {
    let mut base: String = name
        .to_lowercase()
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() { c } else { '-' })
        .collect();
    base = base
        .split('-')
        .filter(|s| !s.is_empty())
        .collect::<Vec<_>>()
        .join("-");
    if base.is_empty() {
        base = "instance".into();
    }
    let mut id = base.clone();
    let mut n = 2;
    while dir(paths, &id).exists() {
        id = format!("{base}-{n}");
        n += 1;
    }
    id
}

fn clean(s: Option<String>) -> Option<String> {
    s.map(|s| s.trim().to_string()).filter(|s| !s.is_empty())
}

fn copy_dir(from: &Path, to: &Path) -> std::io::Result<()> {
    std::fs::create_dir_all(to)?;
    for entry in std::fs::read_dir(from)? {
        let entry = entry?;
        let dest = to.join(entry.file_name());
        let ft = entry.file_type()?;
        if ft.is_dir() {
            copy_dir(&entry.path(), &dest)?;
        } else if ft.is_file() {
            std::fs::copy(entry.path(), dest)?;
        }
    }
    Ok(())
}

#[tauri::command]
pub fn instances_list(state: State<'_, AppState>) -> Result<Vec<Instance>> {
    let root = state.paths.instances();
    let mut list = Vec::new();
    if let Ok(entries) = std::fs::read_dir(&root) {
        for e in entries.flatten() {
            if let Some(id) = e.file_name().to_str() {
                if let Ok(mut inst) = load(&state.paths, id) {
                    inst.graphics_backend = game_options::graphics_backend(
                        &game_dir(&state.paths, &inst.id),
                        &inst.version,
                    );
                    list.push(inst);
                }
            }
        }
    }
    list.sort_by(|a, b| {
        b.last_played
            .unwrap_or(0)
            .cmp(&a.last_played.unwrap_or(0))
            .then(b.created.cmp(&a.created))
    });
    Ok(list)
}

/// Creates the instance folder and its `instance.json`.
pub fn create(
    paths: &Paths,
    name: &str,
    version: String,
    loader: LoaderKind,
    loader_version: Option<String>,
    modpack: Option<ModpackRef>,
) -> Result<Instance> {
    let name = name.trim().to_string();
    if name.is_empty() {
        return Err(msg("Give the instance a name."));
    }
    if version.is_empty() {
        return Err(msg("Pick a Minecraft version."));
    }
    let loader_version = clean(loader_version);
    if loader != LoaderKind::Vanilla && loader_version.is_none() {
        return Err(msg(format!("Pick a {} version.", loader.label())));
    }
    let inst = Instance {
        id: unique_id(paths, &name),
        name,
        version,
        loader,
        loader_version,
        created: now_secs(),
        last_played: None,
        play_time_secs: 0,
        memory_mb: None,
        java_path: None,
        jvm_args: None,
        modpack,
        use_game_options: false,
        performance_mods: None,
        graphics_backend: None,
    };
    save(paths, &inst)?;
    std::fs::create_dir_all(game_dir(paths, &inst.id))?;
    if loader != LoaderKind::Vanilla {
        std::fs::create_dir_all(game_dir(paths, &inst.id).join("mods"))?;
    }
    Ok(inst)
}

#[tauri::command]
pub fn instance_create(
    state: State<'_, AppState>,
    name: String,
    version: String,
    loader: LoaderKind,
    loader_version: Option<String>,
    performance_mods: Option<bool>,
) -> Result<Instance> {
    let mut inst = create(&state.paths, &name, version, loader, loader_version, None)?;
    if performance_mods.is_some() {
        inst.performance_mods = performance_mods;
        save(&state.paths, &inst)?;
    }
    Ok(inst)
}

#[tauri::command]
pub async fn instance_update(
    state: State<'_, AppState>,
    id: String,
    patch: InstancePatch,
) -> Result<Instance> {
    let mut inst = load(&state.paths, &id)?;
    let name = patch.name.trim();
    if name.is_empty() {
        return Err(msg("Give the instance a name."));
    }
    inst.name = name.to_string();
    if inst.loader != LoaderKind::Vanilla {
        inst.loader_version = clean(patch.loader_version).or(inst.loader_version);
    }
    inst.memory_mb = patch.memory_mb.map(|m| m.clamp(512, 65536));
    inst.java_path = clean(patch.java_path);
    inst.jvm_args = clean(patch.jvm_args);
    if let Some(v) = patch.use_game_options {
        inst.use_game_options = v;
    }
    if patch.performance_mods.is_some() {
        inst.performance_mods = patch.performance_mods;
    }
    let game = game_dir(&state.paths, &id);
    if let Some(backend) = patch.graphics_backend {
        let running = state.running.lock().await;
        if running.contains_key(&id) {
            return Err(msg("Stop the game before changing its graphics API."));
        }
        game_options::set_graphics_backend(&game, &inst.version, backend)?;
    }
    save(&state.paths, &inst)?;
    inst.graphics_backend =
        game_options::graphics_backend(&game_dir(&state.paths, &inst.id), &inst.version);
    Ok(inst)
}

#[tauri::command]
pub async fn instance_clone(state: State<'_, AppState>, id: String) -> Result<Instance> {
    let src = load(&state.paths, &id)?;
    let name = format!("{} (copy)", src.name);
    let new_id = unique_id(&state.paths, &name);
    let (from, to) = (dir(&state.paths, &id), dir(&state.paths, &new_id));
    tokio::task::spawn_blocking(move || copy_dir(&from, &to))
        .await
        .map_err(|e| msg(e.to_string()))??;
    let inst = Instance {
        id: new_id,
        name,
        created: now_secs(),
        last_played: None,
        play_time_secs: 0,
        ..src
    };
    save(&state.paths, &inst)?;
    Ok(inst)
}

#[tauri::command]
pub async fn instance_delete(state: State<'_, AppState>, id: String) -> Result<()> {
    if state.running.lock().await.contains_key(&id) {
        return Err(msg("Stop the game before deleting this instance."));
    }
    load(&state.paths, &id)?;
    std::fs::remove_dir_all(dir(&state.paths, &id))?;
    Ok(())
}

#[tauri::command]
pub fn instance_folder(
    state: State<'_, AppState>,
    id: String,
    sub: Option<String>,
) -> Result<String> {
    load(&state.paths, &id)?;
    let mut d = game_dir(&state.paths, &id);
    if let Some(sub) = sub {
        // Only the game's own folders, so the UI can't point this anywhere else.
        const KNOWN: [&str; 5] = [
            "mods",
            "resourcepacks",
            "shaderpacks",
            "saves",
            "screenshots",
        ];
        if !KNOWN.contains(&sub.as_str()) {
            return Err(msg(format!("Unknown folder: {sub}")));
        }
        d = d.join(sub);
    }
    std::fs::create_dir_all(&d)?;
    Ok(d.to_string_lossy().into_owned())
}

/// The end of the game's `logs/latest.log`, for showing the last session before this
/// launcher run streamed anything.
#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct World {
    name: String,
    path: String,
    last_played: u64,
}

/// The instance's singleplayer worlds, most recently played first.
#[tauri::command]
pub fn instance_worlds(state: State<'_, AppState>, id: String) -> Result<Vec<World>> {
    load(&state.paths, &id)?;
    let Ok(entries) = std::fs::read_dir(game_dir(&state.paths, &id).join("saves")) else {
        return Ok(Vec::new());
    };
    let mut worlds: Vec<World> = entries
        .flatten()
        .filter_map(|e| {
            let level = e.path().join("level.dat");
            let time = std::fs::metadata(level).and_then(|m| m.modified()).ok()?;
            Some(World {
                name: e.file_name().to_string_lossy().into_owned(),
                path: e.path().to_string_lossy().into_owned(),
                last_played: time
                    .duration_since(std::time::UNIX_EPOCH)
                    .map_or(0, |d| d.as_secs()),
            })
        })
        .collect();
    worlds.sort_by_key(|w| std::cmp::Reverse(w.last_played));
    Ok(worlds)
}

#[tauri::command]
pub fn instance_latest_log(state: State<'_, AppState>, id: String) -> Result<Vec<String>> {
    load(&state.paths, &id)?;
    const MAX_LINES: usize = 500;
    let path = game_dir(&state.paths, &id).join("logs").join("latest.log");
    let Ok(bytes) = std::fs::read(path) else {
        return Ok(Vec::new());
    };
    let text = String::from_utf8_lossy(&bytes);
    let lines: Vec<&str> = text.lines().collect();
    let start = lines.len().saturating_sub(MAX_LINES);
    Ok(lines[start..].iter().map(|l| l.to_string()).collect())
}
