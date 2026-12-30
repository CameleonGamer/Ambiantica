/*
 * Modified with the assistance of an AI (Claude): interface redesign.
 * Original implementation, architecture and source: https://github.com/CameleonGamer/Ambiantica
 */
package com.ambiantica.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import org.joml.Matrix4f;

/**
 * Procedural zero-allocation GUI drawing utilities for Blender-style UI rendering:
 * rounded cards, two-level grids, anti-aliased Bezier wires, circular sockets,
 * flat toggles, and crisp procedural vector icons.
 */
public final class DrawUtils {

    public static final int BEZIER_SEGMENTS = 28;
    private static final float[] COS_6 = new float[7];
    private static final float[] SIN_6 = new float[7];
    private static final float[] COS_16 = new float[17];
    private static final float[] SIN_16 = new float[17];

    static {
        for (int i = 0; i <= 6; i++) {
            double rad = (Math.PI * 0.5) * (i / 6.0);
            COS_6[i] = (float) Math.cos(rad);
            SIN_6[i] = (float) Math.sin(rad);
        }
        for (int i = 0; i <= 16; i++) {
            double rad = (Math.PI * 2.0) * (i / 16.0);
            COS_16[i] = (float) Math.cos(rad);
            SIN_16[i] = (float) Math.sin(rad);
        }
    }

    public enum Icon {
        CHEVRON_DOWN,
        CHEVRON_RIGHT,
        CHEVRON_LEFT,
        FOLDER,
        BOLT,
        EYE,
        SETTINGS,
        CODE,
        SAVE,
        PLAY,
        SEARCH,
        CLOSE,
        PLUS,
        MINUS,
        FIT,
        CHECK,
        RESET,
        PANEL_LEFT,
        PANEL_RIGHT,
        LIST,
        EXPORT,
        LAYOUT,
        BUG
    }

    private DrawUtils() {}

    // --- Procedural Grids ---

    public static void drawGrid(DrawContext ctx, int x, int y, int w, int h,
                                double panX, double panY, double zoom,
                                float opacity, String gridStyle, UITheme.StudioTheme theme) {
        int bgAlpha = clampByte(Math.round(opacity * 255.0f));
        ctx.fill(x, y, x + w, y + h, (bgAlpha << 24) | theme.canvasBgRgb);
        if ("NONE".equals(gridStyle)) return;

        double step = UITheme.GRID_STEP_MINOR * zoom;
        while (step < 12.0) step *= 2.0;
        while (step > 48.0) step *= 0.5;

        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());

        if ("DOTS".equals(gridStyle)) {
            int minA = Math.max(36, Math.min(130, Math.round(opacity * 110.0f) + 34));
            int majA = Math.min(200, minA + 55);
            int minorDot = (minA << 24) | (theme.gridDotColor & 0x00FFFFFF);
            int majorDot = (majA << 24) | (theme.gridDotColor & 0x00FFFFFF);

            long kx0 = (long) Math.floor((x - panX) / step);
            long kx1 = (long) Math.ceil((x + w - panX) / step);
            long ky0 = (long) Math.floor((y - panY) / step);
            long ky1 = (long) Math.ceil((y + h - panY) / step);
            for (long kx = kx0; kx <= kx1; kx++) {
                float sx = (float) (panX + kx * step);
                boolean majX = Math.floorMod(kx, UITheme.GRID_MAJOR_MULTIPLIER) == 0;
                for (long ky = ky0; ky <= ky1; ky++) {
                    float sy = (float) (panY + ky * step);
                    if (majX && Math.floorMod(ky, UITheme.GRID_MAJOR_MULTIPLIER) == 0) {
                        emitQuad(vc, mat, sx - 1.0f, sy - 1.0f, sx + 1.5f, sy + 1.5f, majorDot);
                    } else {
                        emitQuad(vc, mat, sx, sy, sx + 1.0f, sy + 1.0f, minorDot);
                    }
                }
            }
            return;
        }

        // Two-level Blender Shader Editor lines: subtle minor grid (N) + stronger major grid (5N)
        int minorAlpha = Math.max(22, Math.min(115, Math.round(opacity * 115.0f) + 20));
        int majorAlpha = Math.max(40, Math.min(185, Math.round(opacity * 175.0f) + 32));
        int minorCol = (minorAlpha << 24) | (theme.gridMinorColor & 0x00FFFFFF);
        int majorCol = (majorAlpha << 24) | (theme.gridMajorColor & 0x00FFFFFF);

        long kx0 = (long) Math.floor((x - panX) / step);
        long kx1 = (long) Math.ceil((x + w - panX) / step);
        for (long kx = kx0; kx <= kx1; kx++) {
            float sx = (float) Math.round(panX + kx * step);
            boolean maj = Math.floorMod(kx, UITheme.GRID_MAJOR_MULTIPLIER) == 0;
            emitQuad(vc, mat, sx, y, sx + 1.0f, y + h, maj ? majorCol : minorCol);
        }

        long ky0 = (long) Math.floor((y - panY) / step);
        long ky1 = (long) Math.ceil((y + h - panY) / step);
        for (long ky = ky0; ky <= ky1; ky++) {
            float sy = (float) Math.round(panY + ky * step);
            boolean maj = Math.floorMod(ky, UITheme.GRID_MAJOR_MULTIPLIER) == 0;
            emitQuad(vc, mat, x, sy, x + w, sy + 1.0f, maj ? majorCol : minorCol);
        }
    }

    // --- Clipping ---

    /** Flushes what is already queued first: otherwise the new clip would also cut geometry drawn before it. */
    public static void pushClip(DrawContext ctx, int x1, int y1, int x2, int y2) {
        ctx.draw();
        ctx.enableScissor(x1, y1, x2, y2);
    }

    public static void popClip(DrawContext ctx) {
        ctx.draw();
        ctx.disableScissor();
    }

    // --- Rounded Rectangles & Shadows ---

    public static void fillRoundedRect(DrawContext ctx, int x, int y, int w, int h, int radius, int argb) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r <= 1) {
            ctx.fill(x, y, x + w, y + h, argb);
            return;
        }
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        emitQuad(vc, mat, x + r, y, x + w - r, y + h, argb);
        emitQuad(vc, mat, x, y + r, x + r, y + h - r, argb);
        emitQuad(vc, mat, x + w - r, y + r, x + w, y + h - r, argb);
        fillQuadrantFan(vc, mat, x + r, y + r, r, -1, -1, false, argb);
        fillQuadrantFan(vc, mat, x + w - r, y + r, r, 1, -1, true, argb);
        fillQuadrantFan(vc, mat, x + w - r, y + h - r, r, 1, 1, false, argb);
        fillQuadrantFan(vc, mat, x + r, y + h - r, r, -1, 1, true, argb);
    }

    public static void fillRoundedTopRect(DrawContext ctx, int x, int y, int w, int h, int radius, int argb) {
        if (w <= 0 || h <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w / 2, h)));
        if (r <= 1) {
            ctx.fill(x, y, x + w, y + h, argb);
            return;
        }
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        emitQuad(vc, mat, x + r, y, x + w - r, y + h, argb);
        emitQuad(vc, mat, x, y + r, x + r, y + h, argb);
        emitQuad(vc, mat, x + w - r, y + r, x + w, y + h, argb);
        fillQuadrantFan(vc, mat, x + r, y + r, r, -1, -1, false, argb);
        fillQuadrantFan(vc, mat, x + w - r, y + r, r, 1, -1, true, argb);
    }

    public static void strokeRoundedRect(DrawContext ctx, int x, int y, int w, int h, int radius, float thickness, int argb) {
        if (w <= 1 || h <= 1) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        float t = Math.max(1.0f, thickness);
        if (r <= 1) {
            int ti = Math.round(t);
            ctx.fill(x, y, x + w, y + ti, argb);
            ctx.fill(x, y + h - ti, x + w, y + h, argb);
            ctx.fill(x, y, x + ti, y + h, argb);
            ctx.fill(x + w - ti, y, x + w, y + h, argb);
            return;
        }
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        emitQuad(vc, mat, x + r, y, x + w - r, y + t, argb);
        emitQuad(vc, mat, x + r, y + h - t, x + w - r, y + h, argb);
        emitQuad(vc, mat, x, y + r, x + t, y + h - r, argb);
        emitQuad(vc, mat, x + w - t, y + r, x + w, y + h - r, argb);

        float rIn = Math.max(0.5f, r - t);
        strokeQuadrant(vc, mat, x + r, y + r, rIn, r, -1, -1, false, argb);
        strokeQuadrant(vc, mat, x + w - r, y + r, rIn, r, 1, -1, true, argb);
        strokeQuadrant(vc, mat, x + w - r, y + h - r, rIn, r, 1, 1, false, argb);
        strokeQuadrant(vc, mat, x + r, y + h - r, rIn, r, -1, 1, true, argb);
    }

    public static void fillShadow(DrawContext ctx, int x, int y, int w, int h, int radius, int layers) {
        int count = Math.max(1, Math.min(5, layers));
        for (int i = count; i >= 1; i--) {
            int spread = i * 2;
            int alpha = Math.max(8, 38 / (i + 1));
            fillRoundedRect(ctx, x - spread + 1, y - spread + 3, w + spread * 2 - 2, h + spread * 2 - 1,
                    radius + spread, (alpha << 24));
        }
    }

    // --- Circles ---

    public static void drawCircle(DrawContext ctx, float cx, float cy, float radius, int argb) {
        if (radius <= 0.35f) return;
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        emitCircleRing(vc, mat, cx, cy, 0.0f, radius, argb);
    }

    public static void strokeCircle(DrawContext ctx, float cx, float cy, float radius, float thickness, int argb) {
        if (radius <= 0.5f) return;
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        emitCircleRing(vc, mat, cx, cy, Math.max(0.0f, radius - Math.max(0.8f, thickness)), radius, argb);
    }

    // --- Anti-Aliased Procedural Bezier / Polyline Wires (Zero Allocation) ---

    public static void drawBezier(DrawContext ctx, float x1, float y1, float x2, float y2,
                                  float thickness, int color,
                                  float[] bufX, float[] bufY, float[] bufNx, float[] bufNy) {
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        drawBezier(vc, mat, x1, y1, x2, y2, thickness, color, bufX, bufY, bufNx, bufNy);
    }

    public static void drawBezier(VertexConsumer vc, Matrix4f mat,
                                  float x1, float y1, float x2, float y2,
                                  float thickness, int color,
                                  float[] bufX, float[] bufY, float[] bufNx, float[] bufNy) {
        int steps = Math.min(BEZIER_SEGMENTS, bufX.length - 1);
        float dx = Math.abs(x2 - x1);
        float handle = Math.max(36.0f, dx * 0.48f);
        float p1x = x1 + handle;
        float p2x = x2 - handle;

        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float it = 1.0f - t;
            float it2 = it * it;
            float t2 = t * t;
            bufX[i] = it2 * it * x1 + 3.0f * it2 * t * p1x + 3.0f * it * t2 * p2x + t2 * t * x2;
            bufY[i] = it2 * it * y1 + 3.0f * it2 * t * y1 + 3.0f * it * t2 * y2 + t2 * t * y2;
        }
        drawPolyline(vc, mat, bufX, bufY, bufNx, bufNy, steps + 1, thickness, color);
    }

    public static void drawPolyline(VertexConsumer vc, Matrix4f mat,
                                    float[] px, float[] py, float[] nx, float[] ny, int count,
                                    float thickness, int color) {
        if (count < 2) return;
        for (int i = 0; i < count; i++) {
            float tx, ty;
            if (i == 0) {
                tx = px[1] - px[0];
                ty = py[1] - py[0];
            } else if (i == count - 1) {
                tx = px[count - 1] - px[count - 2];
                ty = py[count - 1] - py[count - 2];
            } else {
                tx = px[i + 1] - px[i - 1];
                ty = py[i + 1] - py[i - 1];
            }
            float len = (float) Math.hypot(tx, ty);
            if (len < 0.001f) {
                nx[i] = 0.0f;
                ny[i] = 1.0f;
            } else {
                nx[i] = -ty / len;
                ny[i] = tx / len;
            }
        }

        int a = (color >>> 24) & 0xFF;
        if (a == 0) a = 255;
        int casingCol = ((Math.max(40, a / 2)) << 24) | 0x0C0C0E;
        int featherCol = ((Math.max(24, a / 4)) << 24) | (color & 0x00FFFFFF);
        float halfCore = Math.max(0.85f, thickness * 0.5f);

        // Outer anti-alias feather + Blender dark casing + bright 2 px core
        emitRibbon(vc, mat, px, py, nx, ny, count, halfCore + 1.35f, casingCol);
        emitRibbon(vc, mat, px, py, nx, ny, count, halfCore + 0.55f, featherCol);
        emitRibbon(vc, mat, px, py, nx, ny, count, halfCore, (a << 24) | (color & 0x00FFFFFF));
    }

    public static void drawSegment(DrawContext ctx, float x1, float y1, float x2, float y2, float thickness, int argb) {
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        emitThickLine(vc, mat, x1, y1, x2, y2, thickness * 0.5f, argb);
    }

    // --- Controls & Vector Icons ---

    public static void drawToggleSwitch(DrawContext ctx, int x, int y, int w, int h,
                                        boolean enabled, boolean hovered, UITheme.StudioTheme theme) {
        drawToggleSwitch(ctx, x, y, w, h, enabled ? 1.0f : 0.0f, hovered, theme);
    }

    public static void drawToggleSwitch(DrawContext ctx, int x, int y, int w, int h,
                                        float progress, boolean hovered, UITheme.StudioTheme theme) {
        float p = Math.max(0.0f, Math.min(1.0f, progress));
        int offCol = hovered ? theme.buttonHover : theme.buttonBg;
        fillRoundedRect(ctx, x, y, w, h, h / 2, blendArgb(offCol, UITheme.effectiveAccentPrimary(theme), p));

        int knobD = Math.max(4, h - 6);
        float minX = x + 3.0f;
        float maxX = x + w - knobD - 3.0f;
        float knobX = minX + (maxX - minX) * p;
        int knobY = y + (h - knobD) / 2;
        drawCircle(ctx, knobX + knobD * 0.5f, knobY + knobD * 0.5f, knobD * 0.55f,
                blendArgb(theme.textMuted, 0xFFFFFFFF, p));
    }

    public static void drawFlatCheckbox(DrawContext ctx, int x, int y, int size, boolean checked,
                                        boolean hovered, UITheme.StudioTheme theme) {
        int activeCol = UITheme.effectiveAccentPrimary(theme);
        int bg = checked ? activeCol : theme.fieldBg;
        int cr = Math.max(2, UITheme.controlCornerRadius());
        fillRoundedRect(ctx, x, y, size, size, cr, bg);
        if (!checked) {
            strokeRoundedRect(ctx, x, y, size, size, cr, 1.0f, hovered ? theme.textMuted : theme.buttonHover);
        }
        if (checked) {
            drawIcon(ctx, Icon.CHECK, x + 2.0f, y + 2.0f, size - 4.0f, 0xFFFFFFFF);
        }
    }

    public static void drawIcon(DrawContext ctx, Icon icon, float x, float y, float size, int argb) {
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        float cx = x + size * 0.5f;
        float cy = y + size * 0.5f;
        float r = size * 0.36f;

        switch (icon) {
            case CHEVRON_DOWN -> {
                emitThickLine(vc, mat, cx - r, cy - r * 0.35f, cx, cy + r * 0.5f, 0.5f, argb);
                emitThickLine(vc, mat, cx, cy + r * 0.5f, cx + r, cy - r * 0.35f, 0.5f, argb);
            }
            case CHEVRON_RIGHT -> {
                emitThickLine(vc, mat, cx - r * 0.35f, cy - r, cx + r * 0.5f, cy, 0.5f, argb);
                emitThickLine(vc, mat, cx + r * 0.5f, cy, cx - r * 0.35f, cy + r, 0.5f, argb);
            }
            case CHEVRON_LEFT -> {
                emitThickLine(vc, mat, cx + r * 0.35f, cy - r, cx - r * 0.5f, cy, 0.5f, argb);
                emitThickLine(vc, mat, cx - r * 0.5f, cy, cx + r * 0.35f, cy + r, 0.5f, argb);
            }
            case CLOSE -> {
                emitThickLine(vc, mat, cx - r, cy - r, cx + r, cy + r, 0.5f, argb);
                emitThickLine(vc, mat, cx + r, cy - r, cx - r, cy + r, 0.5f, argb);
            }
            case PLUS -> {
                emitThickLine(vc, mat, cx - r, cy, cx + r, cy, 0.5f, argb);
                emitThickLine(vc, mat, cx, cy - r, cx, cy + r, 0.5f, argb);
            }
            case MINUS -> emitThickLine(vc, mat, cx - r, cy, cx + r, cy, 0.5f, argb);
            case CHECK -> {
                emitThickLine(vc, mat, cx - r * 0.9f, cy + r * 0.1f, cx - r * 0.15f, cy + r * 0.8f, 0.5f, argb);
                emitThickLine(vc, mat, cx - r * 0.15f, cy + r * 0.8f, cx + r * 0.95f, cy - r * 0.65f, 0.5f, argb);
            }
            case PLAY -> {
                float lx = cx - r * 0.5f;
                float rx = cx + r * 0.8f;
                float ty = cy - r * 0.85f;
                float by = cy + r * 0.85f;
                vc.vertex(mat, lx, ty, 0f).color(argb);
                vc.vertex(mat, lx, by, 0f).color(argb);
                vc.vertex(mat, rx, cy, 0f).color(argb);
                vc.vertex(mat, rx, cy, 0f).color(argb);
            }
            case SEARCH -> {
                float sr = r * 0.7f;
                emitCircleRing(vc, mat, cx - r * 0.15f, cy - r * 0.15f, Math.max(0.4f, sr - 1.2f), sr, argb);
                emitThickLine(vc, mat, cx + r * 0.3f, cy + r * 0.3f, cx + r, cy + r, 0.8f, argb);
            }
            case FOLDER -> {
                float x0 = x + size * 0.14f, x1 = x + size * 0.86f;
                float y0 = y + size * 0.24f, y1 = y + size * 0.80f;
                emitQuad(vc, mat, x0, y0, x + size * 0.48f, y0 + size * 0.14f, argb);
                emitQuad(vc, mat, x0, y0 + size * 0.12f, x1, y1, argb);
            }
            case SAVE -> {
                float x0 = x + size * 0.18f, x1 = x + size * 0.82f;
                float y0 = y + size * 0.18f, y1 = y + size * 0.82f;
                emitQuad(vc, mat, x0, y0, x1, y0 + 1.2f, argb);
                emitQuad(vc, mat, x0, y1 - 1.2f, x1, y1, argb);
                emitQuad(vc, mat, x0, y0, x0 + 1.2f, y1, argb);
                emitQuad(vc, mat, x1 - 1.2f, y0, x1, y1, argb);
                emitQuad(vc, mat, x0 + size * 0.16f, y0 + size * 0.08f, x1 - size * 0.16f, y0 + size * 0.28f, argb);
            }
            case EYE -> {
                emitThickLine(vc, mat, x + size * 0.14f, cy, cx, cy - r * 0.72f, 0.65f, argb);
                emitThickLine(vc, mat, cx, cy - r * 0.72f, x + size * 0.86f, cy, 0.65f, argb);
                emitThickLine(vc, mat, x + size * 0.14f, cy, cx, cy + r * 0.72f, 0.65f, argb);
                emitThickLine(vc, mat, cx, cy + r * 0.72f, x + size * 0.86f, cy, 0.65f, argb);
                emitCircleRing(vc, mat, cx, cy, 0.0f, r * 0.36f, argb);
            }
            case SETTINGS -> {
                emitCircleRing(vc, mat, cx, cy, Math.max(0.8f, r * 0.45f), r * 0.82f, argb);
                for (int i = 0; i < 4; i++) {
                    double a = i * Math.PI * 0.25;
                    float dx = (float) Math.cos(a) * r * 1.05f;
                    float dy = (float) Math.sin(a) * r * 1.05f;
                    emitThickLine(vc, mat, cx - dx, cy - dy, cx + dx, cy + dy, 0.75f, argb);
                }
                emitCircleRing(vc, mat, cx, cy, 0.0f, r * 0.32f, 0xFF202024);
            }
            case BOLT -> {
                emitThickLine(vc, mat, cx + r * 0.25f, cy - r, cx - r * 0.35f, cy + r * 0.05f, 0.85f, argb);
                emitThickLine(vc, mat, cx - r * 0.35f, cy + r * 0.05f, cx + r * 0.35f, cy + r * 0.05f, 0.75f, argb);
                emitThickLine(vc, mat, cx + r * 0.35f, cy + r * 0.05f, cx - r * 0.2f, cy + r, 0.85f, argb);
            }
            case CODE -> {
                emitThickLine(vc, mat, cx - r * 0.35f, cy - r * 0.65f, cx - r * 0.95f, cy, 0.68f, argb);
                emitThickLine(vc, mat, cx - r * 0.95f, cy, cx - r * 0.35f, cy + r * 0.65f, 0.68f, argb);
                emitThickLine(vc, mat, cx + r * 0.35f, cy - r * 0.65f, cx + r * 0.95f, cy, 0.68f, argb);
                emitThickLine(vc, mat, cx + r * 0.95f, cy, cx + r * 0.35f, cy + r * 0.65f, 0.68f, argb);
            }
            case FIT -> {
                float x0 = x + size * 0.16f, x1 = x + size * 0.84f;
                float y0 = y + size * 0.16f, y1 = y + size * 0.84f;
                float arm = size * 0.22f;
                emitQuad(vc, mat, x0, y0, x0 + arm, y0 + 1.2f, argb);
                emitQuad(vc, mat, x0, y0, x0 + 1.2f, y0 + arm, argb);
                emitQuad(vc, mat, x1 - arm, y0, x1, y0 + 1.2f, argb);
                emitQuad(vc, mat, x1 - 1.2f, y0, x1, y0 + arm, argb);
                emitQuad(vc, mat, x0, y1 - 1.2f, x0 + arm, y1, argb);
                emitQuad(vc, mat, x0, y1 - arm, x0 + 1.2f, y1, argb);
                emitQuad(vc, mat, x1 - arm, y1 - 1.2f, x1, y1, argb);
                emitQuad(vc, mat, x1 - 1.2f, y1 - arm, x1, y1, argb);
            }
            case RESET -> {
                float sr = r * 0.85f;
                emitThickLine(vc, mat, cx - sr, cy, cx - sr * 0.5f, cy - sr * 0.7f, 0.7f, argb);
                emitThickLine(vc, mat, cx - sr * 0.5f, cy - sr * 0.7f, cx + sr * 0.5f, cy - sr * 0.7f, 0.7f, argb);
                emitThickLine(vc, mat, cx + sr * 0.5f, cy - sr * 0.7f, cx + sr * 0.8f, cy + sr * 0.3f, 0.7f, argb);
                emitThickLine(vc, mat, cx + sr * 0.8f, cy + sr * 0.3f, cx - sr * 0.2f, cy + sr * 0.8f, 0.7f, argb);
                emitThickLine(vc, mat, cx - sr, cy, cx - sr * 0.35f, cy - sr * 0.1f, 0.7f, argb);
            }
            case PANEL_LEFT -> {
                float x0 = x + size * 0.16f, x1 = x + size * 0.84f;
                float y0 = y + size * 0.20f, y1 = y + size * 0.80f;
                emitQuad(vc, mat, x0, y0, x + size * 0.42f, y1, argb);
                emitQuad(vc, mat, x0, y0, x1, y0 + 1.0f, argb);
                emitQuad(vc, mat, x0, y1 - 1.0f, x1, y1, argb);
                emitQuad(vc, mat, x1 - 1.0f, y0, x1, y1, argb);
            }
            case PANEL_RIGHT -> {
                float x0 = x + size * 0.16f, x1 = x + size * 0.84f;
                float y0 = y + size * 0.20f, y1 = y + size * 0.80f;
                emitQuad(vc, mat, x + size * 0.58f, y0, x1, y1, argb);
                emitQuad(vc, mat, x0, y0, x1, y0 + 1.0f, argb);
                emitQuad(vc, mat, x0, y1 - 1.0f, x1, y1, argb);
                emitQuad(vc, mat, x0, y0, x0 + 1.0f, y1, argb);
            }
            case LIST -> {
                for (int i = 0; i < 3; i++) {
                    float ly = y + size * (0.24f + i * 0.26f);
                    emitQuad(vc, mat, x + size * 0.14f, ly - 0.5f, x + size * 0.26f, ly + 0.5f, argb);
                    emitQuad(vc, mat, x + size * 0.36f, ly - 0.5f, x + size * 0.86f, ly + 0.5f, argb);
                }
            }
            case EXPORT -> {
                emitThickLine(vc, mat, cx, y + size * 0.64f, cx, y + size * 0.16f, 0.6f, argb);
                emitThickLine(vc, mat, cx - r * 0.55f, y + size * 0.36f, cx, y + size * 0.14f, 0.6f, argb);
                emitThickLine(vc, mat, cx, y + size * 0.14f, cx + r * 0.55f, y + size * 0.36f, 0.6f, argb);
                emitQuad(vc, mat, x + size * 0.16f, y + size * 0.58f, x + size * 0.26f, y + size * 0.86f, argb);
                emitQuad(vc, mat, x + size * 0.74f, y + size * 0.58f, x + size * 0.84f, y + size * 0.86f, argb);
                emitQuad(vc, mat, x + size * 0.16f, y + size * 0.77f, x + size * 0.84f, y + size * 0.86f, argb);
            }
            case LAYOUT -> {
                float lx0 = x + size * 0.14f, lx1 = x + size * 0.44f;
                float rx0 = x + size * 0.58f, rx1 = x + size * 0.88f;
                emitQuad(vc, mat, lx0, y + size * 0.16f, lx1, y + size * 0.42f, argb);
                emitQuad(vc, mat, lx0, y + size * 0.58f, lx1, y + size * 0.84f, argb);
                emitQuad(vc, mat, rx0, y + size * 0.36f, rx1, y + size * 0.64f, argb);
                emitThickLine(vc, mat, lx1, y + size * 0.29f, rx0, cy, 0.65f, argb);
                emitThickLine(vc, mat, lx1, y + size * 0.71f, rx0, cy, 0.65f, argb);
            }
            case BUG -> {
                float bw = size * 0.24f;
                float topY = y + size * 0.30f;
                float botY = y + size * 0.86f;
                emitQuad(vc, mat, cx - bw, topY, cx + bw, botY, argb);
                emitQuad(vc, mat, cx - bw * 0.7f, y + size * 0.17f, cx + bw * 0.7f, topY, argb);
                // Antennae & 6 legs
                emitThickLine(vc, mat, cx - bw * 0.45f, y + size * 0.18f, cx - size * 0.28f, y + size * 0.05f, 0.55f, argb);
                emitThickLine(vc, mat, cx + bw * 0.45f, y + size * 0.18f, cx + size * 0.28f, y + size * 0.05f, 0.55f, argb);
                emitThickLine(vc, mat, cx - bw, y + size * 0.42f, cx - size * 0.44f, y + size * 0.32f, 0.55f, argb);
                emitThickLine(vc, mat, cx + bw, y + size * 0.42f, cx + size * 0.44f, y + size * 0.32f, 0.55f, argb);
                emitThickLine(vc, mat, cx - bw, y + size * 0.58f, cx - size * 0.46f, y + size * 0.58f, 0.55f, argb);
                emitThickLine(vc, mat, cx + bw, y + size * 0.58f, cx + size * 0.46f, y + size * 0.58f, 0.55f, argb);
                emitThickLine(vc, mat, cx - bw, y + size * 0.74f, cx - size * 0.44f, y + size * 0.88f, 0.55f, argb);
                emitThickLine(vc, mat, cx + bw, y + size * 0.74f, cx + size * 0.44f, y + size * 0.88f, 0.55f, argb);
            }
        }
    }

    // --- Typography Helpers (Always TTF Studio Font) ---

    public static void drawScaledText(DrawContext ctx, TextRenderer tr, Text text,
                                      int x, int y, float scale, int color, boolean shadow) {
        if (text == null) return;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x, y, 0.0f);
        ctx.getMatrices().scale(scale, scale, 1.0f);
        ctx.drawText(tr, text, 0, 0, color, shadow);
        ctx.getMatrices().pop();
    }

    /** Shortens a label with an ellipsis, measured in its own font rather than the vanilla one. */
    public static Text fitStyled(TextRenderer tr, String raw, int maxW, Style style) {
        Text full = Text.literal(raw).setStyle(style);
        if (tr.getWidth(full) <= maxW) return full;
        int end = raw.length() - 1;
        while (end > 1 && tr.getWidth(Text.literal(raw.substring(0, end).stripTrailing() + "\u2026").setStyle(style)) > maxW) {
            end--;
        }
        return Text.literal(raw.substring(0, Math.max(0, end)).stripTrailing() + "\u2026").setStyle(style);
    }

    public static int scaleAlpha(int argb, float factor) {
        float c = Math.max(0.0f, Math.min(1.0f, factor));
        int a = (argb >>> 24) & 0xFF;
        int scaled = Math.max(0, Math.min(255, Math.round(a * c)));
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }

    public static int withAlpha(int argb, int alpha0to255) {
        return (clampByte(alpha0to255) << 24) | (argb & 0x00FFFFFF);
    }

    public static int blendArgb(int a, int b, float t) {
        float c = Math.max(0.0f, Math.min(1.0f, t));
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        int ra = Math.round(aa + (ba - aa) * c);
        int rr = Math.round(ar + (br - ar) * c);
        int rg = Math.round(ag + (bg - ag) * c);
        int rb = Math.round(ab + (bb - ab) * c);
        return (ra << 24) | (rr << 16) | (rg << 8) | rb;
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    // --- Low-Level Batched Vertex Helpers ---

    private static void emitRibbon(VertexConsumer vc, Matrix4f mat,
                                   float[] px, float[] py, float[] nx, float[] ny, int count,
                                   float halfW, int argb) {
        for (int i = 0; i < count - 1; i++) {
            float ax0 = px[i] - nx[i] * halfW, ay0 = py[i] - ny[i] * halfW;
            float ax1 = px[i] + nx[i] * halfW, ay1 = py[i] + ny[i] * halfW;
            float bx1 = px[i + 1] + nx[i + 1] * halfW, by1 = py[i + 1] + ny[i + 1] * halfW;
            float bx0 = px[i + 1] - nx[i + 1] * halfW, by0 = py[i + 1] - ny[i + 1] * halfW;

            vc.vertex(mat, ax0, ay0, 0f).color(argb);
            vc.vertex(mat, ax1, ay1, 0f).color(argb);
            vc.vertex(mat, bx1, by1, 0f).color(argb);
            vc.vertex(mat, bx0, by0, 0f).color(argb);
        }
    }

    private static void emitThickLine(VertexConsumer vc, Matrix4f mat,
                                      float x1, float y1, float x2, float y2, float halfW, int argb) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = (float) Math.hypot(dx, dy);
        if (len < 0.001f) return;
        float nx = (-dy / len) * halfW;
        float ny = (dx / len) * halfW;
        vc.vertex(mat, x1 - nx, y1 - ny, 0f).color(argb);
        vc.vertex(mat, x1 + nx, y1 + ny, 0f).color(argb);
        vc.vertex(mat, x2 + nx, y2 + ny, 0f).color(argb);
        vc.vertex(mat, x2 - nx, y2 - ny, 0f).color(argb);
    }

    private static void fillQuadrantFan(VertexConsumer vc, Matrix4f mat,
                                        float cx, float cy, float r,
                                        int signX, int signY, boolean swapAxes, int argb) {
        strokeQuadrant(vc, mat, cx, cy, 0.0f, r, signX, signY, swapAxes, argb);
    }

    private static void strokeQuadrant(VertexConsumer vc, Matrix4f mat,
                                       float cx, float cy, float rIn, float rOut,
                                       int signX, int signY, boolean swapAxes, int argb) {
        // Quadrant spans in CCW screen winding; signX/signY with optional sin/cos swap spans all 4 quadrants.
        for (int i = 0; i < 6; i++) {
            float a0 = swapAxes ? SIN_6[i] : COS_6[i];
            float b0 = swapAxes ? COS_6[i] : SIN_6[i];
            float a1 = swapAxes ? SIN_6[i + 1] : COS_6[i + 1];
            float b1 = swapAxes ? COS_6[i + 1] : SIN_6[i + 1];

            float cx0 = a0 * signX, cy0 = b0 * signY;
            float cx1 = a1 * signX, cy1 = b1 * signY;
            if ((cx0 * cy1 - cy0 * cx1) > 0) {
                emitQuadRing(vc, mat, cx, cy, rIn, rOut, cx0, cy0, cx1, cy1, argb);
            } else {
                emitQuadRing(vc, mat, cx, cy, rIn, rOut, cx1, cy1, cx0, cy0, argb);
            }
        }
    }

    private static void emitCircleRing(VertexConsumer vc, Matrix4f mat, float cx, float cy, float rIn, float rOut, int argb) {
        for (int i = 0; i < 16; i++) {
            emitQuadRing(vc, mat, cx, cy, rIn, rOut, COS_16[i], SIN_16[i], COS_16[i + 1], SIN_16[i + 1], argb);
        }
    }

    private static void emitQuadRing(VertexConsumer vc, Matrix4f mat, float cx, float cy,
                                     float rIn, float rOut,
                                     float c0, float s0, float c1, float s1, int argb) {
        vc.vertex(mat, cx + c0 * rOut, cy + s0 * rOut, 0f).color(argb);
        vc.vertex(mat, cx + c0 * rIn, cy + s0 * rIn, 0f).color(argb);
        vc.vertex(mat, cx + c1 * rIn, cy + s1 * rIn, 0f).color(argb);
        vc.vertex(mat, cx + c1 * rOut, cy + s1 * rOut, 0f).color(argb);
    }

    private static void emitQuad(VertexConsumer vc, Matrix4f mat, float x1, float y1, float x2, float y2, int argb) {
        vc.vertex(mat, x1, y1, 0f).color(argb);
        vc.vertex(mat, x1, y2, 0f).color(argb);
        vc.vertex(mat, x2, y2, 0f).color(argb);
        vc.vertex(mat, x2, y1, 0f).color(argb);
    }
}
