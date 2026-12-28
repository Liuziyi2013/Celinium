"""Build a self-contained, offline per-user NSIS installer from Tauri release files."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import re
import shutil
import subprocess
import sys

from assets import build_assets, ROOT
sys.path.insert(0, str(ROOT / '.tools'))
from portable import DIST, PORTABLE, RELEASE, SOURCES, digest, stage

BUNDLE = RELEASE / 'bundle'
HERE = Path(__file__).resolve().parent


def nsis_compiler():
    candidates = [os.environ.get('MAKENSIS'), ROOT / '.tools/nsis-3.13/Bin/makensis.exe',
                  shutil.which('makensis.exe'), Path(os.environ.get('ProgramFiles(x86)', 'C:/Program Files (x86)')) / 'NSIS/Bin/makensis.exe']
    for file in candidates:
        if file and Path(file).is_file():
            makensis = Path(file).resolve()
            folder = makensis.parent
            if folder.name.lower() == 'bin':
                folder = folder.parent
            return makensis, folder
    raise FileNotFoundError('Set MAKENSIS to the full path of NSIS 3 makensis.exe')


def sevenzip():
    return shutil.which('7z.exe') or str(Path(os.environ.get('ProgramFiles', 'C:/Program Files')) / '7-Zip/7z.exe')


def compile_installer(outfile, version, *, test_dir=None):
    if not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+', version):
        raise ValueError('Expected a three-part version')
    compiler, nsis = nsis_compiler()
    media = BUNDLE / 'media'
    build_assets(media, nsis)
    opts = {'VERSION':version, 'ICON':ROOT / 'src-tauri/icons/icon.ico',
            'MEDIA':media, 'OUTPUT':outfile, 'PAYLOAD':DIST,
            'SIZE_KB':sum(p.stat().st_size for p in SOURCES.values())//1024+320}
    if test_dir:
        if not test_dir.resolve().is_relative_to((ROOT / 'test-output').resolve()):
            raise ValueError('The test build must use a private output directory')
        opts.update(TEST_ROOT=test_dir, TEST_ID=test_dir.name)
    command = [str(compiler), '/V3', '/NOCONFIG', '/INPUTCHARSET', 'UTF8', '/OUTPUTCHARSET', 'UTF8', '/WX']
    command.extend(f'/D{k}={v}' for k,v in opts.items())
    subprocess.run(command + [str(HERE / 'installer.nsi')], check=True, cwd=HERE)


def verify_installer(file):
    with TemporaryDirectory(prefix='verify-', dir=BUNDLE) as folder:
        # Only extract the three shipped application files, never run a real install here.
        subprocess.run([sevenzip(), 'e', '-r', '-y', '-bso0', '-o'+folder, str(file), *SOURCES], check=True)
        for name, original in SOURCES.items():
            if digest(Path(folder)/name) != digest(original):
                raise ValueError('Installer payload mismatch: '+name)
        print('Verified all three installed files against the local build')


def main():
    version = stage()
    nsis_out = BUNDLE / 'nsis'
    nsis_out.mkdir(parents=True, exist_ok=True)
    name = f'Celinium_{version}_x64-setup.exe'
    setup = nsis_out / name
    with TemporaryDirectory(prefix='build-', dir=nsis_out) as folder:
        pending = Path(folder) / name
        compile_installer(pending, version)
        verify_installer(pending)
        os.replace(pending, setup)
    public = DIST / name
    shutil.copy2(setup, public)
    if digest(public) != digest(setup):
        raise RuntimeError('Installer copy did not validate')
    packages = [public, PORTABLE, *(DIST / n for n in SOURCES)]
    for platform in ('Android', 'AndroidWatch', 'WearOS'):
        apk = DIST / f'Celinium_{version}_{platform}.apk'
        if apk.is_file():
            expected = Path(str(apk) + '.sha256').read_text(encoding='ascii').split()
            if expected != [digest(apk), apk.name]:
                raise ValueError(f'Android checksum mismatch: {apk.name}')
            packages.append(apk)
    hashes = [f'{digest(p)}  {p.relative_to(ROOT).as_posix()}' for p in packages]
    (DIST/'SHA256SUMS.txt').write_text('\n'.join(hashes)+'\n', encoding='utf-8')
    print(*hashes, sep='\n')


if __name__ == '__main__':
    main()
