# Celinium 安卓版

## 安装与更新

按设备选择 [手机与平板](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/Celinium_0.3.0_Android.apk)、[普通安卓手表](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/Celinium_0.3.1_AndroidWatch.apk) 或 [Wear OS](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/Celinium_0.3.1_WearOS.apk)。需要 Android 8.0 及以上。手机在紧凑布局使用底部导航。两种手表均可独立使用，在「设置」中可选择圆形或方形布局、调整界面缩放（75%–150%）。发布的安装包及 `SHA256SUMS.txt` 校验文件可从 [GitHub Releases](https://github.com/Liuziyi2013/Celinium/releases) 下载。本地构建还会生成同名的 `.apk.sha256` 文件。

更新时直接安装使用同一密钥签名的新版，保留本机题库。**卸载或清除应用数据会删除题库，请先导出备份。**

### 手表操作（0.3.1）

普通安卓手表和 Wear OS 共用 Wear Compose Material 3 Expressive 界面。首页显示时间和今日到期题数。上下滑动或转动表冠浏览列表，向右滑动返回上一页。手写、绘制遮挡和查看大图时保留画布手势，用屏幕按钮退出。大图支持表冠缩放。

在「设置」可切换深色模式和界面动效。系统开启减弱动效时，列表和评分按钮会停止变形。点「界面缩放」或「每轮题量」中的加减按钮调整数值，也可以恢复默认值。屏幕形状和缩放比例仅保存在当前手表上。

## 收录与复习

1. 首页点「导入题图」，用系统文件选择器多选图片。也可以从相册分享给 Celinium，或在支持的设备上粘贴、拖入图片。没有题图时可点「试试示例」。
2. 在复习页点遮挡图标，拖出需要隐藏的答案区域并保存。没有设置局部区域时，题图默认整张模糊。
3. 点笔形图标重做，点「保存过程」后可对照原题和笔迹。重新保存会更新该题的过程图，原图保留。点已揭晓的图片可双指缩放、拖动查看细节。
4. 点「看答案」后选「忘了」「还行」或「熟了」安排下一次复习。误选时可在提示条点「撤销」。

支持 JPG、PNG、WebP、GIF 和 BMP。单张最多 64 MB，单边不超过 16384 像素，总像素不超过 3600 万。HEIC 请先转为 JPEG。导入时会校正方向并按像素去重。

## 收件箱与备份

- 在「设置 → 本地存储 → 打开收件箱」选择一个专用文件夹并授权。应用可见时约每 2 秒检查一次，等文件大小和修改时间稳定后再收录。只检查所选文件夹的直接子文件。
- 默认保留原件。开启「自动归档」后，处理成功的图片会移到「已收录」子目录。文件提供方不支持移动时，原件留在原处。断开连接不会移除已收录的题图。
- 换机或卸载前，先保存手写和遮挡，再到「设置 → 本地存储 → 打开资料夹 → 导出备份」，用系统选择器将 ZIP 存到「下载」或其他独立位置。建议另存一份到电脑。备份含原题、已保存的过程图、遮挡和复习进度，请妥善保管。
- 在新设备的同一页面点「导入备份」，选择可信的 Celinium ZIP，无需解压。已有题图会跳过，保留本机记录。未保存的草稿、收件箱授权不会迁移。每轮题量沿用接收设备的设置。

手表缺少文件选择器时可用「设置 → 导入与备份 → 电脑传输」。在装有 Android Platform Tools 的电脑上运行 `./android/tools/watch-transfer.ps1 -Flavor wear -Serial 设备序列号 -Send 备份.zip`，然后在表上点「接收题库」。反向传输时先点「备份到手表」，再把命令中的 `-Send 备份.zip` 换成 `-Receive 输出目录`。普通安卓手表用 `-Flavor watch`。

## 多平台同步

手机、普通安卓手表和 Wear OS 都可在「设置 → 多平台同步」连接自己的 WebDAV 或 SMB 文件服务器，与 Windows 和其他设备双向同步题图、过程图、遮挡及复习进度。同步默认关闭。具体地址格式、冲突选择、自动重试和版本保护见 [同步说明](../docs/SYNC.md)。

密码由 Android Keystore 中的 AES-GCM 密钥加密后保存在应用私有存储，不写入服务器配置或导出的 ZIP。自动同步只在应用打开时定时运行。卸载或清除应用数据会移除本机凭据和学习进度，请先导出题库备份。换机后重新填写服务器连接。

## 构建与测试

同步引擎与 Windows 共用 Rust 源码。开发版构建前需要安装 NDK r29，并通过本机 Rust 工具链添加四个安卓目标（aarch64-linux-android、armv7-linux-androideabi、x86_64-linux-android、i686-linux-android）。Gradle 在构建时自动运行 `android/tools/build-sync.py`，将 `.tools/sync-prebuild` 中的四个 ABI 打进 APK。需要 Python 3，所有 ABI 均采用 16 KB 页对齐。完整验证见 [同步说明](../docs/SYNC.md)。

手机使用 Compose Material 3，两种手表使用 Wear Compose Foundation 和 Material 3（1.6.2）。需要 JDK 17 或兼容的 Android Studio JBR、Android SDK Platform 36、Build Tools 35.0.0 和 Platform Tools。保留完整仓库，构建时会从上级目录复制字体、许可和图标。修改桌面插画或图标后，在仓库根目录运行 `node android/tools/art.cjs` 更新两份安卓资源。

在 Windows PowerShell 7 中从 D 盘的仓库根目录运行以下命令。预先设置 `JAVA_HOME`，示例假定 SDK 已安装在项目的 `.tools/android-sdk` 下。首次使用 Gradle Wrapper 需下载 Gradle 8.13 和依赖，已有缓存时可加 `--offline`。

```powershell
$root = (Get-Location).Path
$env:ANDROID_HOME = "$root/.tools/android-sdk"
$env:ANDROID_USER_HOME = "$root/.tools/android-user"
$env:ANDROID_AVD_HOME = "$env:ANDROID_USER_HOME/avd"
$env:GRADLE_USER_HOME = "$root/.tools/android-gradle"
$env:TEMP = $env:TMP = "$root/.tools/android-tmp"
New-Item -ItemType Directory -Force -Path $env:TEMP, "$root/.tools/android-home" | Out-Null
$env:JAVA_TOOL_OPTIONS = "-Djava.io.tmpdir=`"$env:TEMP`" -Duser.home=`"$root/.tools/android-home`""
./android/gradlew.bat -p android testPhoneDebugUnitTest testWatchDebugUnitTest testWearDebugUnitTest assembleDebug assemblePhoneDebugAndroidTest assembleWatchDebugAndroidTest assembleWearDebugAndroidTest lintPhoneRelease lintWatchRelease lintWearRelease assembleRelease
python -X utf8 tests/inspect_font.py
```

本机已装同版本 Gradle 时，可将 `./android/gradlew.bat` 换成 `gradle`。启动专用测试模拟器，将下方序列号替换为实际值。调试版包名带 `.debug`，存储与正式版隔离，设备测试使用临时题库。

```powershell
$adb = "$env:ANDROID_HOME/platform-tools/adb.exe"
$env:ANDROID_SERIAL = 'emulator-5576'
& $adb install -r android/app/build/outputs/apk/phone/debug/app-phone-debug.apk
& $adb install -r android/app/build/outputs/apk/androidTest/phone/debug/app-phone-debug-androidTest.apk
& $adb shell am instrument -w com.celinium.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

带服务器的同步测试需按[联调说明](../tests/sync-server/README.md)启动本地服务并指定独立的 `syncFixture`。没有指定时会跳过联网用例。

## 正式版签名

执行 `assembleRelease` 后，在仓库根目录运行 `& ./android/tools/package.ps1 -Flavor phone`。手表使用 `-Flavor watch` 或 `-Flavor wear`。脚本核对清单、APK 签名、16 KB 对齐和内嵌资源，将 APK 与 SHA-256 校验文件写入 `dist/`。

只有首次建立独立签名身份才使用 `-CreateKey`。已有版本更新必须沿用原密钥。本地密钥库 `.tools/android-signing/celinium.p12` 和凭据文件 `password.dpapi` 均不纳入 Git。DPAPI 凭据依赖原 Windows 用户环境，单独复制这两个文件不能保证在另一台电脑上签名。请另行安全备份密钥库和可恢复的口令，切勿将凭据随 APK 分发。
