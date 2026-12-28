use smb_server::{Access, LocalFsBackend, Share, SmbServer};
use std::{env, io::Write, path::PathBuf};

/// Loopback-only SMB2/3 server used by the manual synchronization verification.
#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let args: Vec<String> = env::args().collect();
    let root = PathBuf::from(args.get(1).map(String::as_str).unwrap_or("smb-root"));
    let port = args
        .get(2)
        .and_then(|p| p.parse::<u16>().ok())
        .unwrap_or(14450);
    std::fs::create_dir_all(&root)?;
    let backend = LocalFsBackend::new(&root)?;
    let server = SmbServer::builder()
        .listen(([127, 0, 0, 1], port).into())
        .user("celinium", "test-password")
        .share(Share::new("CeliniumQA", backend).user("celinium", Access::ReadWrite))
        .build()?;
    let address = server.bind().await?;
    println!("READY {address}");
    std::io::stdout().flush()?;
    server.serve().await?;
    Ok(())
}
