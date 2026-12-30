/*
 * Modified with the assistance of an AI (Claude): interface redesign.
 * Original implementation, architecture and source: https://github.com/CameleonGamer/Ambiantica
 */
package com.ambiantica.ui.widget;

import com.ambiantica.ui.DrawUtils;
import com.ambiantica.ui.UITheme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

/**
 * Flat Blender-style button extending ClickableWidget (zero bevel, zero vanilla textures, TTF font).
 */
public class BlenderButtonWidget extends ClickableWidget {

    private Runnable onPress;
    private DrawUtils.Icon icon;
    private int customBaseBg = 0;
    private int customBorder = 0;
    private int customTextCol = 0;
    private boolean activeHighlight = false;
    private Text trimmedCache;
    private String lastMsgKey;
    private int lastTrimW = -1;

    public BlenderButtonWidget(int x, int y, int width, int height, Text label, Runnable onPress) {
        super(x, y, width, height, label);
        this.onPress = onPress;
    }

    public BlenderButtonWidget setIcon(DrawUtils.Icon icon) {
        this.icon = icon;
        return this;
    }

    public BlenderButtonWidget setColors(int baseBg, int border, int textCol) {
        this.customBaseBg = baseBg;
        this.customBorder = border;
        this.customTextCol = textCol;
        return this;
    }

    public BlenderButtonWidget setActiveHighlight(boolean activeHighlight) {
        this.activeHighlight = activeHighlight;
        return this;
    }

    public void configure(int x, int y, int width, int height, Text label, Runnable onPress) {
        this.setX(x);
        this.setY(y);
        this.setWidth(width);
        this.setHeight(height);
        this.setMessage(label);
        this.onPress = onPress;
    }

    @Override
    protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
        UITheme.StudioTheme theme = UITheme.current();
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        int baseBg = customBaseBg != 0 ? customBaseBg : (activeHighlight ? theme.accentPrimary : theme.buttonBg);
        int bg = isHovered() ? DrawUtils.blendArgb(baseBg, theme.buttonHover, 0.72f) : baseBg;
        int border = customBorder != 0
                ? (isHovered() ? DrawUtils.blendArgb(customBorder, 0xFFFFFFFF, 0.25f) : customBorder)
                : (isHovered() ? theme.accentHighlight : (activeHighlight ? theme.accentHighlight : theme.borderColor));
        int txtCol = customTextCol != 0 ? customTextCol
                : (activeHighlight ? 0xFFFFFFFF : (isHovered() ? theme.textBright : theme.textPrimary));

        DrawUtils.fillRoundedRect(context, x, y, w, h, UITheme.CONTROL_CORNER_RADIUS, bg);
        DrawUtils.strokeRoundedRect(context, x, y, w, h, UITheme.CONTROL_CORNER_RADIUS, 1.0f, border);

        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int iconReserve = icon != null ? 14 : 0;
        String msgStr = getMessage().getString();
        boolean hasLabel = !msgStr.isEmpty();

        if (icon != null && !hasLabel) {
            DrawUtils.drawIcon(context, icon, x + (w - 10.0f) * 0.5f, y + (h - 10.0f) * 0.5f, 10.0f, txtCol);
            return;
        }

        int maxTextW = Math.max(8, w - 8 - iconReserve);
        if (trimmedCache == null || !msgStr.equals(lastMsgKey) || lastTrimW != maxTextW) {
            lastMsgKey = msgStr;
            lastTrimW = maxTextW;
            trimmedCache = Text.literal(tr.trimToWidth(msgStr, maxTextW)).setStyle(UITheme.studioStyle());
        }
        int tw = tr.getWidth(trimmedCache);
        int contentW = tw + iconReserve;
        int startX = x + Math.max(4, (w - contentW) / 2);
        if (icon != null) {
            DrawUtils.drawIcon(context, icon, startX, y + (h - 10.0f) * 0.5f, 10.0f, txtCol);
            startX += 13;
        }
        context.drawText(tr, trimmedCache, startX, y + (h - 8) / 2, txtCol, false);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (onPress != null) onPress.run();
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
