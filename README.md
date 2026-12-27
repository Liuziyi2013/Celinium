# Celinium · 错题盲盒

Celinium 是 Windows 离线错题复习器。导入带答案的照片或截图，先遮住答案，手写重做，再根据掌握程度安排下次复习。应用使用 Tauri v2、Rust 和原生 HTML、CSS、JavaScript，运行时无需登录、联网、Node 或数据库。

## 运行与更新

- 本机双击 [dist/Celinium.exe](dist/Celinium.exe)。需要 Microsoft Edge WebView2 Runtime，运行时请将 `WebView2Loader.dll` 与程序放在同一目录。
- 复制到其他电脑时，将 [Celinium-M3E-Windows-x64.zip](Celinium-M3E-Windows-x64.zip) 完整解压后运行。压缩包只含程序和 DLL，不含题图、学习记录或设置。
- 更新前先保存手写笔迹并退出旧窗口，再运行新版。默认数据目录为 `%USERPROFILE%\Documents\Celinium\`，也可以从「设置 → 本地存储 → 打开资料夹」定位。更新程序沿用原有题库。
- 空题库从首页开始。点击「试试示例」会把一张几何题加入题库。已有到期题时，启动直接进入复习，点「首页」可以随时返回导入入口。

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
| 局部遮挡 | 默认整图模糊 14 px。在「局部遮挡」拖出最多 64 个区域，点选可移除，清空后保存恢复整图模糊。 |
| 评分 | 揭晓后按 `1` 忘了、`2` 还行、`3` 熟了。立即保存，提示条可撤销。评为「忘了」会回到队尾，同一张最多再抽两次。 |
| 手写重做 | 点击「重做」。触控笔支持压感，鼠标和手指默认等宽。可用红笔、橡皮、撤销、清空。`Ctrl + Z` 可撤销笔画或遮挡。离开有未保存笔迹的画布前会提示确认。 |
| 对比与放大 | 保存笔迹后可切换题目、我的过程和并排对比。点击已揭晓的题图或题库预览进入大图，按 `+`、`-` 在 100%–600% 间缩放，拖动平移，`0` 适应窗口，双击在适应窗口和 200% 之间切换，`Esc` 退出。 |
| 设置题量 | 每轮默认 20 张，可调至 1–200 张，下轮生效。按到期日从早到晚排列，同日优先复习遗忘次数多的题。 |
| 统计 | 查看总数、今日到期和已复习数量、未来一周的到期分布及最多 5 张常忘题。 |

## 本地数据与隐私

| 路径 | 内容 |
| --- | --- |
| `图库` | 原题图片。保留原始 JPG 或 PNG，方向需校正的图片和 GIF、WebP、BMP 会规范化为 PNG。 |
| `缩略图` | 题库列表缩略图。 |
| `过程图` | 将原图和透明笔迹合成的 PNG。再次保存会更新过程图，原题不变。 |
| `收件箱` | 手机传图的投递目录。应用每 2 秒检查一次。 |
| `state.json` 和 `state.json.bak` | 复习进度、遮挡区域、过程图文件名及备份。 |
| `config.json` | 每轮题量。主题和动效偏好单独保存在本机 WebView2 的 localStorage。 |

程序用本地 asset protocol 读取题图，启用单实例文件锁、原子写入和备份恢复。删除卡片会同时删除原图、缩略图、过程图和复习记录，请在确认前核对。备份时退出程序，复制整个数据目录。

支持 JPG、PNG、WebP、GIF、BMP，单张最大 64 MB，单边不超过 16384 像素，总像素不超过 3600 万。HEIC 请先转为 JPEG，或在 iPhone 相机设置里选「兼容性最佳」。

手机传图可用 LocalSend 或自选同步工具把照片送到电脑，再移入收件箱。程序等待大小和修改时间稳定后再导入，成功保存原图、缩略图和记录后才移走文件。损坏或不支持的文件留在收件箱。应用没有上传、遥测、OCR 或云同步功能。若 Windows 防火墙询问，拒绝 Celinium 联网不影响核心功能。

## 开发与构建

直接打开 [ui/index.html](ui/index.html) 可使用浏览器预览。预览题库只保存在内存中，刷新即清空。桌面版通过 Rust 操作真实的本地文件。

| 位置 | 用途 |
| --- | --- |
| `ui/styles.css`、`ui/study.css`、`ui/art.css` | 主题、组件、复习工作区、响应式布局和插画动效 |
| `ui/appearance.js`、`ui/art.js`、`ui/icons.js` | 外观偏好、SVG 插画和图标 |
| `ui/views.js`、`ui/app.js` | 页面模板、导航、键盘和触控交互 |
| `ui/storage.js`、`ui/schedule.js`、`ui/writing.js` | 本地存储桥接、复习排程、手写和遮挡 |
| `src-tauri/src/` | 桌面命令、题库、图片和笔迹合成、测试 |

安装 Rust、MSVC Build Tools、WebView2 和 Tauri CLI 后，在 `src-tauri` 运行 `cargo tauri dev` 或 `cargo tauri build`。前端无需构建步骤。

本机已有项目专用的 Rust GNU 和 LLVM-MinGW 工具链。在项目根目录执行以下命令可离线重建并验证便携版。

    python .tools/build.py build --release --offline --locked
    python .tools/build.py test --release --offline --locked
    python .tools/portable.py

## 验证

    python -X utf8 tests/inspect_font.py
    node tests/schedule.test.cjs
    node tests/font-animation.cjs
    node tests/pen-pressure.cjs
    node tests/material-ui.cjs

- 字体检查读取打包用的 TTF，核对字重轴和前端、Rust 源码中的可打印字符。动画测试核对浏览器实际加载的字族和动态字重。
- 11 项排程测试和 5 项 Rust 测试覆盖评分、排序、去重、进度恢复、收件箱、手写合成与删除清理。
- 浏览器测试使用 Edge 和 Playwright。`tests/material-ui.cjs` 在 18 种尺寸下执行 293 次界面检查，覆盖导航、深浅色、动效、长文件名、遮挡、对比、大图、撤销、触控目标和外部请求。设置环境变量 `CAPTURE_M3=1` 可把截图更新到 `test-output/m3/`。预览使用模拟数据，不会读写真实题库。
- 原生交互脚本 `tests/native-*.cjs` 和 `tests/native-clipboard.ps1` 会操作桌面环境，应在隔离的测试题库中运行。
