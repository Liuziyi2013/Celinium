"""Stage the exact Windows release and verify its portable archive."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import struct
from tempfile import TemporaryDirectory
import zipfile

ROOT = Path(__file__).resolve().parents[1]
RELEASE = ROOT / 'src-tauri' / 'target' / 'release'
DIST = ROOT / 'dist'
PORTABLE = ROOT / 'Celinium-M3E-Windows-x64.zip'
SOURCES = {name: RELEASE / name for name in ('Celinium.exe', 'WebView2Loader.dll')}
SOURCES['ChordWeave-OFL.txt'] = ROOT / 'licenses' / 'ChordWeave-OFL.txt'


def digest(path):
    with path.open('rb') as file:
        return hashlib.file_digest(file, 'sha256').hexdigest()


def check_build():
    conf = json.loads((ROOT / 'src-tauri/tauri.conf.json').read_text(encoding='utf-8'))
    for key in ('Celinium.exe', 'WebView2Loader.dll'):
        file = SOURCES[key]
        with file.open('rb') as fp:
            fp.seek(60)
            fp.seek(struct.unpack('<I', fp.read(4))[0])
            if fp.read(6) != b'PE\0\0\x64\x86':
                raise ValueError(f'Not a Windows x64 binary: {file}')
    inputs = [p for folder in ('ui', 'sync-core/src', 'src-tauri/src', 'src-tauri/icons', 'src-tauri/capabilities')
              for p in (ROOT / folder).rglob('*') if p.is_file()]
    inputs.extend(ROOT / 'src-tauri' / name for name in ('tauri.conf.json', 'Cargo.toml', 'Cargo.lock', 'build.rs'))
    inputs.extend(ROOT / 'sync-core' / name for name in ('Cargo.toml', 'Cargo.lock'))
    binary = SOURCES['Celinium.exe'].read_bytes()
    if any('native-profile'.encode(encoding) in binary for encoding in ('utf-8', 'utf-16-le')):
        raise RuntimeError('Refusing to ship the isolated native test profile.')
    if any(p.stat().st_mtime_ns > SOURCES['Celinium.exe'].stat().st_mtime_ns for p in inputs):
        raise RuntimeError('Release is older than the source. Rebuild before packaging.')
    return conf['version']


def stage():
    version = check_build()
    DIST.mkdir(exist_ok=True)
    hashes = {name: digest(path) for name, path in SOURCES.items()}
    with TemporaryDirectory(prefix='pack-', dir=DIST) as temp:
        folder = Path(temp)
        archive = folder / PORTABLE.name
        with zipfile.ZipFile(archive, 'w', zipfile.ZIP_DEFLATED, compresslevel=7) as output:
            for name, path in SOURCES.items():
                shutil.copy2(path, folder / name)
                output.write(folder / name, name)
        with zipfile.ZipFile(archive) as packaged:
            if packaged.namelist() != list(SOURCES) or packaged.testzip() is not None:
                raise ValueError('Invalid portable archive')
            for name, expected in hashes.items():
                if hashlib.sha256(packaged.read(name)).hexdigest() != expected:
                    raise ValueError(f'Zip mismatch: {name}')
        for name, expected in hashes.items():
            target = DIST / name
            if not target.exists() or digest(target) != expected:
                os.replace(folder / name, target)
            if digest(target) != expected:
                raise ValueError(f'Release mismatch: {name}')
        os.replace(archive, PORTABLE)
    print(f'Celinium {version} portable archive: {PORTABLE.name} ({PORTABLE.stat().st_size:,} bytes)')
    print('SHA256', digest(PORTABLE))
    return version


if __name__ == '__main__':
    stage()
