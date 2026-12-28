"""Build the shared sync library for Android. Uses the same Rust sources as Tauri."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[2]
CORE = ROOT / 'sync-core'
ABIS = {'x86_64': 'x86_64-linux-android', 'arm64-v8a': 'aarch64-linux-android',
        'armeabi-v7a': 'armv7-linux-androideabi', 'x86': 'i686-linux-android'}


def compile_native(output, abis):
    env = os.environ.copy()
    sdk = Path(env.get('ANDROID_HOME') or env.get('ANDROID_SDK_ROOT') or ROOT / '.tools/android-sdk')
    ndk = Path(env.get('ANDROID_NDK_HOME') or sdk / 'ndk/29.0.14206865')
    llvm = next((ndk / 'toolchains/llvm/prebuilt').glob('*/bin'), None)
    if not llvm:
        raise SystemExit('Install NDK r29 or set ANDROID_NDK_HOME')
    local = ROOT / '.tools'
    host = 'x86_64-pc-windows-gnu'
    if os.name == 'nt' and (local / 'rust/bin/cargo.exe').is_file():
        env['CARGO_HOME'] = str(local / 'cargo')
        bins = [local / 'rust/bin', local / f'rust/lib/rustlib/{host}/bin', local / 'mingw/bin']
        env['PATH'] = os.pathsep.join(map(str, [*bins, env['PATH']]))
        env['CARGO_TARGET_X86_64_PC_WINDOWS_GNU_LINKER'] = 'x86_64-w64-mingw32-clang'
        env['LIBRARY_PATH'] = os.pathsep.join(map(str, [local / 'mingw/x86_64-w64-mingw32/lib',
            local / f'rust/lib/rustlib/{host}/lib/self-contained']))
    env.setdefault('CARGO_BUILD_JOBS', '4')
    for abi in abis:
        target = ABIS[abi]
        clang = target.replace('armv7-', 'armv7a-') + '26-clang'
        suffix = target.upper().replace('-', '_')
        env['CARGO_TARGET_' + suffix + '_LINKER'] = str(llvm / ('clang.exe' if os.name == 'nt' else clang))
        flags = '-C link-arg=-Wl,-z,max-page-size=16384'
        if os.name == 'nt':
            flags += ' -C link-arg=--target=' + clang[:-6]
        env['CARGO_TARGET_' + suffix + '_RUSTFLAGS'] = flags
        env['CC_' + suffix.lower()] = str(llvm / 'clang')
        env['CFLAGS_' + suffix.lower()] = '--target=' + clang[:-6]
        env['AR_' + suffix.lower()] = str(llvm / 'llvm-ar')
        cargo = shutil.which('cargo', path=env['PATH']) or 'cargo'
        subprocess.run([cargo, 'build', '--release', '--locked', '--target', target],
                       env=env, cwd=CORE, check=True)
        lib = 'libcelinium_sync.so'
        (output / abi).mkdir(parents=True, exist_ok=True)
        shutil.copy2(CORE / 'target' / target / 'release' / lib, output / abi / lib)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--abi', choices=ABIS, action='append')
    args = parser.parse_args()
    compile_native(args.out, args.abi or ABIS)
