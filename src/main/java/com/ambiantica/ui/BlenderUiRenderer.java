package com.ambiantica.ui;

import net.minecraft.client.gui.DrawContext;

/**
 * Compatibility bridge forwarding legacy calls directly to {@link DrawUtils}.
 */
public final class BlenderUiRenderer {

    private BlenderUiRenderer() {}

    public static void fillRoundedRect(DrawContext ctx, int x, int y, int w, int h, int radius, int argb) {
        DrawUtils.fillRoundedRect(ctx, x, y, w, h, radius, argb);
    }

    public static void fillRoundedTopRect(DrawContext ctx, int x, int y, int w, int h, int radius, int argb) {
        DrawUtils.fillRoundedTopRect(ctx, x, y, w, h, radius, argb);
    }

    public static void strokeRoundedRect(DrawContext ctx, int x, int y, int w, int h, int radius, float thickness, int argb) {
        DrawUtils.strokeRoundedRect(ctx, x, y, w, h, radius, thickness, argb);
    }

    public static void fillShadow(DrawContext ctx, int x, int y, int w, int h, int radius, int layers) {
        DrawUtils.fillShadow(ctx, x, y, w, h, radius, layers);
    }

    public static void fillCircle(DrawContext ctx, float cx, float cy, float radius, int argb) {
        DrawUtils.drawCircle(ctx, cx, cy, radius, argb);
    }

    public static void strokeCircle(DrawContext ctx, float cx, float cy, float radius, float thickness, int argb) {
        DrawUtils.strokeCircle(ctx, cx, cy, radius, thickness, argb);
    }

    public static void drawToggleSwitch(DrawContext ctx, int x, int y, int w, int h, boolean enabled, boolean hovered, UITheme.StudioTheme theme) {
        DrawUtils.drawToggleSwitch(ctx, x, y, w, h, enabled, hovered, theme);
    }

    public static int blendArgb(int a, int b, float t) {
        return DrawUtils.blendArgb(a, b, t);
    }
}
