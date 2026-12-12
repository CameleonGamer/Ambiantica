package com.ambiantica.fabric.gui;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.debug.BugReportManager;
import com.ambiantica.core.graph.*;
import com.ambiantica.nodes.impl.*;
import com.ambiantica.ui.*;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.*;
import java.util.function.Consumer;

/**
 * Renders the top Blender header bar, collapsible Left Node Library (`T`),
 * collapsible Right Properties Inspector (`N`) with beginner documentation box,
 * and floating palette hover tooltips. All text uses the DejaVu Sans TTF font
 * and zero vanilla GUI components or emoji characters.
 */
final class StudioPanelsView {

    private final StudioUiContext ui;

    StudioPanelsView(StudioUiContext ui) {
        this.ui = ui;
    }

    void renderTopToolbar(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW) {
        ui.toolbarClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int effPrimary = UITheme.effectiveAccentPrimary(theme);
        int effHighlight = UITheme.effectiveAccentHighlight(theme);
        int barH = ui.topBarHeight;

        ctx.fill(0, 0, screenW, barH, theme.panelHeaderBg);
        ctx.fill(0, barH - 1, screenW, barH, theme.borderColor);

        boolean compact = screenW < 1180;
        // Geometric Blender-style studio emblem + Left Panel T toggle
        DrawUtils.fillRoundedRect(ctx, 8, 10, 17, 17, UITheme.controlCornerRadius(), effPrimary);
        DrawUtils.drawCircle(ctx, 16.5f, 18.5f, 3.0f, 0xFF181818);

        Text logo = screenW >= 1140
                ? AmbianticaI18n.text("gui.ambiantica.title", "AMBIANTICA STUDIO")
                : AmbianticaI18n.text("gui.ambiantica.title_short", "AMBIANTICA");
        ctx.drawText(tr, logo, 31, 15, theme.textBright, false);
        int curX = 31 + tr.getWidth(logo) + 10;

        // T toggle button (Left panel)
        drawToolbarBtn(ctx, tr, curX, 7, 24, 24, null, DrawUtils.Icon.PANEL_LEFT,
                ui.leftPanelVisible ? effPrimary : theme.buttonBg,
                ui.leftPanelVisible ? 0xFFFFFFFF : theme.textMuted,
                mouseX, mouseY, () -> {
            ui.leftPanelVisible = !ui.leftPanelVisible;
            ProjectManager.getInstance().setLeftPanelVisible(ui.leftPanelVisible);
            ProjectManager.getInstance().saveAutosave();
        });
        curX += 29;

        // Projects
        Text projTxt = AmbianticaI18n.text("gui.ambiantica.btn.projects", "Projects");
        int projW = compact ? 26 : Math.min(86, tr.getWidth(projTxt) + 26);
        drawToolbarBtn(ctx, tr, curX, 7, projW, 24, compact ? null : projTxt, DrawUtils.Icon.FOLDER,
                ui.isProjectModalOpen ? effPrimary : theme.buttonBg,
                ui.isProjectModalOpen ? 0xFFFFFFFF : theme.textPrimary, mouseX, mouseY, () -> {
            ui.isPresetDropdownOpen = false;
            ui.isGlslModalOpen = false;
            ui.isExportModalOpen = false;
            ui.isSettingsModalOpen = false;
            ui.isDebugModalOpen = false;
            ui.projectModalScrollY = 0;
            ui.projectScrollTarget = 0;
            ui.isProjectModalOpen = !ui.isProjectModalOpen;
            if (ui.isProjectModalOpen) ui.focusField(ui.projectNameField);
        });
        curX += projW + 4;

        // Presets
        Text preTxt = AmbianticaI18n.text("gui.ambiantica.btn.presets", "Presets");
        int preW = compact ? 26 : Math.min(90, tr.getWidth(preTxt) + 26);
        drawToolbarBtn(ctx, tr, curX, 7, preW, 24, compact ? null : preTxt, DrawUtils.Icon.STAR,
                ui.isPresetDropdownOpen ? effPrimary : theme.buttonBg,
                ui.isPresetDropdownOpen ? 0xFFFFFFFF : theme.textPrimary, mouseX, mouseY, () -> {
            ui.isSettingsModalOpen = false;
            ui.isDebugModalOpen = false;
            ui.isPresetDropdownOpen = !ui.isPresetDropdownOpen;
            ui.presetDropdownScrollY = 0;
            ui.presetScrollTarget = 0;
        });
        curX += preW + 4;

        // Backdrop opacity cycle
        float op = ProjectManager.getInstance().getBackdropOpacity();
        Text backTxt = op < 0.15f
                ? AmbianticaI18n.text("gui.ambiantica.btn.view_clear", "Clear (5%)")
                : (op < 0.60f
                ? AmbianticaI18n.text("gui.ambiantica.btn.view_glass", "Glass (25%)")
                : AmbianticaI18n.text("gui.ambiantica.btn.view_dark", "Dark (85%)"));
        int vueW = compact ? 26 : Math.min(102, tr.getWidth(backTxt) + 26);
        drawToolbarBtn(ctx, tr, curX, 7, vueW, 24, compact ? null : backTxt, DrawUtils.Icon.EYE,
                theme.buttonBg, theme.textPrimary, mouseX, mouseY, () -> {
            float nextOp = op < 0.15f ? 0.25f : (op < 0.60f ? 0.85f : 0.05f);
            ProjectManager.getInstance().setBackdropOpacity(nextOp);
            ProjectManager.getInstance().saveAutosave();
        });
        curX += vueW + 6;

        // Zoom -, %, +, Fit
        drawToolbarBtn(ctx, tr, curX, 7, 22, 24, null, DrawUtils.Icon.MINUS,
                theme.buttonBg, theme.textPrimary, mouseX, mouseY, () -> {
            double cx = ui.getLeftWidth() + Math.max(60, (screenW - ui.getLeftWidth() - ui.getRightWidth()) * 0.5);
            double cy = ui.topBarHeight + 240.0;
            if (UITheme.currentAnimationPreset() == UITheme.AnimationPreset.OFF) {
                ui.canvas.setZoom(ui.canvas.getZoom() * 0.88);
            } else {
                ui.canvas.animateZoomCentered(cx, cy, 0.88);
            }
        });
        curX += 24;
        if (!compact) {
            int pct = (int) Math.round(ui.canvas.getZoom() * 100.0);
            if (pct != ui.lastZoomReadoutPercent) {
                ui.lastZoomReadoutPercent = pct;
                ui.cachedZoomText = AmbianticaI18n.studioLiteral(pct + "%");
            }
            ctx.drawText(tr, ui.cachedZoomText, curX + 2, 15, theme.textMuted, false);
            curX += 34;
        }
        drawToolbarBtn(ctx, tr, curX, 7, 22, 24, null, DrawUtils.Icon.PLUS,
                theme.buttonBg, theme.textPrimary, mouseX, mouseY, () -> {
            double cx = ui.getLeftWidth() + Math.max(60, (screenW - ui.getLeftWidth() - ui.getRightWidth()) * 0.5);
            double cy = ui.topBarHeight + 240.0;
            if (UITheme.currentAnimationPreset() == UITheme.AnimationPreset.OFF) {
                ui.canvas.setZoom(ui.canvas.getZoom() * 1.12);
            } else {
                ui.canvas.animateZoomCentered(cx, cy, 1.12);
            }
        });
        curX += 24;
        Text fitTxt = AmbianticaI18n.text("gui.ambiantica.btn.fit", "Fit");
        int fitW = compact ? 24 : Math.max(40, tr.getWidth(fitTxt) + 22);
        drawToolbarBtn(ctx, tr, curX, 7, fitW, 24, compact ? null : fitTxt, DrawUtils.Icon.FIT,
                theme.buttonBg, theme.textMuted, mouseX, mouseY, ui.screen::frameEntireGraph);
        curX += fitW + 4;

        Text arrTxt = AmbianticaI18n.text("gui.ambiantica.btn.arrange", "Arrange");
        int arrW = compact ? 24 : Math.max(46, tr.getWidth(arrTxt) + 22);
        drawToolbarBtn(ctx, tr, curX, 7, arrW, 24, compact ? null : arrTxt, DrawUtils.Icon.LAYOUT,
                theme.buttonBg, theme.textMuted, mouseX, mouseY, ui.screen::arrangeGraphCleanly);

        // Far right: [Bugs] [Export] [GLSL] [Settings] [Auto] [Live Reload] [N toggle]
        int nBtnX = screenW - 32;
        drawToolbarBtn(ctx, tr, nBtnX, 7, 24, 24, null, DrawUtils.Icon.PANEL_RIGHT,
                ui.rightPanelVisible ? effPrimary : theme.buttonBg,
                ui.rightPanelVisible ? 0xFFFFFFFF : theme.textMuted,
                mouseX, mouseY, () -> {
            ui.rightPanelVisible = !ui.rightPanelVisible;
            ProjectManager.getInstance().setRightPanelVisible(ui.rightPanelVisible);
            ProjectManager.getInstance().saveAutosave();
        });

        Text liveTxt = AmbianticaI18n.text("gui.ambiantica.btn.live_reload", "Live Reload");
        int liveW = compact ? 74 : Math.max(96, tr.getWidth(liveTxt) + 24);
        int liveX = nBtnX - 5 - liveW;
        int liveBorder = ui.shaderDirty ? theme.accentWarning : theme.accentSuccess;
        boolean liveHov = mouseX >= liveX && mouseX <= liveX + liveW && mouseY >= 7 && mouseY <= 31;
        float liveFade = ui.animator.hover("tb_live", liveHov);
        DrawUtils.fillRoundedRect(ctx, liveX, 7, liveW, 24, UITheme.controlCornerRadius(),
                DrawUtils.blendArgb(0xFF1D4F37, 0xFF286E4B, liveFade));
        DrawUtils.strokeRoundedRect(ctx, liveX, 7, liveW, 24, UITheme.controlCornerRadius(), 1.0f,
                DrawUtils.blendArgb(liveBorder, 0xFF86EFAC, liveFade));
        DrawUtils.drawIcon(ctx, DrawUtils.Icon.PLAY, liveX + 6, 14, 10, ui.shaderDirty ? theme.accentWarning : 0xFFFFFFFF);
        ctx.drawText(tr, compact ? AmbianticaI18n.cachedLiteral("Reload") : liveTxt, liveX + 19, 15, 0xFFFFFFFF, false);
        ui.toolbarClicks.add(liveX, 7, liveW, 24, ui.screen::compileAndLiveReload);

        boolean autoOn = ProjectManager.getInstance().isAutoReloadEnabled();
        int autoW = 48;
        int autoX = liveX - 4 - autoW;
        drawToolbarBtn(ctx, tr, autoX, 7, autoW, 24,
                autoOn ? AmbianticaI18n.cachedLiteral("ON") : AmbianticaI18n.cachedLiteral("OFF"),
                DrawUtils.Icon.BOLT,
                autoOn ? 0xFF1F4232 : theme.buttonBg,
                autoOn ? theme.accentSuccess : theme.textMuted, mouseX, mouseY, () -> {
            boolean next = !ProjectManager.getInstance().isAutoReloadEnabled();
            ProjectManager.getInstance().setAutoReloadEnabled(next);
            ProjectManager.getInstance().saveAutosave();
            if (next && ui.shaderDirty) {
                ui.pendingAutoReloadAt = System.currentTimeMillis() + 100;
            }
            ui.showToast(next
                    ? AmbianticaI18n.tr("gui.ambiantica.toast.auto_on", "Auto-Reload enabled")
                    : AmbianticaI18n.tr("gui.ambiantica.toast.auto_off", "Auto-Reload paused (press F5 to reload)"),
                    effHighlight);
        });

        Text setTxt = AmbianticaI18n.text("gui.ambiantica.btn.settings", "Settings");
        int setW = compact ? 24 : Math.min(96, tr.getWidth(setTxt) + 24);
        int setX = autoX - 4 - setW;
        drawToolbarBtn(ctx, tr, setX, 7, setW, 24, compact ? null : setTxt, DrawUtils.Icon.SETTINGS,
                ui.isSettingsModalOpen ? effPrimary : theme.buttonBg,
                ui.isSettingsModalOpen ? 0xFFFFFFFF : theme.textPrimary,
                mouseX, mouseY, ui.screen::openSettingsModal);

        boolean hasErr = (ui.lastCompilationResult != null && !ui.lastCompilationResult.isSuccess())
                || (ui.lastReloadReport != null && ui.lastReloadReport.irisDetected() && !ui.lastReloadReport.success());
        int glslW = compact ? 44 : 58;
        int glslX = setX - 4 - glslW;
        drawToolbarBtn(ctx, tr, glslX, 7, glslW, 24,
                hasErr ? AmbianticaI18n.cachedLiteral("! GLSL") : AmbianticaI18n.cachedLiteral("GLSL"),
                DrawUtils.Icon.CODE,
                hasErr ? 0xFF5A1D24 : theme.buttonBg,
                hasErr ? theme.accentDanger : effHighlight,
                mouseX, mouseY, ui.screen::openGlslDiagnosticsModal);

        Text expTxt = AmbianticaI18n.text("gui.ambiantica.btn.export", "Export Zip");
        int expW = compact ? 26 : Math.min(88, tr.getWidth(expTxt) + 24);
        int expX = glslX - 4 - expW;
        drawToolbarBtn(ctx, tr, expX, 7, expW, 24, compact ? null : expTxt, DrawUtils.Icon.SAVE,
                ui.isExportModalOpen ? effPrimary : theme.buttonBg,
                ui.isExportModalOpen ? 0xFFFFFFFF : theme.textPrimary,
                mouseX, mouseY, ui.screen::openExportModal);

        int openBugs = BugReportManager.getInstance().getOpenCount();
        String bugLabelStr = openBugs > 0
                ? (compact ? String.valueOf(openBugs) : AmbianticaI18n.tr("gui.ambiantica.btn.bugs_count", "Bugs (%d)", openBugs))
                : (compact ? "" : AmbianticaI18n.tr("gui.ambiantica.btn.bugs", "Bugs"));
        Text bugTxt = bugLabelStr.isEmpty() ? null : AmbianticaI18n.cachedLiteral(bugLabelStr);
        int bugW = bugTxt == null ? 26 : Math.min(82, tr.getWidth(bugTxt) + 24);
        int bugX = expX - 4 - bugW;
        int bugBg = ui.isDebugModalOpen ? effPrimary : (openBugs > 0 ? 0xFF4C3315 : theme.buttonBg);
        int bugCol = ui.isDebugModalOpen ? 0xFFFFFFFF : (openBugs > 0 ? theme.accentWarning : theme.textPrimary);
        drawToolbarBtn(ctx, tr, bugX, 7, bugW, 24, bugTxt, DrawUtils.Icon.BUG,
                bugBg, bugCol, mouseX, mouseY, ui.screen::openDebugModal);
    }

    private void drawToolbarBtn(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                                Text label, DrawUtils.Icon icon, int bgCol, int textCol,
                                int mouseX, int mouseY, Runnable action) {
        String key = "tb_" + (icon != null ? icon.name() : "t") + "_" + (label != null ? label.getString() : String.valueOf(x));
        StudioUiContext.drawFlatButton(ctx, tr, x, y, w, h, label, icon, bgCol, UITheme.current().borderColor, textCol,
                mouseX, mouseY, true, ui.animator, key);
        ui.toolbarClicks.add(x, y, w, h, action);
    }

    void renderLeftPanel(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenH) {
        ui.leftPanelClicks.reset();
        int animLw = ui.getLeftWidth();
        if (animLw <= 0) return;

        UITheme.StudioTheme theme = UITheme.current();
        int lw = ui.getRawLeftWidth();
        int slideX = animLw - lw;
        int topY = ui.topBarHeight;
        boolean interactive = ui.leftPanelVisible && ui.leftPanelSlide > 0.85f;
        int cr = UITheme.controlCornerRadius();
        int effHighlight = UITheme.effectiveAccentHighlight(theme);

        ctx.enableScissor(0, topY, animLw, screenH);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(slideX, 0.0f, 0.0f);

        ctx.fill(0, topY, lw, screenH, UITheme.effectivePanelBg(theme));

        ctx.fill(0, topY, lw, topY + 26, theme.panelHeaderBg);
        ctx.fill(0, topY + 25, lw, topY + 26, theme.borderColor);
        Text libTitle = AmbianticaI18n.text("gui.ambiantica.node_library", "NODE LIBRARY");
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(libTitle.getString(), Math.max(24, lw - 34))),
                10, topY + 9, theme.textBright, false);
        if (interactive) {
            drawPanelCollapseBtn(ctx, lw - 22, topY + 4, DrawUtils.Icon.CHEVRON_LEFT, mouseX, mouseY, ui.leftPanelClicks, () -> {
                ui.leftPanelVisible = false;
                ProjectManager.getInstance().setLeftPanelVisible(false);
                ProjectManager.getInstance().saveAutosave();
            });
        }

        // Search input field (custom BlenderTextFieldWidget + clear X vector icon)
        int sbX = 8, sbY = topY + 31, sbW = lw - 16, sbH = 19;
        ui.leftSearchField.setX(sbX);
        ui.leftSearchField.setY(sbY);
        ui.leftSearchField.setWidth(sbW);
        ui.leftSearchField.setHeight(sbH);
        ui.leftSearchField.setPlaceholder(AmbianticaI18n.text("gui.ambiantica.search_placeholder", "Search nodes..."));
        ui.leftSearchField.render(ctx, mouseX, mouseY, 0.0f);

        String queryRaw = ui.leftSearchField.getTextValue();
        if (interactive) {
            ui.leftPanelClicks.add(sbX, sbY, sbW - (queryRaw.isEmpty() ? 0 : 18), sbH, () -> {
                ui.screen.commitNumericInput();
                ui.focusField(ui.leftSearchField);
            });
        }
        if (queryRaw.isEmpty()) {
            DrawUtils.drawIcon(ctx, DrawUtils.Icon.SEARCH, sbX + sbW - 14.0f, sbY + 5.0f, 9.0f, theme.textMuted);
        } else {
            DrawUtils.drawIcon(ctx, DrawUtils.Icon.CLOSE, sbX + sbW - 14.0f, sbY + 5.5f, 8.0f, theme.textMuted);
            if (interactive) {
                ui.leftPanelClicks.add(sbX + sbW - 18, sbY, 18, sbH, () -> {
                    ui.leftSearchField.setTextValue("");
                    ui.leftPanelScrollY = 0.0;
                    ui.leftScrollTarget = 0.0;
                });
            }
        }

        int clipTop = topY + 54;
        int clipBottom = screenH;
        int availH = Math.max(1, clipBottom - clipTop);
        String q = queryRaw.trim().toLowerCase(Locale.ROOT);
        boolean filtering = !q.isEmpty();

        ui.filteredLibraryCache.clear();
        NodeRegistry registry = NodeRegistry.getInstance();
        int totalH = 12;
        for (NodeCategory cat : NodeCategory.values()) {
            List<Node> all = registry.getTemplatesByCategory(cat);
            List<Node> matches = null;
            if (!filtering) {
                matches = all;
            } else {
                for (Node n : all) {
                    if (StudioUiContext.matchesNodeQuery(n, q)) {
                        if (matches == null) matches = new ArrayList<>();
                        matches.add(n);
                    }
                }
            }
            if (matches != null && !matches.isEmpty()) {
                ui.filteredLibraryCache.put(cat, matches);
                boolean expanded = filtering || !ui.collapsedCategories.contains(cat);
                totalH += 23 + (expanded ? matches.size() * 21 : 0);
            }
        }
        ui.maxLeftScroll = Math.max(0.0, totalH - availH + 10.0);
        ui.leftPanelScrollY = Math.max(0.0, Math.min(ui.maxLeftScroll, ui.leftPanelScrollY));

        ctx.enableScissor(0, clipTop, animLw, clipBottom);
        int itemY = clipTop + 5 - (int) ui.leftPanelScrollY;
        boolean allowHover = interactive && !ui.isAnyOverlayOpen() && ui.resizingPanel == StudioUiContext.ResizingPanel.NONE;

        for (Map.Entry<NodeCategory, List<Node>> entry : ui.filteredLibraryCache.entrySet()) {
            NodeCategory cat = entry.getKey();
            List<Node> list = entry.getValue();
            boolean expanded = filtering || !ui.collapsedCategories.contains(cat);
            boolean catHov = allowHover && mouseX >= 6 && mouseX <= lw - 8 && mouseY >= itemY && mouseY < itemY + 19
                    && mouseY >= clipTop && mouseY <= clipBottom;

            if (itemY + 19 >= clipTop && itemY <= clipBottom) {
                float chFade = ui.animator.hover("lcat_" + cat.name(), catHov);
                DrawUtils.fillRoundedRect(ctx, 6, itemY, lw - 14, 19, cr,
                        DrawUtils.blendArgb(theme.cardBg, theme.buttonHover, chFade));
                DrawUtils.fillRoundedRect(ctx, 6, itemY + 3, 3, 13, 1, cat.getHeaderColor());
                DrawUtils.drawIcon(ctx, expanded ? DrawUtils.Icon.CHEVRON_DOWN : DrawUtils.Icon.CHEVRON_RIGHT,
                        12.0f, itemY + 5.5f, 8.0f, theme.textBright);
                String catStr = cat.getDisplayName() + " (" + list.size() + ")";
                ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(catStr, lw - 32)),
                        23, itemY + 6, theme.textBright, false);
                if (!filtering && interactive) {
                    int cy0 = Math.max(clipTop, itemY);
                    int cy1 = Math.min(clipBottom, itemY + 19);
                    ui.leftPanelClicks.add(6, cy0, lw - 14, cy1 - cy0, () -> {
                        if (ui.collapsedCategories.contains(cat)) ui.collapsedCategories.remove(cat);
                        else ui.collapsedCategories.add(cat);
                    });
                }
            }
            itemY += 23;

            if (expanded) {
                for (Node template : list) {
                    if (itemY + 19 >= clipTop && itemY <= clipBottom) {
                        boolean hov = allowHover && mouseX >= 10 && mouseX <= lw - 10 && mouseY >= itemY && mouseY < itemY + 19
                                && mouseY >= clipTop && mouseY <= clipBottom;
                        float rowFade = ui.animator.hover("lib_" + template.getTypeId(), hov);
                        if (rowFade > 0.02f) {
                            DrawUtils.fillRoundedRect(ctx, 10, itemY, lw - 18, 19, cr,
                                    DrawUtils.scaleAlpha(theme.buttonHover, rowFade));
                        }
                        if (hov) {
                            ui.hoveredPaletteNode = template;
                            ui.hoveredPaletteAnchorX = animLw + 8;
                            ui.hoveredPaletteAnchorY = itemY;
                            ui.hoveredPaletteAlignLeft = false;
                        }
                        DrawUtils.drawCircle(ctx, 18.0f, itemY + 9.5f, 2.5f + rowFade * 0.45f, template.getCategory().getHeaderColor());
                        String lbl = tr.trimToWidth(template.getTitle(), lw - 36);
                        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(lbl), 25 + Math.round(rowFade * 2.0f), itemY + 6,
                                hov ? theme.textBright : theme.textPrimary, false);

                        if (interactive) {
                            int ny0 = Math.max(clipTop, itemY);
                            int ny1 = Math.min(clipBottom, itemY + 19);
                            ui.leftPanelClicks.add(10, ny0, lw - 18, ny1 - ny0, () -> ui.screen.addNodeAtCenter(template));
                        }
                    }
                    itemY += 21;
                }
            }
        }
        ctx.disableScissor();

        if (ui.maxLeftScroll > 0) {
            int trackH = availH - 6;
            int thumbH = Math.max(16, (int) (trackH * (availH / (double) totalH)));
            int thumbY = clipTop + 3 + (int) ((ui.leftPanelScrollY / ui.maxLeftScroll) * (trackH - thumbH));
            DrawUtils.fillRoundedRect(ctx, lw - 5, thumbY, 3, thumbH, 1, (0x88 << 24) | (effHighlight & 0x00FFFFFF));
        }

        ctx.getMatrices().pop();
        ctx.disableScissor();

        if (interactive) {
            boolean splitActive = !ui.isAnyOverlayOpen() && (ui.resizingPanel == StudioUiContext.ResizingPanel.LEFT
                    || ui.isHoveringLeftSplitter(mouseX, mouseY));
            drawPanelSplitter(ctx, animLw, topY, screenH, splitActive, theme);
        }
    }

    void renderRightPanel(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.inspectorClicks.reset();
        ui.inspectorSliders.reset();
        int animRw = ui.getRightWidth();
        if (animRw <= 0) return;

        UITheme.StudioTheme theme = UITheme.current();
        int rw = ui.getRawRightWidth();
        int rx = screenW - animRw;
        int topY = ui.topBarHeight;
        boolean interactive = ui.rightPanelVisible && ui.rightPanelSlide > 0.85f;
        int effPrimary = UITheme.effectiveAccentPrimary(theme);
        int effHighlight = UITheme.effectiveAccentHighlight(theme);

        ctx.enableScissor(rx, topY, screenW, screenH);

        ctx.fill(rx, topY, screenW, screenH, UITheme.effectivePanelBg(theme));

        ctx.fill(rx, topY, screenW, topY + 26, theme.panelHeaderBg);
        ctx.fill(rx, topY + 25, screenW, topY + 26, theme.borderColor);
        Text propTitle = AmbianticaI18n.text("gui.ambiantica.inspector", "PROPERTIES");
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(propTitle.getString(), Math.max(24, rw - 36))),
                rx + 12, topY + 9, theme.textBright, false);
        if (interactive) {
            drawPanelCollapseBtn(ctx, rx + rw - 22, topY + 4, DrawUtils.Icon.CHEVRON_RIGHT, mouseX, mouseY, ui.inspectorClicks, () -> {
                ui.rightPanelVisible = false;
                ProjectManager.getInstance().setRightPanelVisible(false);
                ProjectManager.getInstance().saveAutosave();
            });
        }

        int selCount = ui.canvas.getMultiSelection().size();
        Node sel = ui.canvas.getSelectedNode();
        if (sel == null) {
            ui.lastSelectedNodeId = null;
            ui.maxRightScroll = 0.0;
            Text hint = AmbianticaI18n.text("gui.ambiantica.select_node_hint", "Select a node to customize");
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(hint.getString(), Math.max(24, rw - 24))),
                    rx + 12, topY + 46, theme.textMuted, false);
            ctx.disableScissor();
            if (interactive) {
                boolean splitActive = !ui.isAnyOverlayOpen() && (ui.resizingPanel == StudioUiContext.ResizingPanel.RIGHT
                        || ui.isHoveringRightSplitter(mouseX, mouseY, screenW));
                drawPanelSplitter(ctx, rx, topY, screenH, splitActive, theme);
            }
            return;
        }

        if (!Objects.equals(ui.lastSelectedNodeId, sel.getId())) {
            ui.lastSelectedNodeId = sel.getId();
            ui.rightPanelScrollY = 0.0;
            ui.rightScrollTarget = 0.0;
            ui.activeNumericKey = null;
            ui.activeNumericCommit = null;
            ui.irisFieldsNodeId = null;
            if (ui.focusedTextField == ui.optionNameField
                    || ui.focusedTextField == ui.irisMinField
                    || ui.focusedTextField == ui.irisMaxField
                    || ui.focusedTextField == ui.irisStepField
                    || ui.focusedTextField == ui.irisChoicesField
                    || ui.focusedTextField == ui.customColorExprField
                    || ui.focusedTextField == ui.customFloatExprField) {
                ui.clearFocusedField();
            }
        }

        int clipTop = topY + 26;
        int availH = Math.max(1, screenH - clipTop);
        ui.maxRightScroll = Math.max(0.0, ui.lastRightContentHeight - availH + 24.0);
        ui.rightPanelScrollY = Math.max(0.0, Math.min(ui.maxRightScroll, ui.rightPanelScrollY));

        ctx.enableScissor(rx, clipTop, screenW, screenH);
        int startCurY = clipTop + 8 - (int) ui.rightPanelScrollY;
        int curY = startCurY;

        if (selCount > 1) {
            DrawUtils.fillRoundedRect(ctx, rx + 10, curY, rw - 20, 44, UITheme.panelCornerRadius(), (0x33 << 24) | (effPrimary & 0x00FFFFFF));
            DrawUtils.strokeRoundedRect(ctx, rx + 10, curY, rw - 20, 44, UITheme.panelCornerRadius(), 1.0f, effPrimary);
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(AmbianticaI18n.tr("gui.ambiantica.multi_selected", "%d nodes selected", selCount)),
                    rx + 16, curY + 5, effHighlight, false);
            int bw = (rw - 36) / 3;
            drawInspectorButton(ctx, tr, rx + 14, curY + 19, bw, 19, AmbianticaI18n.text("gui.ambiantica.btn.mute", "Mute [M]"),
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (ui.canvas.toggleMuteSelection() > 0) ui.markGraphModified();
            });
            drawInspectorButton(ctx, tr, rx + 18 + bw, curY + 19, bw, 19, AmbianticaI18n.text("gui.ambiantica.btn.duplicate", "Duplicate"),
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (!ui.canvas.duplicateSelection().isEmpty()) ui.markGraphModified();
            });
            drawInspectorButton(ctx, tr, rx + 22 + bw * 2, curY + 19, bw, 19, AmbianticaI18n.text("gui.ambiantica.btn.delete", "Delete"),
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (ui.canvas.deleteSelectedNodes() > 0) ui.markGraphModified();
            });
            curY += 52;
        }

        // Selected Node Summary Pill
        DrawUtils.fillRoundedRect(ctx, rx + 10, curY, rw - 20, 32, 4, theme.cardBg);
        DrawUtils.fillRoundedRect(ctx, rx + 10, curY + 4, 3, 24, 1, sel.getCategory().getHeaderColor());
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(sel.getTitle(), Math.max(20, rw - 34))), rx + 18, curY + 5, theme.textBright, false);
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(sel.getCategory().getDisplayName() + " | " + sel.getTypeId(), Math.max(20, rw - 34))),
                rx + 18, curY + 18, theme.textMuted, false);
        curY += 37;

        // Node Action Buttons (Mute, Collapse, Preview, Delete)
        if (sel.getCategory() != NodeCategory.OUTPUT) {
            int btnW = (rw - 34) / 3;
            boolean isIso = sel.getId().equals(ui.isolatedPreviewNodeId);
            drawInspectorButton(ctx, tr, rx + 10, curY, btnW, 19,
                    sel.isMuted() ? AmbianticaI18n.text("gui.ambiantica.btn.unmute", "Unmute [M]") : AmbianticaI18n.text("gui.ambiantica.btn.mute", "Mute [M]"),
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (ui.canvas.toggleMuteSelection() > 0) ui.markGraphModified();
            });
            drawInspectorButton(ctx, tr, rx + 14 + btnW, curY, btnW, 19,
                    isIso ? AmbianticaI18n.text("gui.ambiantica.btn.stop_preview", "Exit Preview") : AmbianticaI18n.text("gui.ambiantica.btn.preview", "Preview"),
                    clipTop, screenH, mouseX, mouseY, () -> ui.screen.toggleIsolatePreview(sel.getId()));
            drawInspectorButton(ctx, tr, rx + 18 + btnW * 2, curY, btnW, 19,
                    AmbianticaI18n.text("gui.ambiantica.btn.delete", "Delete"),
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (ui.canvas.deleteSelectedNodes() > 0) ui.markGraphModified();
            });
            curY += 24;
        } else {
            curY += 2;
        }

        // Beginner Documentation Guide Box
        curY = renderInspectorGuideBox(ctx, tr, rx, curY, rw, clipTop, screenH, sel, mouseX, mouseY, theme);

        // Specific Node Controls
        if (sel instanceof FloatConstantNode) {
            float valProp = parseFloat(sel.getProperty("value", "1.0"), 1.0f);
            curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "prop_val", "Value", valProp, -10.0f, 10.0f, 0.05f, mouseX, mouseY, false, val -> {
                sel.setProperty("value", String.format(Locale.US, "%.4f", val));
                ui.shaderDirty = true;
            }, val -> {
                ui.canvas.recordMutation("Edit Float Value", () -> sel.setProperty("value", String.format(Locale.US, "%.4f", val)));
                ui.markGraphModified();
            });
            curY = renderExposeOptionControls(ctx, tr, rx, rw, curY, clipTop, screenH, sel, mouseX, mouseY, theme);
        }

        Node.SelectorSpec selSpec = sel.getSelectorSpec();
        if (selSpec != null) {
            curY = renderCycleSelector(ctx, tr, rx, rw, curY, clipTop, screenH,
                    selSpec.inspectorLabel(), selSpec.undoLabel(), sel, selSpec.propertyKey(), selSpec.values(), selSpec.labels(), mouseX, mouseY);
        }
        for (Node.SelectorSpec extraSpec : sel.getExtraSelectorSpecs()) {
            curY = renderCycleSelector(ctx, tr, rx, rw, curY, clipTop, screenH,
                    extraSpec.inspectorLabel(), extraSpec.undoLabel(), sel, extraSpec.propertyKey(), extraSpec.values(), extraSpec.labels(), mouseX, mouseY);
        }
        if (sel instanceof BiomeConditionNode) {
            float transSec = ((BiomeConditionNode) sel).getTransitionSeconds();
            curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "bio_trans",
                    AmbianticaI18n.tr("gui.ambiantica.biome.transition", "Transition (s)"),
                    transSec, 0.0f, 6.0f, 0.1f, mouseX, mouseY, true,
                    val -> {
                        sel.setProperty("transition", String.format(Locale.US, "%.2f", val));
                        ui.shaderDirty = true;
                    },
                    val -> {
                        ui.canvas.recordMutation("Edit Biome Transition", () -> sel.setProperty("transition", String.format(Locale.US, "%.2f", val)));
                        ui.markGraphModified();
                    });
        }
        if (sel instanceof CustomGlslNode && ((CustomGlslNode) sel).getSnippet() == CustomGlslNode.Snippet.CUSTOM_EXPR) {
            ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.custom_glsl.color", "Color GLSL (col,a,b,v,uv,t):"),
                    rx + 12, curY, theme.textMuted, false);
            curY += 12;
            curY = renderIrisTextBox(ctx, ui.customColorExprField, sel, "customColorExpr", "vec4(col.rgb, col.a)",
                    rx + 12, curY, rw - 24, 19, clipTop, screenH, mouseX, mouseY) + 5;
            ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.custom_glsl.float", "Float GLSL (col,a,b,v,uv,t):"),
                    rx + 12, curY, theme.textMuted, false);
            curY += 12;
            curY = renderIrisTextBox(ctx, ui.customFloatExprField, sel, "customFloatExpr", "a * 0.5 + b",
                    rx + 12, curY, rw - 24, 19, clipTop, screenH, mouseX, mouseY) + 6;
        }
        if (sel instanceof ColorConstantNode) {
            float r = clamp01(parseFloat(sel.getProperty("r", "1.0"), 1.0f));
            float g = clamp01(parseFloat(sel.getProperty("g", "0.53"), 0.53f));
            float b = clamp01(parseFloat(sel.getProperty("b", "0.0"), 0.0f));
            float a = clamp01(parseFloat(sel.getProperty("a", "1.0"), 1.0f));
            int sw = 0xFF000000 | (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
            DrawUtils.fillRoundedRect(ctx, rx + 12, curY, rw - 24, 16, 3, sw);
            DrawUtils.strokeRoundedRect(ctx, rx + 12, curY, rw - 24, 16, 3, 1.0f, 0x88FFFFFF);
            curY += 21;
            curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "cc_r", "Red", r, 0f, 1f, 0.02f, mouseX, mouseY, true,
                    val -> { sel.setProperty("r", String.format(Locale.US, "%.3f", val)); ui.shaderDirty = true; },
                    val -> { ui.canvas.recordMutation("Edit Color Red", () -> sel.setProperty("r", String.format(Locale.US, "%.3f", val))); ui.markGraphModified(); });
            curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "cc_g", "Green", g, 0f, 1f, 0.02f, mouseX, mouseY, true,
                    val -> { sel.setProperty("g", String.format(Locale.US, "%.3f", val)); ui.shaderDirty = true; },
                    val -> { ui.canvas.recordMutation("Edit Color Green", () -> sel.setProperty("g", String.format(Locale.US, "%.3f", val))); ui.markGraphModified(); });
            curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "cc_b", "Blue", b, 0f, 1f, 0.02f, mouseX, mouseY, true,
                    val -> { sel.setProperty("b", String.format(Locale.US, "%.3f", val)); ui.shaderDirty = true; },
                    val -> { ui.canvas.recordMutation("Edit Color Blue", () -> sel.setProperty("b", String.format(Locale.US, "%.3f", val))); ui.markGraphModified(); });
            curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "cc_a", "Alpha", a, 0f, 1f, 0.02f, mouseX, mouseY, true,
                    val -> { sel.setProperty("a", String.format(Locale.US, "%.3f", val)); ui.shaderDirty = true; },
                    val -> { ui.canvas.recordMutation("Edit Color Alpha", () -> sel.setProperty("a", String.format(Locale.US, "%.3f", val))); ui.markGraphModified(); });
            curY = renderExposeOptionControls(ctx, tr, rx, rw, curY, clipTop, screenH, sel, mouseX, mouseY, theme);
        }

        // Pin Defaults
        if (!sel.getInputs().isEmpty()) {
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral("INPUTS & PARAMETERS"), rx + 12, curY, theme.accentHighlight, false);
            curY += 14;
            for (Pin pin : sel.getInputs()) {
                Connection conn = findIncomingConnection(sel.getId(), pin.getId());
                if (conn != null) {
                    DrawUtils.fillRoundedRect(ctx, rx + 12, curY, rw - 24, 34, 3, theme.cardBg);
                    DrawUtils.drawCircle(ctx, rx + 20.0f, curY + 9.0f, 3.2f, pin.getType().getColorRgba());
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(pin.getName(), Math.max(20, rw - 44))),
                            rx + 27, curY + 5, theme.textBright, false);
                    int discW = Math.min(74, Math.max(52, rw / 3));
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth("-> " + conn.getFromNodeId(), Math.max(16, rw - discW - 36))),
                            rx + 18, curY + 19, theme.textMuted, false);
                    drawInspectorButton(ctx, tr, rx + rw - discW - 16, curY + 13, discW, 18,
                            AmbianticaI18n.text("gui.ambiantica.btn.disconnect", "Disconnect"),
                            clipTop, screenH, mouseX, mouseY, () -> {
                        ui.canvas.recordMutation("Disconnect " + pin.getName(), () -> ui.graph.disconnect(conn.getId()));
                        ui.markGraphModified();
                    });
                    curY += 38;
                } else if (pin.getType() == PinType.FLOAT) {
                    float curVal = parseFloat(pin.getDefaultValue(), 1.0f);
                    float[] range = resolvePinRange(pin);
                    curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "pin_" + pin.getId(), pin.getName(),
                            curVal, range[0], range[1], range[2], mouseX, mouseY, false,
                            val -> { pin.setDefaultValue(String.format(Locale.US, "%.4f", val)); ui.shaderDirty = true; },
                            val -> { ui.canvas.recordMutation("Edit " + pin.getName(), () -> pin.setDefaultValue(String.format(Locale.US, "%.4f", val))); ui.markGraphModified(); });
                } else if (pin.getType() == PinType.COLOR || pin.getType() == PinType.VEC3 || pin.getType() == PinType.VEC4) {
                    float[] rgba = parseColorVec(pin.getDefaultValue());
                    int sw = 0xFF000000 | (Math.round(clamp01(rgba[0]) * 255) << 16) | (Math.round(clamp01(rgba[1]) * 255) << 8) | Math.round(clamp01(rgba[2]) * 255);
                    DrawUtils.drawCircle(ctx, rx + 17.0f, curY + 5.0f, 3.0f, pin.getType().getColorRgba());
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(pin.getName(), Math.max(20, rw - 68))), rx + 24, curY + 1, theme.textBright, false);
                    DrawUtils.fillRoundedRect(ctx, rx + rw - 38, curY, 26, 12, 3, sw);
                    DrawUtils.strokeRoundedRect(ctx, rx + rw - 38, curY, 26, 12, 3, 1.0f, 0x88FFFFFF);
                    curY += 15;
                    curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "pin_" + pin.getId() + "_r", "Red", rgba[0], 0f, 1f, 0.02f, mouseX, mouseY, true,
                            val -> { rgba[0] = val; pin.setDefaultValue(formatColorVec(rgba, pin.getType())); ui.shaderDirty = true; },
                            val -> { rgba[0] = val; ui.canvas.recordMutation("Edit " + pin.getName() + " Red", () -> pin.setDefaultValue(formatColorVec(rgba, pin.getType()))); ui.markGraphModified(); });
                    curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "pin_" + pin.getId() + "_g", "Green", rgba[1], 0f, 1f, 0.02f, mouseX, mouseY, true,
                            val -> { rgba[1] = val; pin.setDefaultValue(formatColorVec(rgba, pin.getType())); ui.shaderDirty = true; },
                            val -> { rgba[1] = val; ui.canvas.recordMutation("Edit " + pin.getName() + " Green", () -> pin.setDefaultValue(formatColorVec(rgba, pin.getType()))); ui.markGraphModified(); });
                    curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "pin_" + pin.getId() + "_b", "Blue", rgba[2], 0f, 1f, 0.02f, mouseX, mouseY, true,
                            val -> { rgba[2] = val; pin.setDefaultValue(formatColorVec(rgba, pin.getType())); ui.shaderDirty = true; },
                            val -> { rgba[2] = val; ui.canvas.recordMutation("Edit " + pin.getName() + " Blue", () -> pin.setDefaultValue(formatColorVec(rgba, pin.getType()))); ui.markGraphModified(); });
                    if (pin.getType() != PinType.VEC3) {
                        curY = renderSliderRow(ctx, tr, rx, rw, curY, clipTop, screenH, "pin_" + pin.getId() + "_a", "Alpha", rgba[3], 0f, 1f, 0.02f, mouseX, mouseY, true,
                                val -> { rgba[3] = val; pin.setDefaultValue(formatColorVec(rgba, pin.getType())); ui.shaderDirty = true; },
                                val -> { rgba[3] = val; ui.canvas.recordMutation("Edit " + pin.getName() + " Alpha", () -> pin.setDefaultValue(formatColorVec(rgba, pin.getType()))); ui.markGraphModified(); });
                    }
                    curY += 3;
                } else {
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(pin.getName() + ":"), rx + 12, curY, theme.textMuted, false);
                    curY += 12;
                    DrawUtils.fillRoundedRect(ctx, rx + 12, curY, rw - 24, 19, 3, theme.fieldBg);
                    DrawUtils.strokeRoundedRect(ctx, rx + 12, curY, rw - 24, 19, 3, 1.0f, theme.borderColor);
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(pin.getDefaultValue(), Math.max(20, rw - 36))), rx + 18, curY + 6, theme.textPrimary, false);
                    curY += 24;
                }
            }
        }

        ui.lastRightContentHeight = Math.max(0, curY - startCurY);
        ctx.disableScissor();

        if (ui.maxRightScroll > 0 && ui.lastRightContentHeight > 0) {
            int trackH = availH - 6;
            int thumbH = Math.max(16, (int) (trackH * (availH / (double) (ui.lastRightContentHeight + 24))));
            int thumbY = clipTop + 3 + (int) ((ui.rightPanelScrollY / ui.maxRightScroll) * (trackH - thumbH));
            DrawUtils.fillRoundedRect(ctx, rx + rw - 5, thumbY, 3, thumbH, 1, (0x88 << 24) | (effHighlight & 0x00FFFFFF));
        }

        ctx.disableScissor();
        if (interactive) {
            boolean splitActive = !ui.isAnyOverlayOpen() && (ui.resizingPanel == StudioUiContext.ResizingPanel.RIGHT
                    || ui.isHoveringRightSplitter(mouseX, mouseY, screenW));
            drawPanelSplitter(ctx, rx, topY, screenH, splitActive, theme);
        }
    }

    private int renderInspectorGuideBox(DrawContext ctx, TextRenderer tr, int rx, int curY, int rw,
                                        int clipTop, int clipBottom, Node sel, int mouseX, int mouseY,
                                        UITheme.StudioTheme theme) {
        int cardX = rx + 10;
        int cardW = rw - 20;
        StudioUiContext.CachedDocLayout layout = ui.showInspectorGuide ? ui.getOrBuildDocLayout(tr, sel, cardW - 16) : null;
        int headerH = 21;
        int cardH = ui.showInspectorGuide ? headerH + layout.bodyHeight : headerH;

        boolean hov = mouseX >= cardX && mouseX <= cardX + cardW && mouseY >= curY && mouseY < curY + headerH
                && curY + headerH >= clipTop && curY <= clipBottom;
        int catCol = sel.getCategory().getHeaderColor();
        DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, cardH, 4, theme.cardBg);
        int hdrTint = hov ? theme.buttonHover : DrawUtils.blendArgb(theme.panelHeaderBg, catCol, 0.16f);
        if (ui.showInspectorGuide) {
            DrawUtils.fillRoundedTopRect(ctx, cardX, curY, cardW, headerH, 4, hdrTint);
            ctx.fill(cardX + 1, curY + headerH - 1, cardX + cardW - 1, curY + headerH, theme.borderColor);
        } else {
            DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, headerH, 4, hdrTint);
        }
        DrawUtils.strokeRoundedRect(ctx, cardX, curY, cardW, cardH, 4, 1.0f, theme.borderColor);
        DrawUtils.drawIcon(ctx, ui.showInspectorGuide ? DrawUtils.Icon.CHEVRON_DOWN : DrawUtils.Icon.CHEVRON_RIGHT,
                cardX + 6.0f, curY + 6.5f, 8.0f, theme.textBright);
        Text guideTitle = AmbianticaI18n.text("gui.ambiantica.doc.title", "HOW IT WORKS");
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(guideTitle.getString(), Math.max(20, cardW - 24))),
                cardX + 18, curY + 7, theme.textBright, false);

        if (curY + headerH >= clipTop && curY <= clipBottom) {
            int y0 = Math.max(clipTop, curY);
            int y1 = Math.min(clipBottom, curY + headerH);
            ui.inspectorClicks.add(cardX, y0, cardW, y1 - y0, () -> {
                ui.showInspectorGuide = !ui.showInspectorGuide;
                ProjectManager.getInstance().setShowInspectorGuide(ui.showInspectorGuide);
                ProjectManager.getInstance().saveAutosave();
            });
        }

        if (ui.showInspectorGuide) {
            int tipCol = DrawUtils.blendArgb(theme.accentHighlight, 0xFFFFFFFF, 0.25f);
            drawDocBody(ctx, tr, layout, cardX + 8, curY + headerH + 5, theme.textPrimary, tipCol);
        }
        return curY + cardH + 8;
    }

    private int renderExposeOptionControls(DrawContext ctx, TextRenderer tr, int rx, int rw, int curY,
                                           int clipTop, int clipBottom, Node sel, int mouseX, int mouseY,
                                           UITheme.StudioTheme theme) {
        boolean exposed = "true".equalsIgnoreCase(sel.getProperty("exposed", "false"));
        int rowX = rx + 12, rowW = rw - 24, rowH = 19;
        boolean hov = curY + rowH >= clipTop && curY <= clipBottom
                && mouseX >= rowX && mouseX <= rowX + rowW && mouseY >= curY && mouseY <= curY + rowH;
        DrawUtils.drawFlatCheckbox(ctx, rowX, curY + 3, 13, exposed, hov, theme);
        Text exposeTitle = AmbianticaI18n.text("gui.ambiantica.iris.expose", "Expose in Iris Options");
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(exposeTitle.getString(), Math.max(20, rowW - 22))),
                rowX + 18, curY + 6, hov ? theme.textBright : theme.textPrimary, false);
        if (curY + rowH >= clipTop && curY <= clipBottom) {
            ui.inspectorClicks.add(rowX, Math.max(clipTop, curY), rowW, Math.min(clipBottom, curY + rowH) - Math.max(clipTop, curY), () -> {
                ui.canvas.recordMutation("Toggle Iris Option", () -> sel.setProperty("exposed", exposed ? "false" : "true"));
                ui.markGraphModified();
            });
        }
        curY += 23;

        if (exposed) {
            ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.iris.option_name", "Iris Option Label:"),
                    rx + 12, curY, theme.textMuted, false);
            curY += 12;
            boolean editing = ui.focusedTextField == ui.optionNameField && Objects.equals(ui.optionNameNodeId, sel.getId());
            if (!editing) {
                ui.optionNameField.setTextValue(sel.getProperty("optionName", ""));
            }
            ui.optionNameField.setX(rowX);
            ui.optionNameField.setY(curY);
            ui.optionNameField.setWidth(rowW);
            ui.optionNameField.setHeight(19);
            ui.optionNameField.setPlaceholder(AmbianticaI18n.cachedLiteral(sel.getId()));
            ui.optionNameField.render(ctx, mouseX, mouseY, 0.0f);
            if (curY + 19 >= clipTop && curY <= clipBottom) {
                ui.inspectorClicks.add(rowX, Math.max(clipTop, curY), rowW, Math.min(clipBottom, curY + 19) - Math.max(clipTop, curY), () -> {
                    ui.screen.commitNumericInput();
                    ui.screen.commitTextInput();
                    ui.optionNameNodeId = sel.getId();
                    ui.optionNameField.setTextValue(sel.getProperty("optionName", ""));
                    ui.focusField(ui.optionNameField);
                });
            }
            curY += 24;

            boolean isSlider = !"BUTTONS".equalsIgnoreCase(sel.getProperty("irisType", "SLIDER"));
            ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.iris.mode", "Iris Control Type:"),
                    rx + 12, curY, theme.textMuted, false);
            curY += 12;
            int halfW = (rowW - 4) / 2;
            drawIrisModeButton(ctx, tr, rowX, curY, halfW, 19,
                    AmbianticaI18n.text("gui.ambiantica.iris.mode.slider", "Slider"), isSlider,
                    clipTop, clipBottom, mouseX, mouseY, theme, () -> {
                if (!isSlider) {
                    ui.canvas.recordMutation("Iris Slider Mode", () -> sel.setProperty("irisType", "SLIDER"));
                    ui.markGraphModified();
                }
            });
            drawIrisModeButton(ctx, tr, rowX + halfW + 4, curY, rowW - halfW - 4, 19,
                    AmbianticaI18n.text("gui.ambiantica.iris.mode.buttons", "Click Values"), !isSlider,
                    clipTop, clipBottom, mouseX, mouseY, theme, () -> {
                if (isSlider) {
                    ui.canvas.recordMutation("Iris Button Mode", () -> sel.setProperty("irisType", "BUTTONS"));
                    ui.markGraphModified();
                }
            });
            curY += 24;

            if (sel instanceof FloatConstantNode) {
                if (isSlider) {
                    int colW = (rowW - 8) / 3;
                    curY = renderIrisRangeRow(ctx, tr, rowX, curY, colW, clipTop, clipBottom, sel, mouseX, mouseY, theme);
                } else {
                    ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.iris.choices", "Values (space-separated):"),
                            rx + 12, curY, theme.textMuted, false);
                    curY += 12;
                    curY = renderIrisTextBox(ctx, ui.irisChoicesField, sel, "irisChoices", "0.5 1.0 1.5 2.0",
                            rowX, curY, rowW, 19, clipTop, clipBottom, mouseX, mouseY);
                    curY += 4;
                }
            }
        }
        return curY;
    }

    private void drawIrisModeButton(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                                    Text label, boolean active, int clipTop, int clipBottom,
                                    int mouseX, int mouseY, UITheme.StudioTheme theme, Runnable action) {
        boolean inClip = y + h >= clipTop && y <= clipBottom;
        int bg = active ? UITheme.effectiveAccentPrimary(theme) : theme.buttonBg;
        int stroke = active ? UITheme.effectiveAccentHighlight(theme) : theme.borderColor;
        int textCol = active ? 0xFFFFFFFF : theme.textPrimary;
        StudioUiContext.drawFlatButton(ctx, tr, x, y, w, h, label, null, bg, stroke, textCol, mouseX, mouseY, inClip, ui.animator, "iris_" + x);
        if (inClip) {
            int y0 = Math.max(clipTop, y), y1 = Math.min(clipBottom, y + h);
            ui.inspectorClicks.add(x, y0, w, y1 - y0, action);
        }
    }

    private int renderIrisRangeRow(DrawContext ctx, TextRenderer tr, int rowX, int curY, int colW,
                                   int clipTop, int clipBottom, Node sel,
                                   int mouseX, int mouseY, UITheme.StudioTheme theme) {
        ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.iris.min", "Min"), rowX, curY, theme.textMuted, false);
        ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.iris.max", "Max"), rowX + colW + 4, curY, theme.textMuted, false);
        ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.iris.step", "Step"), rowX + (colW + 4) * 2, curY, theme.textMuted, false);
        curY += 11;
        renderIrisTextBox(ctx, ui.irisMinField, sel, "irisMin", "Auto", rowX, curY, colW, 18, clipTop, clipBottom, mouseX, mouseY);
        renderIrisTextBox(ctx, ui.irisMaxField, sel, "irisMax", "Auto", rowX + colW + 4, curY, colW, 18, clipTop, clipBottom, mouseX, mouseY);
        renderIrisTextBox(ctx, ui.irisStepField, sel, "irisStep", "Auto", rowX + (colW + 4) * 2, curY, colW, 18, clipTop, clipBottom, mouseX, mouseY);
        return curY + 23;
    }

    private int renderIrisTextBox(DrawContext ctx, com.ambiantica.ui.widget.BlenderTextFieldWidget field,
                                  Node sel, String propKey, String placeholder,
                                  int x, int y, int w, int h, int clipTop, int clipBottom, int mouseX, int mouseY) {
        boolean editing = ui.focusedTextField == field && Objects.equals(ui.irisFieldsNodeId, sel.getId());
        if (!editing) {
            field.setTextValue(sel.getProperty(propKey, ""));
        }
        field.setX(x);
        field.setY(y);
        field.setWidth(w);
        field.setHeight(h);
        field.setPlaceholder(AmbianticaI18n.cachedLiteral(placeholder));
        field.render(ctx, mouseX, mouseY, 0.0f);
        if (y + h >= clipTop && y <= clipBottom) {
            int y0 = Math.max(clipTop, y), y1 = Math.min(clipBottom, y + h);
            ui.inspectorClicks.add(x, y0, w, y1 - y0, () -> {
                ui.screen.commitNumericInput();
                ui.screen.commitTextInput();
                ui.irisFieldsNodeId = sel.getId();
                field.setTextValue(sel.getProperty(propKey, ""));
                ui.focusField(field);
            });
        }
        return y + h;
    }

    private int renderCycleSelector(DrawContext ctx, TextRenderer tr, int rx, int rw, int curY,
                                    int clipTop, int clipBottom, String label, String undoLabel,
                                    Node sel, String propKey, String[] values, String[] displayLabels,
                                    int mouseX, int mouseY) {
        UITheme.StudioTheme theme = UITheme.current();
        String current = sel.getProperty(propKey, values[0]);
        int curIdx = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equalsIgnoreCase(current)) { curIdx = i; break; }
        }
        final int prevIdx = (curIdx - 1 + values.length) % values.length;
        final int nextIdx = (curIdx + 1) % values.length;

        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(label), rx + 12, curY, theme.textMuted, false);
        curY += 12;
        drawInspectorButton(ctx, tr, rx + 12, curY, 22, 19, null, DrawUtils.Icon.CHEVRON_LEFT, clipTop, clipBottom, mouseX, mouseY, () -> {
            ui.canvas.recordMutation(undoLabel, () -> sel.setProperty(propKey, values[prevIdx]));
            ui.markGraphModified();
        });
        int boxX = rx + 37;
        int boxW = rw - 74;
        boolean inClip = curY + 19 >= clipTop && curY <= clipBottom;
        boolean boxHov = inClip && mouseX >= boxX && mouseX <= boxX + boxW && mouseY >= curY && mouseY <= curY + 19;
        DrawUtils.fillRoundedRect(ctx, boxX, curY, boxW, 19, UITheme.controlCornerRadius(),
                boxHov ? theme.buttonHover : theme.fieldBg);
        DrawUtils.strokeRoundedRect(ctx, boxX, curY, boxW, 19, UITheme.controlCornerRadius(), 1.0f,
                boxHov ? UITheme.effectiveAccentHighlight(theme) : theme.borderColor);
        String disp = tr.trimToWidth(displayLabels[curIdx], boxW - 18);
        Text dispTxt = AmbianticaI18n.cachedLiteral(disp);
        int tw = tr.getWidth(dispTxt);
        ctx.drawText(tr, dispTxt, boxX + Math.max(4, (boxW - tw - 8) / 2), curY + 6, theme.textBright, false);
        DrawUtils.drawIcon(ctx, DrawUtils.Icon.CHEVRON_DOWN, boxX + boxW - 12.0f, curY + 6.0f, 7.5f,
                boxHov ? theme.textBright : theme.textMuted);
        if (inClip) {
            final int anchorY = curY + 21;
            int y0 = Math.max(clipTop, curY), y1 = Math.min(clipBottom, curY + 19);
            ui.inspectorClicks.add(boxX, y0, boxW, y1 - y0, () ->
                    ui.openOptionDropdown(sel, propKey, undoLabel, values, displayLabels, boxX, anchorY, Math.max(boxW, 148)));
        }

        drawInspectorButton(ctx, tr, rx + rw - 34, curY, 22, 19, null, DrawUtils.Icon.CHEVRON_RIGHT, clipTop, clipBottom, mouseX, mouseY, () -> {
            ui.canvas.recordMutation(undoLabel, () -> sel.setProperty(propKey, values[nextIdx]));
            ui.markGraphModified();
        });
        return curY + 25;
    }

    private int renderSliderRow(DrawContext ctx, TextRenderer tr, int rx, int rw, int curY,
                                int clipTop, int clipBottom, String keyId, String label,
                                float curVal, float min, float max, float step,
                                int mouseX, int mouseY, boolean clampManual,
                                Consumer<Float> onDragUpdate, Consumer<Float> onDiscreteCommit) {
        UITheme.StudioTheme theme = UITheme.current();
        int trackX = rx + 12;
        int trackW = rw - 24;
        int trackH = 18;
        boolean inClip = curY + trackH >= clipTop && curY <= clipBottom;

        int fillColor = theme.accentPrimary;
        if ("Red".equalsIgnoreCase(label)) fillColor = 0xFFB83939;
        else if ("Green".equalsIgnoreCase(label)) fillColor = 0xFF398F4F;
        else if ("Blue".equalsIgnoreCase(label)) fillColor = 0xFF3B66B8;
        else if ("Alpha".equalsIgnoreCase(label)) fillColor = 0xFF6B7280;

        boolean editing = keyId.equals(ui.activeNumericKey);
        String fmt = step < 0.01f ? "%.3f" : "%.2f";
        String valStr = String.format(Locale.US, fmt, curVal);

        StudioUiContext.drawBlenderSliderBar(ctx, tr, trackX, curY, trackW, trackH, label, valStr,
                curVal, min, max, fillColor, editing, ui.activeNumericBuffer, mouseX, mouseY, inClip, theme);

        if (inClip && !editing) {
            int arrowW = 13;
            int numZoneW = 46;
            int numZoneX = trackX + trackW - arrowW - numZoneW;
            int y0 = Math.max(clipTop, curY);
            int y1 = Math.min(clipBottom, curY + trackH);
            int ch = y1 - y0;
            ui.inspectorClicks.add(trackX, y0, arrowW, ch, () -> onDiscreteCommit.accept(Math.max(min, curVal - step)));
            ui.inspectorClicks.add(trackX + trackW - arrowW, y0, arrowW, ch, () -> onDiscreteCommit.accept(Math.min(max, curVal + step)));
            ui.inspectorClicks.add(numZoneX, y0, numZoneW, ch, () -> {
                ui.screen.commitNumericInput();
                ui.activeNumericKey = keyId;
                ui.activeNumericBuffer = valStr;
                ui.activeNumericCommit = typed -> onDiscreteCommit.accept(clampManual ? Math.max(min, Math.min(max, typed)) : typed);
            });
            ui.inspectorSliders.add(trackX + arrowW, y0, trackW - arrowW * 2, ch, min, max, curVal, onDragUpdate);
        }
        return curY + 22;
    }

    private void drawInspectorButton(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                                     Text label, int clipTop, int clipBottom,
                                     int mouseX, int mouseY, Runnable action) {
        drawInspectorButton(ctx, tr, x, y, w, h, label, null, clipTop, clipBottom, mouseX, mouseY, action);
    }

    private void drawInspectorButton(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                                     Text label, DrawUtils.Icon icon, int clipTop, int clipBottom,
                                     int mouseX, int mouseY, Runnable action) {
        UITheme.StudioTheme theme = UITheme.current();
        boolean inClip = ui.rightPanelVisible && ui.rightPanelSlide > 0.85f && y + h >= clipTop && y <= clipBottom;
        String key = "insp_" + (label != null ? label.getString() : (icon != null ? icon.name() : "")) + "_" + x;
        StudioUiContext.drawFlatButton(ctx, tr, x, y, w, h, label, icon, theme.buttonBg, theme.borderColor, theme.textPrimary,
                mouseX, mouseY, inClip, ui.animator, key);
        if (inClip) {
            int y0 = Math.max(clipTop, y);
            int y1 = Math.min(clipBottom, y + h);
            ui.inspectorClicks.add(x, y0, w, y1 - y0, action);
        }
    }

    private void drawPanelCollapseBtn(DrawContext ctx, int x, int y, DrawUtils.Icon icon,
                                      int mouseX, int mouseY, StudioUiContext.ClickPool clicks, Runnable action) {
        UITheme.StudioTheme theme = UITheme.current();
        boolean hov = mouseX >= x && mouseX <= x + 18 && mouseY >= y && mouseY <= y + 18;
        float fade = ui.animator.hover("col_" + icon.name(), hov);
        if (fade > 0.02f) {
            DrawUtils.fillRoundedRect(ctx, x, y, 18, 18, UITheme.controlCornerRadius(), DrawUtils.scaleAlpha(theme.buttonHover, fade));
            DrawUtils.strokeRoundedRect(ctx, x, y, 18, 18, UITheme.controlCornerRadius(), 1.0f, DrawUtils.scaleAlpha(theme.borderColor, fade));
        }
        DrawUtils.drawIcon(ctx, icon, x + 5.0f, y + 5.0f, 8.0f, hov ? theme.textBright : theme.textMuted);
        clicks.add(x, y, 18, 18, action);
    }

    private void drawPanelSplitter(DrawContext ctx, int borderX, int topY, int screenH, boolean active, UITheme.StudioTheme theme) {
        int effHighlight = UITheme.effectiveAccentHighlight(theme);
        if (active) {
            int glowCol = (0x55 << 24) | (effHighlight & 0x00FFFFFF);
            ctx.fill(borderX - 1, topY, borderX + 2, screenH, glowCol);
        }
        ctx.fill(borderX, topY, borderX + 1, screenH, active ? effHighlight : theme.borderColor);
        int midY = topY + Math.max(20, (screenH - topY) / 2);
        int gripCol = active ? effHighlight : DrawUtils.blendArgb(theme.borderColor, theme.textMuted, 0.45f);
        DrawUtils.fillRoundedRect(ctx, borderX - 1, midY - 12, 3, 24, 1, gripCol);
    }

    void renderNodeHoverTooltip(DrawContext ctx, TextRenderer tr, int screenW, int screenH) {
        if (ui.hoveredPaletteNode == null) return;
        float anim = UiAnimator.easeOutCubic(ui.tooltipAnimProgress);
        if (anim <= 0.03f) return;
        UITheme.StudioTheme theme = UITheme.current();
        int tipW = Math.min(272, Math.max(185, screenW - 24));
        StudioUiContext.CachedDocLayout layout = ui.getOrBuildDocLayout(tr, ui.hoveredPaletteNode, tipW - 18);

        int headerH = 29;
        int tipH = headerH + layout.bodyHeight + 4;
        int rawTx = ui.hoveredPaletteAlignLeft ? (ui.hoveredPaletteAnchorX - tipW) : ui.hoveredPaletteAnchorX;
        int slidePx = Math.round((1.0f - anim) * (ui.hoveredPaletteAlignLeft ? 5.0f : -5.0f));
        int tx = Math.max(8, Math.min(screenW - tipW - 8, rawTx + slidePx));
        int ty = Math.max(ui.topBarHeight + 6, Math.min(screenH - tipH - 8, ui.hoveredPaletteAnchorY));

        int pr = UITheme.panelCornerRadius() + 2;
        int catCol = ui.hoveredPaletteNode.getCategory().getHeaderColor();
        if (anim > 0.6f) {
            DrawUtils.fillShadow(ctx, tx, ty, tipW, tipH, pr, 4);
        }
        DrawUtils.fillRoundedRect(ctx, tx, ty, tipW, tipH, pr,
                DrawUtils.scaleAlpha((theme.panelBg & 0x00FFFFFF) | 0xFA000000, anim));
        int hdrTint = DrawUtils.blendArgb(theme.panelHeaderBg, catCol, 0.24f);
        DrawUtils.fillRoundedTopRect(ctx, tx, ty, tipW, headerH, pr, DrawUtils.scaleAlpha(hdrTint, anim));
        ctx.fill(tx + 1, ty + headerH - 1, tx + tipW - 1, ty + headerH, DrawUtils.scaleAlpha(theme.borderColor, anim));
        DrawUtils.strokeRoundedRect(ctx, tx, ty, tipW, tipH, pr, 1.0f, DrawUtils.scaleAlpha(catCol, anim));

        DrawUtils.drawCircle(ctx, tx + 11.0f, ty + 10.5f, 3.3f, DrawUtils.scaleAlpha(catCol, anim));
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(ui.hoveredPaletteNode.getTitle(), tipW - 26)),
                tx + 19, ty + 6, DrawUtils.scaleAlpha(theme.textBright, anim), false);
        String sub = ui.hoveredPaletteNode.getCategory().getDisplayName() + " | "
                + AmbianticaI18n.tr("gui.ambiantica.doc.io_summary", "%d in -> %d out",
                ui.hoveredPaletteNode.getInputs().size(), ui.hoveredPaletteNode.getOutputs().size());
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(sub, tipW - 20)),
                tx + 10, ty + 18, DrawUtils.scaleAlpha(theme.textMuted, anim), false);

        int tipCol = DrawUtils.blendArgb(UITheme.effectiveAccentHighlight(theme), 0xFFFFFFFF, 0.25f);
        drawDocBody(ctx, tr, layout, tx + 10, ty + headerH + 6,
                DrawUtils.scaleAlpha(theme.textPrimary, anim), DrawUtils.scaleAlpha(tipCol, anim));
    }

    private void drawDocBody(DrawContext ctx, TextRenderer tr, StudioUiContext.CachedDocLayout layout,
                             int x, int startY, int descCol, int tipCol) {
        int y = startY;
        for (Text line : layout.descLines) {
            ctx.drawText(tr, line, x, y, descCol, false);
            y += 10;
        }
        if (!layout.tipLines.isEmpty()) {
            y += 4;
            for (Text line : layout.tipLines) {
                ctx.drawText(tr, line, x, y, tipCol, false);
                y += 10;
            }
        }
    }

    private Connection findIncomingConnection(String nodeId, String pinId) {
        for (Connection c : ui.graph.getConnections()) {
            if (c.getToNodeId().equals(nodeId) && c.getToPinId().equals(pinId)) return c;
        }
        return null;
    }

    private float[] resolvePinRange(Pin pin) {
        if (pin.hasExplicitRange()) return new float[]{pin.getMinValue(), pin.getMaxValue(), pin.getStepValue()};
        String name = pin.getName().toLowerCase(Locale.ROOT);
        if (name.contains("density")) return new float[]{0.001f, 0.08f, 0.002f};
        if (name.contains("distance") || name.contains("dist")) return new float[]{0f, 150f, 2f};
        if (name.contains("bands")) return new float[]{1f, 12f, 1f};
        if (name.contains("scale")) return new float[]{0.5f, 40f, 0.5f};
        if (name.contains("speed")) return new float[]{0f, 5f, 0.1f};
        if (name.contains("factor") || name.contains("saturation") || name.contains("contrast") || name.contains("exposure")) {
            return new float[]{0f, 3f, 0.05f};
        }
        return new float[]{0.0f, 2.0f, 0.05f};
    }

    private static float parseFloat(String s, float fallback) {
        if (s == null) return fallback;
        try { return Float.parseFloat(s.trim()); } catch (Exception e) { return fallback; }
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float[] parseColorVec(String s) {
        float[] out = new float[]{1.0f, 1.0f, 1.0f, 1.0f};
        if (s == null) return out;
        try {
            String clean = s.replace("vec4(", "").replace("vec3(", "").replace(")", "").trim();
            String[] parts = clean.split(",");
            for (int i = 0; i < parts.length && i < 4; i++) out[i] = Float.parseFloat(parts[i].trim());
        } catch (Exception ignored) {}
        return out;
    }

    private static String formatColorVec(float[] rgba, PinType type) {
        if (type == PinType.VEC3) return String.format(Locale.US, "vec3(%.3f, %.3f, %.3f)", rgba[0], rgba[1], rgba[2]);
        return String.format(Locale.US, "vec4(%.3f, %.3f, %.3f, %.3f)", rgba[0], rgba[1], rgba[2], rgba[3]);
    }
}
