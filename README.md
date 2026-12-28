# Celinium · 错题盲盒

Celinium 是适用于 Windows 和 Android 的错题复习器。导入带答案的照片或截图，先遮住答案，手写重做，再根据掌握程度安排下次复习。核心复习功能离线可用，无需账号或 Celinium 服务器。0.3.0 起还可选连接自己的文件服务器，在 Windows、安卓手机和手表间同步。

[下载最新正式版](https://github.com/Liuziyi2013/Celinium/releases/latest) · [查看所有版本](https://github.com/Liuziyi2013/Celinium/releases)

各平台独立更新。下方链接对应 Windows 和安卓手机版 0.3.0、普通安卓手表和 Wear OS 版 0.3.1。

## 安卓版

在 Android 8.0 及以上设备上选择 [手机与平板](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/Celinium_0.3.0_Android.apk)、[普通安卓手表](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/Celinium_0.3.1_AndroidWatch.apk) 或 [Wear OS](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/Celinium_0.3.1_WearOS.apk) 安装。安卓版使用 Kotlin 和 Jetpack Compose，与桌面版共用 ChordWeave 字体和插画。**卸载或清除应用数据前，请导出备份。** 详见[安卓使用、备份与构建说明](android/README.md)。

## Windows 版安装、运行与更新

以下章节介绍 Windows 版。桌面应用使用 Tauri v2、Rust 和原生 HTML、CSS、JavaScript，运行时无需 Node 或数据库。

- **推荐安装**：双击 [Windows x64 安装包](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/Celinium_0.3.0_x64-setup.exe)，按向导完成安装。这是面向 64 位 Windows 10 或更高版本的简体中文离线安装包。
- **安装位置**：默认安装到 `%LOCALAPPDATA%\Programs\Celinium`，只对当前用户生效，不需要管理员权限。安装时会检查已有 Microsoft Edge WebView2 Runtime；缺少时给出提示，由用户另行安装。安装完成后会创建开始菜单快捷方式，完成页可以勾选「创建桌面快捷方式」。
- **升级、修复和卸载**：再次运行同版或更新版本的安装包会更新程序文件，保留原有题库、手写过程和设置。安装和卸载会检查 Celinium 是否仍占用程序文件。卸载会移除 Celinium 创建的程序文件和快捷方式，保留用户题库，也会保留用户自行创建或替换过的无关快捷方式。
- **便携运行**：也可以不安装，将 [Celinium-M3E-Windows-x64.zip](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/Celinium-M3E-Windows-x64.zip) 完整解压后运行 `Celinium.exe`。压缩包包含程序、`WebView2Loader.dll` 和字体许可 [ChordWeave-OFL.txt](licenses/ChordWeave-OFL.txt)，不含题图、学习记录或设置。直接运行本地构建的 `dist/Celinium.exe` 时需将 DLL 放在同一目录。
- **数据位置**：默认数据目录为 `%USERPROFILE%\Documents\Celinium`，安装与卸载不会修改它，也可从「设置 → 本地存储 → 打开资料夹」定位。更新前先保存手写笔迹并退出旧窗口，再运行新版；应用会沿用原有题库。
- 空题库从首页开始。点击「试试示例」会把一张几何题加入题库。已有到期题时，启动直接进入复习，点「首页」可以随时返回导入入口。
- [SHA256SUMS.txt](https://github.com/Liuziyi2013/Celinium/releases/download/v0.3.1/SHA256SUMS.txt) 列出本次发布的 Windows 安装包、便携压缩包和三个安卓 APK 的 SHA-256。安装包与程序尚未做商业代码签名，Windows 可能显示「未知发布者」提示。

## 多平台同步

Windows、安卓手机、普通安卓手表和 Wear OS 均可通过自己的 WebDAV 或 SMB 文件服务器同步题图、手写过程、遮挡、科目和复习进度。同步默认关闭。在「设置 → 多平台同步」填写服务器和凭据。首次连接会检查所选目录下的 `Celinium/config.json`，仅在 `Celinium` 文件夹不存在时才创建。

- WebDAV 推荐 HTTPS，SMB 使用 `smb://主机/共享名`。HTTP 会明文传输账号与题库，只在可信网络中使用。密码加密保存在本机，不写入共享配置。
- 同一张题的不同字段可分别合并。同一项被两端改成不同结果、或删改相撞时会暂停并让你选择保留本机或服务器，不会静默覆盖。详细规则、版本目录和恢复方式见 [docs/SYNC.md](docs/SYNC.md)。
- 自动同步在应用打开时每 30 秒检查一次，断线按退避间隔重试，冲突未处理时停下。仍可随时手动同步。

## 界面与字体

设计参照 Google 的 [Material Design 3 官网](https://m3.material.io/) 和 [Button groups](https://m3.material.io/components/button-groups/overview)。首页保留大标题、醒目的主操作和可暂停的动态插画。插画用本地 SVG 绘制，内容换成几何、英语、物理等学科。导航、主题、搜索、分组按钮和卡片在各页面共用样式。

- **宽窗口**采用 88 px 侧栏和 8 px 间距。窗口宽度达到 1300 px 时，首页文字与插画左右排列。700–1299 px 时改为上下排列，小于 700 px 时使用顶栏和侧滑菜单。
- **外观**可选跟随系统、浅色或深色。导航底部可直接切换明暗，设置页可恢复跟随系统。首页插画和导航上的暂停按钮都可控制动效。系统启用「减少动态效果」时，应用自动停止动画。
- **所有语言共用 ChordWeave（织弦黑体）**。中文、英文、数字、快捷键、图表、插画、示例题和公式都使用内嵌的 [Chordweave-VF.ttf](ui/fonts/Chordweave-VF.ttf)，无须在 Windows 安装字体。图标使用 SVG。用户导入的照片和截图保留原图文字，系统标题栏和文件选择器由 Windows 绘制。若外部文件名包含字体未收录的字形，系统可能回退显示。
- **字重**通过 `wght` 轴在 100–900 之间变化。大标题入场后稳定，「收录错题」标题缓慢变化。评分按钮的默认字重分别为 530、700、880，悬停和键盘聚焦时加重。关闭动效后仍保留三档差异。

## 常用操作

| 操作 | 方法 |
| --- | --- |
| 收录题图 | 多选图片、拖入窗口，或按 `Win + Shift + S` 截图后回到应用按 `Ctrl + V`。按规范化像素去重。 |
| 搜索题库 | 点击放大镜或按 `Ctrl + F`，可搜索完整文件名，忽略大小写。 |
| 切题和揭晓 | 用 `←`、`→` 或横向滑动切换。按空格或点「看答案」揭晓。 |
| 局部遮挡 | 默认整图模糊 14 px。在「局部遮挡」拖出最多 64 个区域，点选可移除，清空后保存恢复整图模糊。未保存的修改在取消、关闭窗口或按 `Esc` 时会先询问。 |
| 评分 | 揭晓后按 `1` 忘了、`2` 还行、`3` 熟了。立即保存，提示条可撤销。评为「忘了」会回到队尾，同一张最多再抽两次。 |
| 手写重做 | 点击「重做」。触控笔支持压感，鼠标和手指默认等宽。可用红笔、橡皮、撤销、清空。`Ctrl + Z` 可撤销笔画或遮挡。未揭晓的局部遮挡会继续遮在手写底图上。离开或关闭有未保存笔迹的窗口前会提示确认，取消后可以继续书写。保存失败会保留笔迹。 |
| 对比与放大 | 保存笔迹后可切换题目、我的过程和并排对比。点击已揭晓的题图或题库预览进入大图，按 `+`、`-` 在 100%–600% 间缩放，拖动平移，`0` 适应窗口，双击在适应窗口和 200% 之间切换，`Esc` 退出。 |
| 设置题量 | 每轮默认 20 张，可调至 1–200 张，下轮生效。按到期日从早到晚排列，同日优先复习遗忘次数多的题。 |
| 统计 | 查看总数、今日到期和已复习数量、未来一周的到期分布及最多 5 张常忘题。跨午夜或从睡眠唤醒后会刷新日期和复习队列，未完成的一轮和正在书写的画布会保留。 |

## 本地数据与隐私

| 路径 | 内容 |
| --- | --- |
| `图库` | 原题图片。保留原始 JPG 或 PNG，方向需校正的图片和 GIF、WebP、BMP 会规范化为 PNG。 |
| `缩略图` | 题库列表缩略图。 |
| `过程图` | 将原图和透明笔迹合成的 PNG。再次保存会更新过程图，原题不变。 |
| `收件箱` | 手机传图的投递目录。应用每 2 秒检查一次。 |
| `state.json` 和 `state.json.bak` | 复习进度、遮挡区域、过程图文件名及备份。 |
| `sync.json` | 本机上次同步的题库编号、版本和索引摘要。 |
| `.sync-connection.dpapi` | 当前 Windows 用户加密保存的连接信息。换机后请重新输入。自动同步开关单独保存在本机 WebView2 的 localStorage。 |
| `config.json` | 每轮题量。主题和动效偏好单独保存在本机 WebView2 的 localStorage。 |

程序用本地 asset protocol 读取题图，启用单实例文件锁、原子写入和备份恢复。若另一个 Celinium 实例占用了题库，启动时的「再试一次」会在原窗口重新打开题库。删除卡片会同时删除原图、缩略图、过程图和复习记录，请在确认前核对。备份时退出程序，复制数据目录。向他人提供题库前请排除 `.sync-connection.dpapi` 并核对是否有私人内容。

支持 JPG、PNG、WebP、GIF、BMP，单张最大 64 MB，单边不超过 16384 像素，总像素不超过 3600 万。HEIC 请先转为 JPEG，或在 iPhone 相机设置里选「兼容性最佳」。

手机传图可用 LocalSend 或自选同步工具把照片送到电脑，再移入收件箱。程序等待大小和修改时间稳定后再导入，成功保存原图、缩略图和记录后才移走文件。损坏或不支持的文件留在收件箱。应用没有遥测、OCR、广告或 Celinium 运营的云服务。未连接或未触发同步时只访问本机文件；主动开启同步后只连接你填写的服务器。若 Windows 防火墙询问，拒绝 Celinium 联网仍可使用全部离线复习功能。

## 开发与构建

直接打开 [ui/index.html](ui/index.html) 可使用浏览器预览。预览题库只保存在内存中，刷新即清空。桌面版通过 Rust 操作真实的本地文件。

| 位置 | 用途 |
| --- | --- |
| `ui/styles.css`、`ui/study.css`、`ui/art.css` | 主题、组件、复习工作区、响应式布局和插画动效 |
| `ui/appearance.js`、`ui/art.js`、`ui/icons.js` | 外观偏好、SVG 插画和图标 |
| `ui/views.js`、`ui/app.js` | 页面模板、导航、键盘和触控交互 |
| `ui/storage.js`、`ui/schedule.js`、`ui/writing.js` | 本地存储桥接、复习排程、手写和遮挡 |
| `src-tauri/src/` | 桌面命令、题库、图片和笔迹合成、测试 |
| `sync-core/` | Windows 和安卓共用的 WebDAV、SMB、版本校验、冲突合并和 JNI 接口 |

安装 Rust、MSVC Build Tools、WebView2 和 Tauri CLI 后，在 `src-tauri` 运行 `cargo tauri dev` 或 `cargo tauri build`。前端无需构建步骤。本机已有项目专用的 Rust GNU 和 LLVM-MinGW 工具链。在项目根目录执行以下命令可离线重建并验证便携版。

    python .tools/build.py build --release --offline --locked
    python .tools/build.py test --release --offline --locked
    python .tools/portable.py

Windows 安装包由项目内的脚本构建。打包需要 Python 3.11+、Pillow、7-Zip，以及 NSIS 3。脚本优先使用 `.tools/nsis-3.13/Bin/makensis.exe`，也可通过 `MAKENSIS` 指定编译器。安装器脚本只有 `.tools/build.py` 和 `.tools/portable.py` 纳入 Git，编译器、Rust 工具链、目标目录与下载缓存均留在本机并被忽略。

    python -X utf8 packaging/windows/build.py
    python -X utf8 tests/windows-installer.py

- `packaging/windows/assets.py` 从同一份 ChordWeave 生成安装向导专用子集和插画。`packaging/windows/installer.nsi` 定义当前用户安装、升级、修复、文件占用检查、防降级和保留用户数据的卸载规则。`packaging/windows/build.py` 编译安装器，解包比对随附文件的哈希并更新 `dist/SHA256SUMS.txt`。
- `tests/windows-installer.py` 另外编译只允许写入 `test-output` 的测试安装器，在含空格和中文的临时目录、独立的测试注册表键下验证冲突保护、文件占用、防降级、覆盖升级、修复、桌面快捷方式、卸载和用户文件保留。它不会安装正式安装包到真实目录。

## 验证

    python -X utf8 tests/inspect_font.py
    node tests/schedule.test.cjs
    node tests/font-animation.cjs
    node tests/pen-pressure.cjs
    node tests/lifecycle.cjs
    node tests/material-ui.cjs

- 字体检查读取打包用的 TTF，核对字重轴，以及前端、Rust、安卓 Kotlin 源码和安卓插画中的可打印字符。动画测试核对浏览器实际加载的字族和动态字重。
- 12 项排程测试与 9 项 Windows Rust 测试覆盖评分、同步后队列更新、去重、进度恢复、收件箱、手写合成、删除清理、凭据保护和锁释放后的同窗口重试。共享同步库另有单元测试及本地服务器联调，参见[同步验证](docs/SYNC.md#开发与验证)。
- 浏览器测试使用 Edge 和 Playwright。`tests/material-ui.cjs` 在 18 种尺寸下执行 293 次界面检查，覆盖导航、深浅色、动效、长文件名、遮挡、对比、大图、撤销、触控目标和外部请求。`tests/lifecycle.cjs` 用私有内存题库模拟原生事件，验证重试、未保存遮挡、取消和确认关窗、保存失败、跨年和唤醒刷新。设置环境变量 `CAPTURE_M3=1` 可把截图更新到 `test-output/m3/`。预览使用模拟数据，不会读写真实题库。
- 字体检查确认界面、Rust 源码和随安装包生成的文字都有 ChordWeave 字形；测试题图也使用同一字体。安装器隔离测试通过后会写入 `test-output/windows-installer.json`。
- `tests/native-*.cjs` 和 `tests/native-clipboard.ps1` 是桌面交互脚本。它们通过 `tests/native-context.cjs` 只连接根目录位于 `test-output/native-profile` 的测试窗口，否则拒绝运行。不要把测试指向真实学习资料。
- 下一轮的功能与发布工作见 [ROADMAP.md](ROADMAP.md)。
