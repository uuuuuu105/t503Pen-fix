# PenFix / 数位板修复

**Android 数位板工具集（需 root）。** 左侧菜单两个模块：`penfix`（空闲抬笔）与 `keyboardfix`（按键重映射）。

## penfix —— 数位板空闲自动抬笔 一个可拖动的悬浮圆钮，点一下开始监听输入设备，超过设定时间没有事件就补发一次 `BTN_TOOL_PEN 0`，用来治「笔已经抬起，系统仍以为笔在空中」引起的幽灵光标。

需要 root。

---

## 它解决什么

部分数位板（尤其经 OTG 转接、或固件把 mouse 与 stylus 混在同一 HID 描述符里上报的设备）在 Android 上会出现双光标：一个跟着笔走，另一个卡在屏幕中间不动。点一下屏幕会短暂消失，但再上报一次鼠标事件又回来。

其中一个成因是笔的 `BTN_TOOL_PEN` 状态没有正确归零 —— 系统认为笔还在「悬浮」。PenFix 的思路是：检测到输入流空闲，就主动补一个抬笔事件，把状态压回去。

> 只覆盖「笔状态残留」这一类成因。如果是 HID 描述符层面同时上报了 mouse 与 stylus，需要 idc 配置或固件修正，本工具只能解决其中一半。

## 工作原理

1. 悬浮窗是前台服务 + `TYPE_APPLICATION_OVERLAY`，一个 54dp 圆钮，可拖动。
2. 点圆钮 → `su -c id` 校验 root → `[ -e /dev/input/eventXX ]` 校验节点 → 通过才执行脚本。
3. 脚本写到应用私有目录 `/data/data/com.penfix/files/penfix_idle.sh`，再由 `su -c "chmod 700 ...; exec sh ..."` 拉起，不硬编码在 dex 里。
4. 脚本循环：`timeout N getevent -c 1 <device>`；读到事件就把状态复位，读不到（超时）就发一次 `sendevent <dev> 1 320 0` + `sendevent <dev> 0 0 0`，并用状态位防止重复发送。
5. 停止时走两层兜底：脚本内 `trap cleanup TERM INT HUP` 补发一次抬笔；Java 侧 `stop()` 再补一次，防止 `pkill` 抢在 trap 之前。

圆钮状态：

| 外观 | 含义 |
|---|---|
| 灰 `▶` | 待机 |
| 黄 `…` | 正在校验 su / 节点 |
| 绿 `■` | 脚本运行中，再点停止 |
| 红 `!` | su 不可用或节点不存在，1.8s 后回灰 |

长按圆钮关闭悬浮窗。

## 使用

1. 安装 APK（minSdk 24 / targetSdk 33，自签名，侧载）。
2. 打开应用，点「校验 su」，Magisk / KernelSU 授权给永久。
3. 点「授予悬浮窗权限」。
4. 点「检测节点 / 读设备信息」。**编号不一定是 `event17`**，不同机型、不同插拔顺序都会变。若提示不存在，用 root 执行 `getevent -pl` 看真实节点，把路径填进输入框。
   - 成功时会打印设备名和事件类型，其中 `KEY (0001)` 段里应能看到 `0140`（即 `BTN_TOOL_PEN` = 320）。
5. 填「空闲阈值」，默认 `0.1` 秒。界面会实时折算成开销：`1 / 阈值` 就是每秒启动的 `getevent` 进程数。
6. 点「启动悬浮按钮」，拖动圆钮到顺手的位置，点它开始。

改完设备或阈值后需要重新点一次「启动悬浮按钮」；若脚本已在跑，先点圆钮停掉再启动，因为脚本是启动那一刻读取文件的。

## USB 设备联动（v2.2）

插上数位板时，系统会弹出「允许"某应用"访问[设备]吗？」的授权框。PenFix 现在也会出现在这个流程里：

1. 清单声明 `USB_DEVICE_ATTACHED` + `res/xml/usb_device_filter.xml`，安装后即参与系统的设备匹配
2. 插上匹配的设备时选择 PenFix，可勾选「一律打开」让它自动启动
3. 启动后自动对未授权设备调用 `UsbManager.requestPermission()`，弹出同款授权框
4. penfix 面板新增「USB 外设」区块，列出 `VID:PID + 设备名 + 是否已授权`，可手动重新扫描申请

过滤表默认包含 Wacom / Huion / XP-Pen·UGEE / Gaomon·Veikk / Waltop / UC-Logic / Samsung 的 vendor-id，
外加 `class=3 subclass=0 protocol=0`（HID 无子类无协议），绝大多数绘图板都是这个描述符；键鼠是 subclass=1，不会被误命中。

> 只申请访问权，不 `claimInterface` —— 抢走 HID 接口会让系统收不到笔事件，和 penfix 依赖 `/dev/input` 的工作方式冲突。
> 若你的板子没被匹配到，把面板里显示的 `VID:PID` 发我，加一行 `<usb-device vendor-id="..." product-id="..." />` 即可。

## 数位板区域映射（v2.3）

把厂商「数位板设置」的核心功能并了进来：直接对固件下发有效感应区，不需要再装那个 APK。
协议是从 `com.tabletconfig.app` 1.0.0 逆出来的，走 HID feature report。

### 报文格式

8 字节，report id = 8，`controlTransfer(0x21, 9, 8|0x300, 接口号, buf, 8, 200)`：

| 命令 | 报文 | 含义 |
|---|---|---|
| 1 | `08 01 00 xL xH<<4 00 yL yH<<4` | 坐标范围。Android 14+ 按屏幕宽高比下发，低版本发全 0 |
| 7 | `08 07 yH<<4\|xH xL yL wH\|h? wL hL` | 有效区域，12 bit 打包，**第二对是宽高不是右下角** |
| 6 | `08 06 00 rot mode 00 00 00` | 区域模式与方向：mode 0=全区域 1=自定义 2=固件自带手机区；rot 横屏 0 / 竖屏 2 |

三条按 范围 → 区域 → 模式 的顺序发，每条间隔 200ms。厂商用固定 2 号接口，这里优先复用，取不到再找 HID / 厂商自定义接口。

### 三种模式

| 模式 | 行为 | 报文 |
|---|---|---|
| 自适应 | 用型号物理尺寸（T503 = 155×85mm）与屏幕像素比，取交集居中裁切 | cmd 7 + cmd 6(mode=1) |
| 手动比率 | 用你填的 `16:9` / `1.78` 当目标比例，同样居中裁切 | cmd 7 + cmd 6(mode=1) |
| 拉伸 | 整块感应区直接铺满，比例会变形 | cmd 6(mode=0) |

自适应算法：设板子比例 `tr`、屏幕比例 `sr`（都用长边/短边）。`tr > sr` 说明板子更宽，就裁左右：`w = 4095·sr/tr`；否则裁上下：`h = 4095·tr/sr`。区域始终居中。

屏幕尺寸取 `getMaximumWindowMetrics()`（API 30+）或 `getRealMetrics()`，含状态栏导航栏，和厂商一致。

### 自动应用

v2.4 起：`AreaConfig` 记住模式 / 比率 / 设备指纹 / 结果时间。插上同一块板子时由 `UsbAttachActivity` 静默重发，
成功只在悬浮圆钮右侧冒一条「已完成校准」，不再跳软件界面；勾了「插入时打开软件界面」才会进主界面。
没权限时先弹系统授权框，授权回调里再下发。开机由 `BootReceiver` 恢复。

> 前提是拿到 USB 访问权限，见上一节。厂商应用如果同时开着会抢占接口，`claimInterface` 失败时详情框会逐行列出每个候选接口的返回值。

## v2.4 —— 悬浮窗第二核心

### 新增结构

| 文件 | 职责 |
|---|---|
| `AreaConfig` | 投射的持久化：模式/比率/所在设备指纹/结果/时间；`applyAndRemember()`、`applyIfSameDevice()` |
| `KbConfig` | 槽位 → fixkey 映射表编译、设备列表、`kb_want_run`、`kb_show_ball` |
| `KbService` | keyboardfix 常驻前台服务：watchdog、USB 插拔重启、静态状态与日志 |
| `UsbAttachActivity` | 透明入口，接 USB_DEVICE_ATTACHED；静默下发后自己 finish |
| `BootReceiver` | 开机重发区域 + 恢复键映射 |
| `AreaSection` / `view_area.xml` | 独立的「投射」面板 |

### 悬浮窗

- 定位模型（v2.5）：圆钮的屏幕坐标 `ballX/ballY` 是唯一事实来源，面板与气泡都按绝对坐标排布，
  窗口原点取三者包围盒左上、子 view 用 margin 补偿。展开只改窗口原点和 margin，圆钮屏幕位置一像素不动。
- 边缘自适应（v2.5）：球在中线左侧 → 面板向右长；右侧 → 向左长，左向放不下自动翻面；
  垂直方向超屏时贴边，并改成「面板底对齐球底」。面板超过可用高度会自动限高并内部滚动。
- 展开动画（v2.5）：面板 alpha 0→1、scale 0.88→1、从球一侧位移 12dp 归零，240ms Decelerate；
  pivot 放在靠近圆钮的那条边，看起来是从球里「长」出来；收起反向 180ms。圆钮同步做 1.12 倍回弹。
- 圆钮位置会记进 `float_x/float_y`，旋屏后自动夹回屏幕内。
- 左侧「启用悬浮窗」是总开关（`float_enabled`），启停 `FloatingService`。
- 圆钮单击展开面板，面板展开时长按收起，未展开时长按关闭悬浮窗；可拖动，展开后自动收进屏幕。
- 面板里三组内容各自受软件内勾选控制，默认全关：
  `cb_float_penfix` → `float_show_penfix`；`cb_kb_ball` → `kb_show_ball`；`cb_area_ball` → `area_show_ball`（还要求投射总开关打开）。
- 面板收起时，圆钮右侧可以弹气泡；插入设备自动校准成功后弹「已完成校准」约 2.6 秒。

### keyboardfix 循环加载

`KbService` 每 2.5 秒巡检 fixkey 进程：进程没了且设备节点存在就重启（连续快速退出会指数退避，最多 15 秒一轮）；
收到 `USB_DEVICE_ATTACHED` 直接杀掉旧进程重载，`DETACHED` 则释放并等待重连。点「停止映射」才真正停，
不再因为切后台/暂停而释放设备。开机时若 `kb_want_run` 为真会自动恢复。

## v2.6 —— 界面重做

功能没动，只把壳换掉。旧的「左侧 118dp 窄栏 + 右侧一列按钮」信息层级很差，按钮和文字糊成一片；v2.6 换成移动端结构：

- **顶部 header**：标题 + 副标 + su 状态胶囊 + 校验按钮
- **底部三 Tab**：抬笔 / 键映射 / 投射，图标 + 标签 + 选中下划线；三个面板常驻，切换时 200ms 淡入上浮，不再有「未选中全空白」
- **悬浮窗总开关**：header 下方一条常驻开关条（原来是挤在侧栏底部）
- **卡片化**：每个面板拆成 3–4 张 20dp 圆角卡片，卡片内是 11sp 字距标签 + 控件；不再用大段说明文字压屏
- **控件统一**：输入框 44dp / 圆角 12、次按钮 44dp / 圆角 14（描边幽灵款）、主按钮 48dp / 实心薄荷绿；所有开关换成真正的 Switch 圆角滑钮（原 CheckBox 的方块太挤）
- **投射模式**改成横向分段控件（自适应 / 手动 / 拉伸），选中段填薄荷绿，替代三个竖排 RadioButton
- **悬浮控制台**：顶部加拖拽把手 + 状态圆点，每组「状态行 + 操作按钮」卡片化，收起按钮弱化为文字

配色 token 集中在 `values/colors.xml`（ink / surface / border / text / mint），样式集中在 `values/styles.xml`，改主题只动这两个文件。状态栏、导航栏跟着刷成 ink / #0F1216。

### 校验

- `aapt2 dump badging`：versionCode 9、versionName 2.6、minSdk 24 / targetSdk 33
- 证书 SHA-256 与历史一致（可覆盖安装）
- 全量资源编译通过（0 error），含 3 个新 vector 图标与 8 个新状态色
- **真机未验证**：Switch 着色、ScrollView 里卡片高度、分段控件的选中态，需要装上机看

## v2.7 —— 按无障碍规范返工

v2.6 只换了皮，v2.7 修的是能量出数来的缺陷。用 `impeccable` 的 native/android 清单逐条过了一遍，改动全部可复核。

### 修了什么

| 项 | v2.6 | v2.7 | 依据 |
|---|---|---|---|
| 标签对比度 | `#6C7684` = **3.97:1** | `#8C96A4` = **5.72–6.54:1** | WCAG AA 正文 4.5:1（11sp bold 不算 large text） |
| 触控目标 | 34/30/38/40dp | 全部 ≥ **48dp** | Android 48×48dp |
| 嵌套卡片 | 卡片里套描边框 | 卡内区块改无描边 flat | nested cards |
| 卡片圆角 | 20dp | **14dp** | 12–16dp 上限 |
| 图标 | `▶ ■ × ＋` 字符 | 4 个 vector 图形 | 禁止 glyph-as-icon |
| 等宽字 | 连状态文案都用 | 只给路径/键码/报文/时间戳 | mono 不是技术感滤镜 |
| 平板 | 手机底部栏 | **NavigationRail**（sw600dp） | compact 用 bar、expanded 用 rail |
| 配色分层 | 深灰 + 单色描边 | 三级 tonal（`#0F1318 / #12161C / #171C23`） | 靠明度分层，不靠描边 |
| 字号 | 22/17/14/13/12/11/10 七级 | 22/15/14/13/12/11 **五级** | 收敛 type scale |

### 签名视觉：感应区标尺

`AreaMapView`（自绘 View，无第三方依赖）按板子物理长宽比画整块感应面，把固件实际取用的 `0..4095` 矩形涂亮、裁掉的部分压暗，四边带刻度。数据源是 `TabletConfig.previewRegion()`，**和 `apply()` 走同一个 `fitRect()`**，图上下发一致，不会出现"图上画 A、实际发 B"。

T503 实测几何（算法复算，非真机）:

| 屏幕 | 板比 | 屏比 | 区域 | 占比 |
|---|---|---|---|---|
| 2160×2880（你这台） | 1.824 | 1.333 | x=550 y=0 w=2994 h=4095 | **73% × 100%** |
| 1080×2400 | 1.824 | 2.222 | x=0 y=367 w=4095 h=3360 | 100% × 82% |
| T501 @2160×2880 | 1.671 | 1.333 | x=414 y=0 w=3267 h=4095 | 80% × 100% |

### 校验

- `aapt2 dump badging`：versionCode **10** / versionName 2.7 / minSdk 24 / targetSdk 33
- `aapt2 dump resources`：`layout/activity_main` 同时存在 `()` 与 `(sw600dp-v13)` 两套，平板走 rail
- 包内 `xmltree` 抽查：`btn_nav_root` 两套布局均为 48dp
- 证书 SHA-256 `3c7350…4366` 与历史一致，可覆盖安装
- 全量资源 + Java 编译 0 error
- **真机未验证**：`AreaMapView` 的自绘效果、Switch 的 tint 实际观感、rail 在 2160×2880 上的留白

## v2.8 —— 液态玻璃（以及它做不到的那一半）

### 先把物理说清楚

真玻璃由四件事构成：背后景物被模糊、圆角处光线被弯折（折射/透镜）、一圈随光源走动的镜面高光、以及边缘的色散彩边。搬到 Android 上，能不能做取决于三个硬条件：

| 条件 | 应用内窗口 | 悬浮窗（TYPE_APPLICATION_OVERLAY） |
|---|---|---|
| 读得到「背后」的像素 | 可以（父容器画进 Bitmap） | **不行，系统不给**。这是安全边界，不是权限 |
| 逐像素位移做折射 | API 33+ 有 `RuntimeShader`(AGSL) | 同左，但没背景可采样，等于空转 |
| 系统合成器代劳模糊 | API 31+ 的 `Window.setBackgroundBlurRadius` | `setBlurBehindRadius` + `FLAG_BLUR_BEHIND`，**多数 OEM 直接忽略** |

结论：**悬浮窗上的"真·液态玻璃"物理上不可能**——读不到背后的像素，就没有可弯折的东西。能做的只有：镜面高光、色散边、边缘光带、液态形变，以及"如果系统肯替我们模糊"时的那一层真毛玻璃。

### 实现

`LiquidGlass`（Drawable，无第三方依赖，API 24+）逐层画：

1. 本体：半透明底色（不是全透，文字要压得住）
2. 边缘光带：`RadialGradient` 描边，模拟管壁被弯折的背景
3. 顶部斜切：`LinearGradient`，玻璃厚度带来的亮面
4. 边缘厚度：竖向渐变描边，上亮下暗——这一层是"读起来像玻璃"的关键
5. 镜面光斑：`SweepGradient` 里一段很窄的弧，随 `phase` 旋转。均匀一圈亮边会变成白描边，真实玻璃只有一处反光
6. 色散：同一位置再叠一道 0.8dp 的品红细线

**不做常驻动画。** 悬浮窗是一直挂着的，高光自己转纯属耗电，用户盯久了只会觉得"这东西在抖"。只在展开时扫一次（900ms），并且检查 `ANIMATOR_DURATION_SCALE`，系统关了动画就直接定住。

### 透明度必须跟着系统模糊能力走

这是最容易翻车的地方。同一个 0x99 的玻璃：

| 情况 | 结果 |
|---|---|
| 系统不支持模糊 + 0xE6 | 可读，但只是磨砂，不算玻璃 |
| 系统支持模糊 + 0x99 | 真玻璃 |
| **系统支持模糊 + 0x99，但 OEM 忽略了参数** | **文字直接叠在别人 App 的图标上，废** |

所以代码里的顺序是：先 `isCrossWindowBlurEnabled()`，再设 `setBlurBehindRadius`，然后**按结果反过来决定底色**——`blurred ? 0x99 : 0xE6`。宁可保守，也不赌 OEM。

### 校验

- `aapt2 dump badging`：versionCode **11** / 2.8
- `LiquidGlass` 在 dex 内，证书与历史一致
- 编译 0 error；`canvas.save/restore` 已核对 1:1 平衡
- 视觉：drawable 的图层栈用 Python 按同样公式离线栅格化过一遍（`preview/glass-compare.png`），**不是真机截图**
- **真机未验证**：`SweepGradient` 在硬件层上的实际观感、`FLAG_BLUR_BEHIND` 在你这台机器上是否生效

## 构建

工程是标准 Gradle 项目（AGP 8.1.4 / compileSdk 33 / Java 8 语法），Android Studio 可直接打开。

⚠️ 本项目**未附带 gradle wrapper**，`./gradlew` 不可用。请用 Android Studio 自带的 Gradle 打开，或直接用下面的脚本。

### 先编 native（必需）

```bash
export ANDROID_NDK_HOME=/path/to/android-ndk-r26d
./native/build.sh          # 产出 app/src/main/assets/bin/fixkey-{arm64,arm,x64}
```

APK 里必须带这三个文件，否则 keyboardfix 无法启动。改过 `native/fixkey.c` 后要重新跑。

native 程序也能单独用（推送到手机后 `chmod 755`）：

```bash
fixkey -l                                   # 列出全部输入设备
fixkey -c all 15000                         # 抓下一个按下的键（15s 超时）
fixkey -c /dev/input/event16 15000          # 只抓指定设备
fixkey -m keymap.conf -d /dev/input/event16 -d /dev/input/event17
fixkey -t keymap.conf < events.bin          # 离线跑测试流，不碰设备
```

### 一键构建（不依赖 Gradle）

```bash
export KS_PASS='你的签名口令'
./build_apk.sh 1.1 2          # 版本名 版本号
PENFIX_SDK_CACHE=/data/sdk ./build_apk.sh
```

脚本会检查本地缓存，缺失时自动下载 `build-tools 34`（59MB）、`android-33 platform`（65MB）、`ecj`（3MB），然后依次执行：

```
aapt2 compile → aapt2 link → ecj 编译 → d8 → 塞 dex → zipalign → apksigner
```

缓存命中时约 5 秒出包；缓存为空时约两三分钟。

> 之所以不用 `javac`：`ecj` 只有 3MB，不需要整套 JDK，任何有 JRE 的机器都能编译。
>
> 之所以要临时给 manifest 补 `package` 属性：AGP 8 要求用 `namespace`，而 `aapt2` 命令行仍要求 `package`，脚本会自动生成一份中间清单。

### 签名

`keystore/` 已被 `.gitignore` 排除，仓库里不含任何密钥。若要自己发布，生成一份即可：

```bash
keytool -genkeypair -keystore keystore/penfix.jks -storepass "$KS_PASS" \
  -keypass "$KS_PASS" -alias penfix -keyalg RSA -keysize 2048 -validity 10950 \
  -dname "CN=PenFix, O=PenFix, C=CN"
```

**同一个包名换密钥会导致签名冲突**，升级安装前必须先卸载，root 授权和悬浮窗权限都会重置。私钥丢了就只能换包名重新开始。

## keyboardfix —— 按键重映射

把指定输入设备的按键改写成别的键码。支持**多设备同时独占**、**一个源发多个目标键**、**直接从设备抓取键码**。

### 原理

1. 只读打开 `/dev/input/eventXX`（可多个），逐个 `EVIOCGRAB` **独占**，原始事件不再投递给系统
2. 用 `/dev/uinput` 创建一台虚拟键盘，把所有目标键码预先 `UI_SET_KEYBIT` 声明
3. 单进程 epoll 监听全部被独占的 fd：命中映射表就按顺序发全部目标，未命中原样透传，`EV_SYN` 一并转发

`EVIOCGRAB` 与 `uinput` 都是 ioctl / 设备节点操作，shell 做不到，所以核心是一个 C 程序（`native/fixkey.c`），随 APK 打进 `assets/bin/`，运行时释放到应用私有目录再 `su -c "exec"` 执行。

### 槽位与多目标

默认 4 个槽位，可增删。左填源键码，右填目标键码，都是 linux input 十进制数值。目标可填多个（逗号分隔），表示**同时按下**：

```
158 115          # KEY_BACK → KEY_VOLUMEUP
30  57           # KEY_A    → KEY_SPACE
158 115 114      # 一个源 → 同时按 音量+ 与 音量-
```

单个源最多 8 个目标。同一源写多行会自动合并去重。

> 同时按多个键的实际效果取决于目标应用：文本输入一般都能收到两个字符，但若这两个键组成系统快捷键，触发的可能是快捷键而不是字符。

### 多设备

设备框里填多个节点，逗号分隔：`/dev/input/event16,/dev/input/event17`。点「扫描设备」可从真实设备列表多选（笔/数位板类会排在前面）。

- 所有设备共用同一张映射表
- 某个设备独占失败只跳过它，其余继续运行
- 数位板常见「笔」和「触摸」两个节点，只想改笔侧键时独占笔那个即可

### 按键捕获

每个槽位左右两侧的「抓」按钮：点一下后 15 秒内按下目标按键，程序会监听**所有**输入设备并把码值填进去，同时告诉你该键来自哪个节点。

- 目标侧捕获为追加（方便凑多目标）
- `BTN_TOOL_*`(320–329) 与 `BTN_TOUCH`(330) 被有意忽略，避免笔尖一碰屏幕就抓到
- 映射运行中不允许抓（设备已被独占，事件收不到）

键码查法：

```bash
su -c "getevent -pl /dev/input/eventX"      # 看该设备支持哪些键
su -c "getevent -l /dev/input/eventX"       # 实时打印按下的是哪个键
# 完整码表见 docs/keycodes.md（十六进制 0x1e = 十进制 30）
```

### 注意

- **启动后这些设备被独占**，原始按键不再送达系统，只有映射表里配过的键会改写、其余透传。若映射表为空，程序拒绝启动（否则独占会让整机按键失效）。
- 停止时进程收到 SIGTERM，先逐个 `EVIOCGRAB 0` 释放再销毁虚拟设备；万一被强杀，`kill` 后重新插拔设备可恢复。
- 只转发 `EV_KEY` 与 `EV_SYN`。如果拿触摸屏/数位板当源设备，坐标与压感不会转发，等于把它废掉 —— 这个模块是给按键类设备用的。
- 需要内核启用 `CONFIG_INPUT_UINPUT`。绝大多数零售机型都有；如果启动报「打开 /dev/uinput 失败」，说明这台机器的内核没编进去。


## 已知限制

- **必须 root。** 脚本靠 `sendevent` 写 `/dev/input/*`，没有 su 完全无法工作，界面会直接报错而不是静默失败。
- **进程开销 = 每秒 1/阈值 次 fork。** 默认 0.1s 即 10 次/秒，属于原型级实现。要压到 1 个常驻进程，需要改成 `getevent -lt` 常驻 + 读管道超时判断。
- **未在真机上完整验证。** APK 通过 `apksigner verify`（v2/v3），清单与资源用 `aapt dump badging` 核对；悬浮窗行为、su 执行、抬笔效果需要在目标设备上实测。
- **只处理笔状态残留。** 见上文「它解决什么」末尾。
- **keyboardfix 只处理按键事件**，不处理触摸/笔的坐标与压感。

## 风险声明

本工具会以 root 身份向内核输入子系统写入事件。

- 只在自己拥有的设备上使用。
- 错误的设备节点或错误的事件码可能影响触摸/笔输入，重启可恢复。
- 作者不对任何设备异常、数据丢失或保修失效负责。

## License

MIT

## v3.0 – v3.2：悬浮窗改成胶囊 + 去模糊 + 全局扁平

**v3.0** 圆钮换成 44dp 长条胶囊（头像 + 状态文字 + 展开箭头），点按向下展开，面板左对齐胶囊、只做越界夹取，不再按屏幕半区翻面。拖拽时先收面板避免抖。

**v3.1** 修平板启动闪退：`layout-sw600dp/activity_main.xml` 缺 `btn_ball_icon`，`onCreate` 里直接 `findViewById(...).setOnClickListener` 拿到 null 就 NPE。补齐并给图标按钮、三个面板都加了空值保护。

**v3.2** 砍掉系统模糊 + 全局扁平：

| 问题 | 处理 |
| --- | --- |
| `FLAG_BLUR_BEHIND` + `setBlurBehindRadius` 在平板上把整屏糊掉 | 整段删除，不再向合成器申请背景模糊 |
| 需要"毛玻璃"观感 | `FrostedGlass`：半透明实色 + 64×64 随机噪点平铺（BitmapShader，2% 级）+ 一圈发丝描边。不读背后像素，物理上不可能传染整屏 |
| 液态玻璃的渐变/高光/色散 | 删除 `LiquidGlass.java`；`BallDrawable` 去掉线性渐变与顶部亮面，改单色实心 |
| 残留渐变 drawable | `bg_float_btn` / `bg_float_btn_on` 已无人引用，删除 |

结论仍然是那条：overlay 读不到背后像素，真折射做不了；系统代劳的模糊在 OEM 上不可控，所以毛玻璃必须是自己画的哑光材质。

## v3.3 – v3.4：省电与键映射可靠性

**v3.3**

- 插设备时若悬浮窗总开关开着，`UsbAttachActivity` 不再把 MainActivity 拉到前台，状态由胶囊自己写
- 键映射不再"突然重启"：服务被系统回收后先用 `pidof fixkey` 探测，活着就接管；启动后 3 秒内不重复拉起；USB attach 1.5 秒防抖
- 抓键不再因"映射在跑"直接拒绝：暂停守护进程 → 等内核释放 `EVIOCGRAB` → 抓完自动恢复
- `killNow()` 从 `pkill -f fixkey` 改为 `pidof` + `kill -9`，避免误杀抓键进程

**v3.4 省电**

| 位置 | 改前 | 改后 |
| --- | --- | --- |
| 悬浮窗刷新 | 1.2s 定时轮询，整机进不了深睡 | 事件驱动（`ACTION_STATE` 广播），只留 30s 兜底 |
| 键映射巡检 | 固定 2.5s | 正常 10s / 等设备 8s / 抓键挂起 15s / 异常 2.5s |
| 前台通知 | IMPORTANCE_MIN | 追加静音、无振动、锁屏隐藏（SECRET） |

状态广播发送点：KbService 启停/接管/挂起/恢复、悬浮窗自身操作、主界面下发与键映射开关。

## v3.5：悬浮窗按用户手绘重做

用户手绘（三张：ON/OFF 开关、展开态、折叠态）推翻了前三轮的方向。按图落成：

- **折叠态是一条三行胶囊**：`电量 xx%` / `时间`、`抬笔 已开启`、`映射 已开启`，右侧 52dp 圆钮**探出胶囊右边缘 14dp**（`layout_marginEnd=-14dp`，root 比 window 宽 14dp 才不会被窗口裁掉）
- **点圆钮向下展开事件区**：`body` 从 `alpha 0 / translateY -6dp` 进入，200ms `cubic-bezier(0.23,1,0.32,1)`；收起 160ms，结束后窗口高度回收
- **两行就是两个开关**：点「抬笔」行启停 penfix，点「映射」行启停 keyboardfix；左侧六边形状态灯绿=`state_on #3DDC97`、橙=`state_off #F08A5D`
- **按下反馈**：所有可点元素 `scale 0.97` 120ms 进 / 160ms 回
- 电池走 `ACTION_BATTERY_CHANGED` 粘性广播，时间走 `ACTION_TIME_TICK`，都不轮询
- 事件区保留最近 6 条（开关、校准结果、接管）
- 投射那一路从悬浮窗移出，只在主界面里做——手绘图里只有 a/b 两路

尺寸：window 240dp，root 254dp；整体高度随事件区/气泡测量后写回 `lp`，位置左对齐、向下生长。

## v3.6：设置页、滚动信息位、真正的高度内卷

这一版全部来自用户列的 bug 清单，没有自作主张改视觉方向。

**四个 UI bug**

| 现象 | 根因 | 处理 |
| --- | --- | --- |
| 悬浮窗显示不完全、右侧按钮被切 | 圆钮靠 `marginEnd=-14dp` 探出 window，root 宽度没同步加宽 | 圆钮收进胶囊，root 与 window 同宽，不再有越界子视图 |
| 拖动时内部结构缩回去 | `ACTION_MOVE` 里调了 `setExpanded(false,false)` | 拖动只改 `ballX/ballY`，保持当前展开态；抬手才落盘坐标 |
| 展开后点按钮"突然消失" | 收起是 `alpha + translateY`，没有高度变化 | 收起改 `ValueAnimator` 把 `body.height` 从实测值卷到 0，overlay 窗口每帧 `updateViewLayout` 才会跟着缩 |
| 软件里找不到配色开关 | 之前配色写死在 XML | 新增「设置」页，配色/背景/尺寸全部运行时可改 |

**顶部滚动信息位**

折叠态第一行是「电量 / 时间」。有消息（抬笔开/关、映射开/关、校准结果）时，这一行整体上滚，换成绿色消息条，每条停 0.7s，再滚下一条；队列空了滚回电量-时间。实现是 `ArrayDeque<String>` + 140ms 出 / 190ms 进，`top_rest` 与 `tv_msg` 在同一 18dp FrameLayout 里交替。

**设置页**

- 配色：4 个预设（墨黑 `#0E1319` / 深蓝 `#101826` / 暖褐 `#1A1410` / 纯黑），外加 ON/OFF 状态灯的 `#RRGGBB` 自定义
- 背景图：`ACTION_OPEN_DOCUMENT` 选图，拷进 `filesDir/win_bg.png`，由 `SkinDrawable` 画成圆角底板并压一层主题色
- 参数：窗口宽 180–340dp、圆角 0–40dp、不透明度 40–100%
- 关于：版本号（`getPackageInfo().versionName`）、GitHub 链接、全部历史版本更新内容（`Changelog.java`）
- 改完发 `com.penfix.action.STYLE`，悬浮窗收到即重刷，不用重启服务

**更新后首次打开**

`last_version` 存上次运行的 versionName，不一致就弹一次本版更新内容，「完整更新记录」直接跳设置页。

