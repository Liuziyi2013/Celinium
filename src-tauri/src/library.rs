use crate::media::{self, Picture};
use serde::{Serialize,Deserialize};
use std::{collections::{BTreeMap,HashMap,HashSet}, fs::{self,File,OpenOptions}, io::{self,Write},os::windows::fs::OpenOptionsExt,path::{Path,PathBuf},time::{SystemTime,Duration}};

#[derive(Debug,Serialize,Deserialize,Clone,PartialEq)]
#[serde(rename_all="camelCase")]
pub struct Progress {
    pub due:String, pub interval:u32, pub ease:f64, pub reps:u32, pub lapses:u32,
    pub last:Option<String>, pub last_grade:Option<String>,
}
#[derive(Debug,Serialize,Deserialize,Clone)]
pub struct Card {
    #[serde(flatten)] pub progress:Progress,
    pub ink:Option<String>, #[serde(default)] pub masks:Vec<[f64;4]>,
    pub hash:String,pub width:u32,pub height:u32,
    #[serde(default)] pub subject:String,
    #[serde(default)] pub revision:u64,
}
#[derive(Serialize,Deserialize,Default,Clone)]
struct Data {cards:BTreeMap<String,Card>}
#[derive(Serialize,Deserialize)]
struct Config {limit:u32}
#[derive(Serialize)]
pub struct Snapshot {pub cards:BTreeMap<String,Card>,pub root:PathBuf,pub limit:u32,pub alerts:Vec<String>}
#[derive(Serialize,Default)]
pub struct Output {pub added:Vec<String>,pub duplicates:u32,pub errors:Vec<String>}
#[derive(Deserialize,Default)]
pub struct Changes {pub progress:Option<Progress>,pub masks:Option<Vec<[f64;4]>>,pub subject:Option<String>}

#[derive(PartialEq,Clone,Copy)]
struct Stamp {len:u64,modified:SystemTime}
fn stamp(path:&Path)->io::Result<Stamp>{
    let m=path.symlink_metadata()?;
    if !m.is_file(){return Err(io::Error::other("仅可导入普通图片文件。"));}
    Ok(Stamp{len:m.len(),modified:m.modified()?})
}
struct Store {
    data:Data,limit:u32, _lock:File,alerts:Vec<String>,
    observed:HashMap<PathBuf,Stamp>,processed:HashMap<PathBuf,Stamp>,
}
pub struct Library {root:PathBuf,store:Result<Store,String>}

pub fn save_private(root:&Path,name:&str,bytes:&[u8])->Result<(),String>{
    if name.is_empty() || !name.starts_with('.') || name.contains(['/', '\\', ':']) {return Err("本机配置名称无效。".into());}
    atomic(&root.join(name),bytes)
}

#[link(name="kernel32")]
extern "system" {fn GetLocalTime(time:*mut [u16;8]);}
fn now()->(String,String){
    let mut t=[0u16;8];
    // SYSTEMTIME consists of eight WORD values, including weekday.
    unsafe{GetLocalTime(&mut t)};
    let [y,m,_,d,h,min,s,_]=t;
    (format!("{y:04}-{m:02}-{d:02}"),format!("{y:04}{m:02}{d:02}-{h:02}{min:02}{s:02}"))
}
fn valid_date(s:&str)->bool {
    if s.len()!=10 || !s.is_ascii() || &s[4..5]!="-" || &s[7..8]!="-" {return false;}
    let (Ok(y),Ok(m),Ok(d))=(s[..4].parse::<u32>(),s[5..7].parse::<usize>(),s[8..].parse::<u32>()) else{return false};
    let leap=y%4==0 && (y%100!=0 || y%400==0);
    (1..=12).contains(&m) && d>0 && d<=[0,31,if leap{29}else{28},31,30,31,30,31,31,30,31,30,31][m]
}
impl Progress {
    fn valid(&self)->bool {
        valid_date(&self.due) && self.last.as_deref().is_none_or(valid_date) && (1.3..=2.5).contains(&self.ease) && self.interval<=365 && matches!(self.last_grade.as_deref(),None|Some("again"|"good"|"easy"))
    }
}
fn valid_masks(masks:&[[f64;4]])->bool {
    masks.len()<=64 && masks.iter().all(|[x,y,w,h]| *x>=0. && *y>=0. && *w>0. && *h>0. && x+w<=1.000001 && y+h<=1.000001)
}
fn safe(name:&str)->bool{
    !name.is_empty() && !name.contains(['/', '\\',':','\0']) && !name.ends_with([' ','.']) && Path::new(name).file_name()==Some(std::ffi::OsStr::new(name))
}
fn atomic(path:&Path,bytes:&[u8])->Result<(),String>{
    let mut tmp=path.as_os_str().to_owned(); tmp.push(".tmp");
    let tmp=PathBuf::from(tmp);
    let write=||->io::Result<()>{
        // Remove a stale temporary entry before requesting a fresh exclusive file.
        if tmp.try_exists()? {fs::remove_file(&tmp)?;}
        let mut file=OpenOptions::new().write(true).create_new(true).open(&tmp)?;
        file.write_all(bytes)?;file.sync_all()?;drop(file);
        fs::rename(&tmp,path)
    };
    write().map_err(|e|format!("保存 {} 失败。{e}",path.file_name().unwrap_or_default().to_string_lossy()))
}
fn save(root:&Path,data:&Data)->Result<(),String>{
    let state=root.join("state.json");
    let bytes=serde_json::to_vec_pretty(data).map_err(|e|e.to_string())?;
    if state.exists(){
        let previous=fs::read(&state).map_err(|e|e.to_string())?;
        if serde_json::from_slice::<Data>(&previous).is_err(){return Err("进度文件有异常，已停止覆盖。请重新打开 Celinium。".into());}
    }
    // The rename makes the progress update atomic. Keep a second copy of the latest committed data;
    // the previous backup stays usable if refreshing it fails.
    atomic(&state,&bytes)?;
    let _=atomic(&root.join("state.json.bak"),&bytes);
    Ok(())
}
fn parse(path:&Path)->Result<Data,String>{
    let data:Data=serde_json::from_slice(&fs::read(path).map_err(|e|e.to_string())?).map_err(|e|e.to_string())?;
    for (name,c) in &data.cards {
        if !safe(name) || !c.progress.valid() || !valid_masks(&c.masks) || c.ink.as_ref().is_some_and(|f|!safe(f)) || c.hash.len()!=64 || !c.hash.bytes().all(|b|b.is_ascii_hexdigit()) || c.width==0 || c.height==0 {return Err("发现无效的记录。".into());}
    }
    Ok(data)
}


impl Store {
    fn open(root:&Path)->Result<Self,String>{
        for folder in ["图库","收件箱","过程图","缩略图"] {
            fs::create_dir_all(root.join(folder)).map_err(|e|format!("无法打开本地资料夹。{e}"))?;
        }
        let lock=OpenOptions::new().create(true).truncate(false).write(true).share_mode(0).open(root.join(".celinium.lock")).map_err(|_|"题库正在使用或无法写入，请检查另一个 Celinium 窗口。")?;
        let mut alerts=Vec::new();
        let path=root.join("state.json");
        let backup=root.join("state.json.bak");
        let data=if !path.exists() && !backup.exists(){
            let data=Data::default(); save(root,&data)?; data
        }else{match parse(&path){
            Ok(d)=>d,
            Err(_)=>{
                let d=parse(&backup).map_err(|_|"无法读取进度和备份，已保留现有文件。请检查文档中的 Celinium 文件夹。")?;
                if path.exists(){
                    let broken=root.join(format!("state-{}-损坏.json",now().1));
                    if broken.exists(){return Err("进度文件异常，请检查本地备份。".into());}
                    fs::rename(&path,broken).map_err(|e|e.to_string())?;
                }
                save(root,&d)?;
                alerts.push("进度文件异常，已从上一次备份恢复。".into());d
            }
        }};
        for dir in ["图库","缩略图","过程图"] {
            for entry in fs::read_dir(root.join(dir)).map_err(|e|e.to_string())?.flatten(){
                let file=entry.file_name();let Some(original)=file.to_str().and_then(|s|s.strip_suffix(".deleting")) else {continue;};
                let card=if dir=="图库" {original} else {original.strip_suffix(".png").unwrap_or("")};
                if !safe(card) || !card.starts_with(|c:char|c.is_ascii_digit()) || !matches!(Path::new(card).extension().and_then(|s|s.to_str()),Some("jpg"|"png")){continue;}
                let target=root.join(dir).join(original);
                if data.cards.contains_key(card) && !target.exists(){fs::rename(entry.path(),target).map_err(|e|e.to_string())?;}
                else if !data.cards.contains_key(card){let _=fs::remove_file(entry.path());}
            }
        }
        let config_path=root.join("config.json");
        let limit=if config_path.exists(){
            match fs::read(&config_path).ok().and_then(|s|serde_json::from_slice::<Config>(&s).ok()){
                Some(config) if (1..=200).contains(&config.limit)=>config.limit,
                _=>{alerts.push("设置无法读取，暂用每轮 20 张。".into());20}
            }
        }else{atomic(&config_path,br#"{"limit":20}"#)?;20};
        let missing=data.cards.keys().filter(|name|!root.join("图库").join(name).is_file()).count();
        if missing>0 {alerts.push(format!("有 {missing} 张原图丢失。重新导入对应图片可恢复。"));}
        Ok(Self{data,limit,_lock:lock,alerts,observed:HashMap::new(),processed:HashMap::new()})
    }
}
fn stem(raw:&str)->String {
    let clean:String=raw.chars().filter(|c|!c.is_control() && !"<>:\"/\\|?*".contains(*c)).take(50).collect();
    match clean.trim_matches([' ','.']) {""=>"题图".into(),v=>v.to_owned()}
}
impl Library {
    pub fn new(root:PathBuf)->Self{let store=Store::open(&root);Self{root,store}}
    fn store(&mut self)->Result<&mut Store,String>{self.store.as_mut().map_err(|s|s.clone())}
    pub fn snapshot(&mut self)->Result<Snapshot,String>{
        // An earlier lock or filesystem error can be resolved while this window stays open.
        if self.store.is_err() {self.store=Store::open(&self.root);}
        let root=self.root.clone();let s=self.store()?;
        Ok(Snapshot{root,cards:s.data.cards.clone(),limit:s.limit,alerts:std::mem::take(&mut s.alerts)})
    }
    pub fn folder(&self,inbox:bool)->PathBuf{if inbox {self.root.join("收件箱")} else {self.root.clone()}}
    pub fn limit(&mut self,limit:u32)->Result<(),String>{
        if !(1..=200).contains(&limit){return Err("每轮可选 1 到 200 张。".into());}
        let path=self.root.join("config.json");
        let s=self.store()?;
        atomic(&path,&serde_json::to_vec_pretty(&Config{limit}).map_err(|e|e.to_string())?)?;
        s.limit=limit;Ok(())
    }
    pub fn insert(&mut self,img:Picture,raw:&str)->Result<Output,String>{
        let root=self.root.clone(); let s=self.store()?;
        let mut out=Output::default();
        let (today,stamp)=now();
        let base=stem(raw);
        let mut name=format!("{stamp}-{base}.{}",img.ext);
        let mut index=1;
        let same=s.data.cards.iter().find(|(_,c)| c.hash==img.hash && c.width==img.width && c.height==img.height);
        if let Some((old,_))=same{
            name=old.clone();
            if !root.join("缩略图").join(format!("{name}.png")).is_file(){atomic(&root.join("缩略图").join(format!("{name}.png")),&img.thumb)?;}
            if !root.join("图库").join(&name).is_file(){
                atomic(&root.join("图库").join(&name),&img.bytes)?;
                out.added.push(name);
            }else{out.duplicates=1;}
            return Ok(out);
        }
        while s.data.cards.contains_key(&name) || root.join("图库").join(&name).exists(){
            index+=1;name=format!("{stamp}-{base}-{index}.{}",img.ext);
        }
        let original=root.join("图库").join(&name);let thumb=root.join("缩略图").join(format!("{name}.png"));
        atomic(&original,&img.bytes)?;
        if let Err(e)=atomic(&thumb,&img.thumb){let _=fs::remove_file(&original);return Err(e);}
        let card=Card{progress:Progress{due:today,interval:0,ease:2.5,reps:0,lapses:0,last:None,last_grade:None},
            ink:None,masks:vec![],hash:img.hash,width:img.width,height:img.height,subject:String::new(),revision:0};
        s.data.cards.insert(name.clone(),card);
        if let Err(e)=save(&root,&s.data){s.data.cards.remove(&name);let _=fs::remove_file(&original);let _=fs::remove_file(&thumb);return Err(e);}
        out.added.push(name); Ok(out)
    }


    pub fn import_path(&mut self,path:&Path,from_inbox:bool,out:&mut Output){
        let import=||->Result<Output,String>{
            let before=stamp(path).map_err(|e|e.to_string())?;
            let pic=media::read(path)?;
            if stamp(path).ok()!=Some(before){return Err("图片仍在写入，请稍后重试。".into());}
            let result=self.insert(pic,&path.file_stem().unwrap_or_default().to_string_lossy())?;
            if from_inbox && stamp(path).ok()==Some(before){
                // Only consume a transfer after both the media and its metadata are durable.
                if fs::remove_file(path).is_err(){
                    let mut r=result;r.errors.push("题图已保存，收件箱原件暂时被占用。".into());return Ok(r)
                }
            }
            Ok(result)
        };
        match {let mut run=import;run()} {
            Ok(r)=>{out.added.extend(r.added);out.duplicates+=r.duplicates;out.errors.extend(r.errors);},
            Err(e)=>out.errors.push(format!("{} · {e}",path.file_name().unwrap_or_default().to_string_lossy())),
        }
    }
    pub fn scan(&mut self)->Result<Output,String>{
        let mut out=Output::default();let mut seen=HashSet::new();
        let entries=fs::read_dir(self.root.join("收件箱")).map_err(|e|e.to_string())?;
        let mut ready=vec![];
        let s=self.store()?;
        for entry in entries.flatten(){
            let path=entry.path();
            let ext=path.extension().unwrap_or_default().to_string_lossy().to_ascii_lowercase();
            if !matches!(ext.as_str(),"jpg"|"jpeg"|"png"|"gif"|"bmp"|"webp"|"heic"|"heif"){continue;}
            let Ok(st)=stamp(&path) else{continue;};
            seen.insert(path.clone());
            if st.len==0 || s.processed.get(&path)==Some(&st){continue;}
            let same=s.observed.insert(path.clone(),st)==Some(st);
            if !same && st.modified.elapsed().unwrap_or_default()<Duration::from_millis(900){continue;}
            if ready.len()<8 {ready.push((path,st));}
        }
        s.observed.retain(|k,_|seen.contains(k));s.processed.retain(|k,_|seen.contains(k));
        for (path,st) in ready {
            self.import_path(&path,true,&mut out);
            self.store()?.processed.insert(path,st);
        }
        Ok(out)
    }


    pub fn update(&mut self,name:&str,changes:Changes)->Result<(),String>{
        let root=self.root.clone();let s=self.store()?;
        let mut data=s.data.clone();
        let c=data.cards.get_mut(name).ok_or("题目已不存在。")?;
        if let Some(progress)=changes.progress{
            if !progress.valid(){return Err("评分数据异常，未保存。".into());}c.progress=progress;
        }
        if let Some(masks)=changes.masks{
            if !valid_masks(&masks){return Err("遮挡区域不正确或超过 64 块。".into());}c.masks=masks;
        }
        if let Some(subject)=changes.subject{
            if subject.chars().count()>24{return Err("科目名称过长。".into());}c.subject=subject;
        }
        save(&root,&data)?; s.data=data;Ok(())
    }
    pub fn save_ink(&mut self,name:&str,id:&str,bytes:&[u8])->Result<String,String>{
        let root=self.root.clone();let s=self.store()?;
        let mut data=s.data.clone();
        let c=data.cards.get_mut(name).filter(|c|c.hash==id).ok_or("手写对应的题目不存在。")?;
        let base=root.join("图库").join(name);
        let composed=media::compose(&base,bytes)?;
        let filename=format!("{name}.png");
        let path=root.join("过程图").join(&filename);
        let mut transaction=sync::MediaTransaction::default();
        transaction.install(&path,c.ink.as_ref()==Some(&filename),composed.as_slice())?;
        c.ink=Some(filename.clone());
        c.revision=c.revision.saturating_add(1);
        save(&root,&data)?;
        transaction.commit();
        s.data=data;
        Ok(filename)
    }
    pub fn delete(&mut self,name:&str)->Result<(),String>{
        let root=self.root.clone();let s=self.store()?;
        let mut data=s.data.clone();let card=data.cards.remove(name).ok_or("卡片已删除。")?;
        let mut paths=vec![root.join("图库").join(name),root.join("缩略图").join(format!("{name}.png"))];
        if let Some(ink)=card.ink{paths.push(root.join("过程图").join(ink));}
        let mut moved=vec![];
        let transaction=|| ->Result<(),String>{
            for path in paths{
                if path.try_exists().map_err(|e|e.to_string())?{
                    let mut tmp=path.as_os_str().to_os_string();tmp.push(".deleting");let tmp=PathBuf::from(tmp);
                    if tmp.exists(){return Err("检测到待恢复的文件，请先重启。".into());}
                    fs::rename(&path,&tmp).map_err(|e|e.to_string())?;moved.push((path,tmp));
                }
            }
            save(&root,&data)
        };
        if let Err(e)=transaction(){for (path,tmp) in moved {let _=fs::rename(tmp,path);}return Err(e);}
        s.data=data;
        for (_,tmp) in moved {if fs::remove_file(tmp).is_err(){s.alerts.push("有文件正在使用，重启时将继续清理。".into());}}
        if let Ok(bytes)=serde_json::to_vec_pretty(&s.data){let _=atomic(&root.join("state.json.bak"),&bytes);}
        Ok(())
    }
}

mod sync;
