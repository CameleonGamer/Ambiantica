package com.ambiantica.ui;

import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight, frame-rate-independent exponential UI animation helper.
 * Supports instantaneous snapping when reduced motion / Off mode is active.
 */
public final class UiAnimator {

    private final Map<String, Float> values = new HashMap<>(128);
    private long lastNanos = 0L;
    private float dt = 0.016f;
    private float speedMultiplier = 1.0f;

    /**
     * Advances frame timing based on wall-clock delta. Passing {@code speedMultiplier <= 0}
     * disables smooth damping and snaps all values to their targets immediately.
     */
    public void beginFrame(float speedMultiplier) {
        long now = System.nanoTime();
        float rawDt = lastNanos == 0L ? 0.016f : (now - lastNanos) / 1_000_000_000.0f;
        lastNanos = now;
        stepDt(rawDt, speedMultiplier);
    }

    /**
     * Deterministic frame step for headless tests or fixed-timestep callers.
     */
    public void stepDt(float rawDtSeconds, float speedMultiplier) {
        this.dt = Math.max(0.0f, Math.min(0.05f, rawDtSeconds));
        this.speedMultiplier = Math.max(0.0f, speedMultiplier);
    }

    public float getDt() {
        return dt;
    }

    public boolean isInstant() {
        return speedMultiplier <= 0.001f;
    }

    public float getEffectiveDt() {
        return dt * speedMultiplier;
    }

    public void seed(String key, float initialValue) {
        values.put(key, initialValue);
    }

    public float damp(String key, float target, float speed) {
        if (isInstant()) {
            values.put(key, target);
            return target;
        }
        Float existing = values.get(key);
        if (existing == null) {
            values.put(key, target);
            return target;
        }
        float next = stepTowards(existing, target, speed * speedMultiplier, dt);
        values.put(key, next);
        return next;
    }

    public float hover(String key, boolean hovered) {
        return damp(key, hovered ? 1.0f : 0.0f, 16.0f);
    }

    public float toggle(String key, boolean enabled) {
        return damp(key, enabled ? 1.0f : 0.0f, 18.0f);
    }

    public void clear() {
        values.clear();
    }

    public static float stepTowards(float current, float target, float speed, float dtSeconds) {
        if (speed <= 0.0f || dtSeconds <= 0.0f) {
            return Math.abs(target - current) < 0.001f ? target : current;
        }
        float alpha = 1.0f - (float) Math.exp(-speed * dtSeconds);
        float next = current + (target - current) * alpha;
        return Math.abs(target - next) < 0.0015f ? target : next;
    }

    public static double stepTowards(double current, double target, double speed, double dtSeconds) {
        if (speed <= 0.0 || dtSeconds <= 0.0) {
            return current;
        }
        double alpha = 1.0 - Math.exp(-speed * dtSeconds);
        double next = current + (target - current) * alpha;
        return Math.abs(target - next) < 0.01 ? target : next;
    }

    public static float easeOutCubic(float t) {
        float c = Math.max(0.0f, Math.min(1.0f, t));
        float inv = 1.0f - c;
        return 1.0f - inv * inv * inv;
    }
}
