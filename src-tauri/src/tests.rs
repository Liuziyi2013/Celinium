use crate::library::{Changes, Library, Progress};
use crate::media;
use image::{DynamicImage, GenericImageView, ImageBuffer, Rgba};
use std::{fs, io::Cursor, path::PathBuf, time::{Duration, SystemTime, UNIX_EPOCH}};

fn scratch(label:&str)->PathBuf{
    let unique=SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_nanos();
    let root=std::env::temp_dir().join(format!("celinium-test-{label}-{unique}"));
    fs::create_dir_all(&root).unwrap();root
}
fn encoded(color:[u8;4],w:u32,h:u32)->Vec<u8>{
    let pixels=ImageBuffer::from_fn(w,h,|_,_|Rgba(color));
    let mut out=Cursor::new(Vec::new());
    DynamicImage::ImageRgba8(pixels).write_to(&mut out,image::ImageFormat::Png).unwrap();
    out.into_inner()
}
fn picture(color:[u8;4],w:u32,h:u32)->media::Picture{media::from_bytes(encoded(color,w,h)).unwrap()}
fn only_name(library:&mut Library)->String{
    let snapshot=library.snapshot().unwrap();assert_eq!(snapshot.cards.len(),1);
    snapshot.cards.keys().next().unwrap().clone()
}
fn graded()->Progress{
    Progress{due:"2026-12-30".into(),interval:3,ease:2.5,reps:1,lapses:0,last:Some("2026-12-27".into()),last_grade:Some("easy".into())}
}
#[test]
fn imports_deduplicates_updates_and_reopens(){
    let root=scratch("core");let mut lib=Library::new(root.clone());
    let first=lib.insert(picture([235,90,64,255],120,80),"几何 错题").unwrap();
    assert_eq!(first.added.len(),1);assert_eq!(first.duplicates,0);
    let name=first.added[0].clone();
    let stamp=name.strip_suffix("-几何 错题.png").unwrap();
    let (day,time)=stamp.split_once('-').unwrap();
    assert_eq!(day,lib.snapshot().unwrap().cards[&name].progress.due.replace('-',""));
    assert_eq!(day.len(),8);assert_eq!(time.len(),6);
    assert!(day.bytes().chain(time.bytes()).all(|b|b.is_ascii_digit()));
    assert!(&time[..2]<"24" && &time[2..4]<"60" && &time[4..]<"60");
    let duplicate=lib.insert(picture([235,90,64,255],120,80),"换了一个名字").unwrap();
    assert_eq!(duplicate.duplicates,1);assert!(duplicate.added.is_empty());
    assert_eq!(fs::read_dir(root.join("图库")).unwrap().count(),1);
    assert_eq!(fs::read_dir(root.join("缩略图")).unwrap().count(),1);
    assert_eq!(fs::read_dir(root.join("收件箱")).unwrap().count(),0);
    assert_eq!(fs::read_dir(root.join("过程图")).unwrap().count(),0);
    lib.update(&name,Changes{progress:Some(graded()),masks:Some(vec![[0.1,0.2,0.3,0.4]]),subject:Some("数学".into())}).unwrap();
    lib.limit(35).unwrap();
    drop(lib);
    let mut reopened=Library::new(root.clone());
    let snap=reopened.snapshot().unwrap();assert_eq!(snap.limit,35);
    let card=&snap.cards[&name];assert_eq!(card.progress,graded());assert_eq!(card.masks,vec![[0.1,0.2,0.3,0.4]]);
    assert_eq!(card.width,120);assert_eq!(card.height,80);assert_eq!(card.hash.len(),64);
    assert!(reopened.update(&name,Changes{progress:Some(Progress{due:"2027-02-30".into(),..graded()}),..Changes::default()}).is_err());
    assert!(reopened.limit(0).is_err());assert!(reopened.update(&name,Changes{masks:Some(vec![[0.8,0.2,0.4,0.2]]),..Changes::default()}).is_err());
    reopened.delete(&name).unwrap();
    assert!(reopened.snapshot().unwrap().cards.is_empty());
    assert_eq!(fs::read_dir(root.join("图库")).unwrap().count(),0);
    assert_eq!(fs::read_dir(root.join("缩略图")).unwrap().count(),0);
    drop(reopened);fs::remove_dir_all(root).unwrap();
}
#[test]
fn inbox_imports_stable_transfers_and_reports_duplicates_once(){
    let root=scratch("inbox");let mut lib=Library::new(root.clone());
    let inbox=lib.folder(true);fs::write(inbox.join("手机照片.png"),encoded([35,142,170,255],160,100)).unwrap();
    std::thread::sleep(Duration::from_millis(960));
    let out=lib.scan().unwrap();assert_eq!(out.added.len(),1);assert!(out.errors.is_empty());
    assert!(!inbox.join("手机照片.png").exists());
    let name=only_name(&mut lib);assert!(name.ends_with("手机照片.png"));
    fs::write(inbox.join("重复截图.png"),encoded([35,142,170,255],160,100)).unwrap();
    std::thread::sleep(Duration::from_millis(960));
    let again=lib.scan().unwrap();assert_eq!(again.duplicates,1);assert!(again.added.is_empty());
    assert!(!inbox.join("重复截图.png").exists());
    fs::write(inbox.join("损坏.png"),b"not a png at all").unwrap();
    std::thread::sleep(Duration::from_millis(960));
    let broken=lib.scan().unwrap();assert_eq!(broken.errors.len(),1);assert!(broken.added.is_empty());
    assert!(inbox.join("损坏.png").exists());
    let recent=lib.scan().unwrap();assert!(recent.errors.is_empty());
    assert_eq!(lib.snapshot().unwrap().cards.len(),1);
    drop(lib);fs::remove_dir_all(root).unwrap();
}
#[test]
fn ink_is_composited_over_original_and_delete_cleans_it(){
    let root=scratch("ink");let mut lib=Library::new(root.clone());
    let name=lib.insert(picture([250,248,240,255],120,90),"函数练习").unwrap().added.remove(0);
    let hash=lib.snapshot().unwrap().cards[&name].hash.clone();
    let mut drawing=ImageBuffer::from_pixel(120,90,Rgba([0,0,0,0]));
    for x in 30..80 {for y in 40..48 {drawing.put_pixel(x,y,Rgba([222,38,48,255]));}}
    let mut png=Cursor::new(Vec::new());DynamicImage::ImageRgba8(drawing).write_to(&mut png,image::ImageFormat::Png).unwrap();
    let stem=lib.save_ink(&name,&hash,png.get_ref()).unwrap();
    assert_eq!(stem,name.clone()+".png");
    let file=root.join("过程图").join(&stem);assert!(file.is_file());
    let saved=image::open(&file).unwrap();
    assert_eq!(saved.dimensions(),(120,90));
    assert_eq!(saved.get_pixel(0,0).0,[250,248,240,255]);
    assert_eq!(saved.get_pixel(50,44).0,[222,38,48,255]);
    assert_eq!(lib.snapshot().unwrap().cards[&name].ink.as_deref(),Some(stem.as_str()));
    let before=fs::read(root.join("state.json")).unwrap();
    lib.save_ink(&name,&hash,png.get_ref()).unwrap();
    assert_ne!(before,fs::read(root.join("state.json")).unwrap());
    assert_eq!(lib.snapshot().unwrap().cards[&name].revision,2);
    assert!(lib.save_ink(&name,&hash,b"not png").is_err());
    drop(lib);
    let mut reopened=Library::new(root.clone());assert_eq!(reopened.snapshot().unwrap().cards[&name].ink.as_deref(),Some(stem.as_str()));
    reopened.delete(&name).unwrap();assert!(!file.exists());
    drop(reopened);fs::remove_dir_all(root).unwrap();
}
#[test]
fn retry_opens_the_same_window_after_the_other_instance_exits(){
    let root=scratch("retry");
    let mut owner=Library::new(root.clone());
    let mut waiting=Library::new(root.clone());
    assert!(waiting.snapshot().is_err());
    let name=owner.insert(picture([40,60,90,255],80,60),"新题").unwrap().added.remove(0);
    owner.limit(17).unwrap();
    assert!(waiting.snapshot().is_err());
    drop(owner);
    let snapshot=waiting.snapshot().unwrap();
    assert_eq!(snapshot.limit,17);
    assert!(snapshot.cards.contains_key(&name));
    assert_eq!(only_name(&mut waiting),name);
    assert!(Library::new(root.clone()).snapshot().is_err());
    drop(waiting);fs::remove_dir_all(root).unwrap();
}
#[test]
fn exclusive_lock_and_backup_recovery_protect_progress(){
    let root=scratch("recover");let mut lib=Library::new(root.clone());
    let name=lib.insert(picture([128,80,190,255],64,48),"电学").unwrap().added.remove(0);
    assert!(Library::new(root.clone()).snapshot().is_err());
    lib.update(&name,Changes{progress:Some(graded()),..Changes::default()}).unwrap();
    drop(lib);
    assert!(root.join("state.json.bak").is_file());
    fs::write(root.join("state.json"),b"{broken json").unwrap();
    let mut recovered=Library::new(root.clone());let snapshot=recovered.snapshot().unwrap();
    assert_eq!(snapshot.cards.len(),1);assert_eq!(snapshot.cards[&name].progress,graded());
    assert!(snapshot.alerts.iter().any(|a|a.contains("备份")));
    assert!(fs::read_dir(&root).unwrap().flatten().any(|e|e.file_name().to_string_lossy().contains("损坏")));
    drop(recovered);fs::remove_dir_all(root).unwrap();
}
#[test]
fn rejects_corrupt_inputs_without_mutating_library(){
    assert!(media::from_bytes(vec![0,1,2,3,4]).is_err());
    assert!(media::from_bytes(encoded([0,0,0,255],8,8)).is_ok());
    let root=scratch("bad-input");let mut lib=Library::new(root.clone());
    let mut out=Default::default();lib.import_path(&root.join("missing.png"),false,&mut out);
    assert_eq!(out.errors.len(),1);assert!(lib.snapshot().unwrap().cards.is_empty());
    drop(lib);fs::remove_dir_all(root).unwrap();
}
fn sync_change(key:Option<String>,name:&str,photo:&str,ink:Option<String>,replace_ink:bool,fields:celinium_sync::Fields)->celinium_sync::Change{
    celinium_sync::Change{key,name:name.into(),photo:photo.into(),ink,replace_ink,fields}
}
fn sync_fields(due:&str,masks:Vec<[f32;4]>,subject:&str)->celinium_sync::Fields{
    celinium_sync::Fields{progress:celinium_sync::Progress{due:due.into(),interval:0,ease:2.5,reps:0,lapses:0,last:None,last_grade:None},masks,subject:subject.into(),width:120,height:80}
}
fn sync_plan(expected:String,cursor:Option<celinium_sync::Cursor>,changes:Vec<celinium_sync::Change>,remove:Vec<String>)->celinium_sync::Plan{
    celinium_sync::Plan{report:Default::default(),expected,cursor,changes,remove}
}
#[test]
fn sync_apply_installs_remote_media_rolls_back_and_cleans_up(){
    let root=scratch("sync-apply");let mut lib=Library::new(root.clone());assert!(lib.snapshot().unwrap().cards.is_empty());
    let temp=tempfile::tempdir().unwrap();
    let original=picture([210,120,75,255],120,80);let photo_id=celinium_sync::digest(&original.bytes);
    fs::write(temp.path().join(&photo_id),&original.bytes).unwrap();
    let old_ink=picture([245,245,245,255],120,80);let old_ink_id=celinium_sync::digest(&old_ink.bytes);fs::write(temp.path().join(&old_ink_id),&old_ink.bytes).unwrap();
    let name="20261227-100000-同步.png";let lib_id="f".repeat(32);
    let expected=celinium_sync::digest(&fs::read(root.join("state.json")).unwrap());
    let fields=sync_fields("2026-12-27",vec![[0.1,0.2,0.3,0.4]],"几何");
    let cursor=celinium_sync::Cursor{library:lib_id.clone(),version:1,digest:"1".repeat(64)};
    let plan=sync_plan(expected,Some(cursor.clone()),vec![sync_change(None,name,&photo_id,Some(old_ink_id.clone()),true,fields)],vec![]);
    lib.apply_sync(&plan,temp.path()).unwrap();
    let snap=lib.snapshot().unwrap();let card=&snap.cards[name];assert_eq!(card.progress.due,"2026-12-27");assert_eq!(card.masks,vec![[0.10000000149011612,0.20000000298023224,0.30000001192092896,0.4000000059604645]]);assert_eq!(card.subject,"几何");assert_eq!(card.ink.as_deref(),Some("20261227-100000-同步.png.png"));assert_eq!(card.hash,original.hash);
    assert_eq!(fs::read(root.join("图库").join(name)).unwrap(),original.bytes.as_slice());assert!(root.join("缩略图").join(format!("{name}.png")).is_file());assert_eq!(fs::read(root.join("过程图").join(format!("{name}.png"))).unwrap(),old_ink.bytes.as_slice());
    assert_eq!(serde_json::from_slice::<celinium_sync::Cursor>(&fs::read(root.join("sync.json")).unwrap()).unwrap().version,1);
    drop(lib);lib=Library::new(root.clone());assert!(lib.snapshot().unwrap().cards.contains_key(name));

    // Corrupt downloaded ink is rejected before any local file or state changes.
    let before_state=fs::read(root.join("state.json")).unwrap();let bad_id=celinium_sync::digest(b"not a png");fs::write(temp.path().join(&bad_id),b"not a png").unwrap();
    let bad=sync_plan(celinium_sync::digest(&before_state),Some(celinium_sync::Cursor{version:2,digest:"2".repeat(64),..cursor.clone()}),vec![sync_change(Some(name.into()),name,&photo_id,Some(bad_id),true,sync_fields("2026-12-30",vec![], "化学"))],vec![]);
    assert!(lib.apply_sync(&bad,temp.path()).is_err());assert_eq!(fs::read(root.join("state.json")).unwrap(),before_state);assert_eq!(fs::read(root.join("过程图").join(format!("{name}.png"))).unwrap(),old_ink.bytes.as_slice());

    let new_ink=picture([75,120,240,255],120,80);let new_ink_id=celinium_sync::digest(&new_ink.bytes);fs::write(temp.path().join(&new_ink_id),&new_ink.bytes).unwrap();
    let expected=celinium_sync::digest(&fs::read(root.join("state.json")).unwrap());
    let update=sync_plan(expected,Some(celinium_sync::Cursor{library:lib_id.clone(),version:2,digest:"2".repeat(64)}),vec![sync_change(Some(name.into()),name,&photo_id,Some(new_ink_id.clone()),true,sync_fields("2026-12-30",vec![], "化学"))],vec![]);
    lib.apply_sync(&update,temp.path()).unwrap();let snap=lib.snapshot().unwrap();assert_eq!(snap.cards[name].progress.due,"2026-12-30");assert!(snap.cards[name].masks.is_empty());assert_eq!(fs::read(root.join("过程图").join(format!("{name}.png"))).unwrap(),new_ink.bytes.as_slice());

    // A later item fails after the first has replaced a process image.
    let before=fs::read(root.join("state.json")).unwrap();
    let conflicting="已有文件.png";
    let untracked=root.join("图库").join(conflicting);
    fs::write(&untracked,b"untracked").unwrap();
    let invalid=sync_plan(celinium_sync::digest(&before),None,vec![
        sync_change(Some(name.into()),name,&photo_id,Some(old_ink_id),true,sync_fields("2026-12-31",vec![],"")),
        sync_change(None,conflicting,&photo_id,None,false,sync_fields("2026-12-31",vec![],"")),
    ],vec![]);
    assert!(lib.apply_sync(&invalid,temp.path()).is_err());
    assert_eq!(fs::read(&untracked).unwrap(),b"untracked");
    assert_eq!(fs::read(root.join("过程图").join(format!("{name}.png"))).unwrap(),new_ink.bytes);
    assert_eq!(fs::read(root.join("state.json")).unwrap(),before);
    let expected=celinium_sync::digest(&before);
    let remove=sync_plan(expected,None,vec![],vec![name.into()]);lib.apply_sync(&remove,temp.path()).unwrap();assert!(lib.snapshot().unwrap().cards.is_empty());assert!(!root.join("图库").join(name).exists());assert!(!root.join("缩略图").join(format!("{name}.png")).exists());assert!(!root.join("过程图").join(format!("{name}.png")).exists());
    assert!(!fs::read_dir(&root).unwrap().flatten().any(|e|e.file_name().to_string_lossy().starts_with(".sync-backup")));
    drop(lib);fs::remove_dir_all(root).unwrap();
}
#[test]
fn dpapi_protects_local_connection_roundtrip(){
    let plain=br#"{"address":"https://nas.example/dav","username":"reader","password":"not-in-clear"}"#;
    let sealed=crate::sync::protect(plain).unwrap();assert_ne!(sealed,plain);assert!(!sealed.windows(10).any(|w|w==b"not-in-cle"));assert_eq!(crate::sync::unprotect(&sealed).unwrap(),plain);
}
