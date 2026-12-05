# PenFix 模块仓库

宿主 App 通过 `index.json` 拉模块，模块是 `classes.dex + module.json` 的 jar，
用 `DexClassLoader` 加载，换版本只换 jar，不重装 App。

## 入口

```
https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/index.json
```

3.16 起宿主默认直接读这个地址（仓库框留空即可）；旧版的 `github.com/.../raw/` 会自动
迁移成上面的地址。拉不动时可以直接下载 jar，用 PenFix 打开导入。

## 现有模块

| id | 名称 | 最新 | 类型 | 直接下载 |
|---|---|---|---|---|
| `music` | 音乐 | **v13** | 悬浮窗（OverlayModule）+ 歌单页 + 三种样式过渡 | [music-13.jar](https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/music-13.jar) · 18280 B · `6ad87f8f…` |
| `netlogin` | 网易云登录 | **v1** | 页面（Module）：扫码 / 手机号 / 短信登录，Cookie 校验与导出，取流和歌词预览 | [netlogin-1.jar](https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/netlogin-1.jar) · 30094 B · `b7b40e09…` |
| `quick` | 快捷悬浮窗 | **v1** | 独立悬浮窗（WindowModule）+ 抬笔/映射开关 | [quick-1.jar](https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/quick-1.jar) · 4683 B · `a4e99022…` |
| `notes` | 便签 | v2 | 页面（Module） | [notes-2.jar](https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/notes-2.jar) · 3661 B · `0625afc0…` |

历史版本都在本分支根目录：`music-1.jar` … `music-13.jar`。版本要求：

| 模块 | 最低宿主 |
|---|---|
| netlogin v1 | 3.16.10（`NetEase` 加密存储） |
| quick v1 | 3.16.9（`WindowModule`） |
| music v13 | 3.16.8（封面补拉 + 圆钮样式） |
| music v9–v11 | 3.16.0 |
| music v6–v8 | 3.15.2 |

装了 PenFix 3.14+ 之后，文件管理器里点上面任何一个 jar，选「PenFix」就能直接导入，不用先进 App。

## 协议

`index.json`：

```json
{"modules":[{"id":"music","name":"音乐","version":13,"entry":"com.penfix.modules.music.MusicModule",
             "file":"music-13.jar","size":18280,"sha256":"6ad87f8f…"}]}
```

- `id`：`[a-z0-9_-]{1,32}`，同 id 高版本覆盖低版本
- `entry`：实现 `com.penfix.module.Module`（页内）或 `com.penfix.module.OverlayModule`（悬浮窗）的类；
  两个都实现就既能页内预览、又能挂悬浮窗
- `sha256`：下载后校验，不符直接丢弃
- 模块不打包资源，UI 全部代码创建

## 构建

主仓库里：

```bash
./build_apk.sh 3.16.6 58                    # 先出宿主，模块要链接宿主的 Module / OverlayModule 接口
./build_module.sh music 13 音乐 com.penfix.modules.music.MusicModule modules/music/v13/src
./build_module.sh notes 2 便签 com.penfix.modules.notes.NotesModule modules/notes/v2/src
```

产物在 `modules_dist/`，`make_index.py` 会自动生成 `index.json`。

## 加密包（3.16.10+）

每个模块同时生成 `<id>-<ver>.pmod`：`PENFIXM1` + 12B IV + AES-GCM 密文，密钥绑定本机 secret 与 APK 签名证书。`index.json` 的 `enc` 字段给新宿主优先下载；`file` 仍是明文 jar，只用于 ≤3.16.9 兼容。
