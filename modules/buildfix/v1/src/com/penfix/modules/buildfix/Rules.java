package com.penfix.modules.buildfix;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地规则库。原则：
 *   1. patterns 全部小写，命中任意一条即入选，命中越多分越高；
 *   2. 根因写「为什么」，步骤写「怎么改」，命令只给能直接粘的；
 *   3. 不做联网，日志不出本机。
 */
public final class Rules {

    public static final List<Rule> ALL;

    static {
        List<Rule> l = new ArrayList<Rule>();

        l.add(new Rule("sdk", "找不到 Android SDK", "高",
                new String[]{"sdk location not found", "sdk.dir", "android_sdk_root"},
                "Gradle 没找到 SDK：缺 local.properties，或 SDK 被移动，CI 里也没设 ANDROID_HOME。",
                new String[]{
                        "项目根目录建 local.properties，写 sdk.dir=SDK 绝对路径",
                        "确认该目录下同时有 platforms/ 和 build-tools/，而不是只装了 Android Studio",
                        "CI/服务器设 ANDROID_HOME 或 ANDROID_SDK_ROOT，别依赖 local.properties",
                        "改完先 ./gradlew --stop，避免守护进程读旧环境"
                },
                new String[]{
                        "echo \"sdk.dir=/home/you/Android/Sdk\" > local.properties",
                        "export ANDROID_HOME=$HOME/Android/Sdk"
                }));

        l.add(new Rule("jdk", "JDK 版本不匹配", "高",
                new String[]{"unsupported class file major version",
                        "compiled by a more recent version of the java runtime",
                        "invalid source release", "unsupportedclassversionerror"},
                "Gradle 用的 JDK 和 AGP/Kotlin 要求不一致。major 61=JDK17，55=JDK11，52=JDK8；AGP 8 要 17，AGP 7.3 要 11。",
                new String[]{
                        "看报错里的 major version，对照上面换算成 JDK 版本",
                        "Android Studio：Settings → Build Tools → Gradle → Gradle JDK 选对应版本",
                        "命令行构建前先 java -version，确认不是系统默认的旧 JDK",
                        "Kotlin 插件版本要跟 AGP 对齐，别一个 1.6 一个 2.0"
                },
                new String[]{
                        "./gradlew -version",
                        "java -version"
                }));

        l.add(new Rule("namespace", "AGP 8 要求 namespace", "高",
                new String[]{"namespace not specified",
                        "package attribute in the source androidmanifest.xml is deprecated",
                        "no namespace specified"},
                "AGP 8 起命名空间必须写在 build.gradle，不再从 manifest 的 package 属性读。",
                new String[]{
                        "app/build.gradle 的 android { } 里加 namespace 'com.xxx.app'",
                        "删掉 AndroidManifest.xml 里的 package='...' 属性",
                        "如果有 BuildConfig，加 buildFeatures { buildConfig true }",
                        "改完 Sync 一次，再清 build 目录"
                },
                new String[]{
                        "namespace 'com.example.app'",
                        "buildFeatures { buildConfig true }"
                }));

        l.add(new Rule("dupclass", "依赖冲突 / Duplicate class", "高",
                new String[]{"duplicate class", "duplicate classes", "program type already present"},
                "多个依赖带了同名类，常见于不同版本的 androidx、kotlin-stdlib，或两个网络/JSON 库。",
                new String[]{
                        "先跑 dependencies 找到是哪个依赖带进来的",
                        "在引入处 exclude group/module，或统一到同一版本",
                        "版本打不齐就用 resolutionStrategy.force（或 constraints）锁版本",
                        "改完 ./gradlew clean 再构建，避免增量缓存误导"
                },
                new String[]{
                        "./gradlew :app:dependencies --configuration debugRuntimeClasspath",
                        "implementation('com.xxx:yyy:1.0') { exclude group: 'com.google.code.gson' }"
                }));

        l.add(new Rule("minsdk", "minSdk 低于依赖要求", "高",
                new String[]{"uses-sdk:minsdkversion", "cannot be smaller than version",
                        "minSdkVersion", "manifest merger failed with multiple errors"},
                "某个库要求更高的 minSdk，app 声明的版本不够。",
                new String[]{
                        "把 app 的 minSdkVersion 提到库要求的版本（优先）",
                        "或把该依赖降到支持当前 minSdk 的版本",
                        "tools:overrideLibrary 只能临时绕过，运行到该库仍可能崩",
                        "改完检查所有 flavor 的 minSdk 是否一致"
                },
                new String[]{
                        "minSdk 24",
                        "tools:overrideLibrary=\"com.xxx.library\""
                }));

        l.add(new Rule("manifest", "Manifest 合并失败", "高",
                new String[]{"manifest merger failed", "is also present at",
                        "attribute application@", "tools:replace"},
                "两个模块/manifest 声明了同一个属性或组件，合并器不知道该信谁。",
                new String[]{
                        "看报错里的 Suggestion，它通常直接给了 tools:replace 写法",
                        "在 application 标签加 xmlns:tools，再按提示 replace",
                        "组件重复用 tools:node='remove' 去掉其中一份",
                        "别用 tools:node='replace' 硬压整个 application"
                },
                new String[]{
                        "xmlns:tools=\"http://schemas.android.com/tools\"",
                        "tools:replace=\"android:theme,android:label\""
                }));

        l.add(new Rule("aapt", "资源链接失败（AAPT2）", "高",
                new String[]{"aapt2", "resource linking failed", "error: attribute",
                        "error: resource", "android:attr/"},
                "XML 里用了当前 compileSdk 或依赖里不存在的属性/资源；也可能是主题父样式没引入。",
                new String[]{
                        "只看第一条 error:，后面多半是它的连锁反应",
                        "确认 compileSdk 够新（AndroidX 新版本要 33/34）",
                        "主题用了 Material3 就必须加 material 依赖，且父样式名正确",
                        "清理 build/intermediates 后重试，排除旧资源缓存"
                },
                new String[]{
                        "compileSdk 33",
                        "./gradlew clean :app:processDebugResources"
                }));

        l.add(new Rule("lstar", "android:attr/lStar 找不到", "高",
                new String[]{"lstar not found", "attr/lstar"},
                "compileSdk 低于 AndroidX 要求（这个属性 API 31 才有）。",
                new String[]{
                        "compileSdk 提到 31 以上；新版 AndroidX 建议 34",
                        "targetSdk 同步调整，别只改一半",
                        "改完 Sync + clean"
                },
                new String[]{
                        "compileSdk 34",
                        "targetSdk 34"
                }));

        l.add(new Rule("sig", "签名不一致装不上", "高",
                new String[]{"install_failed_update_incompatible", "signatures do not match",
                        "install_failed_invalid_apk"},
                "手机上已有同包名应用，但签名不同；Android 不允许覆盖。",
                new String[]{
                        "用同一份 keystore 签名（先 apksigner verify --print-certs 比对）",
                        "换签名前必须先卸载旧应用，会丢数据，自己权衡",
                        "检查是不是装了不同渠道/改过包名的版本",
                        "debug 与 release 签名不同时，别互相覆盖安装"
                },
                new String[]{
                        "adb uninstall com.example.app",
                        "apksigner verify --print-certs app.apk"
                }));

        l.add(new Rule("downgrade", "版本降级装不上", "高",
                new String[]{"install_failed_version_downgrade", "version code"},
                "新 APK 的 versionCode 小于手机上已装的版本。",
                new String[]{
                        "把 versionCode 加一（每次发版必须递增）",
                        "调试阶段可 adb install -r -d 临时允许降级",
                        "别用卸载解决线上覆盖，用户数据会没"
                },
                new String[]{
                        "adb install -r -d app.apk",
                        "versionCode 106"
                }));

        l.add(new Rule("abi", "ABI 不匹配", "高",
                new String[]{"no_matching_abis", "no matching abis", "install_failed_no_matching_abis"},
                "APK 里只有设备不支持的 ABI，比如只打了 x86 却装到 arm 手机。",
                new String[]{
                        "ndk { abiFilters 'arm64-v8a', 'armeabi-v7a' }",
                        "或打 universal APK 兜底",
                        "检查 so 是否齐全：unzip -l 看 lib/ 下每个 ABI"
                },
                new String[]{
                        "abiFilters 'arm64-v8a', 'armeabi-v7a'",
                        "unzip -l app.apk | grep lib/"
                }));

        l.add(new Rule("so", "so 加载失败 / 32 位 64 位不匹配", "高",
                new String[]{"unsatisfiedlinkerror", "is 32-bit instead of 64-bit",
                        "dlopen failed", "couldn't find \"lib"},
                "so 与设备 ABI 不符，或系统版本要求 64 位；Android 15 还要求 16KB page 对齐。",
                new String[]{
                        "解包看 lib/ 下有没有对应 ABI 的 so",
                        "补齐 arm64-v8a，别只放 armeabi-v7a",
                        "16KB page 设备要用新版 NDK 重新链接（-Wl,-z,max-page-size=16384）",
                        "确认 System.loadLibrary 的名字和 so 文件名一致"
                },
                new String[]{
                        "unzip -l app.apk | grep lib/",
                        "ndk { abiFilters 'arm64-v8a' }"
                }));

        l.add(new Rule("ndk", "NDK 缺失 / 版本不对", "高",
                new String[]{"no toolchains found", "ndk did not have a source.properties",
                        "ndk was not found", "ndkversion", "no version of ndk matched"},
                "没装 NDK，或 build.gradle 指定的 ndkVersion 本机没有。",
                new String[]{
                        "sdkmanager 安装对应版本 NDK",
                        "android { ndkVersion '26.1.10909125' } 明确版本，别依赖默认",
                        "一般不要在 local.properties 写 ndk.dir（已废弃）",
                        "多模块工程确保只有一处指定 ndkVersion"
                },
                new String[]{
                        "sdkmanager \"ndk;26.1.10909125\"",
                        "ndkVersion '26.1.10909125'"
                }));

        l.add(new Rule("cmake", "CMake 缺失 / 版本不对", "中",
                new String[]{"cmake error", "cmake was not found", "no cmake",
                        "cmake version"},
                "没装 CMake，或 externalNativeBuild 指定的版本本机不存在。",
                new String[]{
                        "SDK Manager 装 CMake",
                        "externalNativeBuild { cmake { version '3.22.1' } } 与本地一致",
                        "检查 CMakeLists.txt 的 path 是否写错",
                        "路径有中文/空格时换英文目录再试"
                },
                new String[]{
                        "sdkmanager \"cmake;3.22.1\"",
                        "version '3.22.1'"
                }));

        l.add(new Rule("oom", "Gradle 内存不足", "高",
                new String[]{"java heap space", "gc overhead limit exceeded",
                        "outofmemoryerror", "metaspace"},
                "Gradle 守护进程堆太小，大工程/多模块时容易炸。",
                new String[]{
                        "gradle.properties 提高 Xmx 和 Metaspace",
                        "CI 内存小就降 org.gradle.workers.max",
                        "关掉暂时不用的并行/缓存排查是不是它们放大的",
                        "改完 ./gradlew --stop 让新参数生效"
                },
                new String[]{
                        "org.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8",
                        "org.gradle.workers.max=2"
                }));

        l.add(new Rule("daemon", "Gradle 守护进程消失 / 锁超时", "中",
                new String[]{"gradle daemon disappeared", "daemon disappeared unexpectedly",
                        "timeout waiting to lock", "could not acquire lock"},
                "守护进程被系统杀掉（内存不足/杀后台），或上次构建留下锁文件。",
                new String[]{
                        "./gradlew --stop 停掉所有守护进程",
                        "删掉 ~/.gradle/daemon 下对应版本的日志排查看是不是 OOM",
                        "内存不够就降 Xmx 或减少并行任务",
                        "锁文件残留可删 ~/.gradle/caches/*/*.lock（谨慎）"
                },
                new String[]{
                        "./gradlew --stop",
                        "rm -rf ~/.gradle/daemon"
                }));

        l.add(new Rule("resolve", "依赖拉不下来", "高",
                new String[]{"could not resolve", "could not get", "connection timed out",
                        "sslpeerunverifiedexception", "unknownhostexception",
                        "could not find method"},
                "网络/仓库地址问题，或依赖坐标版本根本不存在。",
                new String[]{
                        "先确认坐标和版本号拼写，去 maven central 搜一下有没有",
                        "国内网络换阿里云镜像仓库",
                        "公司网络要配代理，Gradle 的 proxy 在 gradle.properties",
                        "必要时 ./gradlew --refresh-dependencies 强制重拉"
                },
                new String[]{
                        "maven { url 'https://maven.aliyun.com/repository/public' }",
                        "./gradlew --refresh-dependencies"
                }));

        l.add(new Rule("multidex", "方法数超过 65536", "中",
                new String[]{"cannot fit requested classes in a single dex",
                        "method count", "65536", "multidex"},
                "单个 dex 的方法引用超过 65536，且没开 multidex。",
                new String[]{
                        "minSdk >= 21 时默认支持 multidex，先确认没被关掉",
                        "老项目加 multidex 依赖并 MultiDex.install(this)",
                        "开 R8/minify 能显著减少方法数",
                        "别把整个 support 库和 androidx 混用"
                },
                new String[]{
                        "multiDexEnabled true",
                        "implementation 'androidx.multidex:multidex:2.0.1'"
                }));

        l.add(new Rule("fileprovider", "FileProvider 配置错误", "中",
                new String[]{"failed to find configured root", "provider not found",
                        "fileprovider", "illegalargumentexception: failed to find"},
                "authority 不匹配，或 file_paths.xml 没覆盖要分享的目录。",
                new String[]{
                        "manifest 里 authorities 用 ${applicationId}.fileprovider",
                        "res/xml/file_paths.xml 增加对应目录节点（files-path/cache-path/external-path）",
                        "用 FileProvider.getUriForFile 生成 uri，别拼 file://",
                        "分享时加 FLAG_GRANT_READ_URI_PERMISSION"
                },
                new String[]{
                        "android:authorities=\"${applicationId}.fileprovider\"",
                        "FileProvider.getUriForFile(ctx, ctx.getPackageName() + \".fileprovider\", file)"
                }));

        l.add(new Rule("webview", "WebView 文件选择没反应", "中",
                new String[]{"onshowfilechooser", "file chooser", "webchromeclient",
                        "input type=file", "openfiledialog"},
                "WebView 没设 WebChromeClient.onShowFileChooser，或没把 activity 结果回传。",
                new String[]{
                        "setWebChromeClient 并实现 onShowFileChooser",
                        "用 startActivityForResult 打开选择器",
                        "onActivityResult 里把 Uri 回填给 ValueCallback",
                        "Android 11+ 注意 READ_EXTERNAL_STORAGE / 照片选择器权限"
                },
                new String[]{
                        "webView.setWebChromeClient(new WebChromeClient() { ... })",
                        "mFilePathCallback.onReceiveValue(new Uri[]{ uri })"
                }));

        l.add(new Rule("cleartext", "明文 HTTP 被拦截", "中",
                new String[]{"cleartext http traffic", "not permitted by network security policy",
                        "cleartexttrafficpermitted"},
                "Android 9+ 默认禁止明文 HTTP。",
                new String[]{
                        "优先把接口改成 HTTPS",
                        "必须用 HTTP 就在 network_security_config 里按域名放行",
                        "android:usesCleartextTraffic='true' 只能临时调试，别上线",
                        "WebView 里加载 http 也要走同一份配置"
                },
                new String[]{
                        "<domain-config cleartextTrafficPermitted=\"true\"><domain includeSubdomains=\"true\">10.0.0.2</domain></domain-config>",
                        "android:networkSecurityConfig=\"@xml/network_security_config\""
                }));

        l.add(new Rule("permission", "权限被拒 / SecurityException", "中",
                new String[]{"permission denial", "securityexception", "requires android.permission",
                        "java.lang.securityexception"},
                "manifest 没声明，或危险权限没在运行时申请；root 操作则是 su 没授权。",
                new String[]{
                        "manifest 加 uses-permission",
                        "危险权限运行时 requestPermissions，并处理拒绝",
                        "Android 11+ 存储改用 MediaStore/SAF，别硬读路径",
                        "root 命令先检查 su 是否返回 0"
                },
                new String[]{
                        "adb shell pm grant com.example.app android.permission.CAMERA",
                        "<uses-permission android:name=\"android.permission.CAMERA\"/>"
                }));

        l.add(new Rule("dexmodule", "模块加载失败（PenFix 模块）", "中",
                new String[]{"classnotfoundexception", "dexclassloader", "module.json",
                        "找不到模块入口", "bad dex"},
                "模块 jar 结构不对：缺 classes.dex、entry 类名写错，或 d8 的 min-api 太低。",
                new String[]{
                        "解压 jar 确认根目录有 classes.dex 和 module.json",
                        "module.json 的 entry 必须是全限定类名",
                        "d8 用 --min-api 24，和宿主一致",
                        "编模块前先跑一次宿主构建，build/classes 不存在会链接失败"
                },
                new String[]{
                        "unzip -l appgen-1.jar",
                        "cat module.json"
                }));

        l.add(new Rule("anr", "ANR / 应用无响应", "中",
                new String[]{"anr in", "input dispatching timed out",
                        "application not responding", "blocked in"},
                "主线程做了网络、文件 IO 或等锁。",
                new String[]{
                        "抓 traces.txt 看主线程栈卡在哪",
                        "网络/文件/数据库全部挪到子线程",
                        "别在主线程 join、sleep、等回调",
                        "用 StrictMode 在 debug 包里提前暴露"
                },
                new String[]{
                        "adb shell dumpsys activity anr",
                        "adb shell cat /data/anr/traces.txt"
                }));

        l.add(new Rule("kotlin", "Kotlin 版本不兼容", "中",
                new String[]{"module was compiled with an incompatible version of kotlin",
                        "kotlin metadata", "kotlin_version"},
                "依赖是用更高版本 Kotlin 编的，当前编译器读不懂它的 metadata。",
                new String[]{
                        "统一 kotlin_version / Kotlin 插件版本",
                        "Compose compiler 版本必须和 Kotlin 对上",
                        "第三方库锁到与项目 Kotlin 兼容的版本"
                },
                new String[]{
                        "ext.kotlin_version = '1.9.24'",
                        "classpath \"org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlin_version\""
                }));

        ALL = java.util.Collections.unmodifiableList(l);
    }

    private Rules() {
    }
}
