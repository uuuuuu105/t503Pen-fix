# Release 校验

以 `v3.16` 为例：

```bash
# 1. 版本与包名
aapt2 dump badging PenFix-v3.16.apk | head -1
# package: name='com.penfix' versionCode='48' versionName='3.16'

# 2. 签名（应始终是同一张证书，保证能覆盖安装）
apksigner verify --print-certs PenFix-v3.16.apk | grep SHA-256
# 3c73507b9ed0b325b4b4668c871cae91fb12a1fda8857abba83c6cc4715e4366

# 3. 和 Release 资产比对
sha256sum PenFix-v3.16.apk
# 与 GitHub API 的 releases/tags/v3.16 里 assets[].digest 一致

# 4. 模块索引与 jar
curl -s https://raw.githubusercontent.com/uuuuuu105/t503Pen-fix/modules/index.json
sha256sum music-6.jar
# 应等于 index.json 中 music 的 sha256 与 size
```

注意：`raw.githubusercontent.com` 对同名文件有缓存，手工核对 jar 时加 `?t=$(date +%s)`；宿主从 3.15.3 起下载模块也自带 `?t=`。
