package com.penfix;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 极简 root 执行封装：每次 su -c 跑一条命令，阻塞返回。
 * 必须在子线程调用，不要放主线程。
 */
public final class RootShell {

    public static final class Result {
        public final int code;
        public final String out;

        Result(int code, String out) {
            this.code = code;
            this.out = out;
        }

        public boolean ok() {
            return code == 0;
        }
    }

    private RootShell() {
    }

    /** 执行命令并收集合并后的输出，超时强制 destroy（避免 su 卡死界面线程）。 */
    public static Result exec(String cmd, int timeoutMs) {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            final Process fp = p;
            Thread killer = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Thread.sleep(timeoutMs);
                    } catch (InterruptedException e) {
                        return;
                    }
                    try {
                        fp.destroy();
                    } catch (Exception ignored) {
                    }
                }
            });
            killer.setDaemon(true);
            killer.start();

            StringBuilder sb = new StringBuilder();
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            int code = p.waitFor();
            killer.interrupt();
            return new Result(code, sb.toString());
        } catch (Exception e) {
            if (p != null) {
                try {
                    p.destroy();
                } catch (Exception ignored) {
                }
            }
            return new Result(-1, String.valueOf(e));
        }
    }

    /** su 是否存在且能拿到 uid=0 */
    public static boolean hasRoot() {
        Result r = exec("id", 5000);
        return r.ok() && r.out.contains("uid=0");
    }

    /** 判断目标输入设备节点是否存在 */
    public static boolean pathExists(String path) {
        Result r = exec("[ -e " + path + " ] && echo __YES__ || echo __NO__", 5000);
        return r.out.contains("__YES__");
    }
}
