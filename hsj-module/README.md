# HSJ 画笔颜色（LSPosed 模块 v2.2）

给 `net.huanci.hsjpro`（画世界Pro 3.4.6）读写当前画笔颜色。不重打包、不碰 native、不改签名。

## 装

1. 装 `PenFix-HSJColor-v2.2.apk`（普通安装即可，签名同 PenFix）
2. LSPosed → 模块 → 启用「HSJ 画笔颜色」
3. 作用域只勾 **画世界Pro**
4. 强制停止画世界Pro，再打开，进一张画布

验证是否注入成功：`adb logcat -s PF-HSJ`

```
PF-HSJ attached pid=12345 proc=net.huanci.hsjpro api=33
PF-HSJ hook Application.onCreate ok (proc=net.huanci.hsjpro)
PF-HSJ 控制通道已就绪: com.penfix.hsjcolor.CMD
PF-HSJ hook PaintActivity.initView()V ok
PF-HSJ hook net.huanci.paintlib.views.PaintView.onDraw 标记 ok
PF-HSJ hook Canvas.drawPath ok
PF-HSJ root+ PaintView -> net.huanci.paintlib.views.PaintView
PF-HSJ 候选 7 个，前 12：
```

## 用

模块 App 按钮：读取 / 全量dump / 画笔覆盖 / 写字段 / 写全部 / ①快照 ②对比 ③锁定 / 诊断 / 停止覆盖。
或者用 `../tools/hsj_color_ctl.sh`：

```bash
./hsj_color_ctl.sh snap        # ① 拍基线
./hsj_color_ctl.sh diff        # ② 去 App 里改个颜色后回来对比
./hsj_color_ctl.sh lock        # ③ 把变了的颜色字段锁成写入目标
./hsj_color_ctl.sh get
./hsj_color_ctl.sh set '#FF3366'      # 只写活跃画笔
./hsj_color_ctl.sh setall '#FF3366'   # 写全部高分候选（含列表预览）
./hsj_color_ctl.sh paint '#FF3366'     # Canvas 覆盖
./hsj_color_ctl.sh diag
./hsj_color_ctl.sh off
```

## 两条读写路径

**A. 绘制层（像素级）**
`PaintView.onDraw` 期间打 ThreadLocal 标记 → `Canvas.drawPath / drawLines / drawLine` 的
`Paint` 就是当前落笔的画笔。`getColor()` 即当前颜色；开覆盖时 `setColor()` 改掉。
不改 App 状态，滑块和预览不会跟着变，但画出来的笔画立即换色。

**B. 状态层（真状态）**
从 `PaintActivity` → `PaintView` → `PAINT_PARAMS` 静态单例 →
`ColorSpaceManager / BrushPkgManager / HistoryBrushManager` 单例 → `BrushModel$Brush` 实例出发，
反射走 3 层对象图，按"高字节 0xFF 的 int / `#RRGGBB` 字符串 / 0..1 的 float[3..4]"捞候选字段。
按离活跃根的距离和字段名打分：活跃根 depth≤1 加分，列表/适配器里的预览减分。
`set` 只写活跃候选并回读校验；`setall` 写全部高分候选。UI 跟着变才是真写。

**C. 差分（v2.2，找"变的是哪个变量"）**
`snap` 把能从根对象读到的标量字段（int/float/String/原始数组）全记一遍当基线；
在 App 里手动改一次画笔颜色；`diff` 再扫一遍只报**值变了**的，按"像不像颜色"排序。
`lock` 把差分里变过且像颜色的 `类名#字段名` 记成写入目标，之后 `set` 只写这几个，
不再靠名字打分猜。`unlock` 退回打分。

字段值一律转字符串比较，float 用 `floatToRawIntBits`，避免 %.6f 把末位抹掉。

**诊断** `diag`：打印 `onDraw / drawHits / setColorHits` 三个命中计数和根对象清单。
计数全 0 = 笔画走 native Skia，Java 层钩子抓不到，只能靠状态层写字段。

日志里还有 `SETCOLOR net.huanci.xxx#yyy -> #AARRGGBB`，是 Java 层把颜色塞进 Paint 的调用点，
如果绘制层没抓到（说明笔画是 native 画的），就靠这条定位颜色从哪来。

## 已知边界

- 笔画若完全由 `libPaintLib.so` 直接走 Skia 绘制，Java 层 Canvas 钩子不触发，只剩状态层可走。
- 覆盖模式下改的是 App 复用的 Paint 对象，关掉覆盖后颜色要等 App 自己下一次 setColor 才回来。
- 画世界Pro 有 native 完整性校验，只校验**磁盘文件**，内存 hook 不落盘不触发；但若它另做了
  Xposed 类名/栈检测，LSPosed 的隐藏未必够，日志里 attach 之后就没了就是被拦了。
- 只对 3.4.6 (313) 的类名做过锚点核对；版本一变 `PaintActivity/PaintView` 路径要重新确认。

## 编译

```bash
./build_module.sh                       # 输出到 ../PenFix-HSJColor-v2.0.apk
./build_module.sh /tmp/test.apk         # 指定输出
```

Xposed API 从 `PenFixContainer/app/sdk/lib-release.aar` 里抽 `classes.jar` 当 classpath，
用的全是标准 `de.robv.android.xposed.*`（已核对 dex 里没有 SandHook 私有依赖），
所以同一份 APK 既能给 LSPosed 用，也能给 SandVXposed 容器用。
