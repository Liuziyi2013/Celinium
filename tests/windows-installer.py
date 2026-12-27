"""Exercise a separately compiled setup with test-only folders and an isolated HKCU key."""
from pathlib import Path
from tempfile import TemporaryDirectory
import json
import subprocess
import sys
import time
import winreg

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'packaging/windows'))
from build import compile_installer, verify_installer
from portable import check_build, digest, SOURCES


def run(binary, *args, expected=0):
    result = subprocess.run([str(binary), '/S', *args], timeout=60,
                            cwd=ROOT, creationflags=subprocess.CREATE_NO_WINDOW)
    assert result.returncode == expected, f'{binary.name}: {result.returncode}, expected {expected}'


def test(root):
    version = check_build()
    folder = root / 'Programs/Celinium'
    menu = root / 'Start Menu/Celinium.lnk'
    desktop = root / 'Desktop/Celinium.lnk'
    profile = root / 'Documents/Celinium'
    for path in [folder, menu.parent, desktop.parent, profile]:
        path.mkdir(parents=True)
    state = profile / 'state.json'
    state.write_bytes(b'{"cards":{}}')
    marker = folder / 'untouched.txt'
    marker.write_bytes(b'not an app file')
    outfile = root / 'isolated-setup.exe'
    key = 'Software'+chr(92)+'CeliniumInstallerTest-'+root.name
    assert root.resolve().is_relative_to((ROOT / 'test-output').resolve())
    compile_installer(outfile, version, test_dir=root)
    verify_installer(outfile)
    print('Testing', root, flush=True)

    def read():
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, key, 0, winreg.KEY_READ|winreg.KEY_WOW64_64KEY) as reg:
            return {n:winreg.QueryValueEx(reg,n)[0] for n in ['DisplayVersion', 'InstallLocation', 'UninstallString', 'QuietUninstallString', 'EstimatedSize']}

    def exists():
        try:
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER,key,0,winreg.KEY_READ|winreg.KEY_WOW64_64KEY):
                return True
        except FileNotFoundError:
            return False

    def verify():
        for name, source in SOURCES.items():
            assert digest(folder / name) == digest(source), name
        assert (folder / 'Uninstall.exe').is_file()
        reg = read()
        assert reg['DisplayVersion'] == version and reg['InstallLocation'] == str(folder), reg
        assert reg['UninstallString'] == '"'+str(folder/'Uninstall.exe')+'"', reg
        assert reg['QuietUninstallString'] == reg['UninstallString']+' /S'
        assert reg['EstimatedSize'] >= sum(f.stat().st_size for f in SOURCES.values()) // 1024
        assert menu.is_file() and menu.read_bytes()[:4] == bytes([76,0,0,0])
        assert not any(p.is_dir() for p in folder.iterdir())

    def uninstall():
        run(folder / 'Uninstall.exe')
        until = time.monotonic()+15
        while (exists() or (folder/'Uninstall.exe').exists()) and time.monotonic()<until:
            time.sleep(.1)
        assert not exists(), 'test registry entry remains'
        assert list(folder.iterdir()) == [marker], list(folder.iterdir())
        assert marker.read_bytes() == b'not an app file' and state.read_bytes() == b'{"cards":{}}'
        assert not menu.exists(), 'start menu link remains'

    assert not exists()
    try:
        dll = folder / 'WebView2Loader.dll'
        dll.write_bytes(b'unrelated')
        run(outfile,expected=16)
        assert dll.read_bytes() == b'unrelated' and not exists()
        dll.unlink()
        print('Collision rejected', flush=True)
        run(outfile)
        verify()
        assert not desktop.exists()
        print('Clean installation, registered uninstaller and Start Menu verified', flush=True)
        with (folder / 'Celinium.exe').open('rb'):
            run(outfile,expected=14)
        verify()
        print('File in use protected', flush=True)
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER,key,0,winreg.KEY_WRITE|winreg.KEY_WOW64_64KEY) as reg:
            winreg.SetValueEx(reg, 'DisplayVersion', 0, winreg.REG_SZ, '99.1.0')
            run(outfile,expected=15)
            winreg.SetValueEx(reg, 'DisplayVersion', 0, winreg.REG_SZ, '0.0.1')
        dll.write_bytes(b'older loader')
        run(outfile,'/DESKTOP')
        verify()
        assert desktop.is_file() and desktop.read_bytes()[:4] == bytes([76,0,0,0])
        print('Downgrade blocked and in-place upgrade verified',flush=True)
        run(outfile)
        verify()
        uninstall()
        assert not desktop.exists(), 'desktop link remains'
        print('Repair and removal verified, user files retained',flush=True)
        desktop.write_bytes(b'preexisting shortcut')
        run(outfile,'/DESKTOP')
        verify()
        uninstall()
        assert desktop.read_bytes() == b'preexisting shortcut'
        print('Unrelated shortcut retained',flush=True)
    finally:
        if exists():
            winreg.DeleteKeyEx(winreg.HKEY_CURRENT_USER, key, winreg.KEY_WOW64_64KEY)
    report = {'version':version, 'passed':True, 'installed':{name:digest(f) for name,f in SOURCES.items()}}
    (ROOT/'test-output/windows-installer.json').write_text(json.dumps(report,indent=2),encoding='utf-8')


if __name__ == '__main__':
    (ROOT / 'test-output').mkdir(exist_ok=True)
    with TemporaryDirectory(prefix='安装 验证-',dir=ROOT/'test-output') as directory:
        test(Path(directory))
    print('WINDOWS_INSTALLER_OK')
