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
    let stem=lib.save_ink(&hash,png.get_ref()).unwrap();
    assert_eq!(stem,name.clone()+".png");
    let file=root.join("过程图").join(&stem);assert!(file.is_file());
    let saved=image::open(&file).unwrap();
    assert_eq!(saved.dimensions(),(120,90));
    assert_eq!(saved.get_pixel(0,0).0,[250,248,240,255]);
    assert_eq!(saved.get_pixel(50,44).0,[222,38,48,255]);
    assert_eq!(lib.snapshot().unwrap().cards[&name].ink.as_deref(),Some(stem.as_str()));
    assert!(lib.save_ink(&hash,b"not png").is_err());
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
