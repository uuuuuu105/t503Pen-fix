# PenFix v1.1

数位板空闲自动抬笔（`BTN_TOOL_PEN 0`）的 Android 小工具：一个可拖动的悬浮圆钮，点一下开始监听 `/dev/input/event17`，0.1s 内没事件就补发一次抬笔，专治安卓 15 接数位板卡出「屏幕中间多一个鼠标」的双光标问题。

## 直接装

`PenFix-v1.1.apk`（本目录下），minSdk 24 / targetSdk 33，自签名，仅侧载。

## 使用步骤

1. 安装后打开 **PenFix**。
2. ① 点「校验 su」→ 显示 `● su 可用（uid=0）`。Magisk / KernelSU 会弹授权，给永久。
3. ① 点「授予悬浮窗权限」→ 系统设置里打开。
4. ③ 填「空闲阈值」，默认 `0.1` 秒，可调：
   - 下方实时显示折算成本 —— `1/阈值` 就是每秒起多少个 `getevent` 进程
   - `0.1` → 10 次/秒；`0.05` → 20 次/秒（会标黄提醒）；`0.3` → 3 次/秒
   - 越小越跟手，越大越省电；低于 `0.05` 建议直接改用 `getevent -lt` 常驻方案
5. ② 先点「检测节点 / 读设备信息」。
   - 编号不一定是 17。如果提示不存在，用 root 跑 `getevent -pl` 看真实节点，把 `/dev/input/eventXX` 填进输入框。
   - 检测成功会打印该设备的名称、支持的事件类型（应该有 `KEY (0001): ... 0140`，即 BTN_TOOL_PEN=320）。
6. ④ 点「启动悬浮按钮」→ 屏幕出现小圆钮，可拖动。
7. 点圆钮：
   - 变黄 `…` = 正在校验 su / 节点
   - 变绿 `■` = 脚本已在跑，再点一次停止
   - 变红 `!` = su 不可用或节点不存在，1.8s 后自动回灰
8. 长按圆钮 = 关闭悬浮窗。

## 行为对应你的四条需求

| 需求 | 实现 |
|---|---|
| 第一步 悬浮窗权限 + su 校验 | `MainActivity` 走 `Settings.ACTION_MANAGE_OVERLAY_PERMISSION`；`RootShell.hasRoot()` 跑 `su -c id` 判 `uid=0` |
| 第二步 小悬浮窗含开始键、点击变状态 | `FloatingService` 前台服务 + `TYPE_APPLICATION_OVERLAY`，54dp 圆钮，四态：灰/黄/绿/红 |
| 第三步 点开始时校验 event17，存在则执行 sh | `startFix()`：`hasRoot()` → `pathExists(device)` → `exec sh` |
| 第四步 节点不存在时按钮状态变化 | `flashError()` 置红 `!` + Toast，1.8s 回灰，不启动脚本 |
| 空闲阈值可调 | 输入框写入 `KEY_TIMEOUT`，经 Intent 传给服务，再注入脚本模板的 `timeout N` |

## 脚本落地方式

脚本不是硬编码在 dex 里跑，而是运行时写到
`/data/data/com.penfix/files/penfix_idle.sh`，
再由 `su -c "chmod 700 ...; exec sh ..."` 拉起。所以：

- 想改逻辑：改 `app/src/main/java/com/penfix/ScriptRunner.java` 里的 `buildScript()`；
- 想临时手动跑：`scripts/penfix_idle.sh`，`su -c "sh scripts/penfix_idle.sh"`。

相比原脚本加了两处：

1. `trap cleanup TERM INT HUP` —— 被 kill 时补发一次抬笔，防止笔卡在按下态；
2. 停止时 `stop()` 里再补一次 `sendevent ... 1 320 0` + `0 0 0`，双重兜底。

核心轮询逻辑（`timeout 0.1 getevent -c 1` + `timeout_state` 防重复发送）完全保留。

## 编译

### Android Studio
直接 Open 本目录，AGP 8.1.4 / compileSdk 33 / JDK 17。

### 命令行（Gradle）
```bash
./gradlew assembleDebug        # 需要本地有 Android SDK
```

### 命令行（不用 Gradle，纯 build-tools）
本机验证过的链路，产物就是本目录的 APK：

```bash
BT=$ANDROID_HOME/build-tools/34.0.0
AJ=$ANDROID_HOME/platforms/android-33/android.jar

# 1) 资源
$BT/aapt2 compile --dir app/src/main/res -o build/res.zip
# 2) 链接（aapt2 要求 manifest 带 package，Gradle 工程故意不带，复制一份加上）
$BT/aapt2 link -o build/base.apk -I $AJ --manifest build/AndroidManifest.xml \
    --java build/gen --min-sdk-version 24 --target-sdk-version 33 \
    -R build/res.zip --auto-add-overlay
# 3) 编译
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $AJ -d build/classes \
    $(find app/src/main/java -name '*.java') build/gen/com/penfix/R.java
# 4) dex
$BT/d8 --min-api 24 --lib $AJ --output build/dex $(find build/classes -name '*.class')
# 5) 塞进 apk → 对齐 → 签名
#    （keystore/penfix.jks，alias penfix，口令见本地 keystore/README.txt，不入库）
```

> `app/src/main/AndroidManifest.xml` 没有 `package` 属性（AGP 8 要求用 `namespace`），手工 aapt2 需要临时补上，见上面的 build/AndroidManifest.xml。

## 一键重建（不依赖缓存）

云主机上的下载缓存（`~/sdkdl`，约 417MB）属于临时目录，不保证下次还在。所以工程里带了 `build_apk.sh`：

```bash
./build_apk.sh                      # 默认缓存 ~/sdkdl
PENFIX_SDK_CACHE=/data/sdk ./build_apk.sh
```

- 缓存还在：5 秒出包（实测）
- 缓存没了：自动拉 build-tools 34 + android-33 platform + ecj，约 127MB，两三分钟

它做的就是我手工那 8 步：aapt2 compile → aapt2 link → ecj 编译 → d8 → 塞 dex → zipalign → apksigner。

## 已知边界

- **只对 root 生效**。脚本靠 `sendevent` 写 `/dev/input/*`，没有 su 什么都做不了，App 会直接报错不启动。
- **每秒起的 `getevent` 进程数 = 1 / 阈值**，默认 0.1s 即 10 次/秒。这是原脚本的 fork 模型，能用但 CPU 有底噪；阈值调到 0.05 以下会变成 20+ 次/秒，界面上会标黄。要根治只能改常驻方案：`getevent -lt` + 读管道超时，进程数降到 1。
- 没在真机上做过运行验证。APK 已通过 `apksigner verify`（v2/v3），资源与清单用 `aapt dump badging` 核对过；实际悬浮窗行为、su 执行结果需要你装机点一遍。
- 只针对「笔抬起后系统仍以为笔在空中」这一种双光标成因。如果是 OTG 转接芯片同时上报 mouse+stylus 两个 HID 描述符，那是设备描述符层面的问题，得走 idc 配置 / 固件更新，本工具只能压住笔状态那一半。
