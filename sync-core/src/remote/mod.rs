//! Protocol adapters only receive relative, internally generated names.
mod dav;
mod smb;

use crate::{Connection, Result};
use percent_encoding::percent_decode_str;
use std::{
    io::{self, Read, Write},
    time::Duration,
};
use url::Url;

const CONNECT: Duration = Duration::from_secs(10);
const WAIT: Duration = Duration::from_secs(35);
const NETWORK: &str = "无法连接文件服务器，请检查网络、地址和端口。";
const ACCESS: &str = "服务器拒绝访问，请检查用户名、密码和文件夹读写权限。";
const IO: &str = "文件传输中断，请检查网络和存储空间后重试。";
const ADDRESS: &str = "请输入有效的服务器和文件夹地址，用户名和密码请单独填写。";

pub(crate) trait Remote {
    fn list(&mut self, dir: &str) -> Result<Vec<String>>;
    fn mkdir(&mut self, dir: &str) -> Result<()>;
    fn read(&mut self, path: &str, out: &mut dyn Write, limit: u64) -> Result<()>;
    fn write(&mut self, path: &str, input: &mut dyn Read, len: u64) -> Result<()>;
    fn publish(&mut self, from: &str, to: &str, folder: bool) -> Result<()>;
    fn remove(&mut self, path: &str, folder: bool);
}

pub(crate) fn open(c: &Connection) -> Result<Box<dyn Remote>> {
    let url = validated(c)?;
    let path = decoded(url.path())?;
    let segments = path.trim_matches('/');
    let addr = format!(
        "{}:{}",
        url.host().ok_or(ADDRESS)?,
        url.port_or_known_default().unwrap_or(445)
    );
    match url.scheme() {
        "http" | "https" => Ok(Box::new(dav::Dav::connect(c, url))),
        "smb" => Ok(Box::new(smb::Smb::connect(c, &addr, segments)?)),
        _ => Err(ADDRESS.into()),
    }
}

fn decoded(value: &str) -> Result<String> {
    percent_decode_str(value)
        .decode_utf8()
        .map(|v| v.into_owned())
        .map_err(|_| ADDRESS.into())
}

/// Ignore obsolete saved connections without opening a socket or reusing credentials.
pub fn supports_protocol(address: &str) -> bool {
    address.trim().split_once("://").is_some_and(|(scheme, _)| {
        ["https", "http", "smb"]
            .iter()
            .any(|s| scheme.eq_ignore_ascii_case(s))
    })
}

pub(crate) fn validated(c: &Connection) -> Result<Url> {
    let raw = c.address.trim();
    if [raw, &c.username, &c.password]
        .iter()
        .any(|v| v.len() > 4096 || v.chars().any(char::is_control))
        || raw.contains('\\')
    {
        return Err(ADDRESS.into());
    }
    let (_, tail) = raw.split_once("://").ok_or(ADDRESS)?;
    if !supports_protocol(raw) {
        return Err("仅支持 WebDAV（https:// 或 http://）和 SMB（smb://）。".into());
    }
    if tail
        .split('/')
        .next()
        .is_none_or(|a| a.is_empty() || a.contains('@'))
    {
        return Err(ADDRESS.into());
    }
    for part in tail.split('/').skip(1) {
        let s = decoded(part)?;
        if matches!(s.as_str(), "." | "..")
            || s.contains(['/', '\\'])
            || s.chars().any(char::is_control)
        {
            return Err(ADDRESS.into());
        }
    }
    let url = Url::parse(raw).map_err(|_| ADDRESS)?;
    if url.host().is_none()
        || url.port() == Some(0)
        || !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
    {
        return Err(ADDRESS.into());
    }
    match url.scheme() {
        "http" | "https" if c.username.contains(':') => return Err(ADDRESS.into()),
        "smb" if url.path().trim_matches('/').is_empty() => {
            return Err("SMB 地址需要包含共享名，例如 smb://nas/Study。".into())
        }
        _ => (),
    }
    if url.scheme() == "http" && !c.allow_plain {
        return Err("HTTP 会明文传输密码和题库，请先确认使用可信网络。".into());
    }
    Ok(url)
}

fn copy_bounded(input: &mut dyn Read, out: &mut dyn Write, limit: u64) -> io::Result<()> {
    let n = io::copy(&mut input.take(limit + 1), out)?;
    if n > limit {
        return Err(io::Error::other("size limit"));
    }
    Ok(())
}
