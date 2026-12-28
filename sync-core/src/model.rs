use crate::{digest, ink_file, photo_file, read_local, Result, MAX_INK, MAX_PHOTO};
use serde::{Deserialize, Serialize};
use std::{
    collections::{BTreeMap, BTreeSet},
    path::Path,
};

pub(crate) const INVALID: &str = "题库记录无效或版本不兼容，已停止同步。";
pub(crate) const DAMAGED: &str = "题库版本缺失或校验失败，请检查服务器文件。";

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Progress {
    pub due: String,
    pub interval: u32,
    pub ease: f64,
    pub reps: u32,
    pub lapses: u32,
    pub last: Option<String>,
    pub last_grade: Option<String>,
}
fn day(s: &str) -> bool {
    if s.len() != 10
        || !s.bytes().enumerate().all(|(i, c)| {
            if i == 4 || i == 7 {
                c == b'-'
            } else {
                c.is_ascii_digit()
            }
        })
    {
        return false;
    }
    let y = s[..4].parse::<u32>().unwrap_or(0);
    let m = s[5..7].parse::<usize>().unwrap_or(0);
    let d = s[8..].parse::<u32>().unwrap_or(0);
    let leap = y % 4 == 0 && (y % 100 != 0 || y % 400 == 0);
    y > 0
        && (1..=12).contains(&m)
        && d > 0
        && d <= [
            0,
            31,
            if leap { 29 } else { 28 },
            31,
            30,
            31,
            30,
            31,
            31,
            30,
            31,
            30,
            31,
        ][m]
}
impl Progress {
    fn valid(&self) -> bool {
        day(&self.due)
            && self.last.as_deref().is_none_or(day)
            && (1.3..=2.5).contains(&self.ease)
            && self.interval <= 365
            && self.reps < i32::MAX as u32
            && self.lapses < i32::MAX as u32
            && matches!(
                self.last_grade.as_deref(),
                None | Some("again" | "good" | "easy")
            )
    }
    fn fresh(&self) -> bool {
        self.last.is_none()
            && self.last_grade.is_none()
            && self.interval == 0
            && self.reps == 0
            && self.lapses == 0
    }
}
pub(crate) fn hash_ok(s: &str) -> bool {
    s.len() == 64
        && s.bytes()
            .all(|b| b.is_ascii_digit() || matches!(b, b'a'..=b'f'))
}
fn safe(name: &str) -> bool {
    let stem = name
        .split('.')
        .next()
        .unwrap_or_default()
        .trim_end()
        .to_ascii_uppercase();
    let device = matches!(
        stem.as_str(),
        "CON" | "PRN" | "AUX" | "NUL" | "CONIN$" | "CONOUT$"
    ) || ["COM", "LPT"].iter().any(|p| {
        stem.strip_prefix(p)
            .is_some_and(|n| n.chars().count() == 1 && "0123456789¹²³".contains(n))
    });
    !device
        && !stem.is_empty()
        && !name.ends_with([' ', '.'])
        && name.len() <= 239
        && !name
            .chars()
            .any(|c| c.is_control() || "<>:\"/\\|?*".contains(c))
}
fn photo_name(name: &str) -> bool {
    safe(name) && name.len() <= 235 && (name.ends_with(".png") || name.ends_with(".jpg"))
}

/// Reserve a case-insensitive name without splitting a UTF-8 character or
/// consuming the space needed for the derived process and thumbnail names.
pub(crate) fn reserve_name(
    requested: &str,
    used: &mut BTreeSet<String>,
    reserved: &BTreeSet<String>,
) -> Result<String> {
    if !photo_name(requested) {
        return Err(INVALID.into());
    }
    if used.insert(requested.to_lowercase()) {
        return Ok(requested.to_string());
    }
    let (stem, ext) = requested.rsplit_once('.').ok_or(INVALID)?;
    for n in 2..=used.len() + reserved.len() + 2 {
        let suffix = format!("-{n}.{ext}");
        let prefix = stem.floor_char_boundary((235 - suffix.len()).min(stem.len()));
        let name = format!("{}{suffix}", &stem[..prefix]);
        let lower = name.to_lowercase();
        if !reserved.contains(&lower) && used.insert(lower) {
            return Ok(name);
        }
    }
    Err(INVALID.into())
}
#[derive(Serialize, Deserialize, Clone, Debug, PartialEq)]
pub struct Fields {
    #[serde(flatten)]
    pub progress: Progress,
    pub masks: Vec<[f32; 4]>,
    #[serde(default)]
    pub subject: String,
    pub width: u32,
    pub height: u32,
}
impl Fields {
    fn valid(&self) -> bool {
        self.progress.valid()
            && self.masks.len() <= 64
            && self.masks.iter().all(|[x, y, w, h]| {
                *x >= 0. && *y >= 0. && *w > 0. && *h > 0. && x + w <= 1.000001 && y + h <= 1.000001
            })
            && self.subject.chars().count() <= 24
            && self.width > 0
            && self.height > 0
            && self.width <= 16384
            && self.height <= 16384
            && self.width * self.height <= 36_000_000
    }
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct Blob {
    pub id: String,
    pub version: u64,
}
impl PartialEq for Blob {
    fn eq(&self, b: &Self) -> bool {
        self.id == b.id
    }
}
#[derive(Serialize, Deserialize, Clone, Debug, PartialEq)]
pub struct Record {
    pub name: String,
    #[serde(flatten)]
    pub fields: Fields,
    pub photo: Blob,
    pub ink: Option<Blob>,
}
pub type Records = BTreeMap<String, Record>;

#[derive(Serialize, Deserialize, Clone, Debug, PartialEq)]
pub struct Cursor {
    pub library: String,
    pub version: u64,
    pub digest: String,
}
#[derive(Serialize, Deserialize, Debug)]
pub(crate) struct Index {
    pub library: String,
    pub version: u64,
    pub cards: Records,
}
impl Index {
    pub fn validate(&self, library: &str, version: u64) -> Result<()> {
        if self.version != version || self.library != library || self.cards.len() > 100_000 {
            return Err(INVALID.into());
        }
        for (id, c) in &self.cards {
            if id != &c.photo.id || !photo_name(&c.name) || !c.fields.valid() {
                return Err(INVALID.into());
            }
            for b in std::iter::once(&c.photo).chain(&c.ink) {
                if !hash_ok(&b.id) || !(1..=version).contains(&b.version) {
                    return Err(INVALID.into());
                }
            }
        }
        let mut names = BTreeSet::new();
        if self
            .cards
            .values()
            .any(|c| !names.insert(c.name.to_lowercase()))
        {
            return Err(INVALID.into());
        }
        Ok(())
    }
}
#[derive(Deserialize)]
struct LocalCard {
    #[serde(flatten)]
    fields: Fields,
    ink: Option<String>,
}
#[derive(Deserialize)]
struct State {
    cards: BTreeMap<String, LocalCard>,
}
pub(crate) struct Local {
    pub cards: Records,
    pub cursor: Option<Cursor>,
    pub state_hash: String,
    pub sources: BTreeMap<String, std::path::PathBuf>,
}
impl Local {
    pub fn load(root: &Path) -> Result<Self> {
        let bytes = read_local(&root.join("state.json"))?;
        let state: State = serde_json::from_slice(&bytes).map_err(|_| INVALID)?;
        let mut sources = BTreeMap::new();
        let mut cards = Records::new();
        let mut scan = |file: std::path::PathBuf, limit| -> Result<Blob> {
            let id = crate::file_hash(&file, limit)?;
            sources.insert(id.clone(), file);
            Ok(Blob { id, version: 0 })
        };
        for (name, c) in state.cards {
            if !photo_name(&name) || !c.fields.valid() || c.ink.as_deref().is_some_and(|s| !safe(s))
            {
                return Err(INVALID.into());
            }
            let photo = scan(photo_file(root, &name), MAX_PHOTO)?;
            let ink = c
                .ink
                .map(|n| scan(ink_file(root, &n), MAX_INK))
                .transpose()?;
            if cards
                .insert(
                    photo.id.clone(),
                    Record {
                        name,
                        fields: c.fields,
                        photo,
                        ink,
                    },
                )
                .is_some()
            {
                return Err("本机有重复的原图，请整理后重试。".into());
            }
        }
        let cursor_path = root.join("sync.json");
        let cursor = if cursor_path.exists() {
            Some(serde_json::from_slice(&read_local(&cursor_path)?).map_err(|_| INVALID)?)
        } else {
            None
        };
        Ok(Self {
            cards,
            cursor,
            state_hash: digest(&bytes),
            sources,
        })
    }
}

#[derive(Debug, Serialize, Default)]
pub struct Merge {
    #[serde(skip)]
    pub records: Records,
    pub conflicts: Vec<String>,
}

fn choose<T: PartialEq + Clone>(
    base: Option<&T>,
    a: &T,
    b: &T,
    local: bool,
    conflicts: &mut Vec<&'static str>,
    field: &'static str,
) -> T {
    if a == b || Some(a) == base {
        return b.clone();
    }
    if Some(b) == base {
        return a.clone();
    }
    conflicts.push(field);
    if local {
        a.clone()
    } else {
        b.clone()
    }
}

/// Each device keeps the exact server revision it last applied. Use that
/// common ancestor instead of comparing device clocks or overwriting a card.
pub fn merge(base: &Records, here: &Records, there: &Records, local: bool) -> Result<Merge> {
    let mut result = Merge::default();
    for key in here.keys().chain(there.keys()).collect::<BTreeSet<_>>() {
        let (a, b, old) = (here.get(key), there.get(key), base.get(key));
        let mut conflicts = vec![];
        let record = match (a, b) {
            (Some(a), Some(b)) => {
                let (x, y) = (&a.fields, &b.fields);
                if (x.width, x.height) != (y.width, y.height) {
                    return Err(INVALID.into());
                }
                let mut r = b.clone();
                let p = (&x.progress, &y.progress);
                r.fields.progress = match old {
                    None if p.0.fresh() => p.1.clone(),
                    None if p.1.fresh() => p.0.clone(),
                    _ => choose(
                        old.map(|r| &r.fields.progress),
                        p.0,
                        p.1,
                        local,
                        &mut conflicts,
                        "评分",
                    ),
                };
                r.fields.masks = choose(
                    Some(old.map(|r| &r.fields.masks).unwrap_or(&Vec::new())),
                    &x.masks,
                    &y.masks,
                    local,
                    &mut conflicts,
                    "遮挡",
                );
                r.fields.subject = choose(
                    Some(old.map(|r| &r.fields.subject).unwrap_or(&String::new())),
                    &x.subject,
                    &y.subject,
                    local,
                    &mut conflicts,
                    "科目",
                );
                r.ink = choose(
                    Some(old.map(|r| &r.ink).unwrap_or(&None)),
                    &a.ink,
                    &b.ink,
                    local,
                    &mut conflicts,
                    "手写",
                );
                Some(r)
            }
            (Some(r), None) | (None, Some(r)) => match old {
                None => Some(r.clone()),
                Some(before) if before.fields == r.fields && before.ink == r.ink => None,
                _ => {
                    conflicts.push(if a.is_none() {
                        "本机已删除，服务器有修改"
                    } else {
                        "服务器已删除，本机有修改"
                    });
                    if local {
                        a.cloned()
                    } else {
                        b.cloned()
                    }
                }
            },
            (None, None) => None,
        };
        if !conflicts.is_empty() {
            result.conflicts.push(format!(
                "{} · {}",
                a.or(b).unwrap().name,
                conflicts.join("、")
            ));
        }
        if let Some(r) = record {
            result.records.insert(key.clone(), r);
        }
    }
    // Revisions already on the server keep their names. A card that only exists
    // on this device receives a free name before it can collide with another photo.
    let mut used: BTreeSet<String> = there.values().map(|r| r.name.to_lowercase()).collect();
    let local_names = here.values().map(|r| r.name.to_lowercase()).collect();
    for (id, r) in &mut result.records {
        if !there.contains_key(id) {
            r.name = reserve_name(&r.name, &mut used, &local_names)?;
        }
    }
    Ok(result)
}
