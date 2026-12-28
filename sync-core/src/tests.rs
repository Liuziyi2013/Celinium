use super::*;
use crate::remote::Remote;
use serde_json::{json, Value};
use std::collections::{BTreeMap, BTreeSet};
use tempfile::TempDir;

#[derive(Default)]
struct Fake {
    files: BTreeMap<String, Vec<u8>>,
    dirs: BTreeSet<String>,
}
const TRANSFER_ERROR: &str = "文件传输中断，请检查网络和存储空间后重试。";
fn parent(path: &str) -> &str {
    path.rsplit_once('/').map(|p| p.0).unwrap_or("")
}
impl Fake {
    fn new() -> Self {
        let mut f = Self::default();
        f.dirs.insert(String::new());
        f
    }
    fn children(&self, dir: &str) -> Vec<String> {
        let prefix = if dir.is_empty() {
            String::new()
        } else {
            format!("{dir}/")
        };
        let mut names = BTreeSet::new();
        for name in self.dirs.iter().chain(self.files.keys()) {
            if let Some(rest) = name.strip_prefix(&prefix) {
                if !rest.is_empty() && !rest.contains('/') {
                    names.insert(rest.to_string());
                }
            }
        }
        names.into_iter().collect()
    }
    fn file(&self, path: &str) -> Option<&[u8]> {
        self.files.get(path).map(Vec::as_slice)
    }
}
impl Remote for Fake {
    fn list(&mut self, dir: &str) -> Result<Vec<String>> {
        Ok(self.children(dir))
    }
    fn mkdir(&mut self, dir: &str) -> Result<()> {
        if self.dirs.contains(dir)
            || self.files.contains_key(dir)
            || !self.dirs.contains(parent(dir))
        {
            return Err("mkdir failed".into());
        }
        self.dirs.insert(dir.into());
        Ok(())
    }
    fn read(&mut self, path: &str, out: &mut dyn Write, limit: u64) -> Result<()> {
        let bytes = self.files.get(path).ok_or("missing")?;
        if bytes.len() as u64 > limit {
            return Err("too large".into());
        }
        out.write_all(bytes).map_err(|_| "write".to_string())
    }
    fn write(&mut self, path: &str, input: &mut dyn Read, len: u64) -> Result<()> {
        if self.files.contains_key(path)
            || self.dirs.contains(path)
            || !self.dirs.contains(parent(path))
        {
            return Err("write exists".into());
        }
        let mut bytes = Vec::new();
        input
            .take(len + 1)
            .read_to_end(&mut bytes)
            .map_err(|_| "read".to_string())?;
        if bytes.len() as u64 != len {
            return Err("short".into());
        }
        self.files.insert(path.into(), bytes);
        Ok(())
    }
    fn publish(&mut self, from: &str, to: &str, folder: bool) -> Result<()> {
        if self.dirs.contains(to) || self.files.contains_key(to) {
            return Err("already exists".into());
        }
        if folder {
            if !self.dirs.contains(from) {
                return Err("missing dir".into());
            }
            let prefix = format!("{from}/");
            let dirs: Vec<_> = self
                .dirs
                .iter()
                .filter(|d| *d == from || d.starts_with(&prefix))
                .cloned()
                .collect();
            let files: Vec<_> = self
                .files
                .keys()
                .filter(|p| p.starts_with(&prefix))
                .cloned()
                .collect();
            for d in dirs {
                self.dirs.remove(&d);
                self.dirs.insert(format!("{to}{}", &d[from.len()..]));
            }
            for p in files {
                let b = self.files.remove(&p).unwrap();
                self.files.insert(format!("{to}{}", &p[from.len()..]), b);
            }
        } else {
            let b = self.files.remove(from).ok_or("missing file")?;
            self.files.insert(to.into(), b);
        }
        Ok(())
    }
    fn remove(&mut self, path: &str, folder: bool) {
        if folder {
            let prefix = format!("{path}/");
            self.dirs.retain(|d| d != path && !d.starts_with(&prefix));
            self.files.retain(|p, _| !p.starts_with(&prefix));
        } else {
            self.files.remove(path);
        }
    }
}

fn options(library: &str) -> Options {
    Options {
        resolution: String::new(),
        token: String::new(),
        library: library.into(),
    }
}
fn write_state(root: &Path, cards: Value) {
    fs::create_dir_all(root).unwrap();
    fs::write(
        root.join("state.json"),
        serde_json::to_vec(&json!({"cards":cards,"round":null})).unwrap(),
    )
    .unwrap();
}
fn add_root(root: &Path, name: &str, photo: &[u8], ink: Option<&[u8]>, due: &str) {
    fs::create_dir_all(root.join("图库")).unwrap();
    fs::create_dir_all(root.join("过程图")).unwrap();
    fs::write(root.join("图库").join(name), photo).unwrap();
    let ink_name = ink.map(|bytes| {
        let n = format!("{name}.png");
        fs::write(root.join("过程图").join(&n), bytes).unwrap();
        n
    });
    write_state(
        root,
        json!({name:{"due":due,"interval":0,"ease":2.5,"reps":0,"lapses":0,"last":null,"lastGrade":null,"ink":ink_name,"masks":[],"subject":"","width":120,"height":80,"hash":"a".repeat(64),"revision":0}}),
    );
}
fn empty_root(root: &Path) -> PathBuf {
    fs::create_dir_all(root).unwrap();
    fs::write(root.join("state.json"), br#"{"cards":{}}"#).unwrap();
    root.to_path_buf()
}
fn run(root: &Path, label: &str, server: &mut Fake, opt: Options) -> (Plan, PathBuf) {
    let temp = root.parent().unwrap().join(format!("work-{label}"));
    fs::create_dir_all(&temp).unwrap();
    (exchange(root, &temp, server, opt).unwrap(), temp)
}
fn apply_plan(root: &Path, temp: &Path, plan: &Plan) {
    let mut state: Value =
        serde_json::from_slice(&fs::read(root.join("state.json")).unwrap()).unwrap();
    let mut cards = state["cards"].as_object().cloned().unwrap_or_default();
    let mut changes = plan.changes.iter().collect::<Vec<_>>();
    changes.sort_by_key(|c| c.key.is_none());
    for c in changes {
        let f = &c.fields;
        if let Some(old) = &c.key {
            let mut card = cards.get(old).cloned().expect("old card");
            for (k, v) in [
                ("due", json!(f.progress.due)),
                ("interval", json!(f.progress.interval)),
                ("ease", json!(f.progress.ease)),
                ("reps", json!(f.progress.reps)),
                ("lapses", json!(f.progress.lapses)),
                ("last", json!(f.progress.last)),
                ("lastGrade", json!(f.progress.last_grade)),
                ("masks", json!(f.masks)),
                ("subject", json!(f.subject)),
                ("width", json!(f.width)),
                ("height", json!(f.height)),
            ] {
                card[k] = v;
            }
            if c.replace_ink {
                card["ink"] = match &c.ink {
                    Some(id) => {
                        let target = root.join("过程图").join(format!("{}.png", &c.name));
                        fs::create_dir_all(target.parent().unwrap()).unwrap();
                        fs::copy(temp.join(id), target).unwrap();
                        json!(format!("{}.png", &c.name))
                    }
                    None => Value::Null,
                };
            }
            if old != &c.name {
                cards.remove(old);
            }
            cards.insert(c.name.clone(), card);
        } else {
            let gallery = root.join("图库");
            let process = root.join("过程图");
            fs::create_dir_all(&gallery).unwrap();
            fs::create_dir_all(&process).unwrap();
            fs::copy(temp.join(&c.photo), gallery.join(&c.name)).unwrap();
            let ink = if let Some(id) = &c.ink {
                fs::copy(temp.join(id), process.join(format!("{}.png", &c.name))).unwrap();
                json!(format!("{}.png", &c.name))
            } else {
                Value::Null
            };
            cards.insert(c.name.clone(),json!({"due":f.progress.due,"interval":f.progress.interval,"ease":f.progress.ease,"reps":f.progress.reps,"lapses":f.progress.lapses,"last":f.progress.last,"lastGrade":f.progress.last_grade,"ink":ink,"masks":f.masks,"subject":f.subject,"width":f.width,"height":f.height,"hash":"b".repeat(64),"revision":1}));
        }
    }
    for name in &plan.remove {
        cards.remove(name);
    }
    state["cards"] = Value::Object(cards);
    fs::write(root.join("state.json"), serde_json::to_vec(&state).unwrap()).unwrap();
    if let Some(cursor) = &plan.cursor {
        save_cursor(root, cursor).unwrap();
    }
}
fn fields(card: &Value) -> Value {
    let masks: Vec<Vec<f32>> = card["masks"]
        .as_array()
        .map(|all| {
            all.iter()
                .map(|m| {
                    m.as_array()
                        .unwrap()
                        .iter()
                        .map(|x| x.as_f64().unwrap() as f32)
                        .collect()
                })
                .collect()
        })
        .unwrap_or_default();
    json!({"due":card["due"],"interval":card["interval"],"ease":card["ease"],"reps":card["reps"],"lapses":card["lapses"],"last":card["last"],"lastGrade":card["lastGrade"],"ink":card["ink"],"masks":masks,"subject":card["subject"]})
}
fn set_fields(root: &Path, name: &str, changes: Value) {
    let mut state: Value =
        serde_json::from_slice(&fs::read(root.join("state.json")).unwrap()).unwrap();
    let c = state["cards"][name].as_object_mut().unwrap();
    for (k, v) in changes.as_object().unwrap() {
        c.insert(k.clone(), v.clone());
    }
    write_state_exact(root, state);
}
fn write_state_exact(root: &Path, state: Value) {
    fs::write(root.join("state.json"), serde_json::to_vec(&state).unwrap()).unwrap();
}
fn pair(base: &Path, server: &mut Fake) -> (PathBuf, PathBuf, String) {
    let a = base.join("a");
    let name = "20261227-101010-几何.png";
    add_root(&a, name, b"original-photo-bytes", None, "2026-12-27");
    let first = run(&a, "a0", server, options(""));
    assert!(first.0.report.created);
    assert_eq!(first.0.report.uploaded, 1);
    assert_eq!(first.0.report.version, 1);
    apply_plan(&a, &first.1, &first.0);
    let library = first.0.report.library.clone();
    let b = empty_root(&base.join("b"));
    let second = run(&b, "b0", server, options(""));
    assert!(!second.0.report.created);
    assert_eq!(second.0.report.downloaded, 1);
    apply_plan(&b, &second.1, &second.0);
    (a, b, library)
}

#[test]
fn creates_config_once_discovers_existing_and_never_stores_credentials() {
    let base = TempDir::new().unwrap();
    let mut server = Fake::new();
    let a = base.path().join("a");
    let name = "20261227-101010-几何.png";
    add_root(&a, name, b"original-photo", None, "2026-12-27");
    let (first, temp) = run(&a, "first", &mut server, options(""));
    assert!(first.report.created);
    assert_eq!(first.report.version, 1);
    assert_eq!(first.report.uploaded, 1);
    assert_eq!(first.report.downloaded, 0);
    let config = String::from_utf8(server.file("Celinium/config.json").unwrap().to_vec()).unwrap();
    assert!(config.contains(&first.report.library));
    assert!(!config.contains("very-secret"));
    assert!(!config.contains("reader"));
    assert_eq!(config.matches("\"format\"").count(), 1);
    apply_plan(&a, &temp, &first);
    let again = run(&a, "again", &mut server, options("")).0;
    assert!(!again.report.created);
    assert_eq!(again.report.version, 1);
    assert_eq!(again.report.uploaded, 0);
    assert_eq!(again.report.downloaded, 0);
    assert!(again.changes.is_empty());
    assert!(again.remove.is_empty());
    let b = empty_root(&base.path().join("b"));
    let (found, temp_b) = run(&b, "found", &mut server, options(""));
    assert_eq!(found.report.library, first.report.library);
    assert!(!found.report.created);
    assert_eq!(found.report.version, 1);
    assert_eq!(found.changes.len(), 1);
    assert_eq!(found.changes[0].fields.progress.due, "2026-12-27");
    assert!(temp_b.join(&found.changes[0].photo).is_file());
    apply_plan(&b, &temp_b, &found);
    assert_eq!(
        server
            .children("Celinium")
            .iter()
            .filter(|n| n.starts_with("rev-"))
            .count(),
        1
    );
    assert!(!server
        .children("Celinium")
        .iter()
        .any(|n| n.starts_with("pending-")));
}

#[test]
fn independent_fields_merge_without_rewriting_photos() {
    let base = TempDir::new().unwrap();
    let mut server = Fake::new();
    let (a, b, library) = pair(base.path(), &mut server);
    let name = "20261227-101010-几何.png";
    set_fields(
        &a,
        name,
        json!({"due":"2026-12-30","interval":3,"ease":2.5,"reps":1,"lapses":0,"last":"2026-12-27","lastGrade":"easy"}),
    );
    let ink = b"new-process-from-phone";
    fs::write(b.join("过程图").join(format!("{name}.png")), ink).unwrap();
    set_fields(
        &b,
        name,
        json!({"ink":format!("{name}.png"),"masks":[[0.1,0.2,0.3,0.4]],"subject":"几何"}),
    );
    let (upload_b, temp_b) = run(&b, "b-upload", &mut server, options(&library));
    assert_eq!(upload_b.report.version, 2);
    assert_eq!(upload_b.report.uploaded, 1);
    assert_eq!(upload_b.report.downloaded, 0);
    assert!(upload_b.report.conflicts.is_empty());
    apply_plan(&b, &temp_b, &upload_b);
    let rev2 = server
        .children("Celinium")
        .into_iter()
        .find(|n| n.starts_with("rev-"))
        .map(|_| "Celinium/rev-000000000002".to_string())
        .unwrap();
    let rev2_files = server.children(&rev2);
    assert!(rev2_files.contains(&digest(b"new-process-from-phone")));
    assert!(!rev2_files.contains(&digest(b"original-photo-bytes")));
    assert!(rev2_files.contains(&"index.json".to_string()));
    let (merge, temp_a) = run(&a, "a-merge", &mut server, options(&library));
    assert_eq!(merge.report.version, 3);
    assert_eq!(merge.report.downloaded, 1);
    assert_eq!(merge.report.uploaded, 1);
    assert!(merge.report.conflicts.is_empty());
    assert_eq!(merge.changes.len(), 1);
    let c = &merge.changes[0];
    assert_eq!(c.fields.progress.due, "2026-12-30");
    assert_eq!(c.fields.masks[0], [0.1, 0.2, 0.3, 0.4]);
    assert_eq!(c.fields.subject, "几何");
    assert_eq!(c.ink.as_deref(), Some(digest(ink).as_str()));
    apply_plan(&a, &temp_a, &merge);
    let rev3 = "Celinium/rev-000000000003";
    let rev3_files = server.children(rev3);
    assert_eq!(
        rev3_files,
        vec!["index.json".to_string(), "index.sha256".to_string()]
    );
    let (settle, temp_b2) = run(&b, "b-settle", &mut server, options(&library));
    assert_eq!(settle.report.version, 3);
    assert_eq!(settle.report.uploaded, 0);
    assert_eq!(settle.report.downloaded, 1);
    assert_eq!(settle.changes.len(), 1);
    assert_eq!(settle.changes[0].fields.progress.due, "2026-12-30");
    apply_plan(&b, &temp_b2, &settle);
    let sa: Value = serde_json::from_slice(&fs::read(a.join("state.json")).unwrap()).unwrap();
    let sb: Value = serde_json::from_slice(&fs::read(b.join("state.json")).unwrap()).unwrap();
    assert_eq!(fields(&sa["cards"][name]), fields(&sb["cards"][name]));
    assert_eq!(
        fs::read(b.join("过程图").join(format!("{name}.png"))).unwrap(),
        ink
    );
    let (quiet, _) = run(&a, "quiet", &mut server, options(&library));
    assert_eq!(quiet.report.uploaded, 0);
    assert_eq!(quiet.report.downloaded, 0);
    assert!(quiet.cursor.is_none());
}

#[test]
fn simultaneous_grade_requires_choice_and_wrong_or_stale_token_does_not_resolve() {
    let base = TempDir::new().unwrap();
    let mut server = Fake::new();
    let (a, b, library) = pair(base.path(), &mut server);
    let name = "20261227-101010-几何.png";
    set_fields(
        &a,
        name,
        json!({"due":"2026-12-30","interval":3,"reps":1,"last":"2026-12-27","lastGrade":"easy"}),
    );
    set_fields(
        &b,
        name,
        json!({"due":"2026-12-28","interval":1,"reps":1,"last":"2026-12-27","lastGrade":"good"}),
    );
    let (up, tu) = run(&a, "up", &mut server, options(&library));
    assert_eq!(up.report.version, 2);
    apply_plan(&a, &tu, &up);
    let (blocked, tb) = run(&b, "blocked", &mut server, options(&library));
    assert_eq!(blocked.report.conflicts.len(), 1);
    assert!(blocked.report.conflicts[0].contains("评分"));
    assert!(blocked.changes.is_empty());
    assert!(blocked.cursor.is_none());
    assert!(!blocked.report.token.is_empty());
    assert_eq!(
        server
            .children("Celinium")
            .iter()
            .filter(|n| n.starts_with("rev-"))
            .count(),
        2
    );
    let stale = exchange(
        &b,
        &tb,
        &mut server,
        Options {
            resolution: "local".into(),
            token: "wrong".into(),
            library: library.clone(),
        },
    )
    .unwrap();
    assert_eq!(stale.report.conflicts.len(), 1);
    assert_eq!(stale.report.token, blocked.report.token);
    set_fields(&b, name, json!({"subject":"英语"}));
    let recheck = exchange(
        &b,
        &tb,
        &mut server,
        Options {
            resolution: "local".into(),
            token: stale.report.token.clone(),
            library: library.clone(),
        },
    )
    .unwrap();
    assert_eq!(recheck.report.conflicts.len(), 1);
    assert_ne!(recheck.report.token, stale.report.token);
    let local = exchange(
        &b,
        &tb,
        &mut server,
        Options {
            resolution: "local".into(),
            token: recheck.report.token.clone(),
            library: library.clone(),
        },
    )
    .unwrap();
    assert_eq!(local.report.version, 3);
    assert_eq!(local.report.uploaded, 1);
    assert!(local.report.conflicts.is_empty());
    assert!(local.changes.is_empty());
    apply_plan(&b, &tb, &local);
    assert_ne!(fields(&state_card(&a, name)), fields(&state_card(&b, name)));
    let (settle, ts) = run(&a, "settle", &mut server, options(&library));
    assert_eq!(settle.report.version, 3);
    assert_eq!(settle.report.downloaded, 1);
    assert_eq!(
        settle.changes[0].fields.progress.last_grade.as_deref(),
        Some("good")
    );
    apply_plan(&a, &ts, &settle);
    assert_eq!(fields(&state_card(&a, name)), fields(&state_card(&b, name)));
}
fn state_card(root: &Path, name: &str) -> Value {
    let s: Value = serde_json::from_slice(&fs::read(root.join("state.json")).unwrap()).unwrap();
    s["cards"][name].clone()
}

#[test]
fn remote_resolution_keeps_server_change_and_clean_delete_propagates() {
    let base = TempDir::new().unwrap();
    let mut server = Fake::new();
    let (a, b, library) = pair(base.path(), &mut server);
    let name = "20261227-101010-几何.png";
    // A deletes, B only changes masks. The server delete must not silently discard B's work.
    set_fields(&a, name, json!({}));
    let mut state: Value =
        serde_json::from_slice(&fs::read(a.join("state.json")).unwrap()).unwrap();
    state["cards"].as_object_mut().unwrap().remove(name);
    write_state_exact(&a, state);
    let (del, td) = run(&a, "delete", &mut server, options(&library));
    assert_eq!(del.report.version, 2);
    assert_eq!(del.report.uploaded, 1);
    apply_plan(&a, &td, &del);
    set_fields(&b, name, json!({"masks":[[0.2,0.2,0.5,0.4]]}));
    let (conflict, _) = run(&b, "deleted-conflict", &mut server, options(&library));
    assert_eq!(conflict.report.conflicts.len(), 1);
    assert!(conflict.report.conflicts[0].contains("服务器已删除"));
    let keep = exchange(
        &b,
        &base.path().join("work-deleted-conflict"),
        &mut server,
        Options {
            resolution: "remote".into(),
            token: conflict.report.token.clone(),
            library: library.clone(),
        },
    )
    .unwrap();
    // Choosing the server keeps the deletion: no upload and the local card is scheduled for removal.
    assert_eq!(keep.report.version, 2);
    assert_eq!(keep.report.uploaded, 0);
    assert_eq!(keep.remove, vec![name.to_string()]);
    let restore = exchange(
        &b,
        &base.path().join("work-deleted-conflict"),
        &mut server,
        Options {
            resolution: "local".into(),
            token: conflict.report.token.clone(),
            library: library.clone(),
        },
    )
    .unwrap();
    assert_eq!(restore.report.version, 3);
    assert_eq!(restore.report.uploaded, 1);
    apply_plan(&b, &base.path().join("work-deleted-conflict"), &restore);
    assert_eq!(state_card(&b, name)["masks"][0][0], json!(0.2));
    let (back, tback) = run(&a, "restore", &mut server, options(&library));
    assert_eq!(back.report.version, 3);
    assert_eq!(back.changes.len(), 1);
    assert!(back.remove.is_empty());
    // The test deliberately left the removed image on disk. Never overwrite it.
    let restored_name = &back.changes[0].name;
    assert_ne!(restored_name, name);
    apply_plan(&a, &tback, &back);
    assert_eq!(
        fs::read(photo_file(&a, name)).unwrap(),
        b"original-photo-bytes"
    );
    assert_eq!(
        fs::read(photo_file(&a, restored_name)).unwrap(),
        b"original-photo-bytes"
    );
    assert_eq!(
        fields(&state_card(&a, restored_name)),
        fields(&state_card(&b, name))
    );
    let (quiet, _) = run(&b, "quiet-after-conflict", &mut server, options(&library));
    assert_eq!(quiet.report.version, 3);
    assert_eq!(quiet.report.uploaded, 0);
    assert_eq!(quiet.report.downloaded, 0);
    assert!(quiet.cursor.is_none());
    let _ = (a, b, library, del, restore, back);
}

#[test]
fn corrupt_config_and_damaged_history_fail_closed_without_overwriting() {
    let base = TempDir::new().unwrap();
    let mut server = Fake::new();
    let (a, _b, library) = pair(base.path(), &mut server);
    let original = server.file("Celinium/config.json").unwrap().to_vec();
    server
        .files
        .insert("Celinium/config.json".into(), b"{broken".to_vec());
    let err = exchange(
        &a,
        &base.path().join("work-a0"),
        &mut server,
        options(&library),
    )
    .err()
    .unwrap();
    assert!(err.contains("保留原文件"));
    assert_eq!(server.file("Celinium/config.json").unwrap(), b"{broken");
    server
        .files
        .insert("Celinium/config.json".into(), original.clone());
    let mut newer: Value = serde_json::from_slice(&original).unwrap();
    newer["version"] = json!(99);
    server.files.insert(
        "Celinium/config.json".into(),
        serde_json::to_vec(&newer).unwrap(),
    );
    let err = exchange(
        &a,
        &base.path().join("work-a0"),
        &mut server,
        options(&library),
    )
    .err()
    .unwrap();
    assert!(err.contains("版本不兼容"));
    server.files.insert("Celinium/config.json".into(), original);
    let key = "Celinium/rev-000000000001/index.json";
    let mut bytes = server.files[key].clone();
    bytes[0] ^= 1;
    server.files.insert(key.into(), bytes);
    let err = exchange(
        &a,
        &base.path().join("work-a0"),
        &mut server,
        options(&library),
    )
    .err()
    .unwrap();
    assert!(err.contains("校验失败"));
    // Replacing the library on the server is refused for a pinned device.
    let fresh_id = digest(b"a different library")[..32].to_string();
    let cfg = format!("{{\"format\":\"Celinium\",\"version\":1,\"library\":\"{fresh_id}\"}}");
    server
        .files
        .insert("Celinium/config.json".into(), cfg.into_bytes());
    let err = exchange(
        &a,
        &base.path().join("work-a0"),
        &mut server,
        options(&library),
    )
    .err()
    .unwrap();
    assert!(err.contains("已更换或被回退"));
}

struct Racing<'a> {
    inner: &'a mut Fake,
    armed: bool,
}
impl Remote for Racing<'_> {
    fn list(&mut self, dir: &str) -> Result<Vec<String>> {
        self.inner.list(dir)
    }
    fn mkdir(&mut self, dir: &str) -> Result<()> {
        self.inner.mkdir(dir)
    }
    fn read(&mut self, path: &str, out: &mut dyn Write, limit: u64) -> Result<()> {
        self.inner.read(path, out, limit)
    }
    fn write(&mut self, path: &str, input: &mut dyn Read, len: u64) -> Result<()> {
        self.inner.write(path, input, len)
    }
    fn publish(&mut self, from: &str, to: &str, folder: bool) -> Result<()> {
        if self.armed && to.contains("rev-") {
            self.armed = false;
            self.inner.mkdir(to)?;
            self.inner
                .write(&format!("{to}/competitor"), &mut &b"other"[..], 5)?;
            return Err("target exists".into());
        }
        self.inner.publish(from, to, folder)
    }
    fn remove(&mut self, path: &str, folder: bool) {
        self.inner.remove(path, folder)
    }
}
struct FailOnce<'a> {
    inner: &'a mut Fake,
    writes: usize,
}
impl Remote for FailOnce<'_> {
    fn list(&mut self, dir: &str) -> Result<Vec<String>> {
        self.inner.list(dir)
    }
    fn mkdir(&mut self, dir: &str) -> Result<()> {
        self.inner.mkdir(dir)
    }
    fn read(&mut self, path: &str, out: &mut dyn Write, limit: u64) -> Result<()> {
        self.inner.read(path, out, limit)
    }
    fn write(&mut self, path: &str, input: &mut dyn Read, len: u64) -> Result<()> {
        self.writes += 1;
        if self.writes == 2 {
            return Err(TRANSFER_ERROR.into());
        }
        self.inner.write(path, input, len)
    }
    fn publish(&mut self, from: &str, to: &str, folder: bool) -> Result<()> {
        self.inner.publish(from, to, folder)
    }
    fn remove(&mut self, path: &str, folder: bool) {
        self.inner.remove(path, folder)
    }
}

#[test]
fn racing_writer_and_interrupted_upload_leave_no_published_partial_revision() {
    let base = TempDir::new().unwrap();
    let mut server = Fake::new();
    let a = base.path().join("a");
    let name = "20261227-101010-几何.png";
    add_root(&a, name, b"photo-one", None, "2026-12-27");
    let mut racing = Racing {
        inner: &mut server,
        armed: true,
    };
    let temp = base.path().join("race");
    fs::create_dir_all(&temp).unwrap();
    let err = exchange(&a, &temp, &mut racing, options("")).err().unwrap();
    assert!(err.contains("另一台设备正在更新题库"));
    drop(racing);
    assert!(server
        .children("Celinium")
        .iter()
        .all(|n| n == "config.json" || !n.starts_with("pending-")));
    assert_eq!(
        server
            .files
            .get("Celinium/rev-000000000001/competitor")
            .map(Vec::as_slice),
        Some(&b"other"[..])
    );
    // Remove the simulated competitor's directory to test mid-upload cleanup from a clean initial state.
    let mut clean = Fake::new();
    add_root(
        &base.path().join("c"),
        name,
        b"photo-two",
        None,
        "2026-12-27",
    );
    let temp2 = base.path().join("partial");
    fs::create_dir_all(&temp2).unwrap();
    let mut fail = FailOnce {
        inner: &mut clean,
        writes: 0,
    };
    let err = exchange(&base.path().join("c"), &temp2, &mut fail, options(""))
        .err()
        .unwrap();
    assert_eq!(err, TRANSFER_ERROR);
    drop(fail);
    let files: Vec<_> = clean.children("Celinium");
    assert!(files.contains(&"config.json".to_string()));
    assert!(!files
        .iter()
        .any(|n| n.starts_with("rev-") || n.starts_with("pending-")));
    let (ok, t) = run(&base.path().join("c"), "retry", &mut clean, options(""));
    assert!(!ok.report.created);
    assert_eq!(ok.report.uploaded, 1);
    apply_plan(&base.path().join("c"), &t, &ok);
}

#[test]
#[ignore = "requires local WebDAV and SMB servers; set CELINIUM_TEST_SERVERS"]
fn real_protocol_servers_roundtrip_bidirectional_changes() {
    let servers =
        std::env::var("CELINIUM_TEST_SERVERS").expect("label=url pairs separated by semicolons");
    for entry in servers.split(';').filter(|s| !s.trim().is_empty()) {
        let (label, address) = entry.split_once('=').expect("label=url");
        let base = TempDir::new().unwrap();
        let a = base.path().join("device-a");
        let b = base.path().join("device-b");
        let name = "20261227-101010-几何 练习.png";
        add_root(
            &a,
            name,
            b"protocol-specific-original-photo",
            None,
            "2026-12-27",
        );
        let conn = Connection {
            address: address.trim().into(),
            username: "celinium".into(),
            password: "test-password".into(),
            allow_plain: true,
        };
        let prepare_real = |root: &Path, label: &str, opt: Options| {
            let temp = root.parent().unwrap().join(label);
            fs::create_dir_all(&temp).unwrap();
            let plan =
                crate::prepare(root, &temp, &conn, opt).unwrap_or_else(|e| panic!("{label} {e}"));
            (plan, temp)
        };
        let (first, ta) = prepare_real(&a, "a-first", options(""));
        assert!(first.report.created, "{label}");
        assert_eq!(first.report.uploaded, 1, "{label}");
        apply_plan(&a, &ta, &first);
        empty_root(&b);
        let (initial, tb) = prepare_real(&b, "b-first", options(""));
        assert!(!initial.report.created, "{label}");
        assert_eq!(initial.changes.len(), 1, "{label}");
        assert_eq!(initial.report.library, first.report.library, "{label}");
        apply_plan(&b, &tb, &initial);
        let library = first.report.library.clone();
        set_fields(
            &a,
            name,
            json!({"due":"2026-12-31","interval":4,"reps":1,"last":"2026-12-27","lastGrade":"easy"}),
        );
        let ink = "手写过程 from another device".as_bytes();
        fs::write(b.join("过程图").join(format!("{name}.png")), ink).unwrap();
        set_fields(
            &b,
            name,
            json!({"ink":format!("{name}.png"),"subject":"几何","masks":[[0.125,0.25,0.5,0.5]]}),
        );
        let (up, tup) = prepare_real(&b, "b-upload", options(&library));
        assert_eq!(up.report.version, 2, "{label}");
        assert_eq!(up.report.uploaded, 1, "{label}");
        assert!(up.report.conflicts.is_empty(), "{label}");
        apply_plan(&b, &tup, &up);
        let (merge, tm) = prepare_real(&a, "a-merge", options(&library));
        assert_eq!(merge.report.version, 3, "{label}");
        assert!(merge.report.conflicts.is_empty(), "{label}");
        assert_eq!(merge.changes.len(), 1, "{label}");
        assert_eq!(
            merge.changes[0].fields.progress.due, "2026-12-31",
            "{label}"
        );
        assert_eq!(merge.changes[0].fields.subject, "几何", "{label}");
        apply_plan(&a, &tm, &merge);
        let (settle, ts) = prepare_real(&b, "b-settle", options(&library));
        assert_eq!(settle.report.version, 3, "{label}");
        assert_eq!(settle.report.downloaded, 1, "{label}");
        apply_plan(&b, &ts, &settle);
        assert_eq!(
            fields(&state_card(&a, name)),
            fields(&state_card(&b, name)),
            "{label}"
        );
        assert_eq!(
            fs::read(b.join("过程图").join(format!("{name}.png"))).unwrap(),
            ink,
            "{label}"
        );
        let (quiet, _) = prepare_real(&a, "a-quiet", options(&library));
        assert_eq!(quiet.report.uploaded, 0, "{label}");
        assert_eq!(quiet.report.downloaded, 0, "{label}");
        assert!(quiet.cursor.is_none(), "{label}");
        // A wrong password must be refused without changing either side.
        let bad = Connection {
            password: "wrong-password".into(),
            ..conn.clone()
        };
        let temp = base.path().join("bad");
        fs::create_dir_all(&temp).unwrap();
        let err = crate::prepare(&a, &temp, &bad, options(&library))
            .err()
            .expect("bad password accepted");
        assert!(
            err.starts_with("服务器拒绝访问") || err.contains("认证") || err.contains("密码"),
            "{label}: {err}"
        );
        println!(
            "real protocol ok: {label} ({address}) version={} files={}",
            merge.report.version,
            format!("几何 练习")
        );
    }
}
#[test]
fn existing_server_names_win_photo_filename_collisions() {
    use crate::model::{merge, Blob, Fields, Progress, Record, Records};
    let fields = Fields {
        progress: Progress {
            due: "2026-12-27".into(),
            interval: 0,
            ease: 2.5,
            reps: 0,
            lapses: 0,
            last: None,
            last_grade: None,
        },
        masks: vec![],
        subject: String::new(),
        width: 120,
        height: 80,
    };
    let record = |id: &str| Record {
        name: "20261227-101010-几何.png".into(),
        fields: fields.clone(),
        photo: Blob {
            id: id.into(),
            version: 0,
        },
        ink: None,
    };
    let first = record(&digest(b"first photo"));
    let second = record(&digest(b"second photo"));
    let mut here = Records::new();
    here.insert(first.photo.id.clone(), first.clone());
    let mut there = Records::new();
    there.insert(second.photo.id.clone(), second.clone());
    let merged = merge(&Records::new(), &here, &there, false).unwrap();
    assert_eq!(
        merged.records[&second.photo.id].name,
        "20261227-101010-几何.png"
    );
    let renamed = &merged.records[&first.photo.id].name;
    assert_ne!(renamed, &first.name);
    assert!(renamed.ends_with(".png"));
    assert_ne!(renamed.to_lowercase(), second.name.to_lowercase());
    // Even a pre-existing local -2 name is not overwritten by the incoming card.
    let third = Record {
        name: renamed.clone(),
        ..record(&digest(b"third photo"))
    };
    let mut here_with_both = here.clone();
    here_with_both.insert(third.photo.id.clone(), third);
    let again = merge(&Records::new(), &here_with_both, &there, false).unwrap();
    let names: Vec<_> = again
        .records
        .values()
        .map(|r| r.name.to_lowercase())
        .collect();
    assert_eq!(names.len(), 3);
    assert!(names.iter().collect::<BTreeSet<_>>().len() == 3);
}

#[test]
fn unchanged_peer_accepts_remote_deletion() {
    let base = TempDir::new().unwrap();
    let mut server = Fake::new();
    let (a, b, library) = pair(base.path(), &mut server);
    let name = "20261227-101010-几何.png";
    let mut state: Value =
        serde_json::from_slice(&fs::read(a.join("state.json")).unwrap()).unwrap();
    state["cards"].as_object_mut().unwrap().remove(name);
    write_state_exact(&a, state);
    let (del, td) = run(&a, "delete", &mut server, options(&library));
    assert_eq!(del.report.version, 2);
    apply_plan(&a, &td, &del);
    let (peer, tp) = run(&b, "peer", &mut server, options(&library));
    assert!(peer.report.conflicts.is_empty());
    assert_eq!(peer.report.version, 2);
    assert_eq!(peer.report.uploaded, 0);
    assert_eq!(peer.report.removed, 1);
    assert_eq!(peer.remove, vec![name.to_string()]);
    apply_plan(&b, &tp, &peer);
    let state: Value = serde_json::from_slice(&fs::read(b.join("state.json")).unwrap()).unwrap();
    assert!(state["cards"].as_object().unwrap().is_empty());
}

#[test]
fn collision_preserves_existing_photos_ink_and_untracked_files() {
    let base = TempDir::new().unwrap();
    let mut server = Fake::new();
    let a = base.path().join("a");
    let b = base.path().join("b");
    let name = "20261228-123456-几何.png";
    add_root(
        &a,
        name,
        b"photo on desktop",
        Some(b"desktop ink"),
        "2026-12-28",
    );
    add_root(
        &b,
        name,
        b"photo on phone",
        Some(b"phone ink"),
        "2026-12-28",
    );
    let untracked = b.join("过程图/20261228-123456-几何-2.png.png");
    fs::write(&untracked, b"untracked ink").unwrap();
    let (first, ta) = run(&a, "collision-a", &mut server, Options::default());
    apply_plan(&a, &ta, &first);
    let id = first.report.library;
    let (second, tb) = run(&b, "collision-b", &mut server, options(&id));
    assert_eq!(second.changes.len(), 1);
    assert!(second.changes[0].key.is_none());
    assert!(second.changes[0].name.ends_with("-3.png"));
    apply_plan(&b, &tb, &second);
    assert_eq!(fs::read(&untracked).unwrap(), b"untracked ink");
    let (pull, work) = run(&a, "collision-pull", &mut server, options(&id));
    apply_plan(&a, &work, &pull);
    for (root, photo, ink, label) in [
        (&a, "photo on desktop", "desktop ink", "a"),
        (&b, "photo on phone", "phone ink", "b"),
    ] {
        assert_eq!(fs::read(photo_file(root, name)).unwrap(), photo.as_bytes());
        assert_eq!(
            fs::read(ink_file(root, &format!("{name}.png"))).unwrap(),
            ink.as_bytes()
        );
        let local = Local::load(root).unwrap();
        assert_eq!(local.cards.len(), 2);
        let (again, _) = run(root, label, &mut server, options(&id));
        assert_eq!(again.report.version, 2);
        assert!(again.changes.is_empty());
        assert_eq!(again.report.uploaded, 0);
    }
}

#[test]
fn filenames_stay_portable_and_bounded_even_with_long_unicode_stems() {
    let mut used = BTreeSet::new();
    let reserved = BTreeSet::new();
    for bad in [
        "../a.png",
        "NUL.png",
        "con .jpg",
        "LPT1.png",
        "a:b.png",
        "COM².jpg",
        ".png",
        "x.jpg.exe",
    ] {
        assert!(model::reserve_name(bad, &mut used, &reserved).is_err());
    }
    let name = format!("{}.png", "题".repeat(77));
    assert_eq!(
        model::reserve_name(&name, &mut used, &reserved).unwrap(),
        name
    );
    let second = model::reserve_name(&name, &mut used, &reserved).unwrap();
    assert!(second.len() <= 235 && second.ends_with("-2.png"));
}

#[test]
fn rejects_insecure_or_ambiguous_server_addresses_before_connecting() {
    let mut c = Connection {
        address: String::new(),
        username: "reader".into(),
        password: "example".into(),
        allow_plain: false,
    };
    for bad in [
        "http://nas/dav",
        "smb://nas",
        "smb://nas/share/%2e%2E/dir",
        "https://nas/dir%2Fdir",
        "https://user:secret@nas/dav",
        "https://nas/#a",
        "https://nas/?x=y",
        "file:///a",
    ] {
        c.address = bad.into();
        assert!(remote::validated(&c).is_err());
    }
    c.allow_plain = true;
    for unsupported in ["file://nas/share", "other://nas/组卷", "ws://nas/share"] {
        c.address = unsupported.into();
        assert!(remote::validated(&c).is_err());
    }
    for good in [
        "http://nas/dav",
        "smb://nas/Study",
        "SMB://nas/Study",
        "https://nas/dav/练习%20题",
    ] {
        c.address = good.into();
        assert!(remote::validated(&c).is_ok());
    }
}
