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

import java.util.function.IntConsumer;

/**
 * Flat Blender-style selector widget with chevron (zero vanilla button chrome).
 */
public class BlenderDropdownWidget extends ClickableWidget {

    private String[] displayLabels;
    private int selectedIndex;
    private IntConsumer onSelectIndex;
    private Text cachedLabel;
    private int cachedIndex = -1;
    private int cachedW = -1;

    public BlenderDropdownWidget(int x, int y, int width, int height,
                                 String[] displayLabels, int selectedIndex, IntConsumer onSelectIndex) {
        super(x, y, width, height, Text.empty());
        this.displayLabels = displayLabels;
        this.selectedIndex = Math.max(0, Math.min(displayLabels.length - 1, selectedIndex));
        this.onSelectIndex = onSelectIndex;
    }

    public void setSelectedIndex(int idx) {
        if (displayLabels.length == 0) return;
        this.selectedIndex = Math.max(0, Math.min(displayLabels.length - 1, idx));
        this.cachedIndex = -1;
    }

    @Override
    protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
        UITheme.StudioTheme theme = UITheme.current();
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hov = isHovered();

        DrawUtils.fillRoundedRect(context, x, y, w, h, UITheme.CONTROL_CORNER_RADIUS,
                hov ? theme.buttonHover : theme.buttonBg);
        DrawUtils.strokeRoundedRect(context, x, y, w, h, UITheme.CONTROL_CORNER_RADIUS, 1.0f,
                hov ? theme.accentHighlight : theme.borderColor);

        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        String current = (displayLabels.length > 0 && selectedIndex < displayLabels.length) ? displayLabels[selectedIndex] : "";
        int maxW = Math.max(12, w - 22);
        if (cachedLabel == null || cachedIndex != selectedIndex || cachedW != maxW) {
            cachedIndex = selectedIndex;
            cachedW = maxW;
            cachedLabel = Text.literal(tr.trimToWidth(current, maxW)).setStyle(UITheme.studioStyle());
        }
        context.drawText(tr, cachedLabel, x + 7, y + (h - 8) / 2, hov ? theme.textBright : theme.textPrimary, false);
        DrawUtils.drawIcon(context, DrawUtils.Icon.CHEVRON_DOWN, x + w - 13.0f, y + (h - 8.0f) * 0.5f, 8.0f, theme.textMuted);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (displayLabels.length == 0) return;
        int next = (selectedIndex + 1) % displayLabels.length;
        setSelectedIndex(next);
        if (onSelectIndex != null) onSelectIndex.accept(next);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
