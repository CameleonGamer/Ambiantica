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

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Blender Shader Editor unified capsule slider: proportional colored fill,
 * left-aligned label, right-aligned numeric value, hover < > step arrows, and click-to-type numeric mode.
 */
public class BlenderSliderWidget extends ClickableWidget {

    private float min;
    private float max;
    private float step;
    private float value;
    private int fillColor;
    private boolean dragging = false;
    private boolean editingNumeric = false;
    private String numericBuffer = "";
    private Text labelText;
    private Text valueText;
    private float lastFormattedValue = Float.NaN;
    private float lastStep = Float.NaN;

    private Consumer<Float> onLiveUpdate;
    private Consumer<Float> onCommit;

    public BlenderSliderWidget(int x, int y, int width, int height, String label,
                               float min, float max, float step, float value, int fillColor,
                               Consumer<Float> onLiveUpdate, Consumer<Float> onCommit) {
        super(x, y, width, height, Text.literal(label).setStyle(UITheme.studioStyle()));
        this.min = min;
        this.max = max;
        this.step = step;
        this.value = value;
        this.fillColor = fillColor;
        this.labelText = getMessage();
        this.onLiveUpdate = onLiveUpdate;
        this.onCommit = onCommit;
    }

    public void setValue(float value) {
        this.value = value;
    }

    public float getValue() {
        return value;
    }

    public boolean isEditingNumeric() {
        return editingNumeric;
    }

    public void cancelNumericEdit() {
        editingNumeric = false;
        numericBuffer = "";
    }

    public void commitNumericEdit(boolean clamp) {
        if (!editingNumeric) return;
        try {
            float parsed = Float.parseFloat(numericBuffer.trim().replace(',', '.'));
            if (!Float.isNaN(parsed) && !Float.isInfinite(parsed)) {
                float finalVal = clamp ? Math.max(min, Math.min(max, parsed)) : parsed;
                this.value = finalVal;
                if (onCommit != null) onCommit.accept(finalVal);
            }
        } catch (NumberFormatException ignored) {
        }
        editingNumeric = false;
        numericBuffer = "";
    }

    @Override
    protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
        UITheme.StudioTheme theme = UITheme.current();
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hov = isHovered();

        DrawUtils.fillRoundedRect(context, x, y, w, h, UITheme.CONTROL_CORNER_RADIUS,
                hov ? theme.buttonHover : theme.sliderTrack);

        float span = Math.max(0.0001f, max - min);
        float ratio = Math.max(0.0f, Math.min(1.0f, (value - min) / span));
        int fillW = Math.round((w - 2) * ratio);
        int activeFill = fillColor != 0 ? fillColor : theme.accentPrimary;
        if (fillW >= 3) {
            DrawUtils.fillRoundedRect(context, x + 1, y + 1, fillW, h - 2, UITheme.CONTROL_CORNER_RADIUS - 1,
                    hov ? DrawUtils.blendArgb(activeFill, 0xFFFFFFFF, 0.14f) : activeFill);
        }
        DrawUtils.strokeRoundedRect(context, x, y, w, h, UITheme.CONTROL_CORNER_RADIUS, 1.0f,
                editingNumeric || hov ? theme.accentHighlight : theme.borderColor);

        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        if (editingNumeric) {
            boolean blink = ((System.currentTimeMillis() / 450L) % 2L) == 0L;
            String shown = numericBuffer + (blink ? "|" : "");
            DrawUtils.fillRoundedRect(context, x + 2, y + 2, w - 4, h - 4, 2, theme.fieldBg);
            context.drawText(tr, Text.literal(tr.trimToWidth(shown, w - 10)).setStyle(UITheme.studioStyle()),
                    x + 6, y + (h - 8) / 2, theme.textBright, false);
            return;
        }

        if (hov) {
            DrawUtils.drawIcon(context, DrawUtils.Icon.CHEVRON_LEFT, x + 3.0f, y + (h - 8.0f) * 0.5f, 8.0f, theme.textBright);
            DrawUtils.drawIcon(context, DrawUtils.Icon.CHEVRON_RIGHT, x + w - 11.0f, y + (h - 8.0f) * 0.5f, 8.0f, theme.textBright);
        }

        if (valueText == null || Float.compare(value, lastFormattedValue) != 0 || Float.compare(step, lastStep) != 0) {
            lastFormattedValue = value;
            lastStep = step;
            String fmt = step < 0.01f ? "%.3f" : "%.2f";
            valueText = Text.literal(String.format(Locale.US, fmt, value)).setStyle(UITheme.studioStyle());
        }

        int leftPad = hov ? 13 : 6;
        int rightPad = hov ? 12 : 6;
        int valW = tr.getWidth(valueText);
        if (!labelText.getString().isEmpty()) {
            int maxLbl = Math.max(12, w - leftPad - rightPad - valW - 6);
            Text clippedLbl = tr.getWidth(labelText) <= maxLbl
                    ? labelText
                    : Text.literal(tr.trimToWidth(labelText.getString(), maxLbl)).setStyle(UITheme.studioStyle());
            context.drawText(tr, clippedLbl, x + leftPad, y + (h - 8) / 2, theme.textBright, false);
        }
        context.drawText(tr, valueText, x + w - rightPad - valW, y + (h - 8) / 2, theme.textBright, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!active || !visible || !isMouseOver(mouseX, mouseY) || button != 0) return false;
        int x = getX(), w = getWidth();
        if (mouseX <= x + 13) {
            float next = Math.max(min, value - step);
            value = next;
            if (onCommit != null) onCommit.accept(next);
            return true;
        }
        if (mouseX >= x + w - 13) {
            float next = Math.min(max, value + step);
            value = next;
            if (onCommit != null) onCommit.accept(next);
            return true;
        }
        if (mouseX >= x + w - 58 && mouseX <= x + w - 13) {
            editingNumeric = true;
            String fmt = step < 0.01f ? "%.3f" : "%.2f";
            numericBuffer = String.format(Locale.US, fmt, value);
            return true;
        }
        dragging = true;
        updateFromPointer(mouseX);
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (!dragging || button != 0) return false;
        updateFromPointer(mouseX);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging && button == 0) {
            dragging = false;
            if (onCommit != null) onCommit.accept(value);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!editingNumeric) return false;
        if (keyCode == 256) {
            cancelNumericEdit();
            return true;
        }
        if (keyCode == 257 || keyCode == 335) {
            commitNumericEdit(false);
            return true;
        }
        if (keyCode == 259 && !numericBuffer.isEmpty()) {
            numericBuffer = numericBuffer.substring(0, numericBuffer.length() - 1);
            return true;
        }
        return true;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (!editingNumeric) return false;
        if ((Character.isDigit(chr) || chr == '.' || chr == ',' || chr == '-') && numericBuffer.length() < 12) {
            numericBuffer += chr;
        }
        return true;
    }

    private void updateFromPointer(double mouseX) {
        int arrowPad = 12;
        double spanPx = Math.max(1.0, getWidth() - arrowPad * 2.0);
        float ratio = (float) Math.max(0.0, Math.min(1.0, (mouseX - (getX() + arrowPad)) / spanPx));
        float next = min + ratio * (max - min);
        this.value = next;
        if (onLiveUpdate != null) onLiveUpdate.accept(next);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
