package com.penfix;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;

/**
 * 把 sh 脚本写进应用私有目录，用 su 拉起一个常驻进程；
 * 停止时先 pkill 再补发一次抬笔，双重兜底。
 */
public final class ScriptRunner {

    public static final String SCRIPT_NAME = "penfix_idle.sh";

    public interface LogListener {
        void onLine(String line);
    }

    private Process process;
    private File scriptFile;
    private String device = "/dev/input/event17";
    private volatile boolean running = false;

    /** 跨进程内所有模块可读的抬笔运行态（脚本进程是同一个 App 进程起的）。 */
    public static volatile boolean RUNNING = false;

    public boolean isRunning() {
        return running;
    }

    public static File scriptPath(Context ctx) {
        return new File(ctx.getFilesDir(), SCRIPT_NAME);
    }

    /** 默认空闲阈值（秒） */
    public static final String DEFAULT_TIMEOUT = "0.1";

    public static String buildScript(String device) {
        return buildScript(device, DEFAULT_TIMEOUT);
    }

    /**
     * 生成脚本正文：TARGET_DEVICE 与空闲阈值均可注入。
     *
     * @param timeoutSec 形如 "0.1"、"0.05"、"0.3"，必须是纯数字串（不含单位）
     */
    public static String buildScript(String device, String timeoutSec) {
        String t = (timeoutSec == null || timeoutSec.length() == 0) ? DEFAULT_TIMEOUT : timeoutSec;
        return "#!/system/bin/sh\n"
                + "\n"
                + "# 目标设备节点（由 PenFix 注入）\n"
                + "TARGET_DEVICE=\"" + device + "\"\n"
                + "\n"
                + "# 检查 root 权限\n"
                + "if [ \"$(id -u)\" != \"0\" ]; then\n"
                + "    echo \"错误：需要 root 权限来向输入设备发送事件。\"\n"
                + "    exit 1\n"
                + "fi\n"
                + "\n"
                + "# 检查设备是否存在\n"
                + "if [ ! -e \"$TARGET_DEVICE\" ]; then\n"
                + "    echo \"错误：设备 $TARGET_DEVICE 不存在！\"\n"
                + "    exit 1\n"
                + "fi\n"
                + "\n"
                + "echo \"开始监听 $TARGET_DEVICE ...\"\n"
                + "echo \"" + t + "s 内无事件将自动发送 BTN_TOOL_PEN 0，退出即复位。\"\n"
                + "\n"
                + "# 退出时补发一次抬笔，防止残留按下状态\n"
                + "cleanup() {\n"
                + "    sendevent \"$TARGET_DEVICE\" 1 320 0\n"
                + "    sendevent \"$TARGET_DEVICE\" 0 0 0\n"
                + "    echo \"已停止，笔状态已复位。\"\n"
                + "    exit 0\n"
                + "}\n"
                + "trap cleanup TERM INT HUP\n"
                + "\n"
                + "# 初始化 timeout 状态变量（-1 表示就绪，0 表示已发送）\n"
                + "timeout_state=-1\n"
                + "\n"
                + "while true; do\n"
                + "    # timeout 限制 getevent 最多等 " + t + " 秒，-c 1 表示收到 1 个事件就退出\n"
                + "    event=$(timeout " + t + " getevent -c 1 \"$TARGET_DEVICE\" 2>/dev/null)\n"
                + "\n"
                + "    if [ -n \"$event\" ]; then\n"
                + "        timeout_state=-1\n"
                + "    else\n"
                + "        if [ \"$timeout_state\" = \"-1\" ]; then\n"
                + "            # EV_KEY BTN_TOOL_PEN 0 + SYN_REPORT\n"
                + "            sendevent \"$TARGET_DEVICE\" 1 320 0\n"
                + "            sendevent \"$TARGET_DEVICE\" 0 0 0\n"
                + "            timeout_state=0\n"
                + "        fi\n"
                + "    fi\n"
                + "done\n";
    }

    public synchronized void writeScript(Context ctx, String device, String timeoutSec) throws Exception {
        this.device = device;
        File f = scriptPath(ctx);
        FileOutputStream fos = new FileOutputStream(f);
        Writer w = new OutputStreamWriter(fos, "UTF-8");
        w.write(buildScript(device, timeoutSec));
        w.flush();
        w.close();
        f.setReadable(true, true);
        f.setExecutable(true, true);
        scriptFile = f;
    }

    public synchronized void start(Context ctx, String device, String timeoutSec, LogListener listener) throws Exception {
        killNow();
        writeScript(ctx, device, timeoutSec);
        process = new ProcessBuilder("su", "-c",
                "chmod 700 " + scriptFile.getAbsolutePath()
                        + "; exec sh " + scriptFile.getAbsolutePath())
                .redirectErrorStream(true)
                .start();
        running = true;
        RUNNING = true;
        pump(process, listener);
    }

    public synchronized void stop(Context ctx) {
        running = false;
        RUNNING = false;
        final String dev = device;
        killNow();
        new Thread(new Runnable() {
            @Override
            public void run() {
                // 脚本 trap 可能因强杀没跑，这里再补一次
                RootShell.exec("sendevent " + dev + " 1 320 0; sendevent " + dev + " 0 0 0", 4000);
            }
        }).start();
    }

    private void killNow() {
        if (process != null) {
            try {
                process.destroy();
            } catch (Exception ignored) {
            }
            process = null;
        }
        try {
            RootShell.exec("pkill -f " + SCRIPT_NAME, 2500);
        } catch (Exception ignored) {
        }
    }

    private void pump(final Process p, final LogListener l) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(p.getInputStream(), "UTF-8"));
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (l != null) {
                            l.onLine(line);
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    running = false;
                    RUNNING = false;
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }
}
