# PenFix 模块仓库

宿主 App 通过 `index.json` 拉模块，模块是 `classes.dex + module.json` 的 jar，
用 `DexClassLoader` 加载，换版本只换 jar，不重装 App。

## 入口

```
https://github.com/uuuuuu105/t503Pen-fix/raw/modules/index.json
```

App 里「模块 → 刷新仓库」默认读这个地址；如果在设置页填了镜像前缀，会自动拼成
`<前缀>https://github.com/uuuuuu105/t503Pen-fix/raw/modules/`。

## 协议

`index.json`：

```json
{"modules":[{"id":"notes","name":"便签","version":2,"entry":"com.penfix.modules.notes.NotesModule",
             "file":"notes-2.jar","size":3661,"sha256":"0625af…"}]}
```

- `id`：`[a-z0-9_-]{1,32}`，同 id 高版本覆盖低版本
- `entry`：实现 `com.penfix.module.Module` 的类
- `sha256`：下载后校验，不符直接丢弃
- 模块不打包资源，UI 全部代码创建

## 构建

主仓库里：

```bash
./build_apk.sh 3.10 31                      # 先出宿主，模块要链接宿主的 Module 接口
./build_module.sh notes 1 便签 com.penfix.modules.notes.NotesModule modules/notes/v1/src
./build_module.sh notes 2 便签 com.penfix.modules.notes.NotesModule modules/notes/v2/src
```

产物在 `modules_dist/`，`make_index.py` 会自动生成 `index.json`。
