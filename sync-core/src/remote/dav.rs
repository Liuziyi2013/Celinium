use super::*;
use base64::{engine::general_purpose::STANDARD, Engine};
use quick_xml::{events::Event, Reader};
use ureq::{
    http::{Request, Response},
    Agent, Body, SendBody,
};

pub struct Dav {
    agent: Agent,
    base: String,
    auth: Option<String>,
}
impl Dav {
    pub fn connect(c: &Connection, url: Url) -> Self {
        #[allow(deprecated)]
        let _ = rustls::crypto::ring::default_provider().install_default();
        let agent = Agent::config_builder()
            .http_status_as_error(false)
            .max_redirects(0)
            .allow_non_standard_methods(true)
            .proxy(None)
            .timeout_connect(Some(CONNECT))
            .timeout_resolve(Some(CONNECT))
            .timeout_per_read(Some(WAIT))
            .timeout_per_write(Some(WAIT))
            .timeout_global(Some(Duration::from_secs(600)))
            .build()
            .into();
        let base = url.as_str().trim_end_matches('/').to_owned();
        let auth = (!c.username.is_empty() || !c.password.is_empty()).then(|| {
            format!(
                "Basic {}",
                STANDARD.encode(format!("{}:{}", c.username, c.password))
            )
        });
        Self { agent, base, auth }
    }
    fn request(&self, method: &str, path: &str) -> ureq::http::request::Builder {
        let r = Request::builder()
            .method(method)
            .uri(format!("{}/{path}", self.base));
        if let Some(auth) = &self.auth {
            r.header("Authorization", auth)
        } else {
            r
        }
    }
    fn run(
        &self,
        request: std::result::Result<Request<impl ureq::AsSendBody>, ureq::http::Error>,
    ) -> Result<Response<Body>> {
        let response = self
            .agent
            .run(request.map_err(|_| ADDRESS)?)
            .map_err(|_| "WebDAV 连接失败，请检查网络、地址和 HTTPS 证书。")?;
        match response.status().as_u16() {
            200..=299 => Ok(response),
            300..=399 => Err("WebDAV 地址发生重定向，请直接填写最终目录地址。".into()),
            401 | 403 => Err(ACCESS.into()),
            412 => Err("另一台设备刚刚写入了数据，请重新同步。".into()),
            n => Err(format!("WebDAV 返回 {n}，请检查目录和读写权限。")),
        }
    }
}
impl Remote for Dav {
    fn list(&mut self, dir: &str) -> Result<Vec<String>> {
        let path = if dir.is_empty() {
            String::new()
        } else {
            format!("{dir}/")
        };
        let mut reply=self.run(self.request("PROPFIND",&path).header("Depth","1").header("Content-Type","application/xml; charset=utf-8")
            .body(r#"<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"#))?;
        if reply.status().as_u16() != 207 {
            return Err("此地址没有返回 WebDAV 文件列表。".into());
        }
        let mut xml = Vec::new();
        copy_bounded(
            &mut reply.body_mut().as_reader(),
            &mut xml,
            32 * 1024 * 1024,
        )
        .map_err(|_| IO)?;
        entries(&xml, &format!("{}/{path}", self.base))
    }
    fn mkdir(&mut self, dir: &str) -> Result<()> {
        self.run(self.request("MKCOL", &format!("{dir}/")).body(()))?;
        Ok(())
    }
    fn read(&mut self, path: &str, out: &mut dyn Write, limit: u64) -> Result<()> {
        let mut reply = self.run(
            self.request("GET", path)
                .header("Cache-Control", "no-cache")
                .body(()),
        )?;
        copy_bounded(&mut reply.body_mut().as_reader(), out, limit).map_err(|_| IO.into())
    }
    fn write(&mut self, path: &str, input: &mut dyn Read, len: u64) -> Result<()> {
        self.run(
            self.request("PUT", path)
                .header("Content-Length", len)
                .header("If-None-Match", "*")
                .body(SendBody::from_reader(input)),
        )?;
        Ok(())
    }
    fn publish(&mut self, from: &str, to: &str, folder: bool) -> Result<()> {
        let slash = if folder { "/" } else { "" };
        self.run(
            self.request("MOVE", &format!("{from}{slash}"))
                .header("Destination", format!("{}/{to}{slash}", self.base))
                .header("Overwrite", "F")
                .body(()),
        )?;
        Ok(())
    }
    fn remove(&mut self, path: &str, folder: bool) {
        let slash = if folder { "/" } else { "" };
        let _ = self.run(self.request("DELETE", &format!("{path}{slash}")).body(()));
    }
}

// Consume hrefs only as names. Never follow a server-supplied URL.
fn entries(xml: &[u8], base: &str) -> Result<Vec<String>> {
    let bad = "WebDAV 目录不完整，请检查服务器地址和读取权限。";
    let mut r = Reader::from_reader(xml);
    let base = Url::parse(base).map_err(|_| ADDRESS)?;
    let prefix = format!("{}/", decoded(base.path())?.trim_end_matches('/'));
    let mut list = Vec::new();
    let mut seen = false;
    let mut finished = false;
    let mut depth = 0;
    loop {
        match r.read_event().map_err(|_| bad)? {
            Event::Start(e) if e.local_name().as_ref() == "href" && depth == 2 => {
                let t = r.read_text(e.name()).map_err(|_| bad)?;
                let href = quick_xml::escape::unescape(t.trim()).map_err(|_| bad)?;
                let u = base.join(&href).map_err(|_| bad)?;
                let path = decoded(u.path())?;
                let name = path.trim_end_matches('/');
                if name == prefix.trim_end_matches('/') {
                    seen = true;
                    continue;
                }
                if let Some(file) = name.strip_prefix(&prefix) {
                    if !file.is_empty() && !file.contains('/') {
                        list.push(file.to_string());
                    }
                }
            }
            Event::Start(_) => depth += 1,
            Event::End(e) => {
                depth -= 1;
                if depth == 0 && e.local_name().as_ref() == "multistatus" {
                    finished = true;
                }
            }
            Event::DocType(_) => return Err(bad.into()),
            Event::Eof => break,
            _ => (),
        }
    }
    if !seen || !finished || depth != 0 {
        return Err(bad.into());
    }
    Ok(list)
}
