/*
 * fixkey —— 键值重映射守护进程（root）
 *
 * 原理：
 *   1. 以只读打开源输入设备，用 EVIOCGRAB 独占（内核把事件只投递给本进程）
 *   2. 用 /dev/uinput 创建一台虚拟键盘，把映射后的键值写进去
 *   3. 未出现在映射表里的按键原样透传，避免独占把整台设备废掉
 *
 * 用法：
 *   fixkey <src_event_dev> <mapfile>
 *   fixkey -t < mapfile        测试模式：从 stdin 读 input_event，打印映射结果
 *
 * 映射表格式（每行）：源键码 目标键码
 *   # 开头为注释；键码用 linux/input-event-codes.h 里的数值
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <signal.h>
#include <sys/ioctl.h>
#include <sys/select.h>
#include <linux/input.h>
#include <linux/uinput.h>

#define MAX_MAP 256

struct mapent {
    int src;
    int dst;
};

static struct mapent g_map[MAX_MAP];
static int g_nmap = 0;
static int g_srcfd = -1;
static int g_uifd = -1;
static volatile sig_atomic_t g_stop = 0;

static void on_signal(int sig) {
    (void) sig;
    g_stop = 1;
}

static int load_map(const char *path) {
    FILE *f = fopen(path, "r");
    if (!f) {
        fprintf(stderr, "无法打开映射表 %s: %s\n", path, strerror(errno));
        return -1;
    }
    char line[256];
    while (fgets(line, sizeof(line), f)) {
        char *p = line;
        while (*p == ' ' || *p == '\t') p++;
        if (*p == '#' || *p == '\n' || *p == '\r' || *p == '\0') continue;
        int a = -1, b = -1;
        if (sscanf(p, "%d %d", &a, &b) == 2 && a >= 0 && b >= 0) {
            if (g_nmap < MAX_MAP) {
                g_map[g_nmap].src = a;
                g_map[g_nmap].dst = b;
                g_nmap++;
            }
        }
    }
    fclose(f);
    return g_nmap;
}

static int lookup(int code) {
    for (int i = 0; i < g_nmap; i++) {
        if (g_map[i].src == code) return g_map[i].dst;
    }
    return -1;
}

static int open_uinput(void) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) {
        fprintf(stderr, "打开 /dev/uinput 失败: %s\n", strerror(errno));
        return -1;
    }

    ioctl(fd, UI_SET_EVBIT, EV_SYN);
    ioctl(fd, UI_SET_EVBIT, EV_KEY);

    /* 把映射目标键与常用键都声明上，否则内核会丢弃未声明的键 */
    for (int i = 0; i < g_nmap; i++) {
        ioctl(fd, UI_SET_KEYBIT, g_map[i].dst);
    }
    ioctl(fd, UI_SET_KEYBIT, KEY_RESERVED);
    for (int c = KEY_ESC; c <= KEY_MICMUTE; c++) {
        ioctl(fd, UI_SET_KEYBIT, c);
    }

    struct uinput_user_dev udev;
    memset(&udev, 0, sizeof(udev));
    snprintf(udev.name, UINPUT_MAX_NAME_SIZE, "fixkey virtual keyboard");
    udev.id.bustype = BUS_VIRTUAL;
    udev.id.vendor = 0x1209;
    udev.id.product = 0x0001;
    udev.id.version = 1;
    if (write(fd, &udev, sizeof(udev)) < 0) {
        fprintf(stderr, "写入 uinput 设备描述失败: %s\n", strerror(errno));
        close(fd);
        return -1;
    }
    if (ioctl(fd, UI_DEV_CREATE) < 0) {
        fprintf(stderr, "UI_DEV_CREATE 失败: %s\n", strerror(errno));
        close(fd);
        return -1;
    }
    return fd;
}

static void emit(int type, int code, int value) {
    struct input_event ev;
    memset(&ev, 0, sizeof(ev));
    ev.type = (unsigned short) type;
    ev.code = (unsigned short) code;
    ev.value = value;
    if (write(g_uifd, &ev, sizeof(ev)) != (ssize_t) sizeof(ev)) {
        fprintf(stderr, "写 uinput 失败: %s\n", strerror(errno));
    }
}

static void cleanup(void) {
    if (g_srcfd >= 0) {
        ioctl(g_srcfd, EVIOCGRAB, 0);
        close(g_srcfd);
        g_srcfd = -1;
    }
    if (g_uifd >= 0) {
        ioctl(g_uifd, UI_DEV_DESTROY);
        close(g_uifd);
        g_uifd = -1;
    }
}

/* 测试模式：从 stdin 读 input_event，把映射结果打到 stdout，不碰任何设备 */
static int run_test(void) {
    struct input_event ev;
    while (fread(&ev, sizeof(ev), 1, stdin) == 1) {
        if (ev.type == EV_KEY) {
            int dst = lookup(ev.code);
            if (dst >= 0) {
                printf("KEY %d -> %d (value=%d)\n", ev.code, dst, ev.value);
            } else {
                printf("KEY %d PASS (value=%d)\n", ev.code, ev.value);
            }
        } else if (ev.type == EV_SYN && ev.code == SYN_REPORT) {
            printf("SYN\n");
        }
    }
    return 0;
}

int main(int argc, char **argv) {
    if (argc >= 2 && strcmp(argv[1], "-t") == 0) {
        if (argc < 3) {
            fprintf(stderr, "测试模式用法: fixkey -t <mapfile> < events.bin\n");
            return 2;
        }
        if (load_map(argv[2]) < 0) return 1;
        return run_test();
    }

    if (argc < 3) {
        fprintf(stderr, "用法: %s <src_event_dev> <mapfile>\n", argv[0]);
        fprintf(stderr, "      %s -t <mapfile> < events.bin\n", argv[0]);
        return 2;
    }

    const char *dev = argv[1];
    if (load_map(argv[2]) < 0) return 1;
    if (g_nmap == 0) {
        fprintf(stderr, "映射表为空，拒绝启动（否则独占后整机按键会失效）\n");
        return 1;
    }
    printf("映射表已载入: %d 条\n", g_nmap);
    fflush(stdout);

    g_srcfd = open(dev, O_RDONLY);
    if (g_srcfd < 0) {
        fprintf(stderr, "打开 %s 失败: %s\n", dev, strerror(errno));
        return 1;
    }

    if (ioctl(g_srcfd, EVIOCGRAB, 1) < 0) {
        fprintf(stderr, "独占 %s 失败: %s（设备可能已被占用）\n", dev, strerror(errno));
        close(g_srcfd);
        return 1;
    }
    printf("已独占 %s\n", dev);

    g_uifd = open_uinput();
    if (g_uifd < 0) {
        ioctl(g_srcfd, EVIOCGRAB, 0);
        close(g_srcfd);
        return 1;
    }
    printf("虚拟键盘已创建\n");
    fflush(stdout);

    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = on_signal;
    sigaction(SIGTERM, &sa, NULL);
    sigaction(SIGINT, &sa, NULL);
    sigaction(SIGHUP, &sa, NULL);

    struct input_event ev;
    while (!g_stop) {
        ssize_t n = read(g_srcfd, &ev, sizeof(ev));
        if (n < 0) {
            if (errno == EINTR) continue;
            fprintf(stderr, "读设备失败: %s\n", strerror(errno));
            break;
        }
        if (n != (ssize_t) sizeof(ev)) continue;

        if (ev.type == EV_KEY) {
            int dst = lookup((int) ev.code);
            int code = dst >= 0 ? dst : (int) ev.code;
            emit(EV_KEY, code, ev.value);
        } else if (ev.type == EV_SYN) {
            emit(EV_SYN, ev.code, ev.value);
        }
        /* 其他类型（MSC_SCAN 等）不转发，避免重复上报 */
    }

    printf("退出中，释放设备\n");
    cleanup();
    return 0;
}
