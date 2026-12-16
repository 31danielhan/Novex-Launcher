use super::*;
use crate::content::{self, ContentKind, Manifest};

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CopiedSetup {
    instance: Instance,
    disabled_mods: usize,
    client_unavailable: bool,
}

struct Staging(Paths);

impl Staging {
    fn new(parent: &Path) -> std::io::Result<Self> {
        let root = parent.join(format!(".novex-setup-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir(&root)?;
        Ok(Self(Paths { root }))
    }
}

impl Drop for Staging {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0.root);
    }
}

fn copy_file_if_present(from: &Path, to: &Path) -> Result<()> {
    match std::fs::symlink_metadata(from) {
        Ok(metadata) if metadata.is_file() => {
            std::fs::copy(from, to)?;
        }
        Ok(_) => {}
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => {}
        Err(e) => return Err(e.into()),
    }
    Ok(())
}

fn snapshot(
    paths: &Paths,
    source: &Instance,
    staged: &Paths,
    target: &Instance,
    same_game: bool,
) -> Result<Vec<content::InstalledItem>> {
    let from = game_dir(paths, &source.id);
    let to = game_dir(staged, &target.id);
    for folder in ["config", "resourcepacks", "shaderpacks"] {
        if std::fs::symlink_metadata(from.join(folder)).is_ok_and(|m| m.is_dir()) {
            copy_dir(&from.join(folder), &to.join(folder))?;
        }
    }
    game_options::copy_instance_options(&from, &to, &source.version, &target.version)?;

    let mut manifest = Manifest::load(paths, &source.id);
    if same_game {
        if std::fs::symlink_metadata(from.join("mods")).is_ok_and(|m| m.is_dir()) {
            copy_dir(&from.join("mods"), &to.join("mods"))?;
        }
        copy_file_if_present(
            &dir(paths, &source.id).join("novex-companions.json"),
            &dir(staged, &target.id).join("novex-companions.json"),
        )?;
        manifest.save(staged, &target.id)?;
        return Ok(Vec::new());
    }

    manifest.items.retain(|item| item.kind != ContentKind::Mod);
    manifest.save(staged, &target.id)?;
    let mods: Vec<_> = content::list_installed(paths, &source.id)?
        .into_iter()
        .filter(|item| item.kind == ContentKind::Mod && item.file != crate::client::FILE)
        .collect();
    if !mods.is_empty() {
        std::fs::create_dir_all(to.join("mods"))?;
    }
    for item in &mods {
        let disabled = format!("{}.disabled", item.file);
        let filename = if item.enabled { &item.file } else { &disabled };
        copy_file_if_present(
            &from.join("mods").join(filename),
            &to.join("mods").join(&disabled),
        )?;
    }
    Ok(mods)
}

async fn adapt_mods(
    http: &reqwest::Client,
    staged: &Paths,
    target: &Instance,
    mods: Vec<content::InstalledItem>,
) -> Result<usize> {
    let mut manifest = Manifest::load(staged, &target.id);
    let mut disabled = 0;
    let target_mods = game_dir(staged, &target.id).join("mods");
    for item in mods.iter().filter(|item| item.enabled) {
        let (Some(source), Some(project_id)) = (item.source, item.project_id.as_deref()) else {
            disabled += 1;
            continue;
        };
        if target.loader == LoaderKind::Vanilla {
            disabled += 1;
            continue;
        }
        if !manifest
            .items
            .iter()
            .any(|m| m.source == source && m.project_id == project_id)
        {
            // Install the project and all required dependencies in isolation. A failed attempt
            // leaves the original disabled copy in place and contributes no active jars.
            let attempt = Staging::new(&staged.root)?;
            if content::install(
                http,
                &attempt.0,
                target,
                source,
                project_id,
                ContentKind::Mod,
                None,
            )
            .await
            .is_err()
            {
                disabled += 1;
                continue;
            }
            let downloaded = Manifest::load(&attempt.0, &target.id);
            let attempt_mods = game_dir(&attempt.0, &target.id).join("mods");
            for file in downloaded.items {
                if manifest
                    .items
                    .iter()
                    .any(|m| m.source == file.source && m.project_id == file.project_id)
                {
                    continue;
                }
                // Refuse collisions between unrelated projects' filenames.
                let destination = target_mods.join(&file.file);
                if destination.exists() {
                    return Err(msg(format!("Two mods use the filename {}.", file.file)));
                }
                std::fs::copy(attempt_mods.join(&file.file), destination)?;
                manifest.upsert(file);
            }
        }
        let backup = target_mods.join(format!("{}.disabled", item.file));
        if backup.is_file() {
            std::fs::remove_file(backup)?;
        }
    }
    manifest.save(staged, &target.id)?;
    Ok(disabled)
}

#[tauri::command]
pub async fn instance_copy_setup(
    state: State<'_, AppState>,
    source_id: String,
    name: String,
    version: String,
    loader: LoaderKind,
    loader_version: Option<String>,
) -> Result<CopiedSetup> {
    let running = state.running.lock().await;
    if running.contains_key(&source_id) {
        return Err(msg("Stop the source game before copying its setup."));
    }
    let source = load(&state.paths, &source_id)?;
    let had_client = crate::client::enabled(&state.paths, &source_id);
    let same_game = source.version == version && source.loader == loader;
    std::fs::create_dir_all(state.paths.instances())?;
    let stage = Staging::new(&state.paths.instances())?;
    let paths = state.paths.clone();
    let (stage, mut target, mods) = tokio::task::spawn_blocking(move || {
        let mut target = create(
            &stage.0,
            &name,
            version,
            loader,
            loader_version,
            if same_game {
                source.modpack.clone()
            } else {
                None
            },
        )?;
        target.memory_mb = source.memory_mb;
        target.java_path = source.java_path.clone();
        target.jvm_args = source.jvm_args.clone();
        target.use_game_options = source.use_game_options;
        target.performance_mods = source.performance_mods;
        let mods = snapshot(&paths, &source, &stage.0, &target, same_game)?;
        Ok::<_, crate::error::Error>((stage, target, mods))
    })
    .await
    .map_err(|e| msg(e.to_string()))??;
    drop(running);

    let disabled_mods = adapt_mods(&state.http, &stage.0, &target, mods).await?;
    let client_unavailable =
        had_client && !same_game && !crate::client::write_bundled_jar(&stage.0, &target)?;
    let staged_instance = dir(&stage.0, &target.id);
    target.id = unique_id(&state.paths, &target.name);
    std::fs::write(
        staged_instance.join("instance.json"),
        serde_json::to_vec_pretty(&target)?,
    )?;
    // Publish only after copying and compatibility checks have finished.
    std::fs::rename(staged_instance, dir(&state.paths, &target.id))?;
    Ok(CopiedSetup {
        instance: target,
        disabled_mods,
        client_unavailable,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn snapshots_copy_settings_without_worlds_and_disable_unverified_mods() -> Result<()> {
        let source_root = Staging::new(&std::env::temp_dir())?;
        let target_root = Staging::new(&std::env::temp_dir())?;
        let paths = &source_root.0;
        let staged = &target_root.0;
        let source = create(
            paths,
            "Original",
            "1.21.11".into(),
            LoaderKind::Fabric,
            Some("0.18.0".into()),
            None,
        )?;
        let from = game_dir(paths, &source.id);
        std::fs::write(from.join("mods/example.jar"), b"example")?;
        std::fs::write(from.join("mods/off.jar.disabled"), b"off")?;
        std::fs::create_dir(from.join("saves"))?;
        std::fs::create_dir(from.join("config"))?;
        std::fs::write(from.join("config/novex-client.json"), b"{}")?;
        std::fs::write(
            from.join("options.txt"),
            b"fov:0.5\nkey_key.jump:key.keyboard.space\n",
        )?;

        let same = create(
            staged,
            "Same",
            source.version.clone(),
            source.loader,
            source.loader_version.clone(),
            None,
        )?;
        assert!(snapshot(paths, &source, staged, &same, true)?.is_empty());
        let same_game = game_dir(staged, &same.id);
        assert!(same_game.join("mods/example.jar").is_file());
        assert!(same_game.join("mods/off.jar.disabled").is_file());
        assert!(same_game.join("config/novex-client.json").is_file());
        assert!(!same_game.join("saves").exists());

        let changed = create(
            staged,
            "Changed",
            "1.8.9".into(),
            LoaderKind::Forge,
            Some("legacy".into()),
            None,
        )?;
        assert_eq!(snapshot(paths, &source, staged, &changed, false)?.len(), 2);
        let new_game = game_dir(staged, &changed.id);
        assert!(!new_game.join("mods/example.jar").exists());
        assert!(new_game.join("mods/example.jar.disabled").is_file());
        assert_eq!(
            std::fs::read_to_string(new_game.join("options.txt"))?,
            "fov:0.5\n"
        );
        assert!(from.join("mods/example.jar").is_file());
        Ok(())
    }
}
