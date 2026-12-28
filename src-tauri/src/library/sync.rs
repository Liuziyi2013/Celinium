//! Local half of an exchange. File names on an existing device remain stable.
use super::*;
use tempfile::NamedTempFile;

/// Roll back new files and restore replaced process images on any failure
/// before state.json commits. Only an existing, tracked process may be replaced.
#[derive(Default)]
pub(super) struct MediaTransaction(Vec<(PathBuf, Option<NamedTempFile>)>);

impl MediaTransaction {
    pub(super) fn install(
        &mut self,
        path: &Path,
        replace: bool,
        mut source: impl io::Read,
    ) -> Result<(), String> {
        let dir = path.parent().ok_or("无效的本机文件路径。")?;
        let mut stage = || -> io::Result<()> {
            let mut staged = NamedTempFile::new_in(dir)?;
            io::copy(&mut source, staged.as_file_mut())?;
            staged.as_file().sync_all()?;
            let backup = if replace && path.try_exists()? {
                if !path.symlink_metadata()?.is_file() {
                    return Err(io::Error::other("过程图记录无效。"));
                }
                let mut previous = NamedTempFile::new_in(dir)?;
                io::copy(&mut File::open(path)?, previous.as_file_mut())?;
                previous.as_file().sync_all()?;
                staged.persist(path)?;
                Some(previous)
            } else {
                staged.persist_noclobber(path)?;
                None
            };
            self.0.push((path.to_owned(), backup));
            Ok(())
        };
        stage().map_err(|e| format!("保存图片失败，请检查文件是否重名及剩余空间。{e}"))
    }
    pub(super) fn commit(mut self) {
        self.0.clear();
    }
}
impl Drop for MediaTransaction {
    fn drop(&mut self) {
        for (path, previous) in self.0.drain(..).rev() {
            if let Some(file) = previous {
                if let Err(e) = file.persist(&path) {
                    let _ = e.file.keep();
                }
            } else {
                let _ = fs::remove_file(path);
            }
        }
    }
}

impl Library {
    pub fn sync_root(&self) -> Result<PathBuf, String> {
        self.store.as_ref().map_err(Clone::clone)?;
        Ok(self.root.clone())
    }
    pub fn apply_sync(&mut self, plan: &celinium_sync::Plan, temp: &Path) -> Result<(), String> {
        let root = self.sync_root()?;
        if !plan.report.conflicts.is_empty() {
            return Err("请先选择需要保留的修改。".into());
        }
        plan.verify(&root)?;
        if !plan.changes.is_empty() || !plan.remove.is_empty() {
            self.apply_cards(&root, plan, temp)?;
        }
        if let Some(cursor) = &plan.cursor {
            celinium_sync::save_cursor(&root, cursor)?;
        }
        Ok(())
    }
    fn apply_cards(
        &mut self,
        root: &Path,
        plan: &celinium_sync::Plan,
        temp: &Path,
    ) -> Result<(), String> {
        let store = self.store()?;
        let mut next = store.data.clone();
        let mut media = MediaTransaction::default();
        let mut cleanup = Vec::new();
        for change in &plan.changes {
            let name = &change.name;
            let f = &change.fields;
            let existing = next.cards.get(name);
            if !safe(name) || change.key.as_deref() != existing.map(|_| name.as_str()) {
                return Err("本机题目发生变化，请重新同步。".into());
            }
            let mut card = if let Some(old) = existing {
                old.clone()
            } else {
                let picture = media::read(&temp.join(&change.photo))?;
                if (picture.width, picture.height) != (f.width, f.height)
                    || !name.ends_with(&format!(".{}", picture.ext))
                    || celinium_sync::digest(&picture.bytes) != change.photo
                {
                    return Err("服务器题图与记录不符，已停止同步。".into());
                }
                media.install(
                    &root.join("图库").join(name),
                    false,
                    picture.bytes.as_slice(),
                )?;
                media.install(
                    &root.join("缩略图").join(format!("{name}.png")),
                    false,
                    picture.thumb.as_slice(),
                )?;
                Card {
                    hash: picture.hash,
                    width: f.width,
                    height: f.height,
                    subject: String::new(),
                    masks: vec![],
                    progress: local_progress(&f.progress),
                    ink: None,
                    revision: 0,
                }
            };
            if change.replace_ink {
                if let Some(id) = &change.ink {
                    let source = temp.join(id);
                    media::validate_process(&source, f.width, f.height)?;
                    let file = File::open(source).map_err(|_| "无法读取下载的过程图。")?;
                    let new_name = format!("{name}.png");
                    media.install(
                        &root.join("过程图").join(&new_name),
                        card.ink.as_ref() == Some(&new_name),
                        file,
                    )?;
                    if let Some(old) = card
                        .ink
                        .replace(new_name.clone())
                        .filter(|s| s != &new_name)
                    {
                        cleanup.push(root.join("过程图").join(old));
                    }
                } else if let Some(old) = card.ink.take() {
                    cleanup.push(root.join("过程图").join(old));
                }
                card.revision = card.revision.saturating_add(1);
            }
            card.progress = local_progress(&f.progress);
            card.masks = f.masks.iter().map(|m| m.map(f64::from)).collect();
            card.subject = f.subject.clone();
            next.cards.insert(name.clone(), card);
        }
        for name in &plan.remove {
            let card = next
                .cards
                .remove(name)
                .ok_or("待移除的题目不存在，请重新同步。")?;
            cleanup.push(root.join("图库").join(name));
            cleanup.push(root.join("缩略图").join(format!("{name}.png")));
            if let Some(ink) = card.ink {
                cleanup.push(root.join("过程图").join(ink));
            }
        }
        save(root, &next)?;
        media.commit();
        store.data = next;
        for path in cleanup {
            if path.exists() && fs::remove_file(&path).is_err() {
                store.alerts.push("已同步，部分旧文件暂时无法清理。".into());
            }
        }
        Ok(())
    }
}
fn local_progress(p: &celinium_sync::Progress) -> Progress {
    Progress {
        due: p.due.clone(),
        interval: p.interval,
        ease: p.ease,
        reps: p.reps,
        lapses: p.lapses,
        last: p.last.clone(),
        last_grade: p.last_grade.clone(),
    }
}
