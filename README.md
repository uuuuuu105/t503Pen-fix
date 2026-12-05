# PenFix 模块仓库

宿主 App 通过 `index.json` 拉模块，模块是 `classes.dex + module.json` 的 jar，
用 `DexClassLoader` 加载，换版本只换 jar，不重装 App。

## 入口

```
https://github.com/uuuuuu105/t503Pen-fix/raw/modules/index.json
```

App 里「模块 → 刷新仓库」默认读这个地址；如果在设置页填了镜像前缀，会自动拼成
`<前缀>https://github.com/uuuuuu105/t503Pen-fix/raw/modules/`。

## 现有模块

| id | 名称 | 最新 | 类型 | 直接下载 |
|---|---|---|---|---|
| `music` | 音乐 | v2 | 悬浮窗（OverlayModule）+ 页内预览 | [music-2.jar](https://github.com/uuuuuu105/t503Pen-fix/raw/modules/music-2.jar) |
| `notes` | 便签 | v2 | 页面（Module） | [notes-2.jar](https://github.com/uuuuuu105/t503Pen-fix/raw/modules/notes-2.jar) |

装了 PenFix 3.14+ 之后，文件管理器里点上面任何一个 jar，选「PenFix」就能直接导入，不用先进 App。

## 协议

`index.json`：

```json
{"modules":[{"id":"music","name":"音乐","version":2,"entry":"com.penfix.modules.music.MusicModule",
             "file":"music-2.jar","size":8253,"sha256":"41cdffd7698f…"}]}
```

- `id`：`[a-z0-9_-]{1,32}`，同 id 高版本覆盖低版本
- `entry`：实现 `com.penfix.module.Module`（页内）或 `com.penfix.module.OverlayModule`（悬浮窗）的类；
  两个都实现就既能页内预览、又能挂悬浮窗
- `sha256`：下载后校验，不符直接丢弃
- 模块不打包资源，UI 全部代码创建

## 构建

主仓库里：

```bash
./build_apk.sh 3.14 42                      # 先出宿主，模块要链接宿主的 Module / OverlayModule 接口
./build_module.sh music 2 音乐 com.penfix.modules.music.MusicModule modules/music/v2/src
./build_module.sh notes 2 便签 com.penfix.modules.notes.NotesModule modules/notes/v2/src
```

产物在 `modules_dist/`，`make_index.py` 会自动生成 `index.json`。
