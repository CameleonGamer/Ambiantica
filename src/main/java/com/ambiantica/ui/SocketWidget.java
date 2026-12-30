/*
 * Modified with the assistance of an AI (Claude): interface redesign.
 * Original implementation, architecture and source: https://github.com/CameleonGamer/Ambiantica
 */
package com.ambiantica.ui;

import com.ambiantica.core.graph.Pin;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

/**
 * Cached Blender-style socket widget (~8 px circle on node left/right edge + data-type color + label).
 */
public final class SocketWidget {

    private final Pin pin;
    private Text cachedLabel;
    private int cachedMaxLogicalWidth = -1;
    private String cachedPinName = null;
    private Style cachedStyle = null;

    // Last rendered screen coordinates (updated during draw)
    private float lastScreenX;
    private float lastScreenY;
    private float lastRadius = UITheme.PIN_RADIUS;

    public SocketWidget(Pin pin) {
        this.pin = pin;
    }

    public Pin getPin() {
        return pin;
    }

    public float getLastScreenX() {
        return lastScreenX;
    }

    public float getLastScreenY() {
        return lastScreenY;
    }

    public void render(DrawContext ctx, TextRenderer tr,
                       double nodeScreenX, double nodeScreenY,
                       double displayW, double displayH, float zoom, float textScale,
                       int maxLabelLogicalW, boolean collapsed,
                       int mouseX, int mouseY, Pin activeDragPin, UITheme.StudioTheme theme) {
        render(ctx, tr, nodeScreenX, nodeScreenY, displayW, displayH, zoom, textScale,
                maxLabelLogicalW, collapsed, mouseX, mouseY, activeDragPin, null, theme);
    }

    public void render(DrawContext ctx, TextRenderer tr,
                       double nodeScreenX, double nodeScreenY,
                       double displayW, double displayH, float zoom, float textScale,
                       int maxLabelLogicalW, boolean collapsed,
                       int mouseX, int mouseY, Pin activeDragPin, Pin snapTargetPin, UITheme.StudioTheme theme) {
        float rad = Math.max(1.5f, UITheme.PIN_RADIUS * zoom);
        float cx = (float) (pin.isInput() ? nodeScreenX : (nodeScreenX + displayW * zoom));
        float cy = (float) (nodeScreenY + pin.getParentNode().getPinLocalY(pin) * zoom);
        this.lastScreenX = cx;
        this.lastScreenY = cy;
        this.lastRadius = rad;

        boolean snapped = snapTargetPin == pin;
        boolean hovered = Math.hypot(mouseX - cx, mouseY - cy) <= Math.max(7.0f, rad + 3.5f);
        boolean compatible = activeDragPin != null && NodeGraphCanvas.isWireCompatible(activeDragPin, pin);

        if (snapped) {
            DrawUtils.strokeCircle(ctx, cx, cy, rad + 3.6f, 1.8f, 0xFFFFFFFF);
        } else if (compatible) {
            DrawUtils.strokeCircle(ctx, cx, cy, rad + 2.6f, 1.2f, 0xCCFFFFFF);
        } else if (hovered) {
            int hoverRing = (activeDragPin != null && activeDragPin != pin) ? 0xCCEF4444 : 0x88FFFFFF;
            DrawUtils.strokeCircle(ctx, cx, cy, rad + 2.8f, 1.3f, hoverRing);
        }
        DrawUtils.drawCircle(ctx, cx, cy, rad + 1.0f, 0xEE121214);
        DrawUtils.drawCircle(ctx, cx, cy, rad, pin.getType().getColorRgba());

        if (!collapsed && maxLabelLogicalW >= 12) {
            Text lbl = getTrimmedLabel(tr, maxLabelLogicalW, UITheme.canvasStyle(textScale));
            int textY = Math.round(cy - 4.0f * textScale);
            if (pin.isInput()) {
                DrawUtils.drawScaledText(ctx, tr, lbl, Math.round(cx + rad + 5.0f), textY, textScale, theme.textPrimary, false);
            } else {
                int logicalW = tr.getWidth(lbl);
                int screenW = Math.round(logicalW * textScale);
                DrawUtils.drawScaledText(ctx, tr, lbl, Math.round(cx - rad - screenW - 5.0f), textY, textScale, theme.textPrimary, false);
            }
        }
    }

    public boolean hitTest(double mouseX, double mouseY) {
        return Math.hypot(mouseX - lastScreenX, mouseY - lastScreenY) <= Math.max(8.0f, lastRadius + 4.0f);
    }

    private Text getTrimmedLabel(TextRenderer tr, int maxLogicalW, Style style) {
        String name = pin.getName();
        if (cachedLabel == null || !name.equals(cachedPinName) || cachedMaxLogicalWidth != maxLogicalW || cachedStyle != style) {
            cachedStyle = style;
            cachedPinName = name;
            cachedMaxLogicalWidth = maxLogicalW;
            cachedLabel = DrawUtils.fitStyled(tr, name, maxLogicalW, style);
        }
        return cachedLabel;
    }
}
