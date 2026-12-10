package com.dshgo.uikit.core;

/**
 * 阻尼谐振子：果冻手感的地基。
 *
 * 半隐式欧拉 + 固定子步长积分（每步 ≤ 1/240s），掉帧时按 32ms 截断，
 * 保证 k 很大时也不会炸。纯数学，不依赖 Android，可直接单测。
 */
public final class Spring {

    private static final float MAX_DT = 0.032f;
    private static final float SUB_STEP = 1f / 240f;
    private float restDist = 0.3f, restVel = 12f;

    private float k = 520f, c;
    private float position, velocity, target;

    public Spring(float stiffness, float dampingRatio) {
        set(stiffness, dampingRatio);
    }

    /**
     * 静止阈值必须按量纲给：像素位置用 0.3px / 12px/s，
     * 缩放系数（0–1 量级）就得用 0.002 / 0.02，否则会"半路静止"卡住。
     */
    public Spring setRest(float dist, float vel) {
        restDist = Math.max(1e-5f, dist);
        restVel = Math.max(1e-5f, vel);
        return this;
    }

    /** @param dampingRatio 1 = 临界阻尼（不过冲），<1 会来回晃。 */
    public Spring set(float stiffness, float dampingRatio) {
        k = Math.max(1f, stiffness);
        c = 2f * Math.max(0f, dampingRatio) * (float) Math.sqrt(k);
        return this;
    }

    public Spring setTarget(float t) {
        target = t;
        return this;
    }

    public float target() {
        return target;
    }

    public float position() {
        return position;
    }

    public float velocity() {
        return velocity;
    }

    public Spring snapTo(float p) {
        position = p;
        target = p;
        velocity = 0f;
        return this;
    }

    /** 推进一帧；返回是否还在动。 */
    public boolean step(float dt) {
        if (dt <= 0f) return !atRest();
        dt = Math.min(dt, MAX_DT);
        int n = Math.max(1, (int) Math.ceil(dt / SUB_STEP));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            float a = -k * (position - target) - c * velocity;
            velocity += a * h;
            position += velocity * h;
        }
        return !atRest();
    }

    public boolean atRest() {
        return Math.abs(position - target) < restDist && Math.abs(velocity) < restVel;
    }
}
