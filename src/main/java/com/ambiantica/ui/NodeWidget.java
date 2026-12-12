package com.ambiantica.ui;

import com.ambiantica.core.graph.GraphSerializer;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.Pin;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Stateful cached visual representation of a {@link Node} in Blender Shader Editor style:
 * rounded body (#3a3a3a), 1 px dark border (orange/white highlight on selection),
 * category-colored title bar with collapse chevron (▼/▶), edge-mounted circular sockets,
 * and embedded interactive Blender controls without per-frame allocations in {@link #render}.
 */
public final class NodeWidget {

    @FunctionalInterface
    public interface InlineDropdownHandler {
        /** Opens a floating selector dropdown anchored to a node or inspector button. */
        void open(Node node, String propKey, String undoLabel,
                  String[] values, String[] labels,
                  int screenX, int screenY, int minWidth);
    }

    private final Node node;
    private final List<SocketWidget> inputSockets = new ArrayList<>();
    private final List<SocketWidget> outputSockets = new ArrayList<>();

    // Cached option arrays for inline selector dropdowns
    private String selectorPropKey;
    private String selectorUndoLabel;
    private String[] selectorValues;
    private String[] selectorLabels;
    private boolean selectorOptionsResolved = false;

    // Cached texts to prevent per-frame Text allocation
    private String lastTitleRaw;
    private int lastTitleAvailW = -1;
    private Text cachedTitleText;

    private String lastTagRaw;
    private int lastTagAvailW = -1;
    private Text cachedTagText;

    private String lastInlineValueRaw;
    private int lastInlineAvailW = -1;
    private Text cachedInlineValueText;

    private float[] cachedRgb = new float[]{1f, 0.53f, 0f, 1f};
    private final Text[] rgbTexts = new Text[3];
    private final float[] rgbCachedVals = new float[]{Float.NaN, Float.NaN, Float.NaN};

    // Last rendered screen coordinates (updated during render for crisp hit-testing)
    private static final float MIN_INLINE_CONTROL_ZOOM = 0.42f;
    private static final double CONST_COLOR_SWATCH_WORLD_Y = 76.0;

    private int lastCardX, lastCardY, lastCardW, lastCardH, lastHeaderH;
    private float lastZoom = 1.0f;

    // Inline drag state when interacting directly with node-embedded sliders on canvas
    private int draggingInlineSliderIndex = -1; // 0 for float node or 0/1/2 for R/G/B color
    private String inlineDragSnapshotJson = null;
    private final int[] ctrlRectScratch = new int[5];
    private float hoverAnim = 0.0f;
    private long lastHoverNanos = 0L;

    // Static reusable text constants
    private static final Text TEXT_OPT = Text.literal("OPT").setStyle(UITheme.STUDIO_STYLE);
    private static final Text TEXT_MUTED = Text.literal("MUTED").setStyle(UITheme.STUDIO_STYLE);
    private static final Text TEXT_PREVIEW = Text.literal("PREVIEW").setStyle(UITheme.STUDIO_STYLE);
    private static final Text TEXT_R = Text.literal("R").setStyle(UITheme.STUDIO_STYLE);
    private static final Text TEXT_G = Text.literal("G").setStyle(UITheme.STUDIO_STYLE);
    private static final Text TEXT_B = Text.literal("B").setStyle(UITheme.STUDIO_STYLE);

    public NodeWidget(Node node) {
        this.node = node;
        syncSockets();
    }

    public Node getNode() {
        return node;
    }

    public void syncSockets() {
        List<Pin> ins = node.getInputs();
        List<Pin> outs = node.getOutputs();
        if (inputSockets.size() != ins.size()) {
            inputSockets.clear();
            for (Pin p : ins) inputSockets.add(new SocketWidget(p));
        }
        if (outputSockets.size() != outs.size()) {
            outputSockets.clear();
            for (Pin p : outs) outputSockets.add(new SocketWidget(p));
        }
    }

    public List<SocketWidget> getInputSockets() {
        return inputSockets;
    }

    public List<SocketWidget> getOutputSockets() {
        return outputSockets;
    }

    public boolean isDraggingInlineControl() {
        return draggingInlineSliderIndex >= 0;
    }

    public void invalidateTextCache() {
        lastTitleRaw = null;
        lastTagRaw = null;
        lastInlineValueRaw = null;
    }

    public void render(DrawContext ctx, TextRenderer tr, NodeGraphCanvas canvas,
                       boolean isPrimarySelected, boolean isMultiSelected, boolean isIsolated,
                       int mouseX, int mouseY, Pin activeDragPin, UITheme.StudioTheme theme) {
        syncSockets();

        double zoomD = canvas.getZoom();
        float zoom = (float) zoomD;
        double sx = canvas.worldToScreenX(node.getX());
        double sy = canvas.worldToScreenY(node.getY());
        double dispW = node.getDisplayWidth();
        double dispH = node.getDisplayHeight();

        int cardX = (int) Math.round(sx);
        int cardY = (int) Math.round(sy);
        int cardW = Math.max(6, (int) Math.round(dispW * zoomD));
        int cardH = Math.max(5, (int) Math.round(dispH * zoomD));
        int headerH = Math.max(2, (int) Math.round(24.0 * zoomD));
        int cornerR = Math.max(1, Math.round(UITheme.nodeCornerRadius() * zoom));

        long nowNs = System.nanoTime();
        float dt = lastHoverNanos == 0L ? 0.016f : Math.min(0.05f, Math.max(0.0f, (nowNs - lastHoverNanos) / 1_000_000_000.0f));
        lastHoverNanos = nowNs;
        boolean hoveredCard = mouseX >= cardX && mouseX <= cardX + cardW && mouseY >= cardY && mouseY <= cardY + cardH;
        float speedScale = UITheme.currentAnimationPreset().speedScale;
        hoverAnim = speedScale <= 0.001f ? (hoveredCard ? 1.0f : 0.0f)
                : UiAnimator.stepTowards(hoverAnim, hoveredCard ? 1.0f : 0.0f, 16.0f * speedScale, dt);

        this.lastCardX = cardX;
        this.lastCardY = cardY;
        this.lastCardW = cardW;
        this.lastCardH = cardH;
        this.lastHeaderH = headerH;
        this.lastZoom = zoom;

        boolean isSelected = isPrimarySelected || isMultiSelected;
        boolean isMuted = node.isMuted();
        boolean showHeaderDetails = zoom >= 0.30f && cardW >= 40;
        boolean showInline = zoom >= 0.35f;
        boolean useShadow = zoom >= 0.72f;
        float titleScale = Math.max(0.56f, zoom);
        float smallScale = Math.max(0.50f, zoom);

        if (zoom >= 0.45f) {
            DrawUtils.fillShadow(ctx, cardX, cardY, cardW, cardH, cornerR, 3);
        }

        int bodyBg = isMuted ? UITheme.BLENDER_NODE_MUTED : (isSelected ? theme.nodeSelectedBg : theme.nodeBg);
        DrawUtils.fillRoundedRect(ctx, cardX, cardY, cardW, cardH, cornerR, bodyBg);

        int rawCatCol = node.getCategory().getHeaderColor();
        int headerCol = isMuted ? 0xFF343438 : DrawUtils.blendArgb(rawCatCol, 0xFF141418, 0.22f);
        if (node.isCollapsed() && cardH <= headerH + 6) {
            DrawUtils.fillRoundedRect(ctx, cardX, cardY, cardW, cardH, cornerR, headerCol);
        } else {
            DrawUtils.fillRoundedTopRect(ctx, cardX, cardY, cardW, headerH, cornerR, headerCol);
            ctx.fill(cardX + 1, cardY + headerH - 1, cardX + cardW - 1, cardY + headerH, 0x55000000);
        }

        int borderColor;
        float borderThickness;
        int effAccentPrim = UITheme.effectiveAccentPrimary(theme);
        int effAccentHigh = UITheme.effectiveAccentHighlight(theme);
        int effSelectedBorder = UITheme.effectiveSelectedBorder(theme);
        if (isIsolated) {
            float pulse = speedScale <= 0.001f ? 0.5f : (0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() * 0.006));
            borderColor = DrawUtils.blendArgb(0xFF0EA5E9, 0xFF67E8F9, pulse);
            borderThickness = 1.6f + 0.35f * pulse;
        } else if (isPrimarySelected) {
            borderColor = effSelectedBorder;
            borderThickness = 1.6f;
        } else if (isMultiSelected) {
            borderColor = UITheme.BLENDER_NODE_SELECTED_WHITE;
            borderThickness = 1.4f;
        } else {
            borderColor = hoverAnim > 0.01f
                    ? DrawUtils.blendArgb(theme.nodeBorder, effAccentHigh, hoverAnim * 0.42f)
                    : theme.nodeBorder;
            borderThickness = 1.0f;
        }
        DrawUtils.strokeRoundedRect(ctx, cardX, cardY, cardW, cardH, cornerR, borderThickness, borderColor);

        // Collapse chevron at left of title bar (Blender style)
        if (showHeaderDetails) {
            float chevronSize = Math.max(6.0f, 8.0f * zoom);
            float chevX = cardX + Math.max(3.0f, 5.0f * zoom);
            float chevY = cardY + (headerH - chevronSize) * 0.5f;
            DrawUtils.drawIcon(ctx,
                    node.isCollapsed() ? DrawUtils.Icon.CHEVRON_RIGHT : DrawUtils.Icon.CHEVRON_DOWN,
                    chevX, chevY, chevronSize, theme.textBright);

            // Optional right pill badge in header
            int rightReserveScreen = 6;
            Text tagText = null;
            int tagBg = 0x88000000;
            int tagCol = theme.textPrimary;
            if (isMuted) {
                tagText = AmbianticaI18n.text("gui.ambiantica.badge.muted", "MUTED");
                if (tagText == null) tagText = TEXT_MUTED;
                tagBg = 0xCC8A2626;
                tagCol = 0xFFFFFFFF;
            } else if ("true".equalsIgnoreCase(node.getProperty("exposed", "false"))) {
                tagText = AmbianticaI18n.text("gui.ambiantica.badge.option", "OPT");
                if (tagText == null) tagText = TEXT_OPT;
                tagBg = 0xCC1E593F;
                tagCol = 0xFF9DF0BE;
            }

            if (tagText != null && cardW >= 88 && headerH >= 11 && !node.isCollapsed()) {
                float badgeScale = Math.min(smallScale, Math.max(0.45f, (headerH - 4.0f) / 8.0f));
                int tw = Math.round(tr.getWidth(tagText) * badgeScale) + 7;
                int th = Math.min(headerH - 2, Math.max(8, Math.round(8 * badgeScale) + 3));
                int tx = cardX + cardW - tw - 4;
                int ty = cardY + Math.max(1, (headerH - th) / 2);
                DrawUtils.fillRoundedRect(ctx, tx, ty, tw, th, 2, tagBg);
                DrawUtils.drawScaledText(ctx, tr, tagText, tx + 3,
                        ty + Math.max(1, (th - Math.round(8 * badgeScale)) / 2), badgeScale, tagCol, false);
                rightReserveScreen += tw + 3;
            }

            // Left-aligned white title next to collapse arrow
            int leftTitleOffset = Math.round(chevX - cardX + chevronSize + Math.max(2.0f, 4.0f * zoom));
            int availTitleLogicalW = Math.max(12, Math.round((cardW - leftTitleOffset - rightReserveScreen) / titleScale));
            Text titleTxt = getCachedTitle(tr, availTitleLogicalW);
            int titleY = cardY + Math.max(1, Math.round((headerH - 8.0f * titleScale) * 0.5f));
            DrawUtils.drawScaledText(ctx, tr, titleTxt, cardX + leftTitleOffset, titleY, titleScale,
                    isMuted ? theme.textMuted : theme.textBright, useShadow);
        }

        if (isIsolated && zoom >= 0.25f) {
            Text pText = AmbianticaI18n.text("gui.ambiantica.badge.preview", "PREVIEW");
            if (pText == null) pText = TEXT_PREVIEW;
            int pw = Math.round(tr.getWidth(pText) * smallScale) + 18;
            int ph = Math.round(8 * smallScale) + 5;
            DrawUtils.fillRoundedRect(ctx, cardX, cardY - ph - 3, pw, ph, 3, 0xEE0E7490);
            DrawUtils.strokeRoundedRect(ctx, cardX, cardY - ph - 3, pw, ph, 3, 1.0f, 0xFF22D3EE);
            DrawUtils.drawIcon(ctx, DrawUtils.Icon.EYE, cardX + 3.0f, cardY - ph - 1.5f, ph - 3.0f, 0xFFFFFFFF);
            DrawUtils.drawScaledText(ctx, tr, pText, cardX + Math.round(ph + 2), cardY - ph - 1, smallScale, 0xFFFFFFFF, false);
        }

        // Render edge sockets with guaranteed center spacing between opposing input/output labels
        float rad = Math.max(1.5f, UITheme.PIN_RADIUS * zoom);
        int edgePad = Math.round(rad) + 6;
        int centerGap = Math.max(8, Math.round(10.0f * zoom));
        int singleAvailW = Math.max(0, cardW - edgePad - Math.max(8, Math.round(8.0f * zoom)));
        int dualAvailW = Math.max(0, (cardW - edgePad * 2 - centerGap) / 2);
        int inAvailW = outputSockets.isEmpty() ? singleAvailW : dualAvailW;
        int outAvailW = inputSockets.isEmpty() ? singleAvailW : dualAvailW;
        int maxInLogical = showInline ? Math.round(Math.max(0, inAvailW) / smallScale) : 0;
        int maxOutLogical = showInline ? Math.round(Math.max(0, outAvailW) / smallScale) : 0;
        Pin snapTargetPin = activeDragPin != null ? canvas.getSnapTargetPin() : null;

        for (int i = 0; i < inputSockets.size(); i++) {
            inputSockets.get(i).render(ctx, tr, sx, sy, dispW, dispH, zoom, smallScale, maxInLogical,
                    node.isCollapsed(), mouseX, mouseY, activeDragPin, snapTargetPin, theme);
        }
        for (int i = 0; i < outputSockets.size(); i++) {
            outputSockets.get(i).render(ctx, tr, sx, sy, dispW, dispH, zoom, smallScale, maxOutLogical,
                    node.isCollapsed(), mouseX, mouseY, activeDragPin, snapTargetPin, theme);
        }

        // Embedded inline controls (only when expanded and legible)
        if (!node.isCollapsed() && zoom >= MIN_INLINE_CONTROL_ZOOM) {
            renderEmbeddedControls(ctx, tr, sx, sy, cardW, cardY, cardH, zoom, smallScale, mouseX, mouseY, theme);
        }
    }

    private void renderEmbeddedControls(DrawContext ctx, TextRenderer tr, double sx, double sy,
                                        int cardW, int cardY, int cardH, float zoom, float textScale,
                                        int mouseX, int mouseY, UITheme.StudioTheme theme) {
        String typeId = node.getTypeId();
        int padX = Math.max(5, Math.round(10.0f * zoom));
        int ctrlX = (int) Math.round(sx) + padX;
        int ctrlW = Math.max(20, cardW - padX * 2);
        int cardBottom = cardY + cardH - Math.max(2, Math.round(3.0f * zoom));

        if ("const_float".equals(typeId)) {
            int ctrlY = (int) Math.round(sy + 54.0 * zoom);
            int ctrlH = Math.min(Math.round(18.0f * zoom), Math.max(0, cardBottom - ctrlY));
            if (ctrlH < 6) return;

            float val = parseFloat(node.getProperty("value", "1.0"), 1.0f);
            float ratio = Math.max(0.0f, Math.min(1.0f, (val + 10.0f) / 20.0f));
            boolean hov = mouseX >= ctrlX && mouseX <= ctrlX + ctrlW && mouseY >= ctrlY && mouseY <= ctrlY + ctrlH;

            DrawUtils.fillRoundedRect(ctx, ctrlX, ctrlY, ctrlW, ctrlH, 3, hov ? theme.buttonHover : theme.sliderTrack);
            int fillW = Math.round((ctrlW - 2) * ratio);
            if (fillW >= 3) {
                DrawUtils.fillRoundedRect(ctx, ctrlX + 1, ctrlY + 1, fillW, ctrlH - 2, 2, UITheme.effectiveAccentPrimary(theme));
            }
            DrawUtils.strokeRoundedRect(ctx, ctrlX, ctrlY, ctrlW, ctrlH, 3, 1.0f,
                    hov || draggingInlineSliderIndex == 0 ? UITheme.effectiveAccentHighlight(theme) : theme.borderColor);

            if (ctrlH >= 7 && ctrlW >= 24) {
                float ctrlScale = Math.min(textScale, Math.max(0.35f, (ctrlH - 2.0f) / 8.0f));
                String rawVal = node.getProperty("value", "1.00");
                if (rawVal.length() > 7) rawVal = formatFloat2(val);
                int availW = Math.max(8, Math.round((ctrlW - 8) / ctrlScale));
                Text vt = getCachedInlineValue(tr, rawVal, availW);
                int vw = Math.round(tr.getWidth(vt) * ctrlScale);
                DrawUtils.drawScaledText(ctx, tr, vt, ctrlX + Math.max(3, (ctrlW - vw) / 2),
                        ctrlY + Math.max(1, (ctrlH - Math.round(8 * ctrlScale)) / 2), ctrlScale, theme.textBright, false);
            }
            return;
        }

        if ("const_color".equals(typeId)) {
            float r = clamp01(parseFloat(node.getProperty("r", "1.0"), 1.0f));
            float g = clamp01(parseFloat(node.getProperty("g", "0.53"), 0.53f));
            float b = clamp01(parseFloat(node.getProperty("b", "0.0"), 0.0f));
            cachedRgb[0] = r; cachedRgb[1] = g; cachedRgb[2] = b;

            if (!computeColorSliderLayout(sy, cardBottom, zoom, ctrlRectScratch)) return;
            int swatchY = ctrlRectScratch[0];
            int swatchH = ctrlRectScratch[1];
            int rowY = ctrlRectScratch[2];
            int rowH = ctrlRectScratch[3];
            int gap = ctrlRectScratch[4];

            int swatchCol = 0xFF000000 | (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
            DrawUtils.fillRoundedRect(ctx, ctrlX, swatchY, ctrlW, swatchH, 3, swatchCol);
            DrawUtils.strokeRoundedRect(ctx, ctrlX, swatchY, ctrlW, swatchH, 3, 1.0f, 0x88FFFFFF);

            float rowScale = Math.min(textScale, Math.max(0.35f, (rowH - 2.0f) / 8.0f));
            for (int c = 0; c < 3; c++) {
                float v = cachedRgb[c];
                boolean hov = mouseX >= ctrlX && mouseX <= ctrlX + ctrlW && mouseY >= rowY && mouseY <= rowY + rowH;
                DrawUtils.fillRoundedRect(ctx, ctrlX, rowY, ctrlW, rowH, 2, hov ? theme.buttonHover : theme.sliderTrack);
                int fw = Math.round((ctrlW - 2) * v);
                int barCol = c == 0 ? 0xFFB83939 : (c == 1 ? 0xFF398F4F : 0xFF3B66B8);
                if (fw >= 3) {
                    DrawUtils.fillRoundedRect(ctx, ctrlX + 1, rowY + 1, fw, rowH - 2, 2, barCol);
                }
                DrawUtils.strokeRoundedRect(ctx, ctrlX, rowY, ctrlW, rowH, 2, 1.0f,
                        draggingInlineSliderIndex == c ? UITheme.effectiveAccentHighlight(theme) : theme.borderColor);
                if (rowH >= 7 && ctrlW >= 36) {
                    Text chLbl = c == 0 ? TEXT_R : (c == 1 ? TEXT_G : TEXT_B);
                    Text chVal = getCachedRgbVal(c, v);
                    int ty = rowY + Math.max(1, (rowH - Math.round(8 * rowScale)) / 2);
                    DrawUtils.drawScaledText(ctx, tr, chLbl, ctrlX + 4, ty, rowScale, theme.textBright, false);
                    int vw = Math.round(tr.getWidth(chVal) * rowScale);
                    DrawUtils.drawScaledText(ctx, tr, chVal, ctrlX + ctrlW - vw - 4, ty, rowScale, theme.textBright, false);
                }
                rowY += rowH + gap;
            }
            return;
        }

        String selectorLabel = getInlineSelectorDisplay();
        if (selectorLabel != null) {
            int worldOffsetY = getInlineSelectorWorldY();
            int ctrlY = (int) Math.round(sy + worldOffsetY * zoom);
            int ctrlH = Math.min(Math.round(18.0f * zoom), Math.max(0, cardBottom - ctrlY));
            if (ctrlH < 7) return;
            boolean hov = mouseX >= ctrlX && mouseX <= ctrlX + ctrlW && mouseY >= ctrlY && mouseY <= ctrlY + ctrlH;

            DrawUtils.fillRoundedRect(ctx, ctrlX, ctrlY, ctrlW, ctrlH, 3, hov ? theme.buttonHover : theme.buttonBg);
            DrawUtils.strokeRoundedRect(ctx, ctrlX, ctrlY, ctrlW, ctrlH, 3, 1.0f,
                    hov ? UITheme.effectiveAccentHighlight(theme) : theme.borderColor);

            float btnScale = Math.min(textScale, Math.max(0.35f, (ctrlH - 2.0f) / 8.0f));
            float icoSize = Math.min(ctrlH - 3.0f, Math.max(5.0f, 8.0f * zoom));
            int maxLblW = Math.max(8, Math.round((ctrlW - icoSize - 10) / btnScale));
            Text lbl = getCachedInlineValue(tr, selectorLabel, maxLblW);
            int ty = ctrlY + Math.max(1, (ctrlH - Math.round(8 * btnScale)) / 2);
            DrawUtils.drawScaledText(ctx, tr, lbl, ctrlX + 5, ty, btnScale, theme.textBright, false);

            DrawUtils.drawIcon(ctx, DrawUtils.Icon.CHEVRON_DOWN, ctrlX + ctrlW - icoSize - 4.0f,
                    ctrlY + (ctrlH - icoSize) * 0.5f, icoSize, theme.textMuted);
        }
    }

    /**
     * Handles pointer click on node-level interactive controls (collapse chevron or inline slider/dropdown).
     * Returns {@code true} if the click was consumed without starting a node drag.
     */
    public boolean handleMouseClicked(double mouseX, double mouseY, int button, NodeGraphCanvas canvas, Runnable onModified) {
        return handleMouseClicked(mouseX, mouseY, button, canvas, onModified, null);
    }

    /**
     * Handles pointer click on node-level interactive controls (collapse chevron or inline slider/dropdown).
     * When {@code dropdownHandler} is provided, clicking an inline selector opens the floating option menu.
     */
    public boolean handleMouseClicked(double mouseX, double mouseY, int button,
                                      NodeGraphCanvas canvas, Runnable onModified,
                                      InlineDropdownHandler dropdownHandler) {
        if (button != 0) return false;
        // 1. Header collapse chevron click (when header chevron is visible)
        int chevHitW = Math.max(14, Math.round(20.0f * lastZoom));
        if (lastZoom >= 0.30f && lastCardW >= 40
                && mouseX >= lastCardX && mouseX <= lastCardX + chevHitW
                && mouseY >= lastCardY && mouseY <= lastCardY + lastHeaderH) {
            canvas.recordMutation("Toggle Collapse " + node.getTitle(), () -> node.setCollapsed(!node.isCollapsed()));
            onModified.run();
            return true;
        }
        if (node.isCollapsed() || lastZoom < MIN_INLINE_CONTROL_ZOOM) {
            return false;
        }

        double sy = canvas.worldToScreenY(node.getY());
        int padX = Math.max(5, Math.round(10.0f * lastZoom));
        int ctrlX = lastCardX + padX;
        int ctrlW = Math.max(20, lastCardW - padX * 2);
        int cardBottom = lastCardY + lastCardH - Math.max(2, Math.round(3.0f * lastZoom));
        String typeId = node.getTypeId();

        if ("const_float".equals(typeId)) {
            int ctrlY = (int) Math.round(sy + 54.0 * lastZoom);
            int ctrlH = Math.min(Math.round(18.0f * lastZoom), Math.max(0, cardBottom - ctrlY));
            if (ctrlH >= 6 && mouseX >= ctrlX && mouseX <= ctrlX + ctrlW && mouseY >= ctrlY && mouseY <= ctrlY + ctrlH) {
                inlineDragSnapshotJson = GraphSerializer.serialize(canvas.getGraph());
                draggingInlineSliderIndex = 0;
                updateFloatFromPointer(mouseX, ctrlX, ctrlW, onModified);
                return true;
            }
        } else if ("const_color".equals(typeId)) {
            if (computeColorSliderLayout(sy, cardBottom, lastZoom, ctrlRectScratch)) {
                int rowY = ctrlRectScratch[2];
                int rowH = ctrlRectScratch[3];
                int gap = ctrlRectScratch[4];
                for (int c = 0; c < 3; c++) {
                    if (mouseX >= ctrlX && mouseX <= ctrlX + ctrlW && mouseY >= rowY && mouseY <= rowY + rowH) {
                        inlineDragSnapshotJson = GraphSerializer.serialize(canvas.getGraph());
                        draggingInlineSliderIndex = c;
                        updateRgbFromPointer(c, mouseX, ctrlX, ctrlW, onModified);
                        return true;
                    }
                    rowY += rowH + gap;
                }
            }
        } else if (getInlineSelectorDisplay() != null) {
            int ctrlY = (int) Math.round(sy + getInlineSelectorWorldY() * lastZoom);
            int ctrlH = Math.min(Math.round(18.0f * lastZoom), Math.max(0, cardBottom - ctrlY));
            if (ctrlH >= 7 && mouseX >= ctrlX && mouseX <= ctrlX + ctrlW && mouseY >= ctrlY && mouseY <= ctrlY + ctrlH) {
                ensureSelectorOptions();
                if (dropdownHandler != null && selectorValues != null) {
                    dropdownHandler.open(node, selectorPropKey, selectorUndoLabel,
                            selectorValues, selectorLabels, ctrlX, ctrlY + ctrlH + 2, Math.max(ctrlW, 148));
                    return true;
                }
                boolean stepBack = mouseX < ctrlX + ctrlW * 0.25;
                cycleInlineProperty(stepBack, canvas, onModified);
                return true;
            }
        }
        return false;
    }

    public boolean handleMouseDragged(double mouseX, NodeGraphCanvas canvas, Runnable onModified) {
        if (draggingInlineSliderIndex < 0) return false;
        int padX = Math.max(5, Math.round(10.0f * lastZoom));
        int ctrlX = lastCardX + padX;
        int ctrlW = Math.max(24, lastCardW - padX * 2);
        if ("const_float".equals(node.getTypeId())) {
            updateFloatFromPointer(mouseX, ctrlX, ctrlW, onModified);
            return true;
        }
        if ("const_color".equals(node.getTypeId())) {
            updateRgbFromPointer(draggingInlineSliderIndex, mouseX, ctrlX, ctrlW, onModified);
            return true;
        }
        return false;
    }

    public boolean handleMouseReleased(NodeGraphCanvas canvas, Runnable onModified) {
        if (draggingInlineSliderIndex < 0) return false;
        draggingInlineSliderIndex = -1;
        if (inlineDragSnapshotJson != null) {
            canvas.recordSnapshot(inlineDragSnapshotJson, "Edit " + node.getTitle());
            inlineDragSnapshotJson = null;
            onModified.run();
        }
        return true;
    }

    private void updateFloatFromPointer(double mouseX, int ctrlX, int ctrlW, Runnable onModified) {
        float ratio = (float) Math.max(0.0, Math.min(1.0, (mouseX - ctrlX) / (double) Math.max(1, ctrlW)));
        float val = -10.0f + ratio * 20.0f;
        node.setProperty("value", formatFloat2(val));
        onModified.run();
    }

    private void updateRgbFromPointer(int channel, double mouseX, int ctrlX, int ctrlW, Runnable onModified) {
        float ratio = (float) Math.max(0.0, Math.min(1.0, (mouseX - ctrlX) / (double) Math.max(1, ctrlW)));
        String key = channel == 0 ? "r" : (channel == 1 ? "g" : "b");
        node.setProperty(key, String.format(Locale.US, "%.3f", ratio));
        onModified.run();
    }

    private boolean computeColorSliderLayout(double sy, int cardBottom, float zoom, int[] out) {
        int swatchY = (int) Math.round(sy + CONST_COLOR_SWATCH_WORLD_Y * zoom);
        int availH = cardBottom - swatchY;
        int gap = Math.max(1, Math.round(3.0f * zoom));
        int swatchGap = Math.max(1, Math.round(4.0f * zoom));
        int swatchH = Math.max(4, Math.min(Math.round(13.0f * zoom), Math.max(4, availH / 5)));
        int slidersAvail = Math.max(0, availH - swatchH - swatchGap - gap * 2);
        int rowH = Math.min(Math.round(14.0f * zoom), slidersAvail / 3);
        if (rowH < 4) return false;
        out[0] = swatchY;
        out[1] = swatchH;
        out[2] = swatchY + swatchH + swatchGap;
        out[3] = rowH;
        out[4] = gap;
        return true;
    }

    private int getInlineSelectorWorldY() {
        int maxPins = Math.max(node.getInputs().size(), node.getOutputs().size());
        return 36 + maxPins * 22 + 4;
    }

    private String getInlineSelectorDisplay() {
        Node.SelectorSpec spec = node.getSelectorSpec();
        if (spec != null && spec.values().length > 0) {
            String cur = node.getProperty(spec.propertyKey(), spec.values()[0]);
            for (int i = 0; i < spec.values().length; i++) {
                if (spec.values()[i].equalsIgnoreCase(cur)) return spec.labels()[i];
            }
            return cur;
        }
        return null;
    }

    private void ensureSelectorOptions() {
        if (selectorOptionsResolved) return;
        selectorOptionsResolved = true;
        Node.SelectorSpec spec = node.getSelectorSpec();
        if (spec != null) {
            selectorPropKey = spec.propertyKey();
            selectorUndoLabel = spec.undoLabel();
            selectorValues = spec.values();
            selectorLabels = spec.labels();
        }
    }

    private void cycleInlineProperty(boolean backward, NodeGraphCanvas canvas, Runnable onModified) {
        ensureSelectorOptions();
        if (selectorValues != null && selectorValues.length > 0) {
            cycleProp(selectorPropKey, selectorValues, selectorUndoLabel, canvas, backward ? -1 : 1);
            onModified.run();
        }
    }

    private void cycleProp(String key, String[] opts, String undoName, NodeGraphCanvas canvas, int dir) {
        String cur = node.getProperty(key, opts[0]);
        int idx = 0;
        for (int i = 0; i < opts.length; i++) {
            if (opts[i].equalsIgnoreCase(cur)) { idx = i; break; }
        }
        int nextIdx = (idx + dir + opts.length) % opts.length;
        canvas.recordMutation(undoName, () -> node.setProperty(key, opts[nextIdx]));
    }

    private Text getCachedTitle(TextRenderer tr, int availW) {
        String raw = node.getTitle();
        if (cachedTitleText == null || !Objects.equals(raw, lastTitleRaw) || lastTitleAvailW != availW) {
            lastTitleRaw = raw;
            lastTitleAvailW = availW;
            cachedTitleText = Text.literal(tr.trimToWidth(raw, availW)).setStyle(UITheme.STUDIO_STYLE);
        }
        return cachedTitleText;
    }

    private Text getCachedInlineValue(TextRenderer tr, String raw, int availW) {
        if (cachedInlineValueText == null || !Objects.equals(raw, lastInlineValueRaw) || lastInlineAvailW != availW) {
            lastInlineValueRaw = raw;
            lastInlineAvailW = availW;
            cachedInlineValueText = Text.literal(tr.trimToWidth(raw, availW)).setStyle(UITheme.STUDIO_STYLE);
        }
        return cachedInlineValueText;
    }

    private Text getCachedRgbVal(int channel, float val) {
        if (rgbTexts[channel] == null || Math.abs(rgbCachedVals[channel] - val) > 0.004f) {
            rgbCachedVals[channel] = val;
            rgbTexts[channel] = Text.literal(String.format(Locale.US, "%.2f", val)).setStyle(UITheme.STUDIO_STYLE);
        }
        return rgbTexts[channel];
    }

    private static String formatFloat2(float val) {
        return String.format(Locale.US, "%.2f", val);
    }

    private static float parseFloat(String s, float fallback) {
        if (s == null) return fallback;
        try { return Float.parseFloat(s.trim()); } catch (Exception e) { return fallback; }
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
