use super::{locked, AppState};
use celinium_sync::{Connection, Options, Plan, Report};
use serde::{Deserialize, Serialize};
use std::{fs, path::Path, sync::Mutex};
use tauri::{Manager, State};

/// Protect the local connection with the current Windows user's DPAPI key.
pub(super) fn protect(bytes: &[u8]) -> Result<Vec<u8>, String> {
    use windows_sys::Win32::Foundation::LocalFree;
    use windows_sys::Win32::Security::Cryptography::{
        CryptProtectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
    };
    let input = CRYPT_INTEGER_BLOB {
        cbData: bytes.len().try_into().map_err(|_| "连接设置过长。")?,
        pbData: bytes.as_ptr() as *mut u8,
    };
    let mut output = CRYPT_INTEGER_BLOB::default();
    if unsafe {
        CryptProtectData(
            &input,
            std::ptr::null(),
            std::ptr::null(),
            std::ptr::null(),
            std::ptr::null(),
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut output,
        )
    } == 0
    {
        return Err("Windows 无法保护本机同步凭据。".into());
    }
    let result =
        unsafe { std::slice::from_raw_parts(output.pbData, output.cbData as usize).to_vec() };
    unsafe {
        LocalFree(output.pbData as *mut core::ffi::c_void);
    }
    Ok(result)
}
pub(super) fn unprotect(bytes: &[u8]) -> Result<Vec<u8>, String> {
    use windows_sys::Win32::Foundation::LocalFree;
    use windows_sys::Win32::Security::Cryptography::{
        CryptUnprotectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
    };
    let input = CRYPT_INTEGER_BLOB {
        cbData: bytes.len().try_into().map_err(|_| "连接设置过长。")?,
        pbData: bytes.as_ptr() as *mut u8,
    };
    let mut output = CRYPT_INTEGER_BLOB::default();
    if unsafe {
        CryptUnprotectData(
            &input,
            std::ptr::null_mut(),
            std::ptr::null(),
            std::ptr::null(),
            std::ptr::null(),
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut output,
        )
    } == 0
    {
        return Err("本机同步凭据无法解密，请重新连接。".into());
    }
    let result =
        unsafe { std::slice::from_raw_parts(output.pbData, output.cbData as usize).to_vec() };
    unsafe {
        LocalFree(output.pbData as *mut core::ffi::c_void);
    }
    Ok(result)
}
const SYNC_AUTH: &str = ".sync-connection.dpapi";
const BUSY: &str = "正在同步，请稍后再试。";
const INVALID: &str = "本机同步设置损坏，请重新连接。";

#[derive(Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
struct Saved {
    address: String,
    username: String,
    password: String,
    #[serde(default)]
    allow_plain: bool,
    #[serde(default)]
    library: String,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(super) struct PublicConnection {
    address: String,
    username: String,
    allow_plain: bool,
    library: String,
    has_password: bool,
}
impl Saved {
    fn public(self) -> PublicConnection {
        PublicConnection {
            address: self.address,
            username: self.username,
            allow_plain: self.allow_plain,
            library: self.library,
            has_password: !self.password.is_empty(),
        }
    }
    fn load(root: &Path) -> Result<Option<Self>, String> {
        let path = root.join(SYNC_AUTH);
        let metadata = match path.symlink_metadata() {
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(None),
            Err(_) => return Err("无法读取本机同步设置。".into()),
            Ok(metadata) => metadata,
        };
        if !metadata.is_file() || metadata.len() > 1024 * 1024 {
            return Err(INVALID.into());
        }
        let encrypted = fs::read(path).map_err(|_| "无法读取本机同步设置。")?;
        let saved: Self = serde_json::from_slice(&unprotect(&encrypted)?).map_err(|_| INVALID)?;
        Ok(celinium_sync::supports_protocol(&saved.address).then_some(saved))
    }
    fn save(&self, root: &Path) -> Result<(), String> {
        let json = serde_json::to_vec(self).map_err(|_| "无法保存同步设置。")?;
        super::library::save_private(root, SYNC_AUTH, &protect(&json)?)
    }
}
#[tauri::command]
pub(super) fn sync_connection_load(
    state: State<AppState>,
) -> Result<Option<PublicConnection>, String> {
    let root = locked(&state)?.sync_root()?;
    Ok(Saved::load(&root)?.map(Saved::public))
}
#[tauri::command]
pub(super) fn sync_connection_clear(
    state: State<AppState>,
    session: State<Session>,
) -> Result<(), String> {
    let mut slot = session.try_lock().map_err(|_| BUSY)?;
    slot.pending = None;
    let root = locked(&state)?.sync_root()?;
    match fs::remove_file(root.join(SYNC_AUTH)) {
        Ok(()) => Ok(()),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(()),
        Err(_) => Err("无法移除本机同步凭据。".into()),
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub(super) struct Request {
    address: String,
    username: String,
    allow_plain: bool,
    // None means reuse credentials. Empty is an explicitly empty password.
    password: Option<String>,
}
impl Request {
    fn resolve(self, root: &Path, library: &str) -> Result<Connection, String> {
        let password = match self.password {
            Some(password) => password,
            None => {
                Saved::load(root)?
                    .filter(|s| {
                        s.address == self.address
                            && s.username == self.username
                            && s.library == library
                            && s.allow_plain == self.allow_plain
                    })
                    .ok_or("服务器或账号已变化，请重新输入密码。")?
                    .password
            }
        };
        Ok(Connection {
            address: self.address,
            username: self.username,
            password,
            allow_plain: self.allow_plain,
        })
    }
}
struct Pending {
    plan: Plan,
    temp: tempfile::TempDir,
    save: Option<Saved>,
}
#[derive(Default)]
pub(super) struct Exchange {
    ticket: u64,
    pending: Option<Pending>,
}
pub(super) type Session = Mutex<Exchange>;
#[derive(Serialize)]
pub(super) struct Prepared {
    ticket: u64,
    report: Report,
}

/// Keep the library usable during network I/O. Once the result arrives the
/// frontend can defer applying it if the user has begun editing in the meantime.
#[tauri::command]
pub(super) async fn sync_now(
    app: tauri::AppHandle,
    connection: Request,
    options: Options,
) -> Result<Prepared, String> {
    tauri::async_runtime::spawn_blocking(move || -> Result<_, String> {
        let session = app.state::<Session>();
        let mut slot = session.try_lock().map_err(|_| BUSY)?;
        slot.pending = None;
        let root = locked(&app.state::<AppState>())?.sync_root()?;
        let save_password = connection.password.is_some();
        let connection = connection.resolve(&root, &options.library)?;
        let temp = tempfile::Builder::new()
            .prefix(".sync-work-")
            .tempdir_in(&root)
            .map_err(|_| "无法准备同步临时目录，请检查剩余空间。")?;
        let plan = celinium_sync::prepare(&root, temp.path(), &connection, options)?;
        let report = plan.report.clone();
        slot.ticket = slot.ticket.wrapping_add(1);
        if report.conflicts.is_empty() {
            let save = save_password.then(|| Saved {
                address: connection.address,
                username: connection.username,
                password: connection.password,
                allow_plain: connection.allow_plain,
                library: report.library.clone(),
            });
            slot.pending = Some(Pending { plan, temp, save });
        }
        Ok(Prepared {
            ticket: slot.ticket,
            report,
        })
    })
    .await
    .map_err(|_| "同步任务意外中断，请重试。".to_string())?
}
#[tauri::command]
pub(super) async fn sync_finish(
    app: tauri::AppHandle,
    ticket: u64,
    accept: bool,
) -> Result<Option<String>, String> {
    tauri::async_runtime::spawn_blocking(move || -> Result<_, String> {
        let session = app.state::<Session>();
        let mut slot = session.try_lock().map_err(|_| BUSY)?;
        if ticket != slot.ticket {
            return Err("同步状态已更新，请重新同步。".into());
        }
        let pending = slot.pending.take().ok_or("同步任务已结束。")?;
        if !accept {
            return Ok(None);
        }
        let state = app.state::<AppState>();
        let mut library = locked(&state)?;
        let root = library.sync_root()?;
        library.apply_sync(&pending.plan, pending.temp.path())?;
        Ok(pending.save.and_then(|s| s.save(&root).err()))
    })
    .await
    .map_err(|_| "写入同步结果时意外中断，请重试。".to_string())?
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn credentials_stay_native_and_are_bound_to_the_saved_endpoint() {
        let tmp = tempfile::tempdir().unwrap();
        let value = Saved {
            address: "https://nas/dav".into(),
            username: "reader".into(),
            password: "only-local".into(),
            allow_plain: false,
            library: "1".repeat(32),
        };
        value.save(tmp.path()).unwrap();
        let public =
            serde_json::to_value(Saved::load(tmp.path()).unwrap().unwrap().public()).unwrap();
        assert!(public.get("password").is_none());
        assert_eq!(public["hasPassword"], true);
        let request = |address: &str| Request {
            address: address.into(),
            username: value.username.clone(),
            allow_plain: false,
            password: None,
        };
        assert!(request("https://another/dav")
            .resolve(tmp.path(), &value.library)
            .is_err());
        assert!(request(&value.address)
            .resolve(tmp.path(), "new-library")
            .is_err());
        assert_eq!(
            request(&value.address)
                .resolve(tmp.path(), &value.library)
                .unwrap()
                .password,
            value.password
        );
        let obsolete = Saved {
            address: "obsolete://nas/old".into(),
            allow_plain: true,
            ..value
        };
        obsolete.save(tmp.path()).unwrap();
        assert!(Saved::load(tmp.path()).unwrap().is_none());
    }
}
