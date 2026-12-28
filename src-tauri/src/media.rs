use image::{DynamicImage, GenericImageView, ImageDecoder, ImageFormat, ImageReader, RgbaImage};
use std::{fs, io::{Cursor, Read}, path::Path};

pub const MAX_BYTES:u64=64*1024*1024;
const MAX_PIXELS:u64=36_000_000;
pub struct Picture {pub bytes:Vec<u8>, pub ext:&'static str, pub thumb:Vec<u8>, pub hash:String, pub width:u32, pub height:u32}

fn fit(w:u32,h:u32)->Result<(),String> {
    if w==0 || h==0 || w>16384 || h>16384 || (w as u64)*(h as u64)>MAX_PIXELS {return Err("图片尺寸过大或无效，请先裁剪。".into());}
    Ok(())
}
fn encode(img:&DynamicImage,fmt:ImageFormat)->Result<Vec<u8>,String> {
    let mut out=Cursor::new(Vec::new());
    img.write_to(&mut out,fmt).map_err(|e|e.to_string())?;
    Ok(out.into_inner())
}
fn unpack(data:&[u8])->Result<(DynamicImage,image::metadata::Orientation,ImageFormat),String> {
    if data.len() as u64>MAX_BYTES {return Err("单张图片不能超过 64 MB。".into());}
    let mut reader=ImageReader::new(Cursor::new(data)).with_guessed_format().map_err(|e|e.to_string())?;
    let format=reader.format().ok_or("无法识别图片格式。")?;
    if !matches!(format,ImageFormat::Png|ImageFormat::Jpeg|ImageFormat::Bmp|ImageFormat::WebP|ImageFormat::Gif) {return Err("请使用 JPG、PNG、WebP、GIF 或 BMP 图片。".into());}
    let mut limits=image::Limits::default();
    limits.max_alloc=Some(320*1024*1024);
    reader.limits(limits);
    let mut decoder=reader.into_decoder().map_err(|_|"图片不完整或已损坏。")?;
    let (w,h)=decoder.dimensions(); fit(w,h)?;
    let orientation=decoder.orientation().unwrap_or(image::metadata::Orientation::NoTransforms);
    let mut img=DynamicImage::from_decoder(decoder).map_err(|_|"无法解码图片，请检查文件。")?;
    img.apply_orientation(orientation);
    Ok((img,orientation,format))
}

// Use the operating system's SHA-256 provider for file and pixel fingerprints.
#[link(name="bcrypt")]
extern "system" {
    fn BCryptOpenAlgorithmProvider(handle:*mut *mut std::ffi::c_void,id:*const u16,implementation:*const u16,flags:u32)->i32;
    fn BCryptHash(handle:*mut std::ffi::c_void,secret:*const u8,secret_len:u32,bytes:*const u8,n:u32,out:*mut u8,out_len:u32)->i32;
    fn BCryptCloseAlgorithmProvider(handle:*mut std::ffi::c_void,flags:u32)->i32;
}
fn fingerprint(img:&DynamicImage)->Result<String,String>{
    let rgba=img.to_rgba8();
    let mut hash=[0u8;32];
    let mut handle=std::ptr::null_mut();
    let name:Vec<u16>="SHA256\0".encode_utf16().collect();
    // The slices outlive the synchronous calls. fit() bounds the byte count to u32.
    unsafe {
        if BCryptOpenAlgorithmProvider(&mut handle,name.as_ptr(),std::ptr::null(),0)<0 {return Err("Windows 无法打开图片校验服务。".into())}
        let status=BCryptHash(handle,std::ptr::null(),0,rgba.as_ptr(),rgba.len() as u32,hash.as_mut_ptr(),32);
        BCryptCloseAlgorithmProvider(handle,0);
        if status<0 {return Err("图片校验失败。".into());}
    }
    Ok(hash.iter().map(|b|format!("{b:02x}")).collect())
}
fn prepare(img:DynamicImage,original:Option<(Vec<u8>,&'static str)>)->Result<Picture,String>{
    let (width,height)=img.dimensions();
    let hash=fingerprint(&img)?;
    let thumb=encode(&img.thumbnail(440,300),ImageFormat::Png)?;
    let (bytes,ext)=match original {Some(pair)=>pair,None=>(encode(&img,ImageFormat::Png)?,"png")};
    if bytes.len() as u64>MAX_BYTES {return Err("转换后的图片超过 64 MB，请先裁剪。".into());}
    Ok(Picture{bytes,ext,thumb,hash,width,height})
}
pub fn validate_process(file: &Path, width: u32, height: u32) -> Result<(), String> {
    const BAD: &str = "服务器过程图与题目不符，已停止同步。";
    let mut reader = ImageReader::open(file).map_err(|_| BAD)?.with_guessed_format().map_err(|_| BAD)?;
    if reader.format() != Some(ImageFormat::Png) { return Err(BAD.into()); }
    let mut limits = image::Limits::default();
    limits.max_alloc = Some(320 * 1024 * 1024);
    reader.limits(limits);
    let decoder = reader.into_decoder().map_err(|_| BAD)?;
    if decoder.dimensions() != (width, height) { return Err(BAD.into()); }
    DynamicImage::from_decoder(decoder).map_err(|_| BAD)?;
    Ok(())
}

pub fn read(path:&Path)->Result<Picture,String>{
    let file=fs::File::open(path).map_err(|e|e.to_string())?;
    let mut data=vec![];
    if file.metadata().map_err(|e|e.to_string())?.len()>MAX_BYTES{return Err("单张图片不能超过 64 MB。".into());}
    file.take(MAX_BYTES+1).read_to_end(&mut data).map_err(|e|e.to_string())?;
    from_bytes(data)
}
pub fn from_bytes(data:Vec<u8>)->Result<Picture,String>{
    let (img,orientation,format)=unpack(&data)?;
    let original=match (orientation,format) {
        (image::metadata::Orientation::NoTransforms,ImageFormat::Jpeg)=>Some((data,"jpg")),
        (image::metadata::Orientation::NoTransforms,ImageFormat::Png)=>Some((data,"png")),
        _=>None,
    };
    prepare(img,original)
}
pub fn clipboard()->Result<Picture,String>{
    let mut clipboard=arboard::Clipboard::new().map_err(|_|"剪贴板忙，请稍后重试。")?;
    let raw=clipboard.get_image().map_err(|_|"剪贴板里没有图片。用 Win + Shift + S 截图后再粘贴。")?;
    fit(raw.width as u32,raw.height as u32)?;
    let rgba=RgbaImage::from_raw(raw.width as u32,raw.height as u32,raw.bytes.into_owned()).ok_or("无法解析剪贴板图片。")?;
    prepare(DynamicImage::ImageRgba8(rgba),None)
}
pub fn compose(base_path:&Path,ink:&[u8])->Result<Vec<u8>,String>{
    if ink.len() as u64>MAX_BYTES{return Err("笔迹文件过大。".into());}
    let original=fs::read(base_path).map_err(|_|"原图丢失，无法保存过程。请重新导入原题后再试。")?;
    let (base,_,_)=unpack(&original)?;
    let (overlay,_,format)=unpack(ink)?;
    if format!=ImageFormat::Png{return Err("笔迹必须为 PNG 格式。".into());}
    let (w,h)=base.dimensions();
    let mut paper=base.into_rgba8();
    let marks=overlay.resize_exact(w,h,image::imageops::FilterType::CatmullRom).into_rgba8();
    if paper.dimensions()!=marks.dimensions(){return Err("笔迹尺寸不匹配。".into());}
    for (dst,src) in paper.pixels_mut().zip(marks.pixels()){
        let alpha=src[3] as f32/255.0;
        for c in 0..3 {dst[c]=(src[c] as f32*alpha+dst[c] as f32*(1.0-alpha)).round() as u8;}
        dst[3]=255;
    }
    encode(&DynamicImage::ImageRgba8(paper),ImageFormat::Png)
}
