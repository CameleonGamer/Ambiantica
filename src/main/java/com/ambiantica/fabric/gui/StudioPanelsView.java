/*
 * Modified with the assistance of an AI (Claude): interface redesign.
 * Original implementation, architecture and source: https://github.com/CameleonGamer/Ambiantica
 */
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

    private static final int TB_Y = 8;
    private static final int TB_H = 22;

    void renderTopToolbar(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW) {
        ui.toolbarClicks.reset();
        ui.toolbarTip = null;
        UITheme.StudioTheme theme = UITheme.current();
        ProjectManager pm = ProjectManager.getInstance();
        int barH = ui.topBarHeight;

        ctx.fill(0, 0, screenW, barH, theme.panelHeaderBg);
        ctx.fill(0, barH - 1, screenW, barH, theme.borderColor);

        Text logo = AmbianticaI18n.text("gui.ambiantica.title_short", "Ambiantica");
        Text projects = AmbianticaI18n.text("gui.ambiantica.btn.projects", "Projects");
        Text presets = AmbianticaI18n.text("gui.ambiantica.btn.presets", "Presets");
        Text export = AmbianticaI18n.text("gui.ambiantica.btn.export", "Export");
        Text settings = AmbianticaI18n.text("gui.ambiantica.btn.settings", "Settings");
        Text bugs = AmbianticaI18n.text("gui.ambiantica.btn.bugs", "Bugs");
        Text glsl = AmbianticaI18n.cachedLiteral("GLSL");
        Text auto = AmbianticaI18n.text("gui.ambiantica.btn.auto", "Auto");
        Text reload = AmbianticaI18n.text("gui.ambiantica.btn.live_reload", "Reload");

        int openBugs = BugReportManager.getInstance().getOpenCount();
        Text bugCount = openBugs > 0 ? AmbianticaI18n.cachedLiteral(String.valueOf(openBugs)) : null;
        int bugCountW = bugCount != null ? tr.getWidth(bugCount) + 5 : 0;

        int labelsW = tr.getWidth(projects) + tr.getWidth(presets) + tr.getWidth(export) + tr.getWidth(settings) + tr.getWidth(bugs);
        int fixedW = 12 + tr.getWidth(logo) + 12 + 24 + 13 + 13 + 24 * 5 + 34
                + 13 + tr.getWidth(glsl) + 14 + tr.getWidth(auto) + 40 + tr.getWidth(reload) + 30 + 6 + 24 + 12 + bugCountW + 20;
        boolean labels = fixedW + labelsW + 14 * 5 <= screenW;
        boolean zoomReadout = labels || fixedW + 24 * 5 <= screenW;

        boolean hasErr = (ui.lastCompilationResult != null && !ui.lastCompilationResult.isSuccess())
                || (ui.lastReloadReport != null && ui.lastReloadReport.irisDetected() && !ui.lastReloadReport.success());
        int errW = hasErr ? 9 : 0;

        // Below the icon-only width, drop what has a shortcut or a tooltip first, so both groups never overlap
        int need = 12 + tr.getWidth(logo) + 12 + 24 + 13 + 24 * 3 + 13 + 24 * 5 + (zoomReadout ? 34 : 0) + 6
                + 24 + bugCountW + tr.getWidth(glsl) + 14 + errW + 24 + 13 + tr.getWidth(auto) + 40 + tr.getWidth(reload) + 30 + 6 + 24 + 8;
        boolean compact = !labels;
        boolean showLogo = !compact || need <= screenW;
        if (!showLogo) need -= tr.getWidth(logo) + 12;
        boolean showZoom = !compact || need <= screenW;
        if (!showZoom) need -= 48;
        boolean showReloadLabel = !compact || need <= screenW;
        if (!showReloadLabel) need -= tr.getWidth(reload) + 6;
        boolean showAutoLabel = !compact || need <= screenW;
        if (!showAutoLabel) need -= tr.getWidth(auto) + 6;
        boolean showGlslLabel = !compact || need <= screenW;
        if (!showGlslLabel) need -= tr.getWidth(glsl) + 14 - 24;
        boolean showView = !compact || need <= screenW;

        // Left: name, library toggle | files | view
        int x = 12;
        if (showLogo) {
            ctx.drawText(tr, logo, x, 15, theme.textBright, false);
            x += tr.getWidth(logo) + 12;
        }
        toolbarIcon(ctx, tr, x, DrawUtils.Icon.PANEL_LEFT, ui.leftPanelVisible,
                AmbianticaI18n.text("gui.ambiantica.panel.toggle_left", "Library [T]"), mouseX, mouseY, () -> {
            ui.leftPanelVisible = !ui.leftPanelVisible;
            pm.setLeftPanelVisible(ui.leftPanelVisible);
            pm.saveAutosave();
        });
        x = toolbarSeparator(ctx, x + 24, theme);

        x += toolbarItem(ctx, tr, x, projects, DrawUtils.Icon.FOLDER, labels, 0, ui.isProjectModalOpen, mouseX, mouseY, () -> {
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
        ui.presetAnchorX = x;
        x += toolbarItem(ctx, tr, x, presets, DrawUtils.Icon.LIST, labels, 0, ui.isPresetDropdownOpen, mouseX, mouseY, () -> {
            ui.isSettingsModalOpen = false;
            ui.isDebugModalOpen = false;
            ui.isPresetDropdownOpen = !ui.isPresetDropdownOpen;
            ui.presetDropdownScrollY = 0;
            ui.presetScrollTarget = 0;
        });
        x += toolbarItem(ctx, tr, x, export, DrawUtils.Icon.EXPORT, labels, 0, ui.isExportModalOpen, mouseX, mouseY,
                ui.screen::openExportModal);
        if (showView) {
            x = toolbarSeparator(ctx, x, theme);

            toolbarIcon(ctx, tr, x, DrawUtils.Icon.LAYOUT, false,
                    AmbianticaI18n.text("gui.ambiantica.tip.arrange", "Arrange nodes [L]"), mouseX, mouseY, ui.screen::arrangeGraphCleanly);
            x += 24;
            toolbarIcon(ctx, tr, x, DrawUtils.Icon.FIT, false,
                    AmbianticaI18n.text("gui.ambiantica.tip.fit", "Frame graph [F]"), mouseX, mouseY, ui.screen::frameEntireGraph);
            x += 24;
            if (showZoom) {
                toolbarIcon(ctx, tr, x, DrawUtils.Icon.MINUS, false,
                        AmbianticaI18n.text("gui.ambiantica.tip.zoom_out", "Zoom out"), mouseX, mouseY, () -> zoomCanvas(screenW, 0.88));
                x += 24;
                if (zoomReadout) {
                    int pct = (int) Math.round(ui.canvas.getZoom() * 100.0);
                    if (pct != ui.lastZoomReadoutPercent) {
                        ui.lastZoomReadoutPercent = pct;
                        ui.cachedZoomText = AmbianticaI18n.studioLiteral(pct + "%");
                    }
                    ctx.drawText(tr, ui.cachedZoomText, x + (34 - tr.getWidth(ui.cachedZoomText)) / 2, 15, theme.textMuted, false);
                    x += 34;
                }
                toolbarIcon(ctx, tr, x, DrawUtils.Icon.PLUS, false,
                        AmbianticaI18n.text("gui.ambiantica.tip.zoom_in", "Zoom in"), mouseX, mouseY, () -> zoomCanvas(screenW, 1.12));
                x += 24;
            }
            float op = pm.getBackdropOpacity();
            toolbarIcon(ctx, tr, x, DrawUtils.Icon.EYE, false,
                    AmbianticaI18n.cachedLiteral(AmbianticaI18n.tr("gui.ambiantica.tip.backdrop", "Background opacity: %d%%", Math.round(op * 100.0f))),
                    mouseX, mouseY, () -> {
                pm.setBackdropOpacity(op < 0.15f ? 0.25f : (op < 0.60f ? 0.85f : 0.05f));
                pm.saveAutosave();
            });
        }

        // Right, laid out from the edge: inspector toggle, reload, auto | settings, GLSL, bugs
        int rx = screenW - 8 - 24;
        toolbarIcon(ctx, tr, rx, DrawUtils.Icon.PANEL_RIGHT, ui.rightPanelVisible,
                AmbianticaI18n.text("gui.ambiantica.panel.toggle_right", "Properties [N]"), mouseX, mouseY, () -> {
            ui.rightPanelVisible = !ui.rightPanelVisible;
            pm.setRightPanelVisible(ui.rightPanelVisible);
            pm.saveAutosave();
        });

        int reloadW = showReloadLabel ? tr.getWidth(reload) + 30 : 24;
        rx -= 6 + reloadW;
        StudioUiContext.drawButton(ctx, tr, rx, TB_Y, reloadW, TB_H, showReloadLabel ? reload : null, DrawUtils.Icon.PLAY,
                StudioUiContext.ButtonStyle.PRIMARY, false, mouseX, mouseY, true, ui.animator, "tb_live");
        if (ui.shaderDirty) {
            DrawUtils.drawCircle(ctx, rx + reloadW - 1.5f, TB_Y + 1.5f, 3.5f, theme.panelHeaderBg);
            DrawUtils.drawCircle(ctx, rx + reloadW - 1.5f, TB_Y + 1.5f, 2.3f, theme.accentWarning);
        }
        offerToolbarTip(rx, reloadW, ui.shaderDirty
                ? AmbianticaI18n.text("gui.ambiantica.tip.reload_dirty", "Changes not applied yet [F5]")
                : AmbianticaI18n.text("gui.ambiantica.tip.reload", "Compile and reload in Iris [F5]"), mouseX, mouseY);
        ui.toolbarClicks.add(rx, TB_Y, reloadW, TB_H, ui.screen::compileAndLiveReload);

        boolean autoOn = pm.isAutoReloadEnabled();
        int autoW = showAutoLabel ? tr.getWidth(auto) + 40 : 34;
        rx -= autoW;
        boolean autoHov = mouseX >= rx && mouseX < rx + autoW && mouseY >= TB_Y && mouseY < TB_Y + TB_H;
        if (showAutoLabel) ctx.drawText(tr, auto, rx + 6, 15, autoOn || autoHov ? theme.textPrimary : theme.textMuted, false);
        DrawUtils.drawToggleSwitch(ctx, rx + autoW - 28, 13, 22, 12, ui.animator.toggle("tb_auto", autoOn), autoHov, theme);
        offerToolbarTip(rx, autoW, AmbianticaI18n.text("gui.ambiantica.settings.autoreload", "Reload Iris on every edit"), mouseX, mouseY);
        ui.toolbarClicks.add(rx, TB_Y, autoW, TB_H, () -> {
            boolean next = !pm.isAutoReloadEnabled();
            pm.setAutoReloadEnabled(next);
            pm.saveAutosave();
            if (next && ui.shaderDirty) {
                ui.pendingAutoReloadAt = System.currentTimeMillis() + 100;
            }
            ui.showToast(next
                    ? AmbianticaI18n.tr("gui.ambiantica.toast.auto_on", "Auto-reload on")
                    : AmbianticaI18n.tr("gui.ambiantica.toast.auto_off", "Auto-reload off (F5 to reload)"),
                    UITheme.current().textMuted);
        });
        rx -= 7;
        ctx.fill(rx, 13, rx + 1, 25, theme.borderColor);
        rx -= 6;

        rx -= toolbarItemWidth(tr, settings, labels, 0);
        toolbarItem(ctx, tr, rx, settings, DrawUtils.Icon.SETTINGS, labels, 0, ui.isSettingsModalOpen, mouseX, mouseY,
                ui.screen::openSettingsModal);

        rx -= toolbarItemWidth(tr, glsl, showGlslLabel, errW);
        toolbarItem(ctx, tr, rx, glsl, DrawUtils.Icon.CODE, showGlslLabel, errW, ui.isGlslModalOpen, mouseX, mouseY,
                ui.screen::openGlslDiagnosticsModal);
        if (hasErr) {
            DrawUtils.drawCircle(ctx, rx + toolbarItemWidth(tr, glsl, showGlslLabel, errW) - 9.5f, 19.0f, 2.5f, theme.accentDanger);
        }

        rx -= toolbarItemWidth(tr, bugs, labels, bugCountW);
        toolbarItem(ctx, tr, rx, bugs, DrawUtils.Icon.BUG, labels, bugCountW, ui.isDebugModalOpen, mouseX, mouseY,
                ui.screen::openDebugModal);
        if (bugCount != null) {
            ctx.drawText(tr, bugCount, rx + toolbarItemWidth(tr, bugs, labels, bugCountW) - bugCountW - 2, 15, theme.textMuted, false);
        }

        renderToolbarTip(ctx, tr, screenW, theme);
    }

    private void zoomCanvas(int screenW, double factor) {
        double cx = ui.getLeftWidth() + Math.max(60, (screenW - ui.getLeftWidth() - ui.getRightWidth()) * 0.5);
        double cy = ui.topBarHeight + 240.0;
        if (UITheme.currentAnimationPreset() == UITheme.AnimationPreset.OFF) {
            ui.canvas.setZoom(ui.canvas.getZoom() * factor);
        } else {
            ui.canvas.animateZoomCentered(cx, cy, factor);
        }
    }

    private static int toolbarSeparator(DrawContext ctx, int x, UITheme.StudioTheme theme) {
        ctx.fill(x + 6, 13, x + 7, 25, theme.borderColor);
        return x + 13;
    }

    private static int toolbarItemWidth(TextRenderer tr, Text label, boolean showLabel, int extraW) {
        return (showLabel ? tr.getWidth(label) + 14 : 24) + extraW;
    }

    /** Text entry that falls back to its icon, with a tooltip, when the bar is too narrow. */
    private int toolbarItem(DrawContext ctx, TextRenderer tr, int x, Text label, DrawUtils.Icon icon, boolean showLabel,
                            int extraW, boolean active, int mouseX, int mouseY, Runnable action) {
        int w = toolbarItemWidth(tr, label, showLabel, extraW);
        StudioUiContext.drawButton(ctx, tr, x, TB_Y, w, TB_H, null, null, StudioUiContext.ButtonStyle.GHOST, active,
                mouseX, mouseY, true, ui.animator, "tb_" + icon.name());
        UITheme.StudioTheme theme = UITheme.current();
        int col = active ? theme.textBright : theme.textPrimary;
        if (showLabel) {
            ctx.drawText(tr, label, x + 7, 15, col, false);
        } else {
            DrawUtils.drawIcon(ctx, icon, x + 7.0f, TB_Y + 6.0f, 10.0f, col);
            offerToolbarTip(x, w, label, mouseX, mouseY);
        }
        ui.toolbarClicks.add(x, TB_Y, w, TB_H, action);
        return w;
    }

    private void toolbarIcon(DrawContext ctx, TextRenderer tr, int x, DrawUtils.Icon icon, boolean active, Text tip,
                             int mouseX, int mouseY, Runnable action) {
        StudioUiContext.drawButton(ctx, tr, x, TB_Y, 24, TB_H, null, icon, StudioUiContext.ButtonStyle.GHOST, false,
                mouseX, mouseY, true, ui.animator, "tb_" + icon.name());
        if (active) {
            DrawUtils.drawIcon(ctx, icon, x + 7.0f, TB_Y + 6.0f, 10.0f, UITheme.current().textBright);
        }
        offerToolbarTip(x, 24, tip, mouseX, mouseY);
        ui.toolbarClicks.add(x, TB_Y, 24, TB_H, action);
    }

    private void offerToolbarTip(int x, int w, Text tip, int mouseX, int mouseY) {
        if (ui.isAnyOverlayOpen() || !ProjectManager.getInstance().isShowHoverTooltips()) return;
        if (mouseX >= x && mouseX < x + w && mouseY >= TB_Y && mouseY < TB_Y + TB_H) {
            ui.toolbarTip = tip;
            ui.toolbarTipX = x;
        }
    }

    private void renderToolbarTip(DrawContext ctx, TextRenderer tr, int screenW, UITheme.StudioTheme theme) {
        if (ui.toolbarTip == null) return;
        int w = tr.getWidth(ui.toolbarTip) + 14;
        int x = Math.max(6, Math.min(screenW - w - 6, ui.toolbarTipX));
        int y = ui.topBarHeight + 4;
        StudioUiContext.drawSurface(ctx, x, y, w, 19, theme);
        ctx.drawText(tr, ui.toolbarTip, x + 7, y + 6, theme.textPrimary, false);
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

        DrawUtils.pushClip(ctx, 0, topY, animLw, screenH);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(slideX, 0.0f, 0.0f);

        ctx.fill(0, topY, lw, screenH, UITheme.effectivePanelBg(theme));

        Text libTitle = AmbianticaI18n.text("gui.ambiantica.node_library", "Node library");
        ctx.drawText(tr, StudioUiContext.fit(tr, libTitle, Math.max(24, lw - 38)), 10, topY + 9, theme.textMuted, false);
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
                totalH += 24 + (expanded ? matches.size() * 20 + 4 : 0);
            }
        }
        ui.maxLeftScroll = Math.max(0.0, totalH - availH + 10.0);
        ui.leftPanelScrollY = Math.max(0.0, Math.min(ui.maxLeftScroll, ui.leftPanelScrollY));

        DrawUtils.pushClip(ctx, 0, clipTop, animLw, clipBottom);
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
                if (chFade > 0.02f) {
                    DrawUtils.fillRoundedRect(ctx, 6, itemY, lw - 14, 20, cr, DrawUtils.scaleAlpha(theme.cardBg, chFade));
                }
                drawCategoryRow(ctx, tr, cat, list.size(), expanded, 6, itemY, lw - 14, theme);
                if (!filtering && interactive) {
                    int cy0 = Math.max(clipTop, itemY);
                    int cy1 = Math.min(clipBottom, itemY + 19);
                    ui.leftPanelClicks.add(6, cy0, lw - 14, cy1 - cy0, () -> {
                        if (ui.collapsedCategories.contains(cat)) ui.collapsedCategories.remove(cat);
                        else ui.collapsedCategories.add(cat);
                    });
                }
            }
            itemY += 24;

            if (expanded) {
                for (Node template : list) {
                    if (itemY + 19 >= clipTop && itemY <= clipBottom) {
                        boolean hov = allowHover && mouseX >= 10 && mouseX <= lw - 10 && mouseY >= itemY && mouseY < itemY + 19
                                && mouseY >= clipTop && mouseY <= clipBottom;
                        float rowFade = ui.animator.hover("lib_" + template.getTypeId(), hov);
                        if (rowFade > 0.02f) {
                            DrawUtils.fillRoundedRect(ctx, 6, itemY, lw - 14, 20, cr,
                                    DrawUtils.scaleAlpha(theme.buttonBg, rowFade));
                        }
                        if (hov) {
                            ui.hoveredPaletteNode = template;
                            ui.hoveredPaletteAnchorX = animLw + 8;
                            ui.hoveredPaletteAnchorY = itemY;
                            ui.hoveredPaletteAlignLeft = false;
                        }
                        ctx.drawText(tr, StudioUiContext.fit(tr, template.getTitle(), lw - 48), 32, itemY + 6,
                                hov ? theme.textBright : theme.textPrimary, false);

                        if (interactive) {
                            int ny0 = Math.max(clipTop, itemY);
                            int ny1 = Math.min(clipBottom, itemY + 19);
                            ui.leftPanelClicks.add(10, ny0, lw - 18, ny1 - ny0, () -> ui.screen.addNodeAtCenter(template));
                        }
                    }
                    itemY += 20;
                }
                itemY += 4;
            }
        }
        DrawUtils.popClip(ctx);

        StudioUiContext.drawScrollThumb(ctx, lw - 5, clipTop + 3, availH - 6, availH, totalH, ui.leftPanelScrollY, ui.maxLeftScroll);

        ctx.getMatrices().pop();
        DrawUtils.popClip(ctx);

        if (interactive) {
            boolean splitActive = !ui.isAnyOverlayOpen() && (ui.resizingPanel == StudioUiContext.ResizingPanel.LEFT
                    || ui.isHoveringLeftSplitter(mouseX, mouseY));
            drawPanelSplitter(ctx, animLw, topY, screenH, splitActive, theme);
        }
    }

    /** Category header: the colored swatch matches the title bar of its nodes on the canvas. */
    static void drawCategoryRow(DrawContext ctx, TextRenderer tr, NodeCategory cat, int count, boolean expanded,
                                int x, int y, int w, UITheme.StudioTheme theme) {
        DrawUtils.drawIcon(ctx, expanded ? DrawUtils.Icon.CHEVRON_DOWN : DrawUtils.Icon.CHEVRON_RIGHT,
                x + 4.0f, y + 6.0f, 8.0f, theme.textMuted);
        ctx.fill(x + 16, y + 7, x + 22, y + 13, categorySwatch(cat));
        Text n = AmbianticaI18n.cachedLiteral(String.valueOf(count));
        int nw = tr.getWidth(n);
        ctx.drawText(tr, StudioUiContext.fit(tr, cat.getDisplayName(), w - 38 - nw), x + 26, y + 6, theme.textBright, false);
        ctx.drawText(tr, n, x + w - nw - 6, y + 6, theme.textMuted, false);
    }

    static int categorySwatch(NodeCategory cat) {
        return DrawUtils.blendArgb(cat.getHeaderColor(), 0xFFFFFFFF, 0.18f);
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

        DrawUtils.pushClip(ctx, rx, topY, screenW, screenH);

        ctx.fill(rx, topY, screenW, screenH, UITheme.effectivePanelBg(theme));

        Text propTitle = AmbianticaI18n.text("gui.ambiantica.inspector", "Properties");
        ctx.drawText(tr, StudioUiContext.fit(tr, propTitle, Math.max(24, rw - 40)), rx + 12, topY + 9, theme.textMuted, false);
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
            ctx.drawText(tr, StudioUiContext.fit(tr, hint, Math.max(24, rw - 24)), rx + 12, topY + 34, theme.textMuted, false);
            DrawUtils.popClip(ctx);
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

        DrawUtils.pushClip(ctx, rx, clipTop, screenW, screenH);
        int startCurY = clipTop + 8 - (int) ui.rightPanelScrollY;
        int curY = startCurY;

        if (selCount > 1) {
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(AmbianticaI18n.tr("gui.ambiantica.multi_selected", "%d nodes selected", selCount)),
                    rx + 12, curY + 4, theme.textBright, false);
            Text multiMute = AmbianticaI18n.text("gui.ambiantica.btn.mute", "Mute [M]");
            Text multiCopy = AmbianticaI18n.text("gui.ambiantica.btn.duplicate", "Duplicate");
            Text multiDelete = AmbianticaI18n.text("gui.ambiantica.btn.delete", "Delete");
            int[][] cells = flowButtons(tr, rw - 24, multiMute, multiCopy, multiDelete);
            drawInspectorButton(ctx, tr, rx + 12 + cells[0][0], curY + 18 + cells[0][1], cells[0][2], 20, multiMute,
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (ui.canvas.toggleMuteSelection() > 0) ui.markGraphModified();
            });
            drawInspectorButton(ctx, tr, rx + 12 + cells[1][0], curY + 18 + cells[1][1], cells[1][2], 20, multiCopy,
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (!ui.canvas.duplicateSelection().isEmpty()) ui.markGraphModified();
            });
            drawInspectorButton(ctx, tr, rx + 12 + cells[2][0], curY + 18 + cells[2][1], cells[2][2], 20, multiDelete,
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (ui.canvas.deleteSelectedNodes() > 0) ui.markGraphModified();
            });
            curY += 46 + cells[2][1];
            ctx.fill(rx + 12, curY, rx + rw - 12, curY + 1, theme.borderColor);
            curY += 9;
        }

        // Selected node
        ctx.fill(rx + 12, curY + 5, rx + 18, curY + 11, categorySwatch(sel.getCategory()));
        ctx.drawText(tr, StudioUiContext.fit(tr, sel.getTitle(), Math.max(20, rw - 36)), rx + 24, curY + 4, theme.textBright, false);
        ctx.drawText(tr, StudioUiContext.fit(tr, sel.getCategory().getDisplayName() + "  \u00B7  " + sel.getTypeId(), Math.max(20, rw - 36)),
                rx + 24, curY + 17, theme.textMuted, false);
        curY += 34;

        // Node Action Buttons (Mute, Collapse, Preview, Delete)
        if (sel.getCategory() != NodeCategory.OUTPUT) {
            boolean isIso = sel.getId().equals(ui.isolatedPreviewNodeId);
            Text mute = sel.isMuted() ? AmbianticaI18n.text("gui.ambiantica.btn.unmute", "Unmute [M]") : AmbianticaI18n.text("gui.ambiantica.btn.mute", "Mute [M]");
            Text preview = isIso ? AmbianticaI18n.text("gui.ambiantica.btn.stop_preview", "Exit Preview") : AmbianticaI18n.text("gui.ambiantica.btn.preview", "Preview");
            Text delete = AmbianticaI18n.text("gui.ambiantica.btn.delete", "Delete");
            int[][] cells = flowButtons(tr, rw - 24, mute, preview, delete);
            drawInspectorButton(ctx, tr, rx + 12 + cells[0][0], curY + cells[0][1], cells[0][2], 20, mute,
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (ui.canvas.toggleMuteSelection() > 0) ui.markGraphModified();
            });
            drawInspectorButton(ctx, tr, rx + 12 + cells[1][0], curY + cells[1][1], cells[1][2], 20, preview,
                    clipTop, screenH, mouseX, mouseY, () -> ui.screen.toggleIsolatePreview(sel.getId()));
            drawInspectorButton(ctx, tr, rx + 12 + cells[2][0], curY + cells[2][1], cells[2][2], 20, delete,
                    clipTop, screenH, mouseX, mouseY, () -> {
                if (ui.canvas.deleteSelectedNodes() > 0) ui.markGraphModified();
            });
            curY += 28 + cells[2][1];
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
            ctx.fill(rx + 12, curY, rx + rw - 12, curY + 1, theme.borderColor);
            curY += 9;
            ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.inputs", "Inputs"), rx + 12, curY, theme.textMuted, false);
            curY += 15;
            for (Pin pin : sel.getInputs()) {
                Connection conn = findIncomingConnection(sel.getId(), pin.getId());
                if (conn != null) {
                    Text disc = AmbianticaI18n.text("gui.ambiantica.btn.disconnect", "Disconnect");
                    boolean discLabel = tr.getWidth(disc) + 14 <= rw * 2 / 5;
                    int discW = discLabel ? tr.getWidth(disc) + 14 : 20;
                    Node source = ui.graph.getNode(conn.getFromNodeId());
                    String from = AmbianticaI18n.tr("gui.ambiantica.from_node", "from %s",
                            source != null ? source.getTitle() : conn.getFromNodeId());
                    DrawUtils.drawCircle(ctx, rx + 15.0f, curY + 6.0f, 3.0f, pin.getType().getColorRgba());
                    ctx.drawText(tr, StudioUiContext.fit(tr, pin.getName(), Math.max(20, rw - discW - 42)),
                            rx + 24, curY + 2, theme.textBright, false);
                    ctx.drawText(tr, StudioUiContext.fit(tr, from, Math.max(16, rw - discW - 42)),
                            rx + 24, curY + 14, theme.textMuted, false);
                    drawInspectorButton(ctx, tr, rx + rw - discW - 12, curY + 2, discW, 20,
                            discLabel ? disc : null, discLabel ? null : DrawUtils.Icon.CLOSE,
                            clipTop, screenH, mouseX, mouseY, () -> {
                        ui.canvas.recordMutation("Disconnect " + pin.getName(), () -> ui.graph.disconnect(conn.getId()));
                        ui.markGraphModified();
                    });
                    curY += 30;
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
                    DrawUtils.drawCircle(ctx, rx + 15.0f, curY + 5.0f, 3.0f, pin.getType().getColorRgba());
                    ctx.drawText(tr, StudioUiContext.fit(tr, pin.getName(), Math.max(20, rw - 68)), rx + 24, curY + 1, theme.textBright, false);
                    DrawUtils.fillRoundedRect(ctx, rx + rw - 38, curY, 26, 12, 3, sw);
                    DrawUtils.strokeRoundedRect(ctx, rx + rw - 38, curY, 26, 12, 3, 1.0f, theme.buttonHover);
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
                    ctx.drawText(tr, StudioUiContext.fit(tr, pin.getDefaultValue(), Math.max(20, rw - 36)), rx + 18, curY + 6, theme.textPrimary, false);
                    curY += 24;
                }
            }
        }

        ui.lastRightContentHeight = Math.max(0, curY - startCurY);
        DrawUtils.popClip(ctx);

        StudioUiContext.drawScrollThumb(ctx, rx + rw - 5, clipTop + 3, availH - 6, availH, ui.lastRightContentHeight + 24,
                ui.rightPanelScrollY, ui.maxRightScroll);

        DrawUtils.popClip(ctx);
        if (interactive) {
            boolean splitActive = !ui.isAnyOverlayOpen() && (ui.resizingPanel == StudioUiContext.ResizingPanel.RIGHT
                    || ui.isHoveringRightSplitter(mouseX, mouseY, screenW));
            drawPanelSplitter(ctx, rx, topY, screenH, splitActive, theme);
        }
    }

    private int renderInspectorGuideBox(DrawContext ctx, TextRenderer tr, int rx, int curY, int rw,
                                        int clipTop, int clipBottom, Node sel, int mouseX, int mouseY,
                                        UITheme.StudioTheme theme) {
        int cardX = rx + 12;
        int cardW = rw - 24;
        StudioUiContext.CachedDocLayout layout = ui.showInspectorGuide ? ui.getOrBuildDocLayout(tr, sel, cardW) : null;
        int headerH = 20;
        int cardH = ui.showInspectorGuide ? headerH + layout.bodyHeight : headerH;

        boolean hov = mouseX >= cardX && mouseX <= cardX + cardW && mouseY >= curY && mouseY < curY + headerH
                && curY + headerH >= clipTop && curY <= clipBottom;
        ctx.fill(cardX, curY, cardX + cardW, curY + 1, theme.borderColor);
        Text guideTitle = AmbianticaI18n.text("gui.ambiantica.doc.title", "About this node");
        ctx.drawText(tr, StudioUiContext.fit(tr, guideTitle, Math.max(20, cardW - 20)),
                cardX, curY + 8, hov ? theme.textBright : theme.textMuted, false);
        DrawUtils.drawIcon(ctx, ui.showInspectorGuide ? DrawUtils.Icon.CHEVRON_DOWN : DrawUtils.Icon.CHEVRON_RIGHT,
                cardX + cardW - 10.0f, curY + 8.0f, 8.0f, hov ? theme.textBright : theme.textMuted);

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
            drawDocBody(ctx, tr, layout, cardX, curY + headerH + 3, theme.textPrimary, theme.textMuted);
        }
        return curY + cardH + 6;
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
        StudioUiContext.drawButton(ctx, tr, x, y, w, h, label, null, StudioUiContext.ButtonStyle.GHOST, active,
                mouseX, mouseY, inClip, ui.animator, "iris_" + x);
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
                boxHov ? theme.buttonBg : theme.fieldBg);
        DrawUtils.strokeRoundedRect(ctx, boxX, curY, boxW, 19, UITheme.controlCornerRadius(), 1.0f,
                theme.borderColor);
        ctx.drawText(tr, StudioUiContext.fit(tr, displayLabels[curIdx], boxW - 24), boxX + 7, curY + 6, theme.textBright, false);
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

        int fillColor = UITheme.effectiveAccentPrimary(theme);
        String shownLabel = label;
        if ("Red".equalsIgnoreCase(label)) {
            fillColor = 0xFFB83939;
            shownLabel = AmbianticaI18n.tr("gui.ambiantica.channel.red", "Red");
        } else if ("Green".equalsIgnoreCase(label)) {
            fillColor = 0xFF398F4F;
            shownLabel = AmbianticaI18n.tr("gui.ambiantica.channel.green", "Green");
        } else if ("Blue".equalsIgnoreCase(label)) {
            fillColor = 0xFF3B66B8;
            shownLabel = AmbianticaI18n.tr("gui.ambiantica.channel.blue", "Blue");
        } else if ("Alpha".equalsIgnoreCase(label)) {
            fillColor = 0xFF6B7280;
            shownLabel = AmbianticaI18n.tr("gui.ambiantica.channel.alpha", "Alpha");
        }

        boolean editing = keyId.equals(ui.activeNumericKey);
        String fmt = step < 0.01f ? "%.3f" : "%.2f";
        String valStr = String.format(Locale.US, fmt, curVal);

        StudioUiContext.drawBlenderSliderBar(ctx, tr, trackX, curY, trackW, trackH, shownLabel, valStr,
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

    /** Lays buttons out on one row, or wraps them when their labels would be cut. Cells are {x, y, width}. */
    private static int[][] flowButtons(TextRenderer tr, int avail, Text... labels) {
        int gap = 4;
        int[][] cells = new int[labels.length][];
        int first = 0;
        int rowY = 0;
        while (first < labels.length) {
            int end = first;
            int used = 0;
            int widest = 0;
            while (end < labels.length) {
                int w = tr.getWidth(labels[end]) + 12;
                if (end > first && used + gap + w > avail) break;
                used += w + (end > first ? gap : 0);
                widest = Math.max(widest, w);
                end++;
            }
            int count = end - first;
            int equal = (avail - gap * (count - 1)) / count;
            int x = 0;
            for (int i = first; i < end; i++) {
                int w = widest <= equal ? equal : tr.getWidth(labels[i]) + 12 + Math.max(0, avail - used) / count;
                cells[i] = new int[] {x, rowY, Math.min(w, avail)};
                x += w + gap;
            }
            first = end;
            rowY += 24;
        }
        return cells;
    }

    private void drawInspectorButton(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                                     Text label, int clipTop, int clipBottom,
                                     int mouseX, int mouseY, Runnable action) {
        drawInspectorButton(ctx, tr, x, y, w, h, label, null, clipTop, clipBottom, mouseX, mouseY, action);
    }

    private void drawInspectorButton(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                                     Text label, DrawUtils.Icon icon, int clipTop, int clipBottom,
                                     int mouseX, int mouseY, Runnable action) {
        boolean inClip = ui.rightPanelVisible && ui.rightPanelSlide > 0.85f && y + h >= clipTop && y <= clipBottom;
        String key = "insp_" + (label != null ? label.getString() : (icon != null ? icon.name() : "")) + "_" + x;
        StudioUiContext.drawButton(ctx, tr, x, y, w, h, label, icon, StudioUiContext.ButtonStyle.NORMAL, false,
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
            DrawUtils.fillRoundedRect(ctx, x, y, 18, 18, UITheme.controlCornerRadius(), DrawUtils.scaleAlpha(theme.buttonBg, fade));
        }
        DrawUtils.drawIcon(ctx, icon, x + 5.0f, y + 5.0f, 8.0f, hov ? theme.textBright : theme.textMuted);
        clicks.add(x, y, 18, 18, action);
    }

    private void drawPanelSplitter(DrawContext ctx, int borderX, int topY, int screenH, boolean active, UITheme.StudioTheme theme) {
        ctx.fill(borderX, topY, borderX + (active ? 2 : 1), screenH, active ? theme.textMuted : theme.borderColor);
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

        NodeCategory cat = ui.hoveredPaletteNode.getCategory();
        if (anim > 0.6f) {
            StudioUiContext.drawSurface(ctx, tx, ty, tipW, tipH, theme);
        } else {
            DrawUtils.fillRoundedRect(ctx, tx, ty, tipW, tipH, UITheme.panelCornerRadius(),
                    DrawUtils.scaleAlpha(0xFF000000 | theme.panelBg, anim));
        }

        ctx.fill(tx + 10, ty + 8, tx + 16, ty + 14, DrawUtils.scaleAlpha(categorySwatch(cat), anim));
        ctx.drawText(tr, StudioUiContext.fit(tr, ui.hoveredPaletteNode.getTitle(), tipW - 32),
                tx + 22, ty + 7, DrawUtils.scaleAlpha(theme.textBright, anim), false);
        String sub = cat.getDisplayName() + "  \u00B7  "
                + AmbianticaI18n.tr("gui.ambiantica.doc.io_summary", "%d inputs, %d outputs",
                ui.hoveredPaletteNode.getInputs().size(), ui.hoveredPaletteNode.getOutputs().size());
        ctx.drawText(tr, StudioUiContext.fit(tr, sub, tipW - 32),
                tx + 22, ty + 19, DrawUtils.scaleAlpha(theme.textMuted, anim), false);

        drawDocBody(ctx, tr, layout, tx + 10, ty + headerH + 6,
                DrawUtils.scaleAlpha(theme.textPrimary, anim), DrawUtils.scaleAlpha(theme.textMuted, anim));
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
