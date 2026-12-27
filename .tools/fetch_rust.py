from pathlib import Path
import hashlib, subprocess, tarfile, tomllib, shutil
root = Path(__file__).resolve().parent
host = 'x86_64-pc-windows-gnu'
def fetch(url, name, expected=None):
    f = root / name
    if not f.exists() or (expected and hashlib.file_digest(f.open('rb'),'sha256').hexdigest() != expected):
        subprocess.run(['curl.exe', '-fsSL','--proto','=https','--retry','3','--max-time','400',url,'-o',str(f)],check=True)
    if expected and hashlib.file_digest(f.open('rb'),'sha256').hexdigest() != expected:
        raise ValueError('Checksum failed for '+name)
    return f
manifest=tomllib.loads(fetch('https://static.rust-lang.org/dist/channel-rust-stable.toml','stable.toml').read_text())
print(manifest['date'],manifest['pkg']['rust']['version'],flush=True)
for package in ['cargo','rustc','rust-std','rust-mingw','rustfmt-preview']:
    t=manifest['pkg'][package]['target'][host]
    url=t['xz_url']
    if not url.startswith('https://static.rust-lang.org/dist/'): raise ValueError('Unexpected URL')
    print('Fetching '+url,flush=True)
    f=fetch(url,url.split('/')[-1],t['xz_hash'])
    with tarfile.open(f,mode='r|xz') as tf:
        for entry in tf:
            parts=Path(entry.name).parts[2:]
            if len(parts)<2 or parts[0] not in ['bin','lib','libexec','etc','share'] or not entry.isfile(): continue
            if parts[0]=='share' and parts[1] != 'doc': continue
            if '..' in parts: raise ValueError('bad path')
            dst = root.joinpath('rust',*parts)
            if not dst.resolve().is_relative_to(root): raise ValueError('bad path')
            dst.parent.mkdir(parents=True,exist_ok=True)
            with dst.open('wb') as out: shutil.copyfileobj(tf.extractfile(entry),out)
    print('Installed '+package,flush=True)
