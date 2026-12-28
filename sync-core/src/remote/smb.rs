use super::*;
use smb2::{ClientConfig, ErrorKind, SmbClient, Tree};
use tokio::runtime::{Builder, Runtime};

pub struct Smb {
    client: SmbClient,
    tree: Tree,
    prefix: String,
    rt: Runtime,
}
fn message(e: smb2::Error) -> String {
    match e.kind() {
        ErrorKind::AuthRequired | ErrorKind::AccessDenied | ErrorKind::SigningRequired => ACCESS,
        ErrorKind::NotFound => "SMB 共享或文件不存在，请检查共享名和目录。",
        ErrorKind::DiskFull => "SMB 共享空间不足。",
        ErrorKind::AlreadyExists => "另一台设备刚刚写入了数据，请重新同步。",
        ErrorKind::ConnectionLost | ErrorKind::TimedOut => NETWORK,
        _ => "SMB 连接或传输失败，请检查账号、SMB 2/3 服务和读写权限。",
    }
    .into()
}
impl Smb {
    pub fn connect(c: &Connection, addr: &str, path: &str) -> Result<Self> {
        let rt = Builder::new_current_thread()
            .enable_all()
            .build()
            .map_err(|_| NETWORK)?;
        let (share, sub) = path.split_once('/').unwrap_or((path, ""));
        let (domain, username) = c.username.split_once('\\').unwrap_or(("", &c.username));
        let mut client = rt
            .block_on(SmbClient::connect(ClientConfig {
                addr: addr.into(),
                timeout: CONNECT,
                response_timeout: Some(WAIT),
                username: username.into(),
                password: c.password.clone(),
                domain: domain.into(),
                dfs_enabled: false,
                auto_reconnect: false,
                ..Default::default()
            }))
            .map_err(message)?;
        let tree = rt.block_on(client.connect_share(share)).map_err(message)?;
        let prefix = if sub.is_empty() {
            String::new()
        } else {
            format!("{sub}/")
        };
        Ok(Self {
            client,
            tree,
            prefix,
            rt,
        })
    }
    fn full(&self, path: &str) -> String {
        format!("{}{path}", self.prefix)
    }
}
impl Remote for Smb {
    fn list(&mut self, dir: &str) -> Result<Vec<String>> {
        let path = self.full(dir);
        let entries = self
            .rt
            .block_on(
                self.client
                    .list_directory(&mut self.tree, path.trim_end_matches('/')),
            )
            .map_err(message)?;
        Ok(entries
            .into_iter()
            .filter(|e| !matches!(e.name.as_str(), "." | ".."))
            .map(|e| e.name)
            .collect())
    }
    fn mkdir(&mut self, dir: &str) -> Result<()> {
        let path = self.full(dir);
        self.rt
            .block_on(self.client.create_directory(&self.tree, &path))
            .map_err(message)
    }
    fn read(&mut self, path: &str, out: &mut dyn Write, limit: u64) -> Result<()> {
        let path = self.full(path);
        self.rt.block_on(async {
            let mut source = self
                .client
                .download(&self.tree, &path)
                .await
                .map_err(message)?;
            let size = source.size();
            if size > limit {
                return Err(IO.into());
            }
            let mut total = 0;
            while let Some(chunk) = source.next_chunk().await {
                let bytes = chunk.map_err(message)?;
                total += bytes.len() as u64;
                if total > size {
                    return Err(IO.into());
                }
                out.write_all(&bytes).map_err(|_| IO)?;
            }
            if total != size {
                return Err(IO.into());
            }
            Ok(())
        })
    }
    fn write(&mut self, path: &str, input: &mut dyn Read, len: u64) -> Result<()> {
        let path = self.full(path);
        self.rt.block_on(async {
            let mut writer = self
                .client
                .create_file_writer_exclusive(&self.tree, &path)
                .await
                .map_err(message)?;
            let mut buf = vec![0; 128 * 1024];
            loop {
                let n = input.read(&mut buf).map_err(|_| IO)?;
                if n == 0 {
                    break;
                }
                writer.write_chunk(&buf[..n]).await.map_err(message)?;
            }
            if writer.finish().await.map_err(message)? != len {
                return Err(IO.into());
            }
            Ok(())
        })
    }
    fn publish(&mut self, from: &str, to: &str, _: bool) -> Result<()> {
        let (a, b) = (self.full(from), self.full(to));
        self.rt
            .block_on(self.client.rename(&self.tree, &a, &b))
            .map_err(message)
    }
    fn remove(&mut self, path: &str, folder: bool) {
        let p = self.full(path);
        if folder {
            let _ = self
                .rt
                .block_on(self.client.delete_directory(&self.tree, &p));
        } else {
            let _ = self.rt.block_on(self.client.delete_file(&self.tree, &p));
        }
    }
}
