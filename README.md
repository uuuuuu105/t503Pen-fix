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
| `music` | 音乐 | **v12** | 悬浮窗（OverlayModule）+ 歌单页 | [music-12.jar](https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/music-12.jar) · 18096 B · `6ea71f83…` |
| `notes` | 便签 | v2 | 页面（Module） | [notes-2.jar](https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/notes-2.jar) · 3661 B · `0625afc0…` |

历史版本都在本分支根目录：`music-1.jar` … `music-12.jar`。版本要求：

| 模块 | 最低宿主 |
|---|---|
| music v12 | 3.16.3（`Player.setVolume`） |
| music v9–v11 | 3.16.0 |
| music v6–v8 | 3.15.2 |

装了 PenFix 3.14+ 之后，文件管理器里点上面任何一个 jar，选「PenFix」就能直接导入，不用先进 App。

## 协议

`index.json`：

```json
{"modules":[{"id":"music","name":"音乐","version":12,"entry":"com.penfix.modules.music.MusicModule",
             "file":"music-12.jar","size":18096,"sha256":"6ea71f83…"}]}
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
./build_module.sh music 12 音乐 com.penfix.modules.music.MusicModule modules/music/v12/src
./build_module.sh notes 2 便签 com.penfix.modules.notes.NotesModule modules/notes/v2/src
```

产物在 `modules_dist/`，`make_index.py` 会自动生成 `index.json`。
