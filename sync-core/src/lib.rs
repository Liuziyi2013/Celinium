//! Shared Celinium file synchronization for desktop and Android.

mod remote;
use serde::{Deserialize, Serialize};

type Result<T> = std::result::Result<T, String>;

#[derive(Deserialize, Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct Connection {
    pub address: String,
    pub username: String,
    pub password: String,
    #[serde(default)]
    pub allow_plain: bool,
}

mod model;
mod server;
#[cfg(test)]
mod tests;

#[cfg(target_os = "android")]
mod android;
pub use model::{Cursor, Fields, Progress};
use model::{Index, Local, Records, DAMAGED, INVALID};
pub use remote::supports_protocol;
use remote::Remote;
use sha2::{Digest, Sha256};
use std::{
    collections::BTreeSet,
    fs::{self, File},
    io::{self, Read, Write},
    path::{Path, PathBuf},
};
const MAX_PHOTO: u64 = 64 * 1024 * 1024;
const MAX_INK: u64 = 160 * 1024 * 1024;
const MAX_INDEX: u64 = 64 * 1024 * 1024;
const LOCAL: &str = "无法读取本机题库，请检查图片是否完整以及剩余空间。";
const BUSY: &str = "同步期间题库有变化，请再同步一次。";
const DIFFERENT: &str = "服务器的题库已更换或被回退，已暂停同步。请核对服务器目录。";

fn hex(bytes: &[u8]) -> String {
    let mut out = String::with_capacity(bytes.len() * 2);
    for b in bytes {
        use std::fmt::Write as _;
        let _ = write!(out, "{b:02x}");
    }
    out
}
pub fn digest(bytes: &[u8]) -> String {
    hex(&Sha256::digest(bytes))
}
fn file_hash(p: &Path, limit: u64) -> Result<String> {
    let meta = p.symlink_metadata().map_err(|_| LOCAL)?;
    if !meta.is_file() || !(1..=limit).contains(&meta.len()) {
        return Err(LOCAL.into());
    }
    let mut sha = Sha256::new();
    let mut file = File::open(p).map_err(|_| LOCAL)?.take(limit + 1);
    let mut buf = [0u8; 65536];
    let mut n = 0u64;
    loop {
        let read = file.read(&mut buf).map_err(|_| LOCAL)?;
        if read == 0 {
            break;
        }
        sha.update(&buf[..read]);
        n += read as u64;
    }
    if n != meta.len() {
        return Err(BUSY.into());
    }
    Ok(hex(&sha.finalize()))
}
fn photo_file(root: &Path, name: &str) -> PathBuf {
    root.join("图库").join(name)
}
fn ink_file(root: &Path, name: &str) -> PathBuf {
    root.join("过程图").join(name)
}
fn read_local(file: &Path) -> Result<Vec<u8>> {
    if fs::metadata(file).map_err(|_| LOCAL)?.len() > MAX_INDEX {
        return Err(INVALID.into());
    }
    fs::read(file).map_err(|_| LOCAL.into())
}

#[derive(Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Options {
    #[serde(default)]
    pub resolution: String,
    #[serde(default)]
    pub token: String,
    #[serde(default)]
    pub library: String,
}
#[derive(Serialize, Deserialize, Debug, Default, Clone)]
#[serde(rename_all = "camelCase")]
pub struct Report {
    pub library: String,
    pub created: bool,
    pub version: u64,
    pub uploaded: usize,
    pub downloaded: usize,
    pub removed: usize,
    pub conflicts: Vec<String>,
    pub token: String,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Change {
    pub key: Option<String>,
    pub name: String,
    pub photo: String,
    pub ink: Option<String>,
    pub replace_ink: bool,
    #[serde(flatten)]
    pub fields: Fields,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Plan {
    pub report: Report,
    pub expected: String,
    pub cursor: Option<Cursor>,
    pub changes: Vec<Change>,
    pub remove: Vec<String>,
}
impl Plan {
    pub fn verify(&self, root: &Path) -> Result<()> {
        if digest(&read_local(&root.join("state.json"))?) != self.expected {
            return Err(BUSY.into());
        }
        Ok(())
    }
}
/// Prepare an exchange in a private, empty directory. The caller owns the
/// library lock for the final compare-and-apply only, never during network I/O.
pub fn prepare(root: &Path, temp: &Path, c: &Connection, options: Options) -> Result<Plan> {
    let mut remote = remote::open(c)?;
    exchange(root, temp, &mut *remote, options)
}

/// Advance the device cursor only after its state and images have been saved.
pub fn save_cursor(root: &Path, cursor: &Cursor) -> Result<()> {
    let bytes = serde_json::to_vec(cursor).map_err(|_| INVALID)?;
    let mut file = tempfile::NamedTempFile::new_in(root).map_err(|_| LOCAL)?;
    file.write_all(&bytes).map_err(|_| LOCAL)?;
    file.as_file().sync_all().map_err(|_| LOCAL)?;
    file.persist(root.join("sync.json")).map_err(|_| LOCAL)?;
    Ok(())
}

fn modifications(from: &Records, to: &Records) -> usize {
    to.iter()
        .filter(|(k, r)| {
            from.get(*k)
                .is_none_or(|old| old.fields != r.fields || old.ink != r.ink || old.name != r.name)
        })
        .count()
}
/// A server filename is a suggestion for a newly downloaded photo. Local keys
/// stay stable, including when two devices imported different photos of the same name.
fn occupied_names(root: &Path, cards: &Records) -> Result<BTreeSet<String>> {
    let mut used: BTreeSet<_> = cards.values().map(|c| c.name.to_lowercase()).collect();
    for dir in ["图库", "缩略图", "过程图"] {
        let entries = match fs::read_dir(root.join(dir)) {
            Ok(entries) => entries,
            Err(e) if e.kind() == io::ErrorKind::NotFound => continue,
            Err(_) => return Err(LOCAL.into()),
        };
        for item in entries {
            let name = item
                .map_err(|_| LOCAL)?
                .file_name()
                .to_string_lossy()
                .to_lowercase();
            if dir == "图库" {
                used.insert(name);
            } else if let Some(key) = name.strip_suffix(".png") {
                used.insert(key.to_owned());
            }
        }
    }
    Ok(used)
}
fn exchange(root: &Path, temp: &Path, remote: &mut dyn Remote, opt: Options) -> Result<Plan> {
    let local = Local::load(root)?;
    let head = server::connect(remote, &opt.library)?;
    let id = &head.id;
    let (latest, mut sha) = server::read(remote, id, head.version)?;
    let common = local.cursor.as_ref().filter(|c| &c.library == id);
    let earlier;
    let empty = Records::new();
    let base = match common {
        None => &empty,
        Some(c) if c.version > head.version => return Err(DIFFERENT.into()),
        Some(c) if c.version == head.version => {
            if c.digest != sha {
                return Err(DIFFERENT.into());
            }
            &latest.cards
        }
        Some(c) => {
            let (index, old_sha) = server::read(remote, id, c.version)?;
            if c.digest != old_sha {
                return Err(DIFFERENT.into());
            }
            earlier = index;
            &earlier.cards
        }
    };
    let merged = model::merge(base, &local.cards, &latest.cards, opt.resolution == "local")?;
    let mut plan = Plan {
        expected: local.state_hash.clone(),
        cursor: None,
        changes: vec![],
        remove: vec![],
        report: Report {
            library: id.clone(),
            created: head.created,
            version: head.version,
            ..Default::default()
        },
    };
    let token = digest(format!("{}:{id}:{}:{sha}", local.state_hash, head.version).as_bytes());
    if !merged.conflicts.is_empty()
        && !(opt.token == token && matches!(opt.resolution.as_str(), "local" | "remote"))
    {
        plan.report.conflicts = merged.conflicts;
        plan.report.token = token;
        return Ok(plan);
    }
    let records = merged.records;
    for (key, card) in &local.cards {
        if !records.contains_key(key) {
            plan.remove.push(card.name.clone());
        }
    }
    plan.report.removed = plan.remove.len();
    let mut occupied = None;
    let requested = records.values().map(|r| r.name.to_lowercase()).collect();
    for (key, card) in &records {
        let old = local.cards.get(key);
        let replace_ink = old.and_then(|r| r.ink.as_ref()) != card.ink.as_ref();
        if !replace_ink && old.is_some_and(|r| r.fields == card.fields) {
            continue;
        }
        let name = if let Some(old) = old {
            old.name.clone()
        } else {
            let used = match occupied.as_mut() {
                Some(names) => names,
                None => occupied.insert(occupied_names(root, &local.cards)?),
            };
            let name = model::reserve_name(&card.name, used, &requested)?;
            server::download(remote, temp, &card.photo, MAX_PHOTO)?;
            name
        };
        if let Some(b) = card.ink.as_ref().filter(|_| replace_ink) {
            server::download(remote, temp, b, MAX_INK)?;
        }
        plan.changes.push(Change {
            key: old.map(|r| r.name.clone()),
            name,
            photo: key.clone(),
            ink: card.ink.as_ref().map(|b| b.id.clone()),
            replace_ink,
            fields: card.fields.clone(),
        });
    }
    plan.report.downloaded = plan.changes.len();
    plan.report.uploaded = modifications(&latest.cards, &records)
        + latest
            .cards
            .keys()
            .filter(|k| !records.contains_key(*k))
            .count();
    if plan.report.uploaded > 0 {
        let mut next = Index {
            library: id.clone(),
            version: head.version + 1,
            cards: records,
        };
        sha = server::commit(remote, root, &local, &mut next)?;
        plan.report.version = next.version;
    }
    let cursor = Cursor {
        library: id.clone(),
        version: plan.report.version,
        digest: sha,
    };
    if common != Some(&cursor) || !plan.changes.is_empty() || !plan.remove.is_empty() {
        plan.cursor = Some(cursor);
    }
    plan.verify(root)?;
    Ok(plan)
}
