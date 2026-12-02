#!/system/bin/sh

# 目标设备节点（由 PenFix 注入）
TARGET_DEVICE="/dev/input/event17"

# 检查 root 权限
if [ "$(id -u)" != "0" ]; then
    echo "错误：需要 root 权限来向输入设备发送事件。"
    exit 1
fi

# 检查设备是否存在
if [ ! -e "$TARGET_DEVICE" ]; then
    echo "错误：设备 $TARGET_DEVICE 不存在！"
    exit 1
fi

echo "开始监听 $TARGET_DEVICE ..."
echo "0.1s 内无事件将自动发送 BTN_TOOL_PEN 0，退出即复位。"

# 退出时补发一次抬笔，防止残留按下状态
cleanup() {
    sendevent "$TARGET_DEVICE" 1 320 0
    sendevent "$TARGET_DEVICE" 0 0 0
    echo "已停止，笔状态已复位。"
    exit 0
}
trap cleanup TERM INT HUP

# 初始化 timeout 状态变量（-1 表示就绪，0 表示已发送）
timeout_state=-1

while true; do
    # timeout 限制 getevent 最多等 0.1 秒，-c 1 表示收到 1 个事件就退出
    event=$(timeout 0.1 getevent -c 1 "$TARGET_DEVICE" 2>/dev/null)

    if [ -n "$event" ]; then
        timeout_state=-1
    else
        if [ "$timeout_state" = "-1" ]; then
            # EV_KEY BTN_TOOL_PEN 0 + SYN_REPORT
            sendevent "$TARGET_DEVICE" 1 320 0
            sendevent "$TARGET_DEVICE" 0 0 0
            timeout_state=0
        fi
    fi
done
