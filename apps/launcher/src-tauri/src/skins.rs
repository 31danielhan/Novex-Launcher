//! The Skins page: a library of saved skins, looking up any player's skin, and putting a skin on
//! the active account.
//!
//! - A Microsoft account's skin is uploaded to its Minecraft profile through Mojang's API, so it
//!   shows everywhere, for everyone.
//! - An offline account has no profile, so its skin is kept here (`skins/offline/<uuid>.png`) and
//!   handed to the game before each launch, where Novex Client puts it on the player.
//!
//! Skins travel to and from the UI as base64 PNGs.

use base64::{engine::general_purpose::STANDARD as B64, Engine};
use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};
use tauri::State;

use crate::auth::store::AccountKind;
use crate::error::{msg, Result};
use crate::AppState;

const UPLOAD: &str = "https://api.minecraftservices.com/minecraft/profile/skins";

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SkinEntry {
    pub id: String,
    pub name: String,
    pub slim: bool,
    pub added: u64,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Skin {
    /// Base64 PNG.
    pub png: String,
    pub slim: bool,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LibrarySkin {
    #[serde(flatten)]
    pub entry: SkinEntry,
    pub png: String,
}

fn library_dir(state: &AppState) -> PathBuf {
    state.paths.root.join("skins").join("library")
}

fn offline_dir(root: &Path) -> PathBuf {
    root.join("skins").join("offline")
}

fn read_index(dir: &Path) -> Vec<SkinEntry> {
    std::fs::read(dir.join("library.json"))
        .ok()
        .and_then(|b| serde_json::from_slice(&b).ok())
        .unwrap_or_default()
}

fn write_index(dir: &Path, entries: &[SkinEntry]) -> Result<()> {
    std::fs::create_dir_all(dir)?;
    std::fs::write(
        dir.join("library.json"),
        serde_json::to_vec_pretty(entries)?,
    )?;
    Ok(())
}

/// A skin's PNG from base64, checked: a PNG of 64x64, or the old 64x32 layout.
pub fn decode(png: &str) -> Result<Vec<u8>> {
    let bytes = B64
        .decode(png.trim())
        .map_err(|_| msg("That skin isn't a valid image."))?;
    let size = |at: usize| {
        bytes
            .get(at..at + 4)
            .map(|b| u32::from_be_bytes([b[0], b[1], b[2], b[3]]))
    };
    if !bytes.starts_with(b"\x89PNG\r\n\x1a\n") {
        return Err(msg("Skins must be PNG images."));
    }
    match (size(16), size(20)) {
        (Some(64), Some(64)) | (Some(64), Some(32)) => Ok(bytes),
        (Some(w), Some(h)) => Err(msg(format!(
            "Skins must be 64×64 pixels (or the old 64×32); this one is {w}×{h}."
        ))),
        _ => Err(msg("That skin isn't a valid image.")),
    }
}

fn now() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

/// The skin an offline account has been given here, if any.
pub fn offline_skin(root: &Path, uuid: &str) -> Option<(Vec<u8>, bool)> {
    let dir = offline_dir(root);
    let png = std::fs::read(dir.join(format!("{uuid}.png"))).ok()?;
    let slim =
        std::fs::read_to_string(dir.join(format!("{uuid}.txt"))).is_ok_and(|s| s.trim() == "slim");
    Some((png, slim))
}

/// A player's current skin, by name.
#[tauri::command]
pub async fn skin_lookup(state: State<'_, AppState>, name: String) -> Result<Option<Skin>> {
    let name = name.trim();
    if name.is_empty()
        || name.len() > 16
        || !name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
    {
        return Err(msg("Enter a Minecraft player name."));
    }
    let found = crate::game::skin::fetch_skin(&state.http, name)
        .await
        .map_err(|e| msg(format!("Couldn't reach Mojang: {e}")))?;
    Ok(found.map(|(png, slim)| Skin {
        png: B64.encode(png),
        slim,
    }))
}

/// The active account's skin: an offline account's own one if it has been given one here,
/// otherwise the skin of the Minecraft player with its name.
#[tauri::command]
pub async fn skin_current(state: State<'_, AppState>) -> Result<Option<Skin>> {
    let (uuid, name, kind) = {
        let store = state.accounts.lock().await;
        let Some(acc) = store.active() else {
            return Ok(None);
        };
        (
            acc.account.uuid.clone(),
            acc.account.name.clone(),
            acc.account.kind,
        )
    };
    if kind == AccountKind::Offline {
        if let Some((png, slim)) = offline_skin(&state.paths.root, &uuid) {
            return Ok(Some(Skin {
                png: B64.encode(png),
                slim,
            }));
        }
    }
    let found = crate::game::skin::fetch_skin(&state.http, &name)
        .await
        .unwrap_or(None);
    Ok(found.map(|(png, slim)| Skin {
        png: B64.encode(png),
        slim,
    }))
}

#[tauri::command]
pub fn skin_library(state: State<'_, AppState>) -> Vec<LibrarySkin> {
    let dir = library_dir(&state);
    let mut out: Vec<LibrarySkin> = read_index(&dir)
        .into_iter()
        .filter_map(|entry| {
            let png = std::fs::read(dir.join(format!("{}.png", entry.id))).ok()?;
            Some(LibrarySkin {
                entry,
                png: B64.encode(png),
            })
        })
        .collect();
    out.sort_by_key(|a| std::cmp::Reverse(a.entry.added));
    out
}

#[tauri::command]
pub fn skin_library_add(
    state: State<'_, AppState>,
    name: String,
    png: String,
    slim: bool,
) -> Result<SkinEntry> {
    let bytes = decode(&png)?;
    let dir = library_dir(&state);
    std::fs::create_dir_all(&dir)?;
    let entry = SkinEntry {
        id: uuid::Uuid::new_v4().simple().to_string(),
        name: {
            let n = name.trim();
            if n.is_empty() { "Skin" } else { n }
                .chars()
                .take(40)
                .collect()
        },
        slim,
        added: now(),
    };
    std::fs::write(dir.join(format!("{}.png", entry.id)), bytes)?;
    let mut index = read_index(&dir);
    index.push(entry.clone());
    write_index(&dir, &index)?;
    Ok(entry)
}

#[tauri::command]
pub fn skin_library_remove(state: State<'_, AppState>, id: String) -> Result<()> {
    if !id.chars().all(|c| c.is_ascii_hexdigit()) {
        return Err(msg("Unknown skin."));
    }
    let dir = library_dir(&state);
    let mut index = read_index(&dir);
    index.retain(|e| e.id != id);
    write_index(&dir, &index)?;
    let _ = std::fs::remove_file(dir.join(format!("{id}.png")));
    Ok(())
}

/// Puts a skin on the active account. Returns what happened, for the UI.
#[tauri::command]
pub async fn skin_apply(state: State<'_, AppState>, png: String, slim: bool) -> Result<String> {
    let bytes = decode(&png)?;
    let (uuid, name, kind) = {
        let store = state.accounts.lock().await;
        let acc = store.active().ok_or_else(|| msg("Add an account first."))?;
        (
            acc.account.uuid.clone(),
            acc.account.name.clone(),
            acc.account.kind,
        )
    };

    if kind == AccountKind::Offline {
        let dir = offline_dir(&state.paths.root);
        std::fs::create_dir_all(&dir)?;
        std::fs::write(dir.join(format!("{uuid}.png")), &bytes)?;
        std::fs::write(
            dir.join(format!("{uuid}.txt")),
            if slim { "slim" } else { "wide" },
        )?;
        return Ok(format!(
            "{name} will wear this skin the next time the game starts (with Novex Client on)."
        ));
    }

    let creds = crate::auth::credentials(&state).await?;
    let form = reqwest::multipart::Form::new()
        .text("variant", if slim { "slim" } else { "classic" })
        .part(
            "file",
            reqwest::multipart::Part::bytes(bytes)
                .file_name("skin.png")
                .mime_str("image/png")
                .map_err(|e| msg(e.to_string()))?,
        );
    let response = state
        .http
        .post(UPLOAD)
        .bearer_auth(&creds.access_token)
        .multipart(form)
        .send()
        .await?;
    match response.status().as_u16() {
        200..=299 => Ok(format!(
            "{name}'s skin is updated. Other players see it the next time you join a server."
        )),
        401 => Err(msg(
            "Your sign-in has expired. Sign in to this account again.",
        )),
        429 => Err(msg(
            "Mojang is limiting skin changes. Wait a minute and try again.",
        )),
        400 => Err(msg(
            "Mojang didn't accept that skin. Check that it's a 64×64 PNG.",
        )),
        code => Err(msg(format!(
            "Mojang couldn't change the skin (error {code})."
        ))),
    }
}

/// Reads a skin file the player picked, for the editor or to apply.
#[tauri::command]
pub fn skin_read_file(path: String) -> Result<String> {
    let bytes = std::fs::read(&path).map_err(|e| msg(format!("Couldn't open that file: {e}")))?;
    let png = B64.encode(&bytes);
    decode(&png)?;
    Ok(png)
}

/// Saves a skin to a file the player picked.
#[tauri::command]
pub fn skin_write_file(path: String, png: String) -> Result<()> {
    let bytes = decode(&png)?;
    std::fs::write(&path, bytes).map_err(|e| msg(format!("Couldn't save the skin: {e}")))?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn png(w: u32, h: u32) -> String {
        let mut b = b"\x89PNG\r\n\x1a\n\0\0\0\x0dIHDR".to_vec();
        b.extend(w.to_be_bytes());
        b.extend(h.to_be_bytes());
        B64.encode(b)
    }

    #[test]
    fn only_skin_sized_pngs_pass() {
        assert!(decode(&png(64, 64)).is_ok());
        assert!(decode(&png(64, 32)).is_ok());
        assert!(decode(&png(128, 128)).is_err());
        assert!(decode(&B64.encode(b"GIF89a")).is_err());
        assert!(decode("not base64!").is_err());
    }
}
