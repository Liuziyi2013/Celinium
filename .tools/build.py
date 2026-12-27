from pathlib import Path
import subprocess,os,sys
p=Path(__file__).resolve().parent
os.environ['CARGO_HOME']=str(p/'cargo')
os.environ['RUSTFLAGS']='-C linker=x86_64-w64-mingw32-clang -C link-self-contained=no -L native='+str(p/'mingw/x86_64-w64-mingw32/lib')+' -L native='+str(p/'rust/lib/rustlib/x86_64-pc-windows-gnu/lib/self-contained')
os.environ['PATH']=os.pathsep.join([str(p/'rust/bin'),str(p/'rust/lib/rustlib/x86_64-pc-windows-gnu/bin'),str(p/'mingw/bin'),os.environ['PATH']])
os.environ['CARGO_BUILD_JOBS']='4'
os.environ['CARGO_TERM_COLOR']='never'
os.environ['CARGO_HTTP_MULTIPLEXING']='false'
args=sys.argv[1:]
if args[0]=='rustc': args=args[1:]
else: args=['cargo']+args
sys.exit(subprocess.call(args,cwd=p.parent/'src-tauri'))
