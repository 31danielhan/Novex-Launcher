use super::*;

fn classify(path: &Path) -> Result<ContentKind> {
    if !std::fs::symlink_metadata(path)?.is_file() {
        return Err(msg("Choose a regular Minecraft add-on file."));
    }
    let extension = path
        .extension()
        .and_then(|ext| ext.to_str())
        .unwrap_or_default()
        .to_ascii_lowercase();
    if !matches!(extension.as_str(), "jar" | "litemod" | "mrpack" | "zip") {
        return Err(msg(
            "Choose a mod, resource pack, shader pack or modpack archive.",
        ));
    }
    let archive = zip::ZipArchive::new(std::fs::File::open(path)?)
        .map_err(|_| msg("This file is not a readable archive."))?;
    if matches!(extension.as_str(), "jar" | "litemod") {
        return Ok(ContentKind::Mod);
    }
    let has_entry = |entry| archive.file_names().any(|name| name == entry);
    if has_entry("modrinth.index.json")
        || (extension == "zip" && has_entry("manifest.json") && !has_entry("pack.mcmeta"))
    {
        return Ok(ContentKind::Modpack);
    }
    if extension == "zip" {
        if has_entry("mcmod.info")
            || has_entry("fabric.mod.json")
            || has_entry("META-INF/mods.toml")
        {
            return Ok(ContentKind::Mod);
        }
        if archive
            .file_names()
            .any(|name| name.starts_with("shaders/"))
        {
            return Ok(ContentKind::Shader);
        }
        if has_entry("pack.mcmeta") {
            return Ok(ContentKind::ResourcePack);
        }
    }
    Err(msg("This archive isn't a recognized Minecraft pack."))
}

#[tauri::command]
pub async fn content_inspect_file(path: String) -> Result<ContentKind> {
    tokio::task::spawn_blocking(move || classify(Path::new(&path)))
        .await
        .map_err(|e| msg(e.to_string()))?
}

fn copy_file(paths: &Paths, inst: &Instance, from: &Path) -> Result<()> {
    let kind = classify(from)?;
    if kind == ContentKind::Modpack {
        return Err(msg("Import this modpack as a new instance."));
    }
    if kind == ContentKind::Mod && inst.loader == LoaderKind::Vanilla {
        return Err(msg("Select an instance with a mod loader to import mods."));
    }
    let name = from
        .file_name()
        .and_then(|file| file.to_str())
        .ok_or_else(|| msg("Invalid file name."))?;
    let path = content_path(paths, &inst.id, kind, name)?;
    let folder = path.parent().ok_or_else(|| msg("Invalid add-on folder."))?;
    let game = instances::game_dir(paths, &inst.id);
    std::fs::create_dir_all(folder)?;
    if !std::fs::symlink_metadata(&game)?.is_dir()
        || !std::fs::symlink_metadata(folder)?.is_dir()
        || folder.canonicalize()?.parent() != Some(game.canonicalize()?.as_path())
    {
        return Err(msg("The add-on folder must be inside the instance."));
    }
    if with_disabled(&path).exists() {
        return Err(msg("A disabled add-on with this filename already exists."));
    }
    let mut input = std::fs::File::open(from)?;
    let mut output = std::fs::OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(&path)
        .map_err(|e| {
            if e.kind() == std::io::ErrorKind::AlreadyExists {
                msg("An add-on with this filename already exists.")
            } else {
                e.into()
            }
        })?;
    if let Err(error) = std::io::copy(&mut input, &mut output) {
        drop(output);
        let _ = std::fs::remove_file(path);
        return Err(error.into());
    }
    Ok(())
}

#[tauri::command]
pub async fn content_import_file(
    state: State<'_, AppState>,
    instance_id: String,
    path: String,
) -> Result<()> {
    let running = state.running.lock().await;
    if running.contains_key(&instance_id) {
        return Err(msg("Stop the game before importing add-ons."));
    }
    let inst = instances::load(&state.paths, &instance_id)?;
    let paths = state.paths.clone();
    let result = tokio::task::spawn_blocking(move || copy_file(&paths, &inst, Path::new(&path)))
        .await
        .map_err(|e| msg(e.to_string()))?;
    drop(running);
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    #[test]
    fn recognizes_dropped_packs_and_keeps_existing_files() -> Result<()> {
        let root = std::env::temp_dir().join(format!("novex-import-test-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir(&root)?;
        let paths = Paths { root };
        let check = || -> Result<()> {
            let make_archive = |name: &str, item: &str| -> Result<PathBuf> {
                let path = paths.root.join(name);
                let mut zip = zip::ZipWriter::new(std::fs::File::create(&path)?);
                zip.start_file(item, zip::write::SimpleFileOptions::default())?;
                zip.write_all(b"{}")?;
                zip.finish()?;
                Ok(path)
            };
            let modfile = make_archive("test.jar", "fabric.mod.json")?;
            let resource = make_archive("textures.zip", "pack.mcmeta")?;
            let shader = make_archive("lighting.zip", "shaders/final.fsh")?;
            let pack = make_archive("pack.mrpack", "modrinth.index.json")?;
            assert_eq!(classify(&resource)?, ContentKind::ResourcePack);
            assert_eq!(classify(&shader)?, ContentKind::Shader);
            assert_eq!(classify(&pack)?, ContentKind::Modpack);

            let inst = instances::create(
                &paths,
                "Test",
                "1.21.11".into(),
                LoaderKind::Fabric,
                Some("loader".into()),
                None,
            )?;
            copy_file(&paths, &inst, &modfile)?;
            assert!(copy_file(&paths, &inst, &modfile).is_err());
            assert_eq!(
                std::fs::read(instances::game_dir(&paths, &inst.id).join("mods/test.jar"))?,
                std::fs::read(&modfile)?
            );
            assert!(!instances::game_dir(&paths, &inst.id)
                .join("mods/pack.mrpack")
                .exists());
            Ok(())
        };
        let result = check();
        std::fs::remove_dir_all(paths.root)?;
        result
    }
}
