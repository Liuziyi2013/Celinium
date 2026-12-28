use super::*;
use uuid::Uuid;
const DIR: &str = "Celinium";
const CONFIG: &str = "Celinium/config.json";
const BAD_CONFIG: &str = "服务器上的 Celinium 配置缺失、损坏或版本不兼容，已保留原文件。";
const RACE: &str = "另一台设备正在更新题库，请稍后再同步。";

#[derive(Serialize, Deserialize)]
struct Config {
    format: String,
    version: u32,
    library: String,
}
pub(super) struct Head {
    pub id: String,
    pub version: u64,
    pub created: bool,
}
fn nonce() -> String {
    Uuid::new_v4().simple().to_string()
}
fn get(remote: &mut dyn Remote, path: &str, limit: u64) -> Result<Vec<u8>> {
    let mut bytes = vec![];
    remote.read(path, &mut bytes, limit)?;
    Ok(bytes)
}
fn put(remote: &mut dyn Remote, name: &str, mut bytes: &[u8]) -> Result<()> {
    let n = bytes.len() as u64;
    remote.write(name, &mut bytes, n)
}
fn read_config(remote: &mut dyn Remote) -> Result<String> {
    let config: Config =
        serde_json::from_slice(&get(remote, CONFIG, 16384)?).map_err(|_| BAD_CONFIG)?;
    if config.format != "Celinium"
        || config.version != 1
        || config.library.len() != 32
        || !config.library.bytes().all(|b| b.is_ascii_hexdigit())
    {
        return Err(BAD_CONFIG.into());
    }
    Ok(config.library)
}
pub(super) fn connect(remote: &mut dyn Remote, pinned: &str) -> Result<Head> {
    let parent = remote.list("")?;
    let mut created = false;
    if !parent.iter().any(|s| s == DIR) {
        if !pinned.is_empty() {
            return Err(DIFFERENT.into());
        }
        if parent.iter().any(|s| s.eq_ignore_ascii_case(DIR)) {
            return Err(BAD_CONFIG.into());
        }
        // Publish the entire new library with its ID in one server-side rename.
        let tmp = format!("celinium-init-{}", nonce());
        let config = Config {
            format: DIR.into(),
            version: 1,
            library: nonce(),
        };
        let path = format!("{tmp}/config.json");
        remote.mkdir(&tmp)?;
        let init = put(
            remote,
            &path,
            &serde_json::to_vec_pretty(&config).map_err(|_| INVALID)?,
        )
        .and_then(|_| remote.publish(&tmp, DIR, true));
        if let Err(e) = init {
            remote.remove(&path, false);
            remote.remove(&tmp, true);
            if !remote.list("")?.iter().any(|s| s == DIR) {
                return Err(e);
            }
        } else {
            created = true;
        }
    }
    let files = remote.list(DIR)?;
    if !files.iter().any(|s| s == "config.json") {
        return Err(BAD_CONFIG.into());
    }
    let id = read_config(remote)?;
    if !pinned.is_empty() && pinned != id {
        return Err(DIFFERENT.into());
    }
    let mut versions = vec![];
    for file in files {
        if let Some(n) = file.strip_prefix("rev-") {
            if n.len() != 12 || !n.bytes().all(|x| x.is_ascii_digit()) {
                return Err(DAMAGED.into());
            }
            versions.push(n.parse::<u64>().map_err(|_| DAMAGED)?);
        }
    }
    versions.sort_unstable();
    if !versions.iter().enumerate().all(|(i, n)| *n == i as u64 + 1) {
        return Err(DAMAGED.into());
    }
    Ok(Head {
        id,
        version: versions.len() as u64,
        created,
    })
}
fn revision(n: u64) -> String {
    format!("{DIR}/rev-{n:012}")
}
pub(super) fn read(remote: &mut dyn Remote, id: &str, n: u64) -> Result<(Index, String)> {
    if n == 0 {
        return Ok((
            Index {
                library: id.into(),
                version: 0,
                cards: Records::new(),
            },
            digest(b""),
        ));
    }
    let dir = revision(n);
    let sha =
        String::from_utf8(get(remote, &format!("{dir}/index.sha256"), 64)?).map_err(|_| DAMAGED)?;
    let bytes = get(remote, &format!("{dir}/index.json"), MAX_INDEX)?;
    if digest(&bytes) != sha {
        return Err(DAMAGED.into());
    }
    let index: Index = serde_json::from_slice(&bytes).map_err(|_| INVALID)?;
    index.validate(id, n)?;
    Ok((index, sha))
}
pub(super) fn download(
    remote: &mut dyn Remote,
    temp: &Path,
    blob: &model::Blob,
    limit: u64,
) -> Result<()> {
    let dest = temp.join(&blob.id);
    if dest.exists() {
        if file_hash(&dest, limit)? == blob.id {
            return Ok(());
        }
        return Err(DAMAGED.into());
    }
    let mut file = File::create_new(&dest).map_err(|_| LOCAL)?;
    remote.read(
        &format!("{}/{}", revision(blob.version), blob.id),
        &mut file,
        limit,
    )?;
    file.sync_all().map_err(|_| LOCAL)?;
    drop(file);
    if file_hash(&dest, limit)? != blob.id {
        return Err(DAMAGED.into());
    }
    Ok(())
}

/// Each committed directory is immutable and nonempty. Racing writers for the
/// same revision cannot overwrite one another. Only our own staging files are
/// cleaned up on error. A crash leaves an ignored pending directory.
pub(super) fn commit(
    remote: &mut dyn Remote,
    root: &Path,
    local: &Local,
    index: &mut Index,
) -> Result<String> {
    let mut uploads = BTreeSet::new();
    for r in index.cards.values_mut() {
        for b in std::iter::once(&mut r.photo).chain(&mut r.ink) {
            if b.version == 0 {
                b.version = index.version;
                uploads.insert(b.id.clone());
            }
        }
    }
    index.validate(&index.library, index.version)?;
    let bytes = serde_json::to_vec(index).map_err(|_| INVALID)?;
    if bytes.len() as u64 > MAX_INDEX {
        return Err(INVALID.into());
    }
    let sha = digest(&bytes);
    let tmp = format!("{DIR}/pending-{}", nonce());
    remote.mkdir(&tmp)?;
    let mut pending = vec![];
    let write = || -> Result<()> {
        for id in uploads {
            let path = local.sources.get(&id).ok_or(INVALID)?;
            let mut file = File::open(path).map_err(|_| LOCAL)?;
            let len = file.metadata().map_err(|_| LOCAL)?.len();
            let to = format!("{tmp}/{id}");
            pending.push(to.clone());
            let mut upload = HashReader {
                file: &mut file,
                hash: Sha256::new(),
            };
            remote.write(&to, &mut upload, len)?;
            if crate::hex(&upload.hash.finalize()) != id {
                return Err(BUSY.into());
            }
        }
        for (name, data) in [
            ("index.json", bytes.as_slice()),
            ("index.sha256", sha.as_bytes()),
        ] {
            let to = format!("{tmp}/{name}");
            pending.push(to.clone());
            put(remote, &to, data)?;
        }
        if digest(&read_local(&root.join("state.json"))?) != local.state_hash {
            return Err(BUSY.into());
        }
        if read_config(remote)? != index.library {
            return Err(DIFFERENT.into());
        }
        let dest = revision(index.version);
        if let Err(err) = remote.publish(&tmp, &dest, true) {
            if remote
                .list(DIR)?
                .contains(&dest[DIR.len() + 1..].to_owned())
            {
                return Err(RACE.into());
            }
            return Err(err);
        }
        Ok(())
    };
    if let Err(e) = write() {
        for name in pending {
            remote.remove(&name, false);
        }
        remote.remove(&tmp, true);
        return Err(e);
    }
    Ok(sha)
}
struct HashReader<'a> {
    file: &'a mut File,
    hash: Sha256,
}
impl Read for HashReader<'_> {
    fn read(&mut self, b: &mut [u8]) -> io::Result<usize> {
        let n = self.file.read(b)?;
        self.hash.update(&b[..n]);
        Ok(n)
    }
}
