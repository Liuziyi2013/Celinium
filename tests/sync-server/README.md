# 本地同步联调

这里只使用独立测试目录、专用模拟器和固定测试账号。两个服务仅绑定本机回环地址。请勿将真实题库设为测试目录。以下命令从仓库根目录执行，假定 Windows 项目的工具链及依赖已经就绪。

## 启动测试服务

分别在两个 PowerShell 窗口运行服务。WebDAV 测试使用 WsgiDAV 4.4.1 和 cheroot 11.1.2。SMB 端使用本目录的 Cargo.lock。

```powershell
python -m venv test-output/dav-venv
./test-output/dav-venv/Scripts/python.exe -m pip install WsgiDAV==4.4.1 cheroot==11.1.2
./test-output/dav-venv/Scripts/python.exe tests/sync-server/webdav.py test-output/sync-servers/dav
```

```powershell
python .tools/build.py build --release --locked --manifest-path ../tests/sync-server/Cargo.toml
./tests/sync-server/target/release/celinium-sync-test-server.exe test-output/sync-servers/smb 14450
```

## 共享库和安卓

在第三个窗口设置目录。每次测试用新名字，避免测试间互相读取历史版本。下面的 Rust 测试会核对首次创建、再次发现、合并、媒体传输和无变化时重试。

```powershell
$env:CELINIUM_SYNC_TEST_ROOT = (Resolve-Path test-output/sync-servers).Path
function New-CeliniumFixture {
    $id = [guid]::NewGuid().ToString('N')
    foreach ($dir in "dav/$id", "smb/$id", "dav/ui-$id") {
        New-Item -ItemType Directory -Path (Join-Path $env:CELINIUM_SYNC_TEST_ROOT $dir) | Out-Null
    }
    return $id
}
$id = New-CeliniumFixture
$env:CELINIUM_TEST_SERVERS = "webdav=http://127.0.0.1:18080/dav/$id;smb=smb://127.0.0.1:14450/CeliniumQA/$id"
python .tools/build.py test --release --locked --manifest-path ../sync-core/Cargo.toml real_protocol -- --ignored --nocapture
```

按[安卓构建说明](../../android/README.md)准备三种调试包及对应的设备测试包。请把序列号替换为实际的专用模拟器。普通安卓手表测试使用小尺寸安卓模拟器，Wear OS 使用 Wear OS 模拟器。设备通过 `10.0.2.2` 访问宿主机。

```powershell
$env:CELINIUM_PHONE_SERIAL = 'emulator-5576'
$env:CELINIUM_WEAR_SERIAL = 'emulator-5578'
foreach ($flavor in 'phone','watch','wear') {
    $serial = if ($flavor -eq 'wear') { $env:CELINIUM_WEAR_SERIAL } else { $env:CELINIUM_PHONE_SERIAL }
    $suffix = if ($flavor -eq 'phone') { '' } else { ".$flavor" }
    $package = "com.celinium.app$suffix.debug.test"
    $apk = "app-$flavor-debug"
    adb -s $serial install -r "android/app/build/outputs/apk/$flavor/debug/$apk.apk"
    adb -s $serial install -r "android/app/build/outputs/apk/androidTest/$flavor/debug/$apk-androidTest.apk"
    $id = New-CeliniumFixture
    adb -s $serial shell am instrument -w -e syncFixture $id "$package/androidx.test.runner.AndroidJUnitRunner"
}
```

单独运行设备测试时会跳过由桌面端驱动的 `interoperateWithDesktop`。四端联调时需要将普通手表调试包和手机调试包安装到同一个安卓模拟器。

## Windows 四端联调

安装 Playwright，按 `tests/browser.cjs` 配置 Node 环境。先构建带专用测试目录的桌面程序。每轮测试前退出测试版窗口，使用空的 `test-output/native-profile`。若之前跑过，先将旧测试目录另存，保留其中内容。

```powershell
python .tools/build.py build --release --locked --features native-test-profile
$env:CELINIUM_PROTOCOL = 'webdav'
$env:CELINIUM_SYNC_FIXTURE = New-CeliniumFixture
$env:CELINIUM_INTEROP = '1'
$env:WEBVIEW2_USER_DATA_FOLDER = Join-Path $env:CELINIUM_SYNC_TEST_ROOT "view-$env:CELINIUM_SYNC_FIXTURE"
$env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = '--remote-debugging-port=9333 --remote-debugging-address=127.0.0.1'
Start-Process -WindowStyle Hidden -FilePath ./src-tauri/target/release/Celinium.exe
```

窗口就绪后执行 `node tests/native-context.cjs` 检查隔离目录，再执行 `node tests/native-sync.cjs`。测试会验证 DPAPI、立即同步、自动同步、重载后恢复连接，然后依次运行手机、普通安卓手表和 Wear OS 的 JNI 用例，最后核对 Windows 端题图、过程图、遮挡、评分和断开连接后的题库。看到 `NATIVE_SYNC_OK` 即为通过。把协议改为 `smb`，用新的目录和测试窗口重复验证。

测试后退出测试版、关闭这几个 PowerShell 窗口和测试服务。正式发布时重新构建，省略 `--features native-test-profile`。
