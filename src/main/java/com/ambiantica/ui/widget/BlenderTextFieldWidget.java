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
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Custom Blender-style rounded text input widget (zero vanilla EditBox textures, TTF studio font).
 */
public class BlenderTextFieldWidget extends ClickableWidget {

    private String value = "";
    private Text placeholder = Text.empty();
    private boolean focusedState = false;
    private boolean multiline = false;
    private int maxLength = 36;
    private Consumer<String> onChange;
    private Consumer<String> onSubmit;

    public BlenderTextFieldWidget(int x, int y, int width, int height, Text placeholder) {
        super(x, y, width, height, placeholder);
        this.placeholder = placeholder;
    }

    public String getTextValue() {
        return value;
    }

    public void setTextValue(String value) {
        this.value = value != null ? value : "";
    }

    public void setPlaceholder(Text placeholder) {
        this.placeholder = placeholder != null ? placeholder : Text.empty();
    }

    public void setMaxLength(int maxLength) {
        this.maxLength = maxLength;
    }

    public void setMultiline(boolean multiline) {
        this.multiline = multiline;
    }

    public boolean isMultiline() {
        return multiline;
    }

    public void setFocusedState(boolean focusedState) {
        this.focusedState = focusedState;
    }

    public boolean isFocusedState() {
        return focusedState;
    }

    public void setOnChange(Consumer<String> onChange) {
        this.onChange = onChange;
    }

    public void setOnSubmit(Consumer<String> onSubmit) {
        this.onSubmit = onSubmit;
    }

    @Override
    protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
        UITheme.StudioTheme theme = UITheme.current();
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        int cr = UITheme.controlCornerRadius();
        int highlight = UITheme.effectiveAccentHighlight(theme);
        DrawUtils.fillRoundedRect(context, x, y, w, h, cr, theme.fieldBg);
        DrawUtils.strokeRoundedRect(context, x, y, w, h, cr, 1.0f,
                focusedState ? highlight : (isHovered() ? theme.buttonHover : theme.borderColor));

        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        boolean blink = focusedState && ((System.currentTimeMillis() / 450L) % 2L) == 0L;
        int availW = Math.max(8, w - 14);

        if (multiline) {
            DrawUtils.pushClip(context, x + 3, y + 3, x + w - 3, y + h - 3);
            if (value.isEmpty() && !focusedState) {
                List<String> lines = wrapLines(tr, placeholder.getString(), availW);
                int ly = y + 5;
                for (String ln : lines) {
                    if (ly + 8 > y + h - 3) break;
                    context.drawText(tr, Text.literal(ln).setStyle(UITheme.studioStyle()), x + 7, ly, theme.textMuted, false);
                    ly += 10;
                }
            } else {
                String shown = value + (blink ? "|" : "");
                List<String> lines = wrapLines(tr, shown, availW);
                int maxVisible = Math.max(1, (h - 8) / 10);
                int start = Math.max(0, lines.size() - maxVisible);
                int ly = y + 5;
                for (int i = start; i < lines.size(); i++) {
                    context.drawText(tr, Text.literal(lines.get(i)).setStyle(UITheme.studioStyle()),
                            x + 7, ly, theme.textPrimary, false);
                    ly += 10;
                }
            }
            DrawUtils.popClip(context);
            return;
        }

        if (value.isEmpty()) {
            if (focusedState) {
                context.drawText(tr, blink ? Text.literal("|").setStyle(UITheme.studioStyle()) : Text.empty(),
                        x + 7, y + (h - 8) / 2, theme.textBright, false);
            } else {
                String trim = tr.trimToWidth(placeholder.getString(), availW);
                context.drawText(tr, Text.literal(trim).setStyle(UITheme.studioStyle()),
                        x + 7, y + (h - 8) / 2, theme.textMuted, false);
            }
        } else {
            String shown = value + (blink ? "|" : "");
            String visible = tailToWidth(tr, shown, availW);
            context.drawText(tr, Text.literal(visible).setStyle(UITheme.studioStyle()),
                    x + 7, y + (h - 8) / 2, theme.textPrimary, false);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!focusedState) return false;
        boolean ctrl = Screen.hasControlDown() || (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        if (ctrl && (keyCode == GLFW.GLFW_KEY_V)) {
            pasteFromClipboard();
            return true;
        }
        if (ctrl && (keyCode == GLFW.GLFW_KEY_C)) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.keyboard != null) mc.keyboard.setClipboard(value);
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_BACKSPACE && !value.isEmpty()) {
            int idx = value.length();
            while (idx > 0 && Character.isWhitespace(value.charAt(idx - 1))) idx--;
            while (idx > 0 && !Character.isWhitespace(value.charAt(idx - 1))) idx--;
            value = value.substring(0, idx);
            if (onChange != null) onChange.accept(value);
            return true;
        }
        if (keyCode == 259 && !value.isEmpty()) {
            value = value.substring(0, value.length() - 1);
            if (onChange != null) onChange.accept(value);
            return true;
        }
        if (keyCode == 257 || keyCode == 335) {
            if (ctrl && onSubmit != null) {
                onSubmit.accept(value);
                return true;
            }
            if (multiline) {
                if (value.length() < maxLength) {
                    value += "\n";
                    if (onChange != null) onChange.accept(value);
                }
                return true;
            }
            if (onSubmit != null) {
                onSubmit.accept(value);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (!focusedState) return false;
        if (chr >= 32 && chr != 127 && value.length() < maxLength) {
            value += chr;
            if (onChange != null) onChange.accept(value);
            return true;
        }
        return true;
    }

    private void pasteFromClipboard() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.keyboard == null) return;
        String clip = mc.keyboard.getClipboard();
        if (clip == null || clip.isEmpty()) return;
        String clean = clip.replace("\r\n", "\n").replace('\r', '\n');
        if (!multiline) {
            clean = clean.replace('\n', ' ');
        }
        StringBuilder sb = new StringBuilder(value.length() + clean.length());
        sb.append(value);
        for (int i = 0; i < clean.length() && sb.length() < maxLength; i++) {
            char c = clean.charAt(i);
            if (c >= 32 && c != 127 || (multiline && c == '\n')) {
                sb.append(c);
            }
        }
        value = sb.toString();
        if (onChange != null) onChange.accept(value);
    }

    private static String tailToWidth(TextRenderer tr, String s, int maxW) {
        if (tr.getWidth(Text.literal(s).setStyle(UITheme.studioStyle())) <= maxW) {
            return s;
        }
        int start = 0;
        while (start < s.length() - 1
                && tr.getWidth(Text.literal(s.substring(start)).setStyle(UITheme.studioStyle())) > maxW) {
            start++;
        }
        return s.substring(start);
    }

    private static List<String> wrapLines(TextRenderer tr, String raw, int maxW) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        String[] paragraphs = raw.split("\n", -1);
        for (String para : paragraphs) {
            if (para.isEmpty()) {
                out.add("");
                continue;
            }
            int i = 0;
            while (i < para.length()) {
                int end = i + 1;
                int lastSpace = -1;
                while (end <= para.length()) {
                    String sub = para.substring(i, end);
                    if (tr.getWidth(Text.literal(sub).setStyle(UITheme.studioStyle())) > maxW) {
                        end--;
                        break;
                    }
                    if (para.charAt(end - 1) == ' ') lastSpace = end - 1;
                    end++;
                }
                if (end > para.length()) end = para.length();
                if (end <= i) end = i + 1;
                if (end < para.length() && lastSpace > i) {
                    out.add(para.substring(i, lastSpace));
                    i = lastSpace + 1;
                } else {
                    out.add(para.substring(i, end));
                    i = end;
                }
            }
        }
        return out;
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
