pub mod auth;
mod backgrounds;
mod bedrock;
pub mod client;
pub mod content;
pub mod downloads;
pub mod error;
pub mod game;
pub mod game_options;
pub mod instances;
pub mod java;
pub mod loaders;
pub mod platform;
pub mod settings;
mod skins;
pub mod update;

use std::collections::HashMap;
use std::sync::atomic::AtomicBool;

use tauri::Manager;
use tokio::sync::{oneshot, Mutex};

pub struct AppState {
    pub paths: platform::Paths,
    pub http: reqwest::Client,
    pub accounts: Mutex<auth::store::AccountStore>,
    pub settings: Mutex<settings::Settings>,
    pub auth_cancel: AtomicBool,
    /// Running (or launching) instances; the sender stops the game.
    pub running: Mutex<HashMap<String, Option<oneshot::Sender<()>>>>,
    /// Process numbers for running games.
    pub monitor: game::stats::Monitor,
    /// The downloaded interface in use, if any.
    pub ui: update::ui::UiState,
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
mod glass;

pub fn run() {
    let ui = update::ui::UiState::default();
    let mut context = tauri::generate_context!();
    // Serve a verified interface update in place of the built-in files, when there is one.
    let embedded = context.set_assets(Box::new(update::ui::NoAssets));
    context.set_assets(Box::new(update::ui::BundleAssets::new(
        embedded,
        ui.clone(),
    )));

    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_updater::Builder::new().build())
        .manage(update::Pending::default())
        .setup(move |app| {
            let paths = platform::Paths::resolve(app.handle())?;
            std::fs::create_dir_all(&paths.root)?;
            update::ui::load_stored(app.handle(), &paths, &ui);
            // The window is created here rather than from the config so the interface
            // above is chosen before the page loads.
            let window = app
                .config()
                .app
                .windows
                .iter()
                .find(|w| w.label == "main")
                .cloned()
                .expect("main window in tauri.conf.json");
            tauri::WebviewWindowBuilder::from_config(app.handle(), &window)?.build()?;
            app.manage(AppState {
                ui: ui.clone(),
                http: downloads::http_client(),
                accounts: Mutex::new(auth::store::AccountStore::load(&paths.root)),
                settings: Mutex::new(settings::Settings::load(&paths)),
                auth_cancel: AtomicBool::new(false),
                running: Mutex::new(HashMap::new()),
                monitor: Default::default(),
                paths,
            });
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            glass::window_glass,
            platform::system_info,
            platform::open_path,
            auth::accounts_list,
            auth::account_select,
            auth::account_remove,
            auth::account_add_offline,
            auth::auth_start,
            auth::auth_finish,
            auth::auth_cancel,
            game::version::versions_list,
            game::launch_instance,
            game::kill_instance,
            game::running_instances,
            game::stats::instance_stats,
            game::skin::account_skin,
            skins::skin_lookup,
            skins::skin_current,
            skins::skin_library,
            skins::skin_library_add,
            skins::skin_library_remove,
            skins::skin_apply,
            skins::skin_read_file,
            skins::skin_write_file,
            game_options::game_presets_apply,
            game_options::game_template_set,
            game_options::game_template_clear,
            instances::instances_list,
            instances::instance_create,
            instances::instance_update,
            instances::instance_clone,
            instances::setup::instance_copy_setup,
            instances::instance_delete,
            loaders::loader_versions,
            instances::instance_folder,
            instances::instance_latest_log,
            instances::instance_worlds,
            settings::settings_get,
            settings::settings_set,
            backgrounds::background_get,
            backgrounds::backgrounds_folder,
            bedrock::bedrock_status,
            bedrock::bedrock_set_config,
            bedrock::bedrock_launch,
            client::client_status,
            client::client_options_get,
            client::client_option_set,
            client::client_set_enabled,
            client::instance_switch_to_ornithe,
            client::client_unsupported,
            client::client_update,
            content::content_sources,
            content::content_search,
            content::content_versions,
            content::content_install,
            content::local::content_inspect_file,
            content::local::content_import_file,
            content::content_list,
            content::content_updates,
            content::content_set_enabled,
            content::content_remove,
            content::modpack_install,
            content::modpack_import,
            update::update_info,
            update::app_update_check,
            update::app_update_install,
            update::ui::ui_update_check,
            update::ui::ui_update_install,
            update::ui::ui_boot_ok,
            update::ui::ui_reset,
        ])
        .run(context)
        .expect("error while running Novex Launcher");
}
