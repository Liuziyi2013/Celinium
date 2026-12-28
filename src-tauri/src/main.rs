#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod library;
mod media;
#[cfg(test)] mod tests;
use library::{Changes, Library, Output, Snapshot};

mod sync;
use std::{path::PathBuf, sync::Mutex};
use tauri::{Manager, State};

type AppState = Mutex<Library>;
fn locked<'a>(state: &'a State<'_, AppState>) -> Result<std::sync::MutexGuard<'a, Library>, String> {
    state.lock().map_err(|_| "本次操作异常，请重启后再试。".to_string())
}

#[tauri::command]
fn load_library(state: State<AppState>) -> Result<Snapshot, String> {
    locked(&state)?.snapshot()
}

#[tauri::command]
async fn import_files(app: tauri::AppHandle, paths: Vec<PathBuf>) -> Result<Output, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let state = app.state::<AppState>();
        let mut output = Output::default();
        for path in paths {
            locked(&state)?.import_path(&path, false, &mut output);
        }
        Ok(output)
    }).await.map_err(|_| "图片读取失败，请重试。".to_string())?
}

#[tauri::command]
async fn import_image(app:tauri::AppHandle, request:tauri::ipc::Request<'_>)->Result<Output,String>{
    let tauri::ipc::InvokeBody::Raw(data)=request.body() else{return Err("未收到图像。".into());};
    let head=request.headers().get("x-stem").and_then(|s|s.to_str().ok()).unwrap_or("");
    let name:Vec<u8>=head.as_bytes().chunks_exact(2).take(240).filter_map(|b|u8::from_str_radix(std::str::from_utf8(b).ok()?,16).ok()).collect();
    let bytes=data.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let image=media::from_bytes(bytes)?;
        let state=app.state::<AppState>();
        let mut library=locked(&state)?;
        library.insert(image,&String::from_utf8_lossy(&name))
    }).await.map_err(|_|"无法读取图片。".to_string())?
}

#[tauri::command]
async fn paste_image(app: tauri::AppHandle) -> Result<Output, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let image = media::clipboard()?;
        let state = app.state::<AppState>();
        let mut library = locked(&state)?;
        library.insert(image, "截图")
    }).await.map_err(|_| "剪贴板读取失败。".to_string())?
}

#[tauri::command]
async fn scan_inbox(app: tauri::AppHandle) -> Result<Output, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let state = app.state::<AppState>();
        let mut library = locked(&state)?;
        library.scan()
    }).await.map_err(|_| "收件箱读取失败。".to_string())?
}

#[tauri::command]
fn update_card(state: State<AppState>, name:String, changes:Changes) -> Result<(),String> {
    locked(&state)?.update(&name, changes)
}
#[tauri::command]
fn delete_card(state: State<AppState>, name:String) -> Result<(),String> {
    locked(&state)?.delete(&name)
}
#[tauri::command]
fn set_limit(state: State<AppState>, limit:u32) -> Result<(),String> {
    locked(&state)?.limit(limit)
}
#[tauri::command]
fn open_folder(state: State<AppState>, inbox:bool) -> Result<(),String> {
    let folder = locked(&state)?.folder(inbox);
    std::process::Command::new("explorer.exe").arg(folder).spawn().map_err(|e|e.to_string())?;
    Ok(())
}
#[tauri::command]
fn save_ink(state: State<AppState>, request: tauri::ipc::Request<'_>) -> Result<String,String> {
    let bytes = match request.body() {
        tauri::ipc::InvokeBody::Raw(data) => data,
        _ => return Err("没有收到笔迹数据。".into()),
    };
    let name = request.headers().get("x-card").and_then(|v| v.to_str().ok()).ok_or("缺少卡片编号。")?;
    let key=request.headers().get("x-card-key").and_then(|v|v.to_str().ok()).ok_or("缺少题图名称。")?;
    let key=key.as_bytes().chunks_exact(2).take(255).map(|b|std::str::from_utf8(b).ok().and_then(|n|u8::from_str_radix(n,16).ok())).collect::<Option<Vec<_>>>().ok_or("题图名称无效。")?;
    locked(&state)?.save_ink(std::str::from_utf8(&key).map_err(|_|"题图名称无效。")?,name,bytes)
}

fn main() {
    tauri::Builder::default()
        .setup(|app| {
            #[cfg(feature="native-test-profile")]
            let root = PathBuf::from(env!("CARGO_MANIFEST_DIR")).parent().expect("project root").join("test-output").join("native-profile");
            #[cfg(feature="native-test-profile")]
            app.asset_protocol_scope().allow_directory(&root,true)?;
            #[cfg(not(feature="native-test-profile"))]
            let root = app.path().document_dir()?.join("Celinium");
            app.manage(Mutex::new(Library::new(root)));
            app.manage(sync::Session::default());
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![load_library, import_files, import_image, paste_image, scan_inbox, update_card, delete_card, set_limit, open_folder, save_ink, sync::sync_now, sync::sync_finish, sync::sync_connection_load, sync::sync_connection_clear])
        .run(tauri::generate_context!())
        .expect("Celinium 启动失败");
}
