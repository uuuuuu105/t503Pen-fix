package com.penfix;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 每个版本一句话。设置页的「关于」和更新后首次启动的弹窗都读这里，
 * 别再让改了什么只留在 commit 里。
 */
public final class Changelog {

    public static final String GITHUB = "https://github.com/uuuuuu105/t503Pen-fix";

    private static final Map<String, String> NOTES = new LinkedHashMap<String, String>();

    static {
        NOTES.put("3.16.48", "灵动岛视觉修补：岛底板进入岛态时去掉 FrostedGlass 发丝线，RGB 灯带在岛态关闭向内辉光，避免灯带与底色之间出现浅色缝；普通悬浮窗仍保留描边与辉光");
        NOTES.put("3.16.47", "悬浮窗参数改为滑块，圆角上限提到 150dp；新增测试开关「浮岛分离」：开启后收起/展开/灵动岛分别保存宽度、圆角、不透明度，关闭时展开与灵动岛跟随悬浮窗；window 增加圆角轮廓裁剪，修复大圆角时通知气泡跑出卡片");
        NOTES.put("3.16.46", "修复音乐模块图标错乱：新增的灵动岛圆点 drawable 排在 ic_* 前面，把 music-13.jar 编译时绑定的 ic_next/ic_play/ic_prev 资源 ID 整体挤后一位，播放键变成模块网格图标；现重排资源并固定 4 个模块图标 ID");
        NOTES.put("3.16.45", "灵动岛修正：触发区从整条顶边缩到屏幕顶部中间 32% 区域；进/出岛改为 240ms 单段 morph，body 不再在缩宽时被硬裁；岛拥有独立底板，直接继承悬浮窗的圆角半径与背景材质");
        NOTES.put("3.16.44", "悬浮窗拖到屏幕上沿后吸附为居中的灵动岛：岛为 168×40dp 小胶囊，显示 PenFix 圆点和时间；普通态仍是悬浮窗收起，点一下岛回到悬浮窗收起态，再点 header/圆钮才展开事件区；切换用 220ms 缓动");
        NOTES.put("3.16.43", "悬浮窗圆角默认 120dp（设置页上限同步到 120dp）；悬浮窗圆钮改为透明底、保留描边，只留箭头图标；旧安装首次启动自动迁移到 120dp，之后可手动改");
        NOTES.put("3.16.42", "回退到 3.16.33 的界面与悬浮窗基线，撤掉 3.16.34–3.16.41 的吸顶胶囊/模拟运行改动；编辑器圆角上限从 60dp 提到 120dp");
        NOTES.put("3.16.33", "全局 UI 胶囊/半圆端改为超椭圆轮廓：状态胶囊、分段控件、卡片与编辑器圆角统一为连续曲率；正圆控件保持不变");
        NOTES.put("3.16.32", "内部改进与稳定性修复");
        NOTES.put("3.16.31", "内部改进与稳定性修复");
        NOTES.put("3.16.30", "内部改进与稳定性修复");
        NOTES.put("3.16.29", "内部改进与稳定性修复");
        NOTES.put("3.16.28", "内部改进与稳定性修复");
        NOTES.put("3.16.27", "内部改进与稳定性修复");
        NOTES.put("3.16.26", "编辑器：取消画布平移边界，放大后可向任意方向拖动；内部改进与稳定性修复");
        NOTES.put("3.16.25", "编辑器：放大后单指拖空白可平移画布，双指/多指同时支持缩放与移动；圆角改为 iOS 风格连续超椭圆");
        NOTES.put("3.16.24", "编辑器手势边界修复：单指拖动中落下第二根手指时先提交位移，再进入缩放，避免抬起一指后跳位或丢保存");
        NOTES.put("3.16.23", "编辑器画布支持双指缩放/平移与复位；部件支持 0–360° 角度旋转，旋转后的选中、拖动、缩放按旋转坐标计算");
        NOTES.put("3.16.22", "内部改进：修复属性条显示时画布与控件跳位、点击偏移的问题");
        NOTES.put("3.16.21", "补全 3.16.13–3.16.20 的更新说明；构建时检查 Changelog 是否缺当前版本");
        NOTES.put("3.16.20", "修三星 DeX 桌面模式下悬浮窗只能在上左区拖动：坐标边界改用整屏/桌面屏尺寸，不再用 Service 的应用窗口尺寸");
        NOTES.put("3.16.19", "修键映射「扫描设备」为空：增加 getevent -pl 与 /sys/class/input 兜底，失败时日志打印每条命令的返回码和输出");
        NOTES.put("3.16.18", "键映射新增内置键码对照表：117 条 Linux input 键值，可按名称/常量/十进制/十六进制搜索，点条目填入源或目标槽位");
        NOTES.put("3.16.17", "内部改进：若干稳定性修复");
        NOTES.put("3.16.16", "内部改进：若干稳定性修复");
        NOTES.put("3.16.15", "内部改进：若干稳定性修复");
        NOTES.put("3.16.14", "内部改进：若干稳定性修复");
        NOTES.put("3.16.13", "内部改进：若干稳定性修复");
        NOTES.put("3.16.12", "内部改进：若干稳定性修复");
        NOTES.put("3.16.11", "内部改进：若干稳定性修复");
        NOTES.put("3.16.10", "模块包加密：AES-GCM + 签名绑定，仓库同时给明文/加密两份，老宿主不受影响；修 GitHub owner 拼写（4u→6u），索引 API 与更新检查恢复");
        NOTES.put("3.16.9", "模块能力：新增 WindowModule，模块可开自己的独立悬浮窗（宿主负责加窗/拖动/记住位置）；首个示例模块「快捷悬浮窗」带抬笔、映射开关");
        NOTES.put("3.16.8", "模块导航纳入主题配色（之前漏了 btn_nav_module）；封面从曲库 id 补拉；圆钮描边加深、中心混强调色；播放器换样式/折叠淡入+高度过渡");
        NOTES.put("3.16.7", "仓库索引改走 GitHub contents API（绕过 raw 的 5 分钟缓存），失败回落 raw + no-cache");
        NOTES.put("3.16.6", "模块页动态卡片/按钮跟随主题（不再白字深卡）；字号 13sp medium 对齐其它页；SeekBar 跟强调色");
        NOTES.put("3.16.5", "底部导航图标/指示条跟随主题强调色（不再固定薄荷绿）");
        NOTES.put("3.16.4", "按钮/开关/滑杆/选色环全部跟主题强调色；模块输入框日间字色");
        NOTES.put("3.16.3", "Player 独立音量（模块滑杆，不动系统媒体音量）");
        NOTES.put("3.16.2", "修外部导入：打开方式补 zip/octet-stream、支持 ClipData/分享进来的 jar；回到前台自动刷新模块列表");
        NOTES.put("3.16.1", "歌单列表改 ListView（不再只露 8 行）；song/detail 改 50 个一批并失败重拆；模块页仓库地址与歌单链接边输边存");
        NOTES.put("3.16", "悬浮窗收起时音乐条折成 26dp 细条（封面+曲名+播放），展开还原完整样式");
        NOTES.put("3.15.3", "模块下载破缓存；音乐模块升 v5（带宿主版本闸门）");
        NOTES.put("3.15.2", "歌单按 trackIds 补全（detail 只给前 10 首）；封面进播放器；悬浮窗按钮/封面跟随内置播放");
        NOTES.put("3.15.1", "气泡条改成高度释放/回收动画，状态更新时先收再放，不再硬切文字");
        NOTES.put("3.15", "网易云歌单：模块页贴链接载入、cookie 加密保存、点歌由 PenFix 自己播（PlayerService）");
        NOTES.put("3.14.1", "音乐界面默认不显示，装了并启用音乐模块才出现在悬浮窗；模块页可单独开关悬浮窗展示");
        NOTES.put("3.14", "注册 .jar 打开方式：文件管理器点模块 jar 选 PenFix 直接导入；模块仓库文档补 music");
        NOTES.put("3.13.2", "悬浮窗模块在模块页显示「挂到悬浮窗」；音乐模块 v2 支持页内预览");
        NOTES.put("3.13.1", "修卸载模块后远端卡片仍显示已安装、装不回去；装/卸后悬浮窗自动重挂模块");
        NOTES.put("3.13", "音乐 UI 拆成 OverlayModule（悬浮窗槽位）：三样式可切，来源单选（自动/QQ/酷狗/Spotify/网易）；未装模块用内置行");
        NOTES.put("3.12", "悬浮窗新增音乐行：圆形封面自转 + 上一首/暂停/下一首；封面需通知使用权，媒体键不需要");
        NOTES.put("3.11.5", "灯带改 24 段等亮度彩虹，去掉游动的亮斑；开抖动消马赫带，辉光收敛");
        NOTES.put("3.11.4", "灯带改角度累加：改速度不再跳变、不再在 6 秒边界复位，动画持续循环");
        NOTES.put("3.11.3", "灯带改成内环填充（外圈减内圈），不再靠裁剪，四边与圆角完整");
        NOTES.put("3.11.2", "灯带改成贴边画：描边中心线压在外沿，外侧半圈裁掉，不再露出底板");
        NOTES.put("3.11.1", "修 RGB 灯带比悬浮窗大一圈：灯带不再参与根容器测量");
        NOTES.put("3.11", "模块页加 RGB 灯带：悬浮窗四周彩虹描边，粗细/速度可调");
        NOTES.put("3.10", "模块页上线：本地安装/卸载/打开，仓库热更新（独立 dex，换 jar 不重装）");
        NOTES.put("3.9.3", "检查更新破缓存（每次带时间戳），「已是最新」同时显示远端版本");
        NOTES.put("3.9.2", "修 3.9 误报签名不一致：取证书改用 SIGNING_CERTIFICATES + META-INF 兜底，并开 v1 签名");
        NOTES.put("3.9.1", "更新器支持自定义更新源前缀（镜像），填了就不碰 api.github.com");
        NOTES.put("3.9", "设置页加检查更新：GitHub 读最新 Release，验签后 root 静默安装、非 root 走系统安装器");
        NOTES.put("3.8", "导航新增第五个「模块」空槽位，其余逻辑未动");
        NOTES.put("3.7.5", "悬浮窗预设换成可分辨的四色、背景图压暗层封顶 67%、状态色十六进制不再多一位");
        NOTES.put("3.7.4", "设置页输入区重排（不再挤压）、修配色预设 alpha=0 导致色块全透明、EditText 日间字色补漏");
        NOTES.put("3.7.3", "修日间动态控件未着色（槽位/启动按钮）、悬浮窗预设换成可分辨的四色并支持自定义底板色");
        NOTES.put("3.7.2", "修日间大面积黑按钮（ripple 子层没染色）、底板不透明度默认降为 55%、日夜分段改胶囊圆角、导航第四项文案");
        NOTES.put("3.7.1", "修日夜切换后夜间残留白面板（共享 ConstantState 被改）、日夜按钮配色");
        NOTES.put("3.7", "悬浮窗启动改点按按钮；修背景图导入不生效；8 套主题 × 日间/夜间");
        NOTES.put("3.6", "设置页（配色/背景图/参数）、顶部滚动消息、展开回收改为高度内卷、圆钮不再被裁");
        NOTES.put("3.5", "悬浮窗按手绘重做：三行胶囊 + 圆钮 + 事件区");
        NOTES.put("3.4", "悬浮窗事件驱动刷新、键映射巡检自适应、通知静音，降低常驻功耗");
        NOTES.put("3.3", "插设备不再抢前台；修键映射自重启与抓不到键值");
        NOTES.put("3.2", "砍掉系统模糊改自绘毛玻璃，全局扁平化");
        NOTES.put("3.1", "修平板 UI 启动闪退（缺 btn_ball_icon 导致 NPE）");
        NOTES.put("3.0", "悬浮窗改长条胶囊，点按向下展开，关掉屏幕自适应");
        NOTES.put("2.8", "液态玻璃材质与物理边界说明");
        NOTES.put("2.7", "无障碍与对比度返工：触控目标 48dp、对比度、嵌套卡片");
        NOTES.put("2.6", "底栏三 Tab + 卡片化首版");
        NOTES.put("2.5", "悬浮窗绝对坐标模型与展开动画");
        NOTES.put("2.4", "键映射常驻服务、USB 静默下发、开机恢复");
        NOTES.put("2.3", "逆向厂商协议，实现感应区/投射下发");
        NOTES.put("2.2", "USB 插拔联动");
        NOTES.put("2.1", "多目标映射与多设备");
        NOTES.put("2.0", "双模块化：penfix + keyboardfix");
        NOTES.put("1.1", "首个可用版本：抬笔修补");
    }

    public static String forVersion(String v) {
        String s = NOTES.get(v);
        if (s == null) return "本次更新没有登记说明。";
        // 更新公告里不出现开发者模式/开发者模块相关消息；需要细节时看 commit。
        return devMessage(s) ? "内部改进与稳定性修复。" : s;
    }

    public static String all() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : NOTES.entrySet()) {
            if (devMessage(e.getValue())) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append("v").append(e.getKey()).append("  ").append(e.getValue());
        }
        return sb.toString();
    }

    private static boolean devMessage(String s) {
        return s != null && (s.contains("开发者模式") || s.contains("开发者模块")
                || s.contains("DEV MODE") || s.contains("dev mode"));
    }
}
