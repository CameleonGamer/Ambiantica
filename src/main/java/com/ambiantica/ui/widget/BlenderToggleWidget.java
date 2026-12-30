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
 * Flat Blender-style toggle switch or checkbox widget (zero vanilla textures).
 */
public class BlenderToggleWidget extends ClickableWidget {

    private boolean checked;
    private boolean checkboxStyle;
    private Runnable onToggle;

    public BlenderToggleWidget(int x, int y, int width, int height, Text label, boolean checked, boolean checkboxStyle, Runnable onToggle) {
        super(x, y, width, height, label);
        this.checked = checked;
        this.checkboxStyle = checkboxStyle;
        this.onToggle = onToggle;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
    }

    public boolean isChecked() {
        return checked;
    }

    @Override
    protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
        UITheme.StudioTheme theme = UITheme.current();
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;

        if (checkboxStyle) {
            int boxSize = Math.min(13, h - 4);
            DrawUtils.drawFlatCheckbox(context, x + 2, y + (h - boxSize) / 2, boxSize, checked, isHovered(), theme);
            String trimmed = tr.trimToWidth(getMessage().getString(), Math.max(8, w - boxSize - 12));
            context.drawText(tr, Text.literal(trimmed).setStyle(UITheme.studioStyle()),
                    x + boxSize + 8, y + (h - 8) / 2, isHovered() ? theme.textBright : theme.textPrimary, false);
        } else {
            int swW = 32, swH = 16;
            int swX = x + w - swW - 2;
            int swY = y + (h - swH) / 2;
            String trimmed = tr.trimToWidth(getMessage().getString(), Math.max(8, w - swW - 10));
            context.drawText(tr, Text.literal(trimmed).setStyle(UITheme.studioStyle()),
                    x + 2, y + (h - 8) / 2, isHovered() ? theme.textBright : theme.textPrimary, false);
            DrawUtils.drawToggleSwitch(context, swX, swY, swW, swH, checked, isHovered(), theme);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (onToggle != null) onToggle.run();
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
