/*
 * fixkey —— 键值重映射守护进程（root）
 *
 * 原理：
 *   1. 以只读打开一个或多个源输入设备，用 EVIOCGRAB 逐个独占
 *   2. 用 /dev/uinput 创建一台虚拟键盘，把映射后的键值写进去
 *   3. 未出现在映射表里的按键原样透传，避免独占把整台设备废掉
 *
 * 用法：
 *   fixkey -m <mapfile> -d <dev> [-d <dev2> ...]   守护模式（多设备）
 *   fixkey <dev> <mapfile>                         兼容旧调用
 *   fixkey -c all|</dev/input/eventX> [超时毫秒]     捕获模式：打印按下键的码值
 *   fixkey -l                                      列出所有输入设备
 *   fixkey -t <mapfile> < events.bin               测试模式：从 stdin 读 input_event
 *
 * 映射表格式（每行）：源键码 目标键码 [目标键码2 ...]
 *   一行最多 8 个目标 → 一个源可以同时发出 B+C（和弦）
 *   # 开头为注释；键码用 linux/input-event-codes.h 里的十进制数值
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <signal.h>
#include <dirent.h>
#include <time.h>
#include <sys/ioctl.h>
#include <sys/epoll.h>
#include <linux/input.h>
#include <linux/uinput.h>

#define MAX_MAP   128
#define MAX_DST   8
#define MAX_DEV   8

/* 设备工作模式 */
#define MODE_GRAB   0   /* EVIOCGRAB 独占，全部事件经虚拟键盘重发 */
#define MODE_MIRROR 1   /* 不独占：系统照常收到原键，只额外补发映射目标 */

struct mapent {
    int src;
    int ndst;
    int dst[MAX_DST];
};

static struct mapent g_map[MAX_MAP];
static int g_nmap = 0;

static int g_uifd = -1;
static int g_devfd[MAX_DEV];
static char g_devpath[MAX_DEV][64];
static int g_mode[MAX_DEV];
static int g_ndev = 0;

/* 已经发过 down、还没发 up 的键。设备掉线/进程退出时补发 up，
 * 否则上层（PhoneWindowManager 的电源键状态机）会卡在"按住"里。 */
static unsigned char g_held[KEY_CNT];
/* 本轮有注入、还差一个 SYN_REPORT 提交 */
static int g_dirty = 0;
/* 允许独占含电源键的设备（-g，默认关闭） */
static int g_force_grab = 0;
/* 还活着的设备数，掉到 0 就让进程退出，交给 KbService 重载 */
static int g_alive = 0;

static volatile sig_atomic_t g_stop = 0;

static int dev_has_key(int fd, int code);

static void on_signal(int sig) {
    (void) sig;
    g_stop = 1;
}

/* ---------------- 映射表 ---------------- */

static int load_map(const char *path) {
    FILE *f = fopen(path, "r");
    if (!f) {
        fprintf(stderr, "无法打开映射表 %s: %s\n", path, strerror(errno));
        return -1;
    }
    char line[512];
    while (fgets(line, sizeof(line), f)) {
        char *p = line;
        while (*p == ' ' || *p == '\t') p++;
        if (*p == '#' || *p == '\n' || *p == '\r' || *p == '\0') continue;

        char *save = NULL;
        char *tok = strtok_r(p, " \t\r\n", &save);
        if (!tok) continue;
        int src = atoi(tok);
        if (src <= 0) continue;

        int dsts[MAX_DST];
        int n = 0;
        while ((tok = strtok_r(NULL, " \t\r\n", &save)) != NULL && n < MAX_DST) {
            int d = atoi(tok);
            if (d > 0) dsts[n++] = d;
        }
        if (n == 0) continue;

        /* 同一源出现多次（UI 允许多槽同源），合并目标而不是丢弃 */
        int found = -1;
        for (int i = 0; i < g_nmap; i++) {
            if (g_map[i].src == src) { found = i; break; }
        }
        if (found < 0) {
            if (g_nmap >= MAX_MAP) continue;
            found = g_nmap++;
            g_map[found].src = src;
            g_map[found].ndst = 0;
        }
        for (int i = 0; i < n; i++) {
            if (g_map[found].ndst >= MAX_DST) break;
            int dup = 0;
            for (int k = 0; k < g_map[found].ndst; k++) {
                if (g_map[found].dst[k] == dsts[i]) { dup = 1; break; }
            }
            if (!dup) g_map[found].dst[g_map[found].ndst++] = dsts[i];
        }
    }
    fclose(f);
    return g_nmap;
}

static int lookup(int code) {
    for (int i = 0; i < g_nmap; i++) {
        if (g_map[i].src == code) return i;
    }
    return -1;
}

/* ---------------- uinput ---------------- */

static int open_uinput(void) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) {
        fprintf(stderr, "打开 /dev/uinput 失败: %s\n", strerror(errno));
        return -1;
    }

    ioctl(fd, UI_SET_EVBIT, EV_SYN);
    ioctl(fd, UI_SET_EVBIT, EV_KEY);

    /* 目标键必须先声明，内核才收；鼠标/笔键（272+）同理 */
    for (int i = 0; i < g_nmap; i++) {
        for (int k = 0; k < g_map[i].ndst; k++) {
            ioctl(fd, UI_SET_KEYBIT, g_map[i].dst[k]);
        }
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

static void note_held(int code, int value) {
    if (code < 0 || code >= KEY_CNT) return;
    if (value == 1) g_held[code] = 1;
    else if (value == 0) g_held[code] = 0;
}

/* 退出前把仍然按着的键补一个 up：电源键卡在按下状态会让长按逻辑一直不触发 */
static void release_all(void) {
    if (g_uifd < 0) return;
    int any = 0;
    for (int c = 0; c < KEY_CNT; c++) {
        if (!g_held[c]) continue;
        emit(EV_KEY, c, 0);
        g_held[c] = 0;
        any = 1;
    }
    if (any) emit(EV_SYN, SYN_REPORT, 0);
}

/* 一个事件的处理：
 *   独占模式：命中映射发全部目标，未命中透传（原设备已被独占，不透传就丢键）
 *   旁路模式：系统本来就会收到原键，这里只补发映射目标，未命中的键什么都不做
 */
static void handle_event(int slot, const struct input_event *ev) {
    int mirror = (g_mode[slot] == MODE_MIRROR);

    if (ev->type == EV_KEY) {
        int idx = lookup((int) ev->code);
        if (idx >= 0) {
            for (int k = 0; k < g_map[idx].ndst; k++) {
                int c = g_map[idx].dst[k];
                emit(EV_KEY, c, ev->value);
                note_held(c, ev->value);
                g_dirty = 1;
            }
        } else if (!mirror) {
            emit(EV_KEY, (int) ev->code, ev->value);
            note_held((int) ev->code, ev->value);
            g_dirty = 1;
        }
    } else if (ev->type == EV_SYN && ev->code == SYN_REPORT) {
        /* uinput 只有在 SYN_REPORT 之后才把这一批事件交给系统 */
        if (g_dirty || !mirror) {
            emit(EV_SYN, SYN_REPORT, 0);
            g_dirty = 0;
        }
    }
    /* 其他类型（MSC_SCAN / ABS 等）不转发，避免重复上报与能力不匹配 */
}

/* ---------------- 设备 ---------------- */

static int dev_dir_filter(const struct dirent *d) {
    return strncmp(d->d_name, "event", 5) == 0;
}

/* 返回按名字排序的 event 节点数 */
static int scan_devices(char paths[][64], char names[][80], int maxn) {
    struct dirent **list = NULL;
    int n = scandir("/dev/input", &list, dev_dir_filter, alphasort);
    if (n < 0) return 0;
    int cnt = 0;
    for (int i = 0; i < n && cnt < maxn; i++) {
        char full[64];
        snprintf(full, sizeof(full), "/dev/input/%s", list[i]->d_name);
        int fd = open(full, O_RDONLY);
        if (fd < 0) {
            free(list[i]);
            continue;
        }
        snprintf(paths[cnt], 64, "%s", full);
        names[cnt][0] = '\0';
        ioctl(fd, EVIOCGNAME(79), names[cnt]);
        close(fd);
        cnt++;
        free(list[i]);
    }
    for (int i = cnt; i < n; i++) free(list[i]);
    free(list);
    return cnt;
}

static int list_devices(void) {
    char paths[32][64];
    char names[32][80];
    int n = scan_devices(paths, names, 32);
    for (int i = 0; i < n; i++) {
        /* 标出带电源键的设备：这些设备默认不会被独占，避免长按电源失效 */
        int fd = open(paths[i], O_RDONLY);
        int pw = (fd >= 0) ? dev_has_key(fd, KEY_POWER) : 0;
        if (fd >= 0) close(fd);
        printf("DEV %s %s%s\n", paths[i], names[i], pw ? " [电源]" : "");
    }
    fflush(stdout);
    return 0;
}

/* ---------------- 捕获模式 ---------------- */

static int is_noise(int code) {
    /* BTN_TOOL_* 与 BTN_TOUCH 表示笔的进入/接触，不是用户想映射的键 */
    if (code >= 320 && code <= 330) return 1;
    if (code == KEY_RESERVED) return 1;
    return 0;
}

static int run_capture(const char *spec, int timeout_ms) {
    char paths[32][64];
    char names[32][80];
    int n;
    if (strcmp(spec, "all") == 0) {
        n = scan_devices(paths, names, 32);
    } else {
        n = 1;
        snprintf(paths[0], 64, "%s", spec);
        names[0][0] = '\0';
    }
    if (n <= 0) {
        fprintf(stderr, "没有可监听的输入设备\n");
        return 1;
    }

    int ep = epoll_create1(0);
    if (ep < 0) {
        fprintf(stderr, "epoll_create1 失败: %s\n", strerror(errno));
        return 1;
    }

    int fds[32];
    int fd2idx[1024];
    for (int i = 0; i < 1024; i++) fd2idx[i] = -1;
    int fdcount = 0;
    for (int i = 0; i < n; i++) {
        int fd = open(paths[i], O_RDONLY);
        if (fd < 0) continue;
        struct epoll_event ev;
        memset(&ev, 0, sizeof(ev));
        ev.events = EPOLLIN;
        ev.data.fd = fd;
        if (epoll_ctl(ep, EPOLL_CTL_ADD, fd, &ev) == 0) {
            fds[fdcount++] = fd;
            if (fd >= 0 && fd < 1024) fd2idx[fd] = i;
        } else {
            close(fd);
        }
    }
    if (fdcount == 0) {
        fprintf(stderr, "没有可监听的输入设备\n");
        close(ep);
        return 1;
    }
    printf("READY %d\n", fdcount);
    fflush(stdout);

    struct timespec t0;
    clock_gettime(CLOCK_MONOTONIC, &t0);
    struct epoll_event evs[32];
    int hit = -1;
    char hitdev[64] = {0};

    while (!g_stop) {
        struct timespec now;
        clock_gettime(CLOCK_MONOTONIC, &now);
        long elapsed = (now.tv_sec - t0.tv_sec) * 1000L + (now.tv_nsec - t0.tv_nsec) / 1000000L;
        long remain = timeout_ms - elapsed;
        if (remain <= 0) break;

        int r = epoll_wait(ep, evs, 32, (int) remain);
        if (r < 0) {
            if (errno == EINTR) continue;
            break;
        }
        for (int i = 0; i < r && hit < 0; i++) {
            int fd = evs[i].data.fd;
            int idx = (fd >= 0 && fd < 1024) ? fd2idx[fd] : -1;
            if (idx < 0) continue;
            struct input_event buf[64];
            ssize_t got = read(fd, buf, sizeof(buf));
            if (got <= 0) continue;
            int cnt = (int) (got / (ssize_t) sizeof(struct input_event));
            for (int k = 0; k < cnt; k++) {
                if (buf[k].type == EV_KEY && buf[k].value == 1 && !is_noise((int) buf[k].code)) {
                    hit = (int) buf[k].code;
                    snprintf(hitdev, sizeof(hitdev), "%s", paths[idx]);
                    break;
                }
            }
        }
        if (hit >= 0) break;
    }

    for (int i = 0; i < fdcount; i++) close(fds[i]);
    close(ep);

    if (hit >= 0) {
        printf("CAP %d %s\n", hit, hitdev);
        fflush(stdout);
        return 0;
    }
    printf("TIMEOUT\n");
    fflush(stdout);
    return 3;
}

/* ---------------- 测试模式 ---------------- */

static int run_test(void) {
    struct input_event ev;
    while (fread(&ev, sizeof(ev), 1, stdin) == 1) {
        if (ev.type == EV_KEY) {
            int idx = lookup((int) ev.code);
            if (idx >= 0) {
                printf("KEY %d ->", ev.code);
                for (int k = 0; k < g_map[idx].ndst; k++) {
                    printf(" %d", g_map[idx].dst[k]);
                }
                printf(" (value=%d)\n", ev.value);
            } else {
                printf("KEY %d PASS (value=%d)\n", ev.code, ev.value);
            }
        } else if (ev.type == EV_SYN && ev.code == SYN_REPORT) {
            printf("SYN\n");
        }
    }
    return 0;
}

/* ---------------- 守护模式 ---------------- */

/* 读设备支持哪些按键。用来判断这台设备有没有电源键。 */
static int dev_has_key(int fd, int code) {
    unsigned long bits[KEY_CNT / (8 * sizeof(unsigned long)) + 2];
    memset(bits, 0, sizeof(bits));
    if (ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(bits)), bits) < 0) return 0;
    size_t idx = (size_t) code / (8 * sizeof(unsigned long));
    if (idx >= sizeof(bits) / sizeof(bits[0])) return 0;
    return (int) ((bits[idx] >> (code % (8 * sizeof(unsigned long)))) & 1UL);
}

/* 挂一台设备。返回 0 表示已接管（独占或旁路都算）。
 *
 * 含电源键的设备默认不独占：
 * 电源键的长按（关机/重启菜单）是系统按"原生键设备"处理的，一旦被独占，
 * 键就只能从我们这台 BUS_VIRTUAL 虚拟键盘重发，短按亮灭屏还能用、长按却没了。
 * 所以这类设备降级成旁路：系统照常收到原键，我们只额外补发映射目标。
 */
static int grab_device(const char *path) {
    if (g_ndev >= MAX_DEV) {
        fprintf(stderr, "设备数超过上限 %d\n", MAX_DEV);
        return -1;
    }
    int fd = open(path, O_RDONLY);
    if (fd < 0) {
        fprintf(stderr, "打开 %s 失败: %s\n", path, strerror(errno));
        return -1;
    }
    char name[80] = {0};
    ioctl(fd, EVIOCGNAME(79), name);
    int has_power = dev_has_key(fd, KEY_POWER);

    if (has_power && !g_force_grab) {
        g_devfd[g_ndev] = fd;
        g_mode[g_ndev] = MODE_MIRROR;
        snprintf(g_devpath[g_ndev], 64, "%s", path);
        printf("旁路 %s%s%s（含电源键，不独占：电源长按保持原生，此设备的映射为“追加”）\n",
               path, name[0] ? " — " : "", name);
        fflush(stdout);
        g_alive++;
        g_ndev++;
        return 0;
    }

    if (ioctl(fd, EVIOCGRAB, 1) < 0) {
        /* 拿不到独占（被别的进程占着）就别硬来，退回旁路，至少映射还能追加 */
        fprintf(stderr, "独占 %s 失败: %s（改走旁路）\n", path, strerror(errno));
        g_devfd[g_ndev] = fd;
        g_mode[g_ndev] = MODE_MIRROR;
        snprintf(g_devpath[g_ndev], 64, "%s", path);
        fflush(stdout);
        g_alive++;
        g_ndev++;
        return 0;
    }
    if (has_power) {
        printf("⚠ 已强制独占含电源键的 %s：长按电源可能失效\n", path);
    }
    g_devfd[g_ndev] = fd;
    g_mode[g_ndev] = MODE_GRAB;
    snprintf(g_devpath[g_ndev], 64, "%s", path);
    printf("已独占 %s%s%s\n", path, name[0] ? " — " : "", name);
    fflush(stdout);
    g_alive++;
    g_ndev++;
    return 0;
}

static void cleanup(void) {
    /* 先把还按着的键松开，再销毁虚拟键盘 */
    release_all();
    for (int i = 0; i < g_ndev; i++) {
        if (g_devfd[i] >= 0) {
            if (g_mode[i] == MODE_GRAB) ioctl(g_devfd[i], EVIOCGRAB, 0);
            close(g_devfd[i]);
            g_devfd[i] = -1;
        }
    }
    if (g_uifd >= 0) {
        ioctl(g_uifd, UI_DEV_DESTROY);
        close(g_uifd);
        g_uifd = -1;
    }
}

static int run_daemon(void) {
    if (g_nmap == 0) {
        fprintf(stderr, "映射表为空，拒绝启动（否则独占后整机按键会失效）\n");
        return 1;
    }
    if (g_ndev == 0) {
        fprintf(stderr, "没有可用设备，退出\n");
        return 1;
    }
    printf("映射表已载入: %d 条，设备 %d 个\n", g_nmap, g_ndev);
    fflush(stdout);

    g_uifd = open_uinput();
    if (g_uifd < 0) {
        cleanup();
        return 1;
    }
    printf("虚拟键盘已创建\n");
    fflush(stdout);

    int ep = epoll_create1(0);
    if (ep < 0) {
        fprintf(stderr, "epoll_create1 失败: %s\n", strerror(errno));
        cleanup();
        return 1;
    }
    for (int i = 0; i < g_ndev; i++) {
        struct epoll_event ev;
        memset(&ev, 0, sizeof(ev));
        ev.events = EPOLLIN;
        ev.data.u32 = (unsigned) i;
        epoll_ctl(ep, EPOLL_CTL_ADD, g_devfd[i], &ev);
    }

    struct epoll_event evs[MAX_DEV];
    while (!g_stop) {
        int r = epoll_wait(ep, evs, MAX_DEV, 500);
        if (r < 0) {
            if (errno == EINTR) continue;
            fprintf(stderr, "epoll_wait 失败: %s\n", strerror(errno));
            break;
        }
        for (int i = 0; i < r && !g_stop; i++) {
            int slot = (int) evs[i].data.u32;
            if (slot < 0 || slot >= g_ndev || g_devfd[slot] < 0) continue;

            struct input_event buf[64];
            ssize_t got = read(g_devfd[slot], buf, sizeof(buf));
            if (got < 0) {
                if (errno == EINTR || errno == EAGAIN) continue;
                got = 0;
            }
            if (got == 0) {
                /* 设备拔掉/驱动注销后 fd 会一直 EOF。以前这里 continue，
                 * epoll 立刻又返回 → 空转 100% CPU，映射看着还"在跑"却一个键都不出来。
                 * 现在把它摘掉，全没了就退出，交给 KbService 重载。 */
                epoll_ctl(ep, EPOLL_CTL_DEL, g_devfd[slot], NULL);
                if (g_mode[slot] == MODE_GRAB) ioctl(g_devfd[slot], EVIOCGRAB, 0);
                close(g_devfd[slot]);
                g_devfd[slot] = -1;
                g_alive--;
                printf("设备 %s 已断开\n", g_devpath[slot]);
                fflush(stdout);
                if (g_alive <= 0) {
                    printf("全部设备已断开，退出等待重载\n");
                    fflush(stdout);
                    g_stop = 1;
                }
                continue;
            }
            int cnt = (int) (got / (ssize_t) sizeof(struct input_event));
            for (int k = 0; k < cnt; k++) {
                handle_event(slot, &buf[k]);
            }
        }
    }

    printf("退出中，释放全部设备\n");
    fflush(stdout);
    close(ep);
    cleanup();
    return 0;
}

/* ---------------- 入口 ---------------- */

static void usage(const char *a0) {
    fprintf(stderr,
            "用法:\n"
            "  %s -m <mapfile> -d <dev> [-d <dev2> ...] [-g]  多设备独占并映射\n"
            "     -g  连含电源键的设备也强行独占（默认自动旁路，保护长按电源）\n"
            "  %s <dev> <mapfile>                         兼容旧参数顺序\n"
            "  %s -c all|</dev/input/eventX> [超时ms]      捕获模式\n"
            "  %s -l                                      列出输入设备\n"
            "  %s -t <mapfile> < events.bin               测试模式\n", a0, a0, a0, a0, a0);
}

int main(int argc, char **argv) {
    setvbuf(stdout, NULL, _IOLBF, 0);
    for (int i = 0; i < MAX_DEV; i++) g_devfd[i] = -1;

    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = on_signal;
    sigaction(SIGTERM, &sa, NULL);
    sigaction(SIGINT, &sa, NULL);
    sigaction(SIGHUP, &sa, NULL);

    if (argc >= 2 && strcmp(argv[1], "-t") == 0) {
        if (argc < 3) { usage(argv[0]); return 2; }
        if (load_map(argv[2]) < 0) return 1;
        return run_test();
    }
    if (argc >= 2 && strcmp(argv[1], "-l") == 0) {
        return list_devices();
    }
    if (argc >= 2 && strcmp(argv[1], "-c") == 0) {
        if (argc < 3) { usage(argv[0]); return 2; }
        int timeout = (argc >= 4) ? atoi(argv[3]) : 15000;
        if (timeout <= 0) timeout = 15000;
        return run_capture(argv[2], timeout);
    }

    const char *mapfile = NULL;
    const char *devpaths[MAX_DEV];
    int ndevpaths = 0;
    if (argc >= 2 && (strcmp(argv[1], "-m") == 0 || strcmp(argv[1], "-d") == 0
                      || strcmp(argv[1], "-g") == 0)) {
        for (int i = 1; i < argc; i++) {
            if (strcmp(argv[i], "-m") == 0 && i + 1 < argc) {
                mapfile = argv[++i];
            } else if (strcmp(argv[i], "-d") == 0 && i + 1 < argc) {
                if (ndevpaths < MAX_DEV) devpaths[ndevpaths++] = argv[++i];
            } else if (strcmp(argv[i], "-g") == 0) {
                g_force_grab = 1;
            } else {
                fprintf(stderr, "未知参数: %s\n", argv[i]);
                usage(argv[0]);
                cleanup();
                return 2;
            }
        }
        if (!mapfile) { usage(argv[0]); return 2; }
        if (load_map(mapfile) < 0) return 1;
        /* 先校验映射表再独占，避免配置错误时先把设备锁上 */
        if (g_nmap == 0) {
            fprintf(stderr, "映射表为空，拒绝启动（否则独占后整机按键会失效）\n");
            return 1;
        }
        for (int i = 0; i < ndevpaths; i++) {
            grab_device(devpaths[i]);   /* 单个失败只跳过该设备 */
        }
        return run_daemon();
    }

    /* 旧调用：fixkey <dev> <mapfile> */
    if (argc >= 3) {
        if (load_map(argv[2]) < 0) return 1;
        grab_device(argv[1]);
        return run_daemon();
    }

    usage(argv[0]);
    return 2;
}
