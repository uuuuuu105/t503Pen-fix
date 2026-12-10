package com.dshgo.uikit.overlay;

/** 悬浮条的吸附计算（纯逻辑，可单测）。 */
public final class SnapCalculator {

    public static final int LEFT = 0, CENTER = 1, RIGHT = 2;

    private SnapCalculator() {
    }

    /** 松手时吸到哪一侧：按中心点离左/中/右哪个最近。 */
    public static int nearestSide(float x, float width, float screenWidth) {
        float c = x + width / 2f;
        float left = screenWidth * 0.25f;
        float center = screenWidth * 0.5f;
        float right = screenWidth * 0.75f;
        float dl = Math.abs(c - left), dc = Math.abs(c - center), dr = Math.abs(c - right);
        if (dc <= dl && dc <= dr) return CENTER;
        return dl <= dr ? LEFT : RIGHT;
    }

    public static float snappedX(int side, float width, float screenWidth) {
        switch (side) {
            case LEFT:
                return 0f;
            case RIGHT:
                return screenWidth - width;
            default:
                return (screenWidth - width) / 2f;
        }
    }

    /** 拖出左/右边缘（中心越界）就该收成小球。 */
    public static boolean shouldBecomeBall(float x, float width, float screenWidth) {
        float c = x + width / 2f;
        return c < 0 || c > screenWidth;
    }

    public static boolean isLeftHalf(float x, float width, float screenWidth) {
        return x + width / 2f < screenWidth / 2f;
    }

    /** 小球贴边后只露一半的 x。 */
    public static float halfHiddenX(int side, float ballWidth, float screenWidth) {
        return side == LEFT ? -ballWidth / 2f : screenWidth - ballWidth / 2f;
    }

    /** 位置吸到边或中间，但保留高度。 */
    public static int snapY(float y, float height, int screenHeight, int topInset) {
        int max = (int) Math.max(topInset, screenHeight - height);
        return (int) Math.max(topInset, Math.min(max, y));
    }
}
