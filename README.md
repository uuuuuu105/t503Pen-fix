# PenFix / 数位板修复

**Android 数位板工具集（需 root）。** 一个 APK 里三个模块：`penfix`（空闲补抬笔）、`keyboardfix`（按键重映射）、厂商「数位板设置」的感应区/投射下发。

**[→ 下载与版本记录](https://github.com/uuuuuu105/t503Pen-fix/releases)** · minSdk 24 / targetSdk 33 · 自签名侧载 · 签名固定，可跨版本覆盖安装

---

## 它解决什么

部分数位板（尤其经 OTG 转接、或固件把 mouse 与 stylus 混在同一 HID 描述符里上报）在 Android 上会出现双光标：一个跟着笔走，另一个卡在屏幕中间。成因之一是笔的 `BTN_TOOL_PEN` 没有归零，系统以为笔还在悬浮。

PenFix 检测输入流空闲后主动补一次 `BTN_TOOL_PEN 0`，把状态压回去。

> 只覆盖「笔状态残留」。如果是 HID 描述符层面同时上报 mouse 与 stylus，需要 idc 配置或固件修正，本工具只能解决一半。

## 三个模块

| 模块 | 做什么 | 依赖 |
|---|---|---|
| penfix | 空闲超时补发抬笔事件，治幽灵光标 | root、`sendevent` / `getevent` |
| keyboardfix | 独占输入设备，按键改写后经 `uinput` 重发 | root、内核 `CONFIG_INPUT_UINPUT` |
| 投射 | 对固件下发 8 字节 HID feature report，改有效感应区 | USB 访问权限，不用 root |

## 工作原理

### penfix

1. 脚本写到 `/data/data/com.penfix/files/penfix_idle.sh`，由 `su -c "chmod 700 …; exec sh …"` 拉起，不硬编码进 dex。
2. 循环 `timeout N getevent -c 1 <device>`；读到事件就复位状态，超时就 `sendevent <dev> 1 320 0` + `sendevent <dev> 0 0 0`，用状态位防重复。
3. 停止两层兜底：脚本 `trap cleanup TERM INT HUP` 补一次，Java 侧 `stop()` 再补一次。

### keyboardfix

1. 只读打开 `/dev/input/eventXX`（可多个），逐个 `EVIOCGRAB` 独占，原始事件不再投递给系统。
2. 用 `/dev/uinput` 建虚拟键盘，目标键码全部预先 `UI_SET_KEYBIT`。
3. 单进程 epoll 监听：命中映射表按顺序发全部目标，未命中原样透传，`EV_SYN` 一并转发。

核心是 C 程序 `native/fixkey.c`，打进 `assets/bin/`，运行时释放到私有目录再 `su -c exec`。映射表格式：

```
158 115          # KEY_BACK → KEY_VOLUMEUP
30  57           # KEY_A    → KEY_SPACE
158 115 114      # 一个源 → 同时按 音量+ 与 音量-
```

单源最多 8 个目标；多设备共用一张表，某个设备独占失败只跳过它。

### 投射协议

8 字节，report id = 8，`controlTransfer(0x21, 9, 8|0x300, 接口号, buf, 8, 500ms)`：

| cmd | 报文 | 含义 |
|---|---|---|
| 1 | `08 01 00 xL xH<<4 00 yL yH<<4` | 坐标范围 |
| 7 | `08 07 yH<<4\|xH xL yL wH\|h? wL hL` | 有效区域，12 bit 打包，第二对是宽高不是右下角 |
| 6 | `08 06 00 rot mode 00 00 00` | 模式与方向，mode 0=全区域 1=自定义 2=手机区；rot 横 0 / 竖 2 |

三条按 **范围 → 区域 → 模式** 发，间隔 200ms。T503 物理 155×85mm，VID 2290 / PID 26641。

## 使用

1. 装 APK，Magisk / KernelSU 给 su 永久授权。
2. 授予悬浮窗权限。
3. 「检测节点」确认设备：编号不一定是 `event17`，用 `getevent -pl` 看真实路径；`KEY (0001)` 段里应有 `0140`（`BTN_TOOL_PEN`）。
4. 填空闲阈值，默认 `0.1s`（开销 = 每秒 `1/阈值` 次 fork）。
5. 开悬浮窗，拖到顺手位置，点圆钮开始。

## 构建

标准 Gradle 工程（AGP 8.1.4 / compileSdk 33 / Java 8），但**没带 wrapper**，`./gradlew` 不可用。

```bash
export ANDROID_NDK_HOME=/path/to/android-ndk-r26d
./native/build.sh                       # 产出 assets/bin/fixkey-{arm64,arm,x64}

export KS_PASS='签名口令'
./build_apk.sh 3.6 19                   # 版本名 版本号
```

`build_apk.sh` 不依赖 Gradle：缓存缺失时自动下 `build-tools 34`、`android-33`、`ecj`，然后
`aapt2 compile → aapt2 link → ecj → d8 → 塞 dex → zipalign → apksigner`。缓存命中约 5 秒。

`keystore/` 在 `.gitignore` 里，仓库不含密钥。**同一包名换签名会导致覆盖安装失败**，必须先卸载，root 授权与悬浮窗权限都会重置。

## 版本记录

完整说明见 [Releases](https://github.com/uuuuuu105/t503Pen-fix/releases)，每个 tag 都有对应 APK。

版本号约定：有新功能才进 `x.y`；只修 bug 的补丁版在版本号后追加 `.n`（`3.7.1`、`3.7.2`…），versionCode 照常递增。

| 版本 | 变化 |
|---|---|
| [v3.15.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.15.1) | 气泡条释放/回收动画；窗口上移不写回 ballY |
| [v3.17.4](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.17.4) | 修仓库地址格式：aka 短链不再被当目录拼 /index.json |
| [v3.17.3](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.17.3) | 国内 CDN 走系统 DNS，修 connection reset |
| [v3.17.2](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.17.2) | 模块仓库内置豆包镜像，失败回落 GitHub raw |
| [v3.17.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.17.1) | DNS 打不通回落系统；模块仓库默认 raw；设置页可关内置 DNS |
| [v3.17](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.17) | 内置 DNS 走阿里 223.5.5.5/223.6.6.6，TLS 仍按域名握手 |
| [v3.16](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.16) | 音乐条随窗口折叠（26dp 细条）+ music v6 |
| [v3.15.3](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.15.3) | 模块 jar 下载破缓存；音乐模块 v5（宿主版本闸门） |
| [v3.15.2](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.15.2) | 歌单补全（trackIds）、封面、悬浮窗状态跟随内置播放；模块 v4 |
| [v3.15.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.15.1) | 气泡释放/回收动画 |
| [v3.15](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.15) | 内置网易云播放器：歌单载入 + cookie + 自己播；模块 v3 |
| [v3.14.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.14.1) | 音乐界面改为「默认不显示，启用模块才出现」，模块页可开关 |
| [v3.14](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.14) | PenFix 注册为 .jar 打开方式，点一下直接导入模块 |
| [v3.13.2](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.13.2) | 修悬浮窗模块「打开」无反应；music v2 双接口支持页内预览 |
| [v3.13.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.13.1) | 修卸载后无法重装（远端卡片不刷新）、模块换版清 oat、装/卸即时重挂悬浮窗 |
| [v3.13](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.13) | 音乐 UI 改 OverlayModule：三样式 + 来源单选；宿主加悬浮窗槽位 |
| [v3.12](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.12) | 悬浮窗音乐行：圆形自转封面 + 上一首/暂停/下一首 |
| [v3.11.5](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.11.5) | 灯带 24 段等亮度彩虹，去掉高亮游斑 |
| [v3.11.4](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.11.4) | 灯带角度累加，改速度不跳变、持续循环 |
| [v3.11.3](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.11.3) | 灯带改内环填充，四边/圆角不再被裁 |
| [v3.11.2](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.11.2) | 灯带贴边：描边压在外沿，外半圈裁掉，不再露底板 |
| [v3.11.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.11.1) | 修灯带把根容器撑到整屏（灯带不参与测量） |
| [v3.11](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.11) | RGB 灯带：悬浮窗四周描边，彩虹渐变流动，粗细/速度可调 |
| [v3.10](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.10) | 模块系统：独立 dex 模块、本地安装、仓库热更新 |
| [v3.9.3](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.9.3) | 更新检查破缓存，避免镜像/接口缓存把新版本看漏 |
| [v3.9.2](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.9.2) | 修更新器误报签名不一致（证书读取链路 + v1 签名） |
| [v3.9.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.9.1) | 更新器可填镜像前缀，连不上 github.com 时走代理 |
| [v3.9](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.9) | 检查更新：GitHub Release、下载验签、root 静默装 / 非 root 系统安装器 |
| [v3.8](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.8) | 导航栏加第五个「模块」空槽位（占位，未接任何逻辑） |
| [v3.7.5](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.7.5) | 悬浮窗预设换色、背景图压暗封顶、十六进制位数修正 |
| [v3.7.4](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.7.4) | 设置页输入区重排、配色预设 alpha 修正、EditText 字色补漏 |
| [v3.7.3](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.7.3) | 修日间动态控件未着色、悬浮窗预设换色并支持自定义底板 |
| [v3.7.2](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.7.2) | 修日间黑按钮、底板不透明度默认 55%、分段改胶囊、导航文案 |
| [v3.7.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.7.1) | 修日夜切换后夜间残留白面板、日夜按钮配色 |
| [v3.7](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.7) | 悬浮窗启动改点按按钮；修背景图导入不生效；8 套主题 × 日间/夜间 |
| [v3.6](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.6) | 设置页（配色/背景图/参数）、顶部滚动信息位、展开回收改高度内卷 |
| [v3.5](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.5) | 悬浮窗按手绘重做：三行胶囊 + 圆钮 + 事件区 |
| [v3.4](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.4) | 悬浮窗事件驱动、键映射巡检自适应、通知静音 |
| [v3.3](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.3) | 插设备不抢前台；修键映射自重启与抓不到键值 |
| [v3.2](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.2) | 砍掉系统模糊改自绘毛玻璃，全局扁平化 |
| [v3.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.1) | 修平板启动闪退（`btn_ball_icon` 缺失致 NPE） |
| [v3.0](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v3.0) | 悬浮窗改长条胶囊，点按向下展开 |
| [v2.9](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.9) | 按用户手绘第一版重做悬浮窗 |
| [v2.8](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.8) | 液态玻璃尝试，写明 overlay 做不到真模糊/折射 |
| [v2.7](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.7) | 无障碍返工：对比度、48dp 触控、平板 rail |
| [v2.6](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.6) | 界面重做：底部三 Tab + 卡片化 |
| [v2.5](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.5) | 悬浮窗绝对坐标模型与边缘自适应 |
| [v2.4](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.4) | 键映射常驻服务、USB 静默下发、开机恢复 |
| [v2.3](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.3) | 逆向厂商协议，实现感应区/投射下发 |
| [v2.2](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.2) | USB 插拔联动 |
| [v2.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.1) | 多目标映射与多设备 |
| [v2.0](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v2.0) | 双模块化：penfix + keyboardfix |
| [v1.1](https://github.com/uuuuuu105/t503Pen-fix/releases/tag/v1.1) | 首个可用版本：抬笔修补 |

## 音乐行

悬浮窗里，信息行与「抬笔 / 映射」两行之间是一条 42dp 的音乐行：左边 34dp 圆形封面（播放时 33°/s 自转，像唱片），右边上一首 / 暂停 / 下一首。

- **控制**走 `AudioManager.dispatchMediaKeyEvent`，不需要任何权限，任何正在播放的 App 都吃。
- **封面和曲名**要靠 `MediaSession`，需要用户在系统「通知使用权」里勾上 PenFix（`MusicWatcher`）。没授权时圆盘显示 ♪ 占位并压暗，点它会直接跳到授权页。
- 授权后 `MusicWatcher` 只做一件事：挑正在播放的会话，读 metadata / playback state，转成静态状态发给悬浮窗，不碰任何通知内容、不上传。

### 音乐 UI 是模块（3.13 起）

界面不再写死在宿主里，`floating_window.xml` 里留了一个 `music_slot`。**3.14.1 起默认不显示音乐行**：只有装了实现 `com.penfix.module.OverlayModule` 的模块、并且在模块页把「悬浮窗」开关打开，才会出现；没装/关掉就什么都不显示，没有回退的内置行。

模块 `music` v1（`modules` 分支）：

- 三套样式，长按封面轮换，存 `mod.music.style`：**唱片**（34dp 自转圆盘）/ **卡片**（36dp 方封面 + 曲名歌手）/ **紧凑**（22dp + 单行曲名，高 32dp）
- 右侧小标签是**来源单选**：自动 → QQ → 酷狗 → Spotify → 网易 → 自动，存 `music_src`（int）。选定的 App 没在播就清空，不会拿别的 App 顶上
- 注意：这里选的是「从哪个 App 的 MediaSession 取当前曲目」，不是抓对方歌单。安卓没有公开接口能读第三方 App 的播放队列，QQ/网易的 `getQueue()` 基本都返回空

## 内置播放器（网易云，3.15 起）

模块页 → 音乐 → 打开，是一个「网易云歌单」面板：

- 贴歌单链接或 id → `api/v6/playlist/detail` 拿 `trackIds`（detail 自带的 `tracks` 现在匿名只给前 10 首），再按 200 个一批走 `api/song/detail` 补全曲目与封面
- 贴 `MUSIC_U=…` 那一段 cookie → 走 `AES/GCM` 存进 AndroidKeyStore，不落明文、不进日志
- 点曲目 → `PlayerService`（前台服务 + MediaPlayer）自己播；悬浮窗那三个键在 PenFix 播放时接管
- 接口返回的是 `http://` 直链，代码统一改写成 `https://`（实测 CDN 206 可用，且 targetSdk 33 默认禁明文）

不带 cookie 时只有免费曲目能拿到流；VIP / 版权曲目返回 `url: null`，会被跳过并继续下一首。QQ 音乐未做。

## 模块镜像

- 默认仓库是豆包 CDN 上的 `index.json`（`aka.doubaocdn.com`），索引里每个模块带绝对 `url`，不要求同目录。
- 镜像取不到时自动回落 `raw.githubusercontent.com` 的 `modules` 分支；jar 下载失败也会回 GitHub 同名文件。
- 3.17.3 起：阿里 DNS 只用于 `github.com` / `githubusercontent.com` 等 GitHub 域名；`aka.doubaocdn.com`、`byteimg.com`、`126.net` 这些国内 CDN 一律走系统 DNS（阿里给的远端节点会直接 connection reset）。
- 模块页的「仓库」留空就用镜像；填自定义前缀则完全走自定义。
- 镜像索引是快照：发新模块版本时要重新上传 index 和对应 jar。

## 内置 DNS（3.17 起）

- 解析：`AliDns` 直接用 UDP 53 问 `223.5.5.5` / `223.6.6.6`，取 A 记录，带 5 分钟缓存；失败自动回落系统解析。
- 连接：`AliTls` 是一个 `SSLSocketFactory`，TCP 连解析出的 IP，但 TLS 的 SNI/证书仍用原域名，`setEndpointIdentificationAlgorithm("HTTPS")` 二次校验。
- 生效范围：更新器、模块索引/下载、网易歌单与取流、封面下载；不影响系统里其他 App。
- 只在 `HttpsURLConnection` 上装；http 明文请求不经过它。
- 3.17.1 起：阿里返回的 IP 连不上（被墙/绕路）会自动回落系统解析，并把该域名冷却 5 分钟；设置页有「内置 DNS（阿里）：开/关」。

## Release 资产

每个 Release 至少包含：

- `PenFix-v<ver>.apk` —— 已签名成品
- `PenFix-v<ver>-source.zip` —— 该 tag 的完整源码（`git archive`）

从 3.13.2 起，涉及模块的版本还附当时的模块 jar；3.16 起附 `music-6.jar` / `notes-2.jar` / `index.json`。
模块的历史版本与源码也可以直接在 `modules` 分支取：`https://github.com/uuuuuu105/t503Pen-fix/tree/modules`。

## 已知限制

- **必须 root**（投射除外）。没有 su 会直接报错，不静默失败。
- penfix 是原型级实现：每秒 `1/阈值` 次 fork，压到单进程需要改成 `getevent -lt` 常驻 + 管道超时。
- keyboardfix 只转发 `EV_KEY` / `EV_SYN`，拿触摸屏当源设备等于废掉它的坐标与压感。
- 检查更新走 GitHub：未认证接口按出口 IP 限流（60 次/小时），403 时自动退回抓 `/releases/latest` 的跳转地址；两条路都要能连通 github.com。
- 下载的 APK 会比对签名证书 SHA-256（`UpdateChecker.CERT_SHA256`），签名变了会直接丢弃。root 走 `pm install -r` 静默装，非 root 要允许「安装未知应用」。
- 所有版本都只在编译与资源层校验（`apksigner verify`、`aapt2 dump badging/xmltree`），**真机行为未完整验证**。

## 风险声明

本工具以 root 身份向内核输入子系统写事件。只在自己拥有的设备上使用；错误的设备节点或事件码可能影响触摸/笔输入，重启可恢复。作者不对设备异常、数据丢失或保修失效负责。

## License

MIT
