# ColorDock 取色悬浮窗（免 root）

给两个开源绘画 App 读写当前画笔颜色，宿主用一个常驻悬浮胶囊。不需要 root，不需要重打包目标 App。

- **ReveriePaint** — GPL-3.0，`com.reverie.paint`
- **ProCraft** — Apache-2.0，`io.github.artcraftandroid.procraft`

## 两个包各管一半

| APK | 包名 | 装哪 | 干什么 |
|---|---|---|---|
| `PenFix-ColorDock.apk` | `com.penfix.colordock` | 正常装到系统 | 悬浮胶囊 + 面板，走 socket 发命令 |
| `PenFix-ColorDock-Hook.apk` | `com.penfix.colordock.hook` | 装进容器，Xposed 里启用 | 在目标进程里 hook，开监听端口 |

为什么要拆两个：悬浮窗要 `SYSTEM_ALERT_WINDOW`，容器里的 guest 用的是容器 UID，拿不到这个权限；而 hook 必须跑在目标进程里。两边用 **127.0.0.1 端口**通讯——容器（VirtualApp）里 guest 收不到外部 App 的广播，但 loopback 端口是全机共享的。

## 锚点（从源码取的，不是猜的）

**ReveriePaint**
```
com.reverie.paint.core.PaintViewModel
    var brushColor by mutableStateOf("#000000")
    → getBrushColor() / setBrushColor(String)
com.reverie.paint.core.PaintViewModelBrushKt
    internal fun PaintViewModel.updateBrushColor(String, Boolean)
    → Kotlin internal 顶层函数不改名，编成静态方法 updateBrushColor(vm, hex, true)
com.reverie.paint.core.ReverieCoreBridge
    object，external fun setBrushColor(String)   ← 兜底同步引擎
```
`brushColor` 是 Compose 委托属性，字段叫 `brushColor$delegate`，所以**不要直接写字段**，必须走 `updateBrushColor`。

**ProCraft**
release 开了 minify，`canvas.CanvasViewModel` 会被改名，但 proguard 有
`-keep class io.github.artcraftandroid.procraft.core.** { *; }`，所以接 UniFFI 生成的：
```
io.github.artcraftandroid.procraft.core.CanvasSession
    fun setColor(r: Float, g: Float, b: Float)
    fun color(): FloatArray
```

## 用

1. 装 `PenFix-ColorDock.apk`，打开 → 授予悬浮窗权限 → 启动
2. 把 `PenFix-ColorDock-Hook.apk` 装进容器，Xposed 管理里启用，作用域勾 ReveriePaint / ProCraft
3. 容器里打开目标 App，画布随便动一下颜色（让 ViewModel / CanvasSession 出现）
4. 点胶囊 → **读** / 改值 → **写**

胶囊可长按拖动；面板里「换目标」在 ReveriePaint / ProCraft 之间切。

## 不开悬浮窗也能验

```bash
./tools/dock_test.sh reverie            # PING / GET
./tools/dock_test.sh procraft '#FF3366' # 写
```

`adb forward tcp:47311/47312` 之后直接用 socket 发一行命令，回复是 `OK #RRGGBB` 或 `ERR ...`。悬浮窗和这个脚本走的是同一条通道，脚本通说明 hook 通了。

## 已知边界

- ProCraft 的 `setColor` 是 **0..1 浮点**，如果是线性色彩空间，写进去的 #RRGGBB 在画布上会偏一点；日志里 `lastRaw` 会打出原始浮点，方便反推。
- ProCraft 的 `CanvasSession` 要等 App 第一次下发颜色才有实例，启动后先动一下颜色。
- 两个 App 的版本一变，`PaintViewModelBrushKt` 的类名可能跟着文件改名；到时看 `PF-DOCK` 日志里的 `写入口 updateBrushColor: xxx` 就知道有没有命中，没命中会自动退到 setBrushColor + ReverieCoreBridge 双写。
- 容器侧 Xposed 能否加载模块，目前只做过静态检查，没在真机跑过。
