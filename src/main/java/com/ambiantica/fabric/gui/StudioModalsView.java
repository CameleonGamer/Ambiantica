/*
 * Modified with the assistance of an AI (Claude): interface redesign.
 * Original implementation, architecture and source: https://github.com/CameleonGamer/Ambiantica
 */
package com.ambiantica.fabric.gui;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.debug.BugReportManager;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.core.preset.PresetLibrary;
import com.ambiantica.ui.AmbianticaI18n;
import com.ambiantica.ui.DrawUtils;
import com.ambiantica.ui.UITheme;
import com.ambiantica.ui.UiAnimator;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Renders all Blender-styled overlays & modals: hierarchical right-click Add Node context menu,
 * Preset dropdown, Settings / Preferences modal, Project Manager, Export Zip modal,
 * GLSL Mono diagnostics viewer, and floating status toast.
 */
final class StudioModalsView {

    private final StudioUiContext ui;

    StudioModalsView(StudioUiContext ui) {
        this.ui = ui;
    }

    // --- Hierarchical Blender Right-Click / Shift+A Add Menu ---

    void renderQuickAddPopup(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        float openAnim = UiAnimator.easeOutCubic(ui.quickAddAnimProgress);
        int popW = 248;
        int popH = 264;
        int leftEdge = ui.getLeftWidth() + 8;
        int rightEdge = screenW - ui.getRightWidth() - popW - 8;
        int px = rightEdge >= leftEdge ? Math.max(leftEdge, Math.min(rightEdge, ui.quickAddScreenX))
                : Math.max(8, (screenW - popW) / 2);
        int py = Math.max(ui.topBarHeight + 8, Math.min(screenH - popH - 8, ui.quickAddScreenY))
                + Math.round((1.0f - openAnim) * -6.0f);

        StudioUiContext.drawSurface(ctx, px, py, popW, popH, theme);
        ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.quick_add", "Add node"), px + 10, py + 9, theme.textBright, false);
        Text shortcut = AmbianticaI18n.text("gui.ambiantica.key.add.combo", "Shift+A");
        ctx.drawText(tr, shortcut, px + popW - 10 - tr.getWidth(shortcut), py + 9, theme.textMuted, false);

        ui.quickAddSearchField.setX(px + 8);
        ui.quickAddSearchField.setY(py + 28);
        ui.quickAddSearchField.setWidth(popW - 16);
        ui.quickAddSearchField.setHeight(19);
        ui.quickAddSearchField.setPlaceholder(AmbianticaI18n.text("gui.ambiantica.search_placeholder", "Search nodes..."));
        ui.quickAddSearchField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(px + 8, py + 28, popW - 16, 19, () -> ui.focusField(ui.quickAddSearchField));

        int viewTop = py + 52;
        int viewBottom = py + popH - 6;
        int viewH = Math.max(20, viewBottom - viewTop);
        String q = ui.quickAddSearchField.getTextValue().trim().toLowerCase(Locale.ROOT);
        boolean filtering = !q.isEmpty();

        ui.quickAddMatches.clear();
        NodeRegistry reg = NodeRegistry.getInstance();

        int totalContentH = 4;
        if (filtering) {
            for (Node n : reg.getAllTemplates()) {
                if (StudioUiContext.matchesNodeQuery(n, q)) {
                    ui.quickAddMatches.add(n);
                }
            }
            totalContentH += ui.quickAddMatches.size() * 20;
        } else {
            for (NodeCategory cat : NodeCategory.values()) {
                List<Node> list = reg.getTemplatesByCategory(cat);
                if (list.isEmpty()) continue;
                boolean expanded = !ui.menuCollapsedCategories.contains(cat);
                totalContentH += 22 + (expanded ? list.size() * 20 + 4 : 0);
            }
        }

        ui.maxQuickAddScroll = Math.max(0.0, totalContentH - viewH);
        ui.quickAddScrollY = Math.max(0.0, Math.min(ui.maxQuickAddScroll, ui.quickAddScrollY));

        boolean allowHover = !ui.isProjectModalOpen && !ui.isExportModalOpen && !ui.isGlslModalOpen && !ui.isSettingsModalOpen;
        DrawUtils.pushClip(ctx, px + 4, viewTop, px + popW - 4, viewBottom);
        int curY = viewTop + 2 - (int) ui.quickAddScrollY;

        if (filtering) {
            ui.quickAddSelectedIdx = ui.quickAddMatches.isEmpty() ? 0
                    : Math.max(0, Math.min(ui.quickAddMatches.size() - 1, ui.quickAddSelectedIdx));
            for (int i = 0; i < ui.quickAddMatches.size(); i++) {
                Node n = ui.quickAddMatches.get(i);
                if (curY + 20 >= viewTop && curY <= viewBottom) {
                    boolean hovered = allowHover && mouseX >= px + 8 && mouseX <= px + popW - 10
                            && mouseY >= Math.max(viewTop, curY) && mouseY < Math.min(viewBottom, curY + 20);
                    boolean active = hovered || i == ui.quickAddSelectedIdx;
                    if (active) {
                        DrawUtils.fillRoundedRect(ctx, px + 6, curY, popW - 14, 20, UITheme.controlCornerRadius(), theme.buttonBg);
                    }
                    ctx.fill(px + 12, curY + 7, px + 18, curY + 13, StudioPanelsView.categorySwatch(n.getCategory()));
                    if (hovered) {
                        setHoverDocNode(n, px, popW, curY, screenW);
                    }
                    ctx.drawText(tr, StudioUiContext.fit(tr, n.getTitle(), popW - 40),
                            px + 24, curY + 6, active ? theme.textBright : theme.textPrimary, false);
                    int y0 = Math.max(viewTop, curY), y1 = Math.min(viewBottom, curY + 19);
                    ui.modalClicks.add(px + 8, y0, popW - 18, y1 - y0, () -> {
                        ui.screen.addNodeAtWorld(n, ui.quickAddWorldX - n.getDisplayWidth() * 0.5, ui.quickAddWorldY - n.getDisplayHeight() * 0.5);
                        ui.screen.closeQuickAdd();
                    });
                }
                curY += 20;
            }
            if (ui.quickAddMatches.isEmpty()) {
                ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.no_match", "No matching node"), px + 14, viewTop + 8, theme.textMuted, false);
            }
        } else {
            for (NodeCategory cat : NodeCategory.values()) {
                List<Node> list = reg.getTemplatesByCategory(cat);
                if (list.isEmpty()) continue;
                boolean expanded = !ui.menuCollapsedCategories.contains(cat);
                if (curY + 19 >= viewTop && curY <= viewBottom) {
                    boolean hov = allowHover && mouseX >= px + 8 && mouseX <= px + popW - 10
                            && mouseY >= Math.max(viewTop, curY) && mouseY < Math.min(viewBottom, curY + 19);
                    if (hov) {
                        DrawUtils.fillRoundedRect(ctx, px + 6, curY, popW - 14, 20, UITheme.controlCornerRadius(), theme.cardBg);
                    }
                    StudioPanelsView.drawCategoryRow(ctx, tr, cat, list.size(), expanded, px + 6, curY, popW - 14, theme);
                    int y0 = Math.max(viewTop, curY), y1 = Math.min(viewBottom, curY + 19);
                    ui.modalClicks.add(px + 8, y0, popW - 18, y1 - y0, () -> {
                        if (ui.menuCollapsedCategories.contains(cat)) ui.menuCollapsedCategories.remove(cat);
                        else ui.menuCollapsedCategories.add(cat);
                    });
                }
                curY += 22;
                if (expanded) {
                    for (Node n : list) {
                        if (curY + 18 >= viewTop && curY <= viewBottom) {
                            boolean hovered = allowHover && mouseX >= px + 14 && mouseX <= px + popW - 10
                                    && mouseY >= Math.max(viewTop, curY) && mouseY < Math.min(viewBottom, curY + 18);
                            if (hovered) {
                                DrawUtils.fillRoundedRect(ctx, px + 6, curY, popW - 14, 20, UITheme.controlCornerRadius(), theme.buttonBg);
                                setHoverDocNode(n, px, popW, curY, screenW);
                            }
                            ctx.drawText(tr, StudioUiContext.fit(tr, n.getTitle(), popW - 50),
                                    px + 32, curY + 6, hovered ? theme.textBright : theme.textPrimary, false);
                            int y0 = Math.max(viewTop, curY), y1 = Math.min(viewBottom, curY + 18);
                            ui.modalClicks.add(px + 14, y0, popW - 24, y1 - y0, () -> {
                                ui.screen.addNodeAtWorld(n, ui.quickAddWorldX - n.getDisplayWidth() * 0.5, ui.quickAddWorldY - n.getDisplayHeight() * 0.5);
                                ui.screen.closeQuickAdd();
                            });
                        }
                        curY += 20;
                    }
                    curY += 4;
                }
            }
        }
        DrawUtils.popClip(ctx);

        StudioUiContext.drawScrollThumb(ctx, px + popW - 5, viewTop + 3, viewH - 6, viewH, totalContentH,
                ui.quickAddScrollY, ui.maxQuickAddScroll);
    }

    private void setHoverDocNode(Node n, int px, int popW, int rowY, int screenW) {
        ui.hoveredPaletteNode = n;
        boolean fitsRight = (px + popW + 8 + 250) <= (screenW - ui.getRightWidth() - 8);
        ui.hoveredPaletteAlignLeft = !fitsRight;
        ui.hoveredPaletteAnchorX = fitsRight ? (px + popW + 8) : (px - 8);
        ui.hoveredPaletteAnchorY = rowY;
    }

    // --- Settings Modal (Blender Preferences) ---

    void renderSettingsModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        ui.modalSliders.reset();
        ProjectManager pm = ProjectManager.getInstance();
        UITheme.StudioTheme theme = UITheme.current();
        float openAnim = UiAnimator.easeOutCubic(ui.modalAnimProgress);

        int mw = Math.min(640, screenW - 44);
        int mh = Math.min(420, screenH - ui.topBarHeight - 24);
        int mx = (screenW - mw) / 2;
        int my = ui.topBarHeight + (screenH - ui.topBarHeight - mh) / 2 + Math.round((1.0f - openAnim) * 6.0f);

        drawModalShell(ctx, tr, mx, my, mw, mh,
                AmbianticaI18n.text("gui.ambiantica.modal.settings", "Preferences"),
                () -> ui.isSettingsModalOpen = false, mouseX, mouseY, screenW, screenH, theme);

        // Section list on the left, reset pinned under it
        int navW = mw >= 540 ? 136 : 100;
        int bodyTop = my + MODAL_HEADER_H;
        ctx.fill(mx + navW, bodyTop, mx + navW + 1, my + mh - 1, theme.borderColor);
        Text[] tabTitles = {
                AmbianticaI18n.text("gui.ambiantica.settings.tab.appearance", "Appearance"),
                AmbianticaI18n.text("gui.ambiantica.settings.tab.editor", "Editor"),
                AmbianticaI18n.text("gui.ambiantica.settings.tab.compiler", "Compilation"),
        };
        for (int t = 0; t < tabTitles.length; t++) {
            int ty = bodyTop + 8 + t * 24;
            boolean active = ui.settingsTab == t;
            boolean hov = mouseX >= mx + 8 && mouseX < mx + navW - 8 && mouseY >= ty && mouseY < ty + 22;
            float hf = ui.animator.hover("set_tab_" + t, hov);
            if (active || hf > 0.02f) {
                DrawUtils.fillRoundedRect(ctx, mx + 8, ty, navW - 16, 22, UITheme.controlCornerRadius(),
                        active ? theme.buttonBg : DrawUtils.scaleAlpha(theme.cardBg, hf));
            }
            ctx.drawText(tr, StudioUiContext.fit(tr, tabTitles[t], navW - 32), mx + 16, ty + 7,
                    active ? theme.textBright : theme.textPrimary, false);
            final int targetTab = t;
            ui.modalClicks.add(mx + 8, ty, navW - 16, 22, () -> {
                ui.settingsTab = targetTab;
                ui.settingsModalScrollY = 0.0;
                ui.settingsScrollTarget = 0.0;
            });
        }
        Text resetTxt = AmbianticaI18n.text("gui.ambiantica.settings.reset", "Reset defaults");
        drawModalBtn(ctx, tr, mx + 8, my + mh - 30, Math.min(navW - 16, tr.getWidth(resetTxt) + 16), 22, resetTxt, null,
                StudioUiContext.ButtonStyle.GHOST, mouseX, mouseY, () -> {
            pm.resetSettingsToDefaults();
            ui.canvas.setSnapToGrid(pm.isSnapToGrid());
            ui.showInspectorGuide = pm.isShowInspectorGuide();
            ui.leftPanelWidth = pm.getLeftPanelWidth();
            ui.rightPanelWidth = pm.getRightPanelWidth();
            ui.leftPanelVisible = pm.isLeftPanelVisible();
            ui.rightPanelVisible = pm.isRightPanelVisible();
            AmbianticaI18n.setLanguageMode(pm.getLanguageMode());
            pm.saveAutosave();
            ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.settings_reset", "Preferences reset to defaults"),
                    UITheme.current().textMuted);
        });

        int viewTop = bodyTop + 1;
        int viewBottom = my + mh - 2;
        int viewH = viewBottom - viewTop;
        int contentX = mx + navW + 17;
        int contentW = mw - navW - 34;

        DrawUtils.pushClip(ctx, mx + navW + 1, viewTop, mx + mw - 1, viewBottom);
        int startY = viewTop + 12 - (int) ui.settingsModalScrollY;
        int endY = switch (ui.settingsTab) {
            case 0 -> renderAppearanceSettingsTab(ctx, tr, pm, contentX, startY, contentW, viewTop, viewBottom, mouseX, mouseY, theme);
            case 1 -> renderEditorSettingsTab(ctx, tr, pm, contentX, startY, contentW, viewTop, viewBottom, mouseX, mouseY, theme);
            default -> renderCompilerSettingsTab(ctx, tr, pm, contentX, startY, contentW, viewTop, viewBottom, mouseX, mouseY, theme);
        };
        DrawUtils.popClip(ctx);

        int totalH = endY - startY + 20;
        ui.maxSettingsModalScroll = Math.max(0.0, totalH - viewH);
        ui.settingsModalScrollY = Math.max(0.0, Math.min(ui.maxSettingsModalScroll, ui.settingsModalScrollY));
        StudioUiContext.drawScrollThumb(ctx, mx + mw - 6, viewTop + 4, viewH - 8, viewH, totalH,
                ui.settingsModalScrollY, ui.maxSettingsModalScroll);
    }

    private int renderAppearanceSettingsTab(DrawContext ctx, TextRenderer tr, ProjectManager pm,
                                            int x, int curY, int w, int viewTop, int viewBottom,
                                            int mouseX, int mouseY, UITheme.StudioTheme theme) {
        curY = drawSettingsSegmentedRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.lang", "Language"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.lang.auto", "Automatic"),
                        AmbianticaI18n.text("gui.ambiantica.settings.lang.fr", "Français"),
                        AmbianticaI18n.text("gui.ambiantica.settings.lang.en", "English")
                },
                new String[]{"auto", "fr_fr", "en_us"},
                pm.getLanguageMode(),
                val -> {
                    pm.setLanguageMode(val);
                    AmbianticaI18n.setLanguageMode(val);
                    pm.saveAutosave();
                    ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.lang_changed", "Language updated"),
                            UITheme.current().textMuted);
                },
                mouseX, mouseY, theme);

        // Theme previews: canvas, node and accent of each theme
        curY = drawSettingsSectionHeader(ctx, tr, x, curY, w,
                AmbianticaI18n.text("gui.ambiantica.settings.theme", "Theme"), theme);
        UITheme.StudioTheme[] themes = UITheme.StudioTheme.values();
        int cols = 3;
        int gap = 10;
        int cellW = (w - gap * (cols - 1)) / cols;
        int previewH = 34;
        int cellStride = previewH + 24;
        int cr = UITheme.controlCornerRadius();
        for (int i = 0; i < themes.length; i++) {
            UITheme.StudioTheme st = themes[i];
            int cx = x + (i % cols) * (cellW + gap);
            int cy = curY + (i / cols) * cellStride;
            boolean active = st == theme;
            boolean inClip = cy + cellStride >= viewTop && cy <= viewBottom;
            boolean hov = inClip && mouseX >= cx && mouseX < cx + cellW && mouseY >= Math.max(viewTop, cy) && mouseY < Math.min(viewBottom, cy + previewH + 16);

            DrawUtils.fillRoundedRect(ctx, cx, cy, cellW, previewH, cr, 0xFF000000 | st.canvasBgRgb);
            ctx.fill(cx + 3, cy + 3, cx + cellW / 4, cy + previewH - 3, 0xFF000000 | st.panelBg);
            int nx = cx + cellW / 4 + 12;
            int nw = cellW / 3;
            ctx.fill(nx, cy + 8, nx + nw, cy + previewH - 8, 0xFF000000 | st.nodeBg);
            ctx.fill(nx, cy + 8, nx + nw, cy + 12, st.accentPrimary);
            ctx.fill(nx + 4, cy + 16, nx + nw - 8, cy + 17, st.textMuted);
            ctx.fill(nx + 4, cy + 20, nx + nw / 2, cy + 21, st.textMuted);
            DrawUtils.strokeRoundedRect(ctx, cx, cy, cellW, previewH, cr, 1.0f,
                    active ? theme.textBright : (hov ? theme.textMuted : theme.borderColor));
            ctx.drawText(tr, StudioUiContext.fit(tr, st.label, cellW), cx, cy + previewH + 5,
                    active || hov ? theme.textBright : theme.textMuted, false);
            if (inClip) {
                int y0 = Math.max(viewTop, cy), y1 = Math.min(viewBottom, cy + previewH + 16);
                ui.modalClicks.add(cx, y0, cellW, y1 - y0, () -> {
                    pm.setStudioTheme(st.name());
                    pm.saveAutosave();
                });
            }
        }
        curY += ((themes.length + cols - 1) / cols) * cellStride - 2;

        curY = drawSettingsSectionHeader(ctx, tr, x, curY, w,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.style", "Style"), theme);

        drawSettingsLabel(ctx, tr, AmbianticaI18n.text("gui.ambiantica.settings.accent", "Accent color"), x, curY, w, theme.textPrimary);
        UITheme.AccentPreset[] accents = UITheme.AccentPreset.values();
        int swX = settingsControlX(x, w);
        int swStride = Math.min(24, (x + w - swX) / accents.length);
        boolean accInClip = curY + 20 >= viewTop && curY <= viewBottom;
        for (int i = 0; i < accents.length; i++) {
            UITheme.AccentPreset ap = accents[i];
            int sx = swX + i * swStride;
            boolean sel = ap.name().equalsIgnoreCase(pm.getAccentPreset());
            boolean hov = accInClip && mouseX >= sx && mouseX < sx + swStride && mouseY >= Math.max(viewTop, curY) && mouseY < Math.min(viewBottom, curY + 20);
            int col = ap == UITheme.AccentPreset.THEME_DEFAULT ? theme.accentPrimary : ap.primary;
            DrawUtils.fillRoundedRect(ctx, sx + 2, curY + 2, 16, 16, cr, col);
            if (ap == UITheme.AccentPreset.THEME_DEFAULT) {
                // The theme's own accent: a centre dot tells it apart from the fixed colours
                DrawUtils.drawCircle(ctx, sx + 10.0f, curY + 10.0f, 3.0f, theme.panelBg | 0xFF000000);
            }
            if (sel || hov) {
                DrawUtils.strokeRoundedRect(ctx, sx, curY, 20, 20, cr + 1, 1.0f, sel ? theme.textBright : theme.textMuted);
            }
            if (accInClip) {
                int y0 = Math.max(viewTop, curY), y1 = Math.min(viewBottom, curY + 20);
                ui.modalClicks.add(sx, y0, swStride, y1 - y0, () -> {
                    pm.setAccentPreset(ap.name());
                    pm.saveAutosave();
                });
            }
        }
        curY += SETTINGS_ROW;

        curY = drawSettingsSegmentedRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.corners", "Corners"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.corners.sharp", "Sharp"),
                        AmbianticaI18n.text("gui.ambiantica.settings.corners.balanced", "Balanced"),
                        AmbianticaI18n.text("gui.ambiantica.settings.corners.soft", "Soft")
                },
                new String[]{"SHARP", "BALANCED", "SOFT"},
                pm.getCornerPreset(),
                val -> { pm.setCornerPreset(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        curY = drawSettingsSliderRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.panel_opacity", "Panel opacity"),
                pm.getPanelOpacity(), 0.55f, 1.0f,
                v -> pm.setPanelOpacity(Math.round(v * 20.0f) / 20.0f),
                mouseX, mouseY, theme);

        return drawSettingsSliderRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.opacity", "Background opacity"),
                pm.getBackdropOpacity(), 0.05f, 0.95f,
                v -> pm.setBackdropOpacity(Math.round(v * 20.0f) / 20.0f),
                mouseX, mouseY, theme);
    }

    private int renderEditorSettingsTab(DrawContext ctx, TextRenderer tr, ProjectManager pm,
                                         int x, int curY, int w, int viewTop, int viewBottom,
                                         int mouseX, int mouseY, UITheme.StudioTheme theme) {
        curY = drawSettingsSegmentedRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.wire", "Wire shape"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.wire.bezier", "Curved"),
                        AmbianticaI18n.text("gui.ambiantica.settings.wire.straight", "Straight"),
                        AmbianticaI18n.text("gui.ambiantica.settings.wire.step", "Right angle")
                },
                new String[]{"BEZIER", "STRAIGHT", "STEP"},
                pm.getWireStyle(),
                val -> { pm.setWireStyle(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        curY = drawSettingsSegmentedRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.wire_thick", "Wire thickness"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.wire_thick.thin", "Thin"),
                        AmbianticaI18n.text("gui.ambiantica.settings.wire_thick.normal", "Normal"),
                        AmbianticaI18n.text("gui.ambiantica.settings.wire_thick.bold", "Bold")
                },
                new String[]{"THIN", "NORMAL", "BOLD"},
                pm.getWireThickness(),
                val -> { pm.setWireThickness(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        curY = drawSettingsSegmentedRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.grid", "Grid"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.grid.lines", "Lines"),
                        AmbianticaI18n.text("gui.ambiantica.settings.grid.dots", "Dots"),
                        AmbianticaI18n.text("gui.ambiantica.settings.grid.none", "None")
                },
                new String[]{"LINES", "DOTS", "NONE"},
                pm.getGridStyle(),
                val -> { pm.setGridStyle(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        curY = drawSettingsToggleRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.snap", "Snap nodes to grid"),
                pm.isSnapToGrid(),
                () -> {
                    boolean next = !pm.isSnapToGrid();
                    pm.setSnapToGrid(next);
                    ui.canvas.setSnapToGrid(next);
                    pm.saveAutosave();
                },
                mouseX, mouseY, theme);

        curY = drawSettingsToggleRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.minimap", "Show minimap"),
                pm.isShowMinimap(),
                () -> { pm.setShowMinimap(!pm.isShowMinimap()); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        curY = drawSettingsSectionHeader(ctx, tr, x, curY, w,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.motion", "Animations"), theme);

        curY = drawSettingsSegmentedRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.animations", "Interface"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.anim.snappy", "Fast"),
                        AmbianticaI18n.text("gui.ambiantica.settings.anim.smooth", "Smooth"),
                        AmbianticaI18n.text("gui.ambiantica.settings.anim.off", "Off")
                },
                new String[]{"SNAPPY", "SMOOTH", "OFF"},
                pm.getAnimationPreset(),
                val -> { pm.setAnimationPreset(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        return drawSettingsToggleRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.wire_flow", "Show data flow on wires"),
                pm.isWireFlowAnimation(),
                () -> { pm.setWireFlowAnimation(!pm.isWireFlowAnimation()); pm.saveAutosave(); },
                mouseX, mouseY, theme);
    }

    private static final String[][] SHORTCUTS = {
            {"O", "gui.ambiantica.key.studio", "Open or close the editor"},
            {"F5", "gui.ambiantica.key.reload", "Compile and reload"},
            {"F8", "gui.ambiantica.key.bugs", "Bug reports"},
            {"Shift+A", "gui.ambiantica.key.add", "Add a node (or right click)"},
            {"F", "gui.ambiantica.key.frame", "Frame the graph"},
            {"L", "gui.ambiantica.key.arrange", "Arrange nodes"},
            {"H", "gui.ambiantica.key.collapse", "Collapse the selection"},
            {"M", "gui.ambiantica.key.mute", "Mute the selection"},
            {"T / N", "gui.ambiantica.key.panels", "Left and right panels"},
            {"Ctrl+Drag", "gui.ambiantica.key.cut", "Cut wires"},
            {"Ctrl+Shift+Click", "gui.ambiantica.key.isolate", "Preview a single node"},
            {"Ctrl+Z / Y", "gui.ambiantica.key.undo", "Undo, redo"}
    };

    private int renderCompilerSettingsTab(DrawContext ctx, TextRenderer tr, ProjectManager pm,
                                          int x, int curY, int w, int viewTop, int viewBottom,
                                          int mouseX, int mouseY, UITheme.StudioTheme theme) {
        curY = drawSettingsToggleRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.autoreload", "Reload Iris on every edit"),
                pm.isAutoReloadEnabled(),
                () -> {
                    boolean next = !pm.isAutoReloadEnabled();
                    pm.setAutoReloadEnabled(next);
                    if (next && ui.shaderDirty) ui.pendingAutoReloadAt = System.currentTimeMillis() + 100L;
                    pm.saveAutosave();
                },
                mouseX, mouseY, theme);

        curY = drawSettingsSectionHeader(ctx, tr, x, curY, w,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.help", "Help"), theme);
        curY = drawSettingsToggleRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.tooltips", "Show tooltips on hover"),
                pm.isShowHoverTooltips(),
                () -> { pm.setShowHoverTooltips(!pm.isShowHoverTooltips()); pm.saveAutosave(); },
                mouseX, mouseY, theme);
        curY = drawSettingsToggleRow(ctx, tr, x, curY, w, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.guide", "Describe the selected node"),
                pm.isShowInspectorGuide(),
                () -> {
                    boolean next = !pm.isShowInspectorGuide();
                    pm.setShowInspectorGuide(next);
                    ui.showInspectorGuide = next;
                    pm.saveAutosave();
                },
                mouseX, mouseY, theme);

        curY = drawSettingsSectionHeader(ctx, tr, x, curY, w,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.keys", "Shortcuts"), theme);
        int descX = settingsControlX(x, w);
        for (String[] entry : SHORTCUTS) {
            Text keys = AmbianticaI18n.text(entry[1] + ".combo", entry[0]);
            DrawUtils.fillRoundedRect(ctx, x, curY, tr.getWidth(keys) + 10, 15, 2, theme.buttonBg);
            ctx.drawText(tr, keys, x + 5, curY + 4, theme.textPrimary, false);
            ctx.drawText(tr, StudioUiContext.fit(tr, AmbianticaI18n.text(entry[1], entry[2]), x + w - descX),
                    descX, curY + 4, theme.textPrimary, false);
            curY += 20;
        }
        return curY;
    }

    private static final int SETTINGS_ROW = 28;

    private static int settingsControlX(int x, int w) {
        return x + Math.min(168, w * 2 / 5);
    }

    private static void drawSettingsLabel(DrawContext ctx, TextRenderer tr, Text label, int x, int rowY, int w, int color) {
        ctx.drawText(tr, StudioUiContext.fit(tr, label, settingsControlX(x, w) - x - 8), x, rowY + 6, color, false);
    }

    private int drawSettingsSliderRow(DrawContext ctx, TextRenderer tr, int x, int rowY, int w,
                                      int clipTop, int clipBottom, Text label, float val, float min, float max,
                                      Consumer<Float> onDrag, int mouseX, int mouseY, UITheme.StudioTheme theme) {
        drawSettingsLabel(ctx, tr, label, x, rowY, w, theme.textPrimary);
        int sliderX = settingsControlX(x, w);
        int sliderW = x + w - sliderX;
        int sliderH = 20;
        boolean inClip = rowY + sliderH >= clipTop && rowY <= clipBottom;
        StudioUiContext.drawBlenderSliderBar(ctx, tr, sliderX, rowY, sliderW, sliderH, "", Math.round(val * 100.0f) + "%",
                val, min, max, UITheme.effectiveAccentPrimary(theme), false, "", mouseX, mouseY, inClip, theme);
        if (inClip) {
            int y0 = Math.max(clipTop, rowY), y1 = Math.min(clipBottom, rowY + sliderH);
            if (y1 > y0) {
                ui.modalSliders.add(sliderX, y0, sliderW, y1 - y0, min, max, val, onDrag);
            }
        }
        return rowY + SETTINGS_ROW;
    }

    private int drawSettingsSectionHeader(DrawContext ctx, TextRenderer tr, int x, int y, int w, Text title, UITheme.StudioTheme theme) {
        ctx.fill(x, y + 4, x + w, y + 5, theme.borderColor);
        ctx.drawText(tr, title, x, y + 16, theme.textMuted, false);
        return y + 32;
    }

    private int drawSettingsSegmentedRow(DrawContext ctx, TextRenderer tr, int x, int rowY, int w,
                                         int clipTop, int clipBottom, Text label, Text[] labels, String[] values,
                                         String activeValue, Consumer<String> onSelect,
                                         int mouseX, int mouseY, UITheme.StudioTheme theme) {
        drawSettingsLabel(ctx, tr, label, x, rowY, w, theme.textPrimary);
        int rowH = 20;
        int segX = settingsControlX(x, w);
        int segW = x + w - segX;
        int count = values.length;
        boolean inClip = rowY + rowH >= clipTop && rowY <= clipBottom;
        int cr = UITheme.controlCornerRadius();

        DrawUtils.fillRoundedRect(ctx, segX, rowY, segW, rowH, cr, theme.fieldBg);
        for (int i = 0; i < count; i++) {
            int px = segX + segW * i / count;
            int pw = segX + segW * (i + 1) / count - px;
            boolean sel = values[i].equalsIgnoreCase(activeValue);
            boolean hov = inClip && mouseX >= px && mouseX < px + pw && mouseY >= Math.max(clipTop, rowY) && mouseY < Math.min(clipBottom, rowY + rowH);
            if (sel) {
                DrawUtils.fillRoundedRect(ctx, px + 1, rowY + 1, pw - 2, rowH - 2, Math.max(1, cr - 1), theme.buttonHover);
            }
            Text txt = StudioUiContext.fit(tr, labels[i], pw - 8);
            ctx.drawText(tr, txt, px + (pw - tr.getWidth(txt)) / 2, rowY + 6,
                    sel || hov ? theme.textBright : theme.textMuted, false);
            if (inClip) {
                final String target = values[i];
                int y0 = Math.max(clipTop, rowY), y1 = Math.min(clipBottom, rowY + rowH);
                ui.modalClicks.add(px, y0, pw, y1 - y0, () -> onSelect.accept(target));
            }
        }
        return rowY + SETTINGS_ROW;
    }

    private int drawSettingsToggleRow(DrawContext ctx, TextRenderer tr, int x, int rowY, int w,
                                      int clipTop, int clipBottom, Text label, boolean enabled, Runnable onToggle,
                                      int mouseX, int mouseY, UITheme.StudioTheme theme) {
        int swW = 26, swH = 14;
        boolean inClip = rowY + 20 >= clipTop && rowY <= clipBottom;
        boolean hov = inClip && mouseX >= x && mouseX < x + w
                && mouseY >= Math.max(clipTop, rowY) && mouseY < Math.min(clipBottom, rowY + 20);
        ctx.drawText(tr, StudioUiContext.fit(tr, label, w - swW - 12), x, rowY + 6, hov ? theme.textBright : theme.textPrimary, false);
        DrawUtils.drawToggleSwitch(ctx, x + w - swW, rowY + 3, swW, swH, ui.animator.toggle("sw_" + label.getString(), enabled), hov, theme);
        if (inClip) {
            int y0 = Math.max(clipTop, rowY), y1 = Math.min(clipBottom, rowY + 20);
            ui.modalClicks.add(x, y0, w, y1 - y0, onToggle);
        }
        return rowY + SETTINGS_ROW;
    }

    // --- Project Manager, Export & GLSL Diagnostics Modals ---

    void renderProjectModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int mw = Math.min(500, screenW - (screenW < 400 ? 12 : 72));
        int mh = Math.min(380, screenH - ui.topBarHeight - 36);
        int mx = (screenW - mw) / 2;
        int my = ui.topBarHeight + (screenH - ui.topBarHeight - mh) / 2;

        drawModalShell(ctx, tr, mx, my, mw, mh,
                AmbianticaI18n.text("gui.ambiantica.modal.projects", "PROJECT MANAGER"),
                () -> { ui.isProjectModalOpen = false; ui.clearFocusedField(); }, mouseX, mouseY, screenW, screenH, theme);

        ProjectManager pm = ProjectManager.getInstance();
        int curY = my + MODAL_HEADER_H + 12;
        ctx.drawText(tr, StudioUiContext.fit(tr, AmbianticaI18n.tr("gui.ambiantica.projects.active", "Current project: %s", pm.getCurrentProjectName()), mw - 28),
                mx + 14, curY, theme.textMuted, false);
        curY += 16;

        Text saveTxt = AmbianticaI18n.text("gui.ambiantica.btn.save", "Save");
        Text presetTxt = AmbianticaI18n.text("gui.ambiantica.btn.save_preset", "Save as preset");
        int saveW = buttonWidth(tr, saveTxt);
        int presetW = buttonWidth(tr, presetTxt);
        int fieldW = mw - 28 - saveW - presetW - 12;
        ui.projectNameField.setX(mx + 14);
        ui.projectNameField.setY(curY);
        ui.projectNameField.setWidth(fieldW);
        ui.projectNameField.setHeight(22);
        ui.projectNameField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(mx + 14, curY, fieldW, 22, () -> ui.focusField(ui.projectNameField));

        drawModalBtn(ctx, tr, mx + mw - 14 - saveW, curY, saveW, 22, saveTxt, null,
                StudioUiContext.ButtonStyle.PRIMARY, mouseX, mouseY, () -> {
            try {
                String saved = pm.saveNamedProject(ui.projectNameField.getTextValue(), ui.graph);
                ui.projectNameField.setTextValue(saved);
                ui.exportNameField.setTextValue(saved);
                ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.project_saved", "Saved project: %s", saved), theme.accentSuccess);
            } catch (IOException e) {
                ui.showToast("Error: " + e.getMessage(), theme.accentDanger);
            }
        });
        drawModalBtn(ctx, tr, mx + mw - 20 - saveW - presetW, curY, presetW, 22, presetTxt, null,
                StudioUiContext.ButtonStyle.NORMAL, mouseX, mouseY, () -> {
            try {
                String saved = pm.saveUserPreset(ui.projectNameField.getTextValue(), ui.graph);
                ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.preset_saved", "Saved preset: %s", saved), theme.accentSuccess);
            } catch (IOException e) {
                ui.showToast("Error: " + e.getMessage(), theme.accentDanger);
            }
        });
        curY += 38;

        ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.projects.saved", "Saved projects"), mx + 14, curY + 6, theme.textMuted, false);
        Text newTxt = AmbianticaI18n.text("gui.ambiantica.btn.new_project", "New project");
        int newW = buttonWidth(tr, newTxt) + 14;
        drawModalBtn(ctx, tr, mx + mw - 14 - newW, curY, newW, 20, newTxt, DrawUtils.Icon.PLUS,
                StudioUiContext.ButtonStyle.GHOST, mouseX, mouseY, () -> {
            ui.screen.createFreshEmptyGraph();
            ui.isProjectModalOpen = false;
            ui.clearFocusedField();
        });
        curY += 26;

        List<String> projects = pm.listNamedProjects();
        int viewBottom = my + mh - 14;
        int viewH = viewBottom - curY;
        int totalH = projects.size() * 26 + 8;
        ui.maxProjectModalScroll = Math.max(0.0, totalH - viewH);
        ui.projectModalScrollY = Math.max(0.0, Math.min(ui.maxProjectModalScroll, ui.projectModalScrollY));

        drawListFrame(ctx, mx + 14, curY, mw - 28, viewH, theme);
        if (projects.isEmpty()) {
            ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.projects.empty", "No saved project yet"), mx + 24, curY + 12, theme.textMuted, false);
        }
        DrawUtils.pushClip(ctx, mx + 14, curY, mx + mw - 14, viewBottom);

        Text loadTxt = AmbianticaI18n.text("gui.ambiantica.btn.load", "Load");
        int loadW = buttonWidth(tr, loadTxt);
        Text cancelTxt = AmbianticaI18n.text("gui.ambiantica.btn.cancel", "Cancel");
        Text deleteTxt = AmbianticaI18n.text("gui.ambiantica.btn.delete", "Delete");
        int rowY = curY + 4 - (int) ui.projectModalScrollY;
        for (String name : projects) {
            if (rowY + 26 >= curY && rowY <= viewBottom) {
                boolean hov = mouseX >= mx + 18 && mouseX < mx + mw - 18 && mouseY >= Math.max(curY, rowY) && mouseY < Math.min(viewBottom, rowY + 26);
                if (hov) {
                    DrawUtils.fillRoundedRect(ctx, mx + 18, rowY, mw - 36, 26, UITheme.controlCornerRadius(), theme.cardBg);
                }
                if ((StudioUiContext.PENDING_PROJECT + name).equals(ui.pendingDelete)) {
                    // Cancel takes the place of the cross, so a double click never deletes
                    int cancelW = buttonWidth(tr, cancelTxt);
                    int deleteW = buttonWidth(tr, deleteTxt);
                    int askW = mw - 64 - cancelW - deleteW;
                    Text ask = AmbianticaI18n.cachedLiteral(AmbianticaI18n.tr("gui.ambiantica.confirm.project", "Delete %s?", name));
                    // Too narrow for the question: the name matters more than the verb already on the button
                    ctx.drawText(tr, tr.getWidth(ask) <= askW ? ask : StudioUiContext.fit(tr, name, askW),
                            mx + 26, rowY + 9, theme.textBright, false);
                    drawClippedModalBtn(ctx, tr, mx + mw - 28 - cancelW - deleteW, rowY + 3, deleteW, 20, deleteTxt, null,
                            StudioUiContext.ButtonStyle.DANGER, curY, viewBottom, mouseX, mouseY, () -> {
                        ui.pendingDelete = null;
                        try {
                            pm.deleteNamedProject(name);
                            ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.project_deleted", "Deleted project: %s", name), theme.textMuted);
                        } catch (IOException e) {
                            ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.delete_failed", "Could not delete: %s", e.getMessage()), theme.accentDanger);
                        }
                    });
                    drawClippedModalBtn(ctx, tr, mx + mw - 24 - cancelW, rowY + 3, cancelW, 20, cancelTxt, null,
                            StudioUiContext.ButtonStyle.NORMAL, curY, viewBottom, mouseX, mouseY, () -> ui.pendingDelete = null);
                } else {
                    ctx.drawText(tr, StudioUiContext.fit(tr, name, mw - 86 - loadW),
                            mx + 26, rowY + 9, hov ? theme.textBright : theme.textPrimary, false);
                    drawClippedModalBtn(ctx, tr, mx + mw - 48 - loadW, rowY + 3, loadW, 20, loadTxt, null,
                            StudioUiContext.ButtonStyle.NORMAL, curY, viewBottom, mouseX, mouseY, () -> {
                        try {
                            NodeGraph loaded = pm.loadNamedProject(name);
                            ui.screen.applyGraphContents(loaded, "Load Project " + name);
                            ui.projectNameField.setTextValue(name);
                            ui.exportNameField.setTextValue(name);
                            ui.isProjectModalOpen = false;
                            ui.clearFocusedField();
                            ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.project_loaded", "Loaded project: %s", name), theme.accentPrimary);
                        } catch (IOException e) {
                            ui.showToast("Error: " + e.getMessage(), theme.accentDanger);
                        }
                    });
                    drawClippedModalBtn(ctx, tr, mx + mw - 44, rowY + 3, 20, 20, null, DrawUtils.Icon.CLOSE,
                            StudioUiContext.ButtonStyle.GHOST, curY, viewBottom, mouseX, mouseY, () -> {
                        ui.pendingDelete = StudioUiContext.PENDING_PROJECT + name;
                    });
                }
            }
            rowY += 26;
        }
        DrawUtils.popClip(ctx);
        StudioUiContext.drawScrollThumb(ctx, mx + mw - 18, curY + 3, viewH - 6, viewH, totalH,
                ui.projectModalScrollY, ui.maxProjectModalScroll);
    }

    void renderExportModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int mw = Math.min(450, screenW - 72);
        int mh = 154;
        int mx = (screenW - mw) / 2;
        int my = ui.topBarHeight + (screenH - ui.topBarHeight - mh) / 2;

        drawModalShell(ctx, tr, mx, my, mw, mh,
                AmbianticaI18n.text("gui.ambiantica.modal.export", "EXPORT IRIS SHADERPACK (.ZIP)"),
                () -> { ui.isExportModalOpen = false; ui.clearFocusedField(); }, mouseX, mouseY, screenW, screenH, theme);

        int curY = my + MODAL_HEADER_H + 12;
        ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.export.name", "File name"), mx + 14, curY, theme.textMuted, false);
        curY += 14;
        ui.exportNameField.setX(mx + 14);
        ui.exportNameField.setY(curY);
        ui.exportNameField.setWidth(mw - 28);
        ui.exportNameField.setHeight(22);
        ui.exportNameField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(mx + 14, curY, mw - 28, 22, () -> ui.focusField(ui.exportNameField));
        curY += 32;

        int fileCount = (ui.lastCompilationResult != null && ui.lastCompilationResult.getShaderPack() != null)
                ? ui.lastCompilationResult.getShaderPack().getFiles().size() : 0;
        long exposedCount = ui.graph.getNodes().stream()
                .filter(n -> "true".equalsIgnoreCase(n.getProperty("exposed", "false"))).count();
        ctx.drawText(tr, StudioUiContext.fit(tr, AmbianticaI18n.tr("gui.ambiantica.export.summary", "%d files, %d Iris options", fileCount, exposedCount), mw - 28),
                mx + 14, curY, theme.textMuted, false);

        Text exportTxt = AmbianticaI18n.text("gui.ambiantica.btn.export", "Export");
        Text cancelTxt = AmbianticaI18n.text("gui.ambiantica.btn.cancel", "Cancel");
        int exportW = buttonWidth(tr, exportTxt);
        int cancelW = buttonWidth(tr, cancelTxt);
        int btnY = my + mh - 36;
        drawModalBtn(ctx, tr, mx + mw - 20 - exportW - cancelW, btnY, cancelW, 22, cancelTxt, null,
                StudioUiContext.ButtonStyle.GHOST, mouseX, mouseY, () -> {
            ui.isExportModalOpen = false;
            ui.clearFocusedField();
        });
        drawModalBtn(ctx, tr, mx + mw - 14 - exportW, btnY, exportW, 22, exportTxt, null,
                StudioUiContext.ButtonStyle.PRIMARY, mouseX, mouseY, () -> {
            ui.screen.exportShaderPackNamed(ui.exportNameField.getTextValue());
            ui.isExportModalOpen = false;
            ui.clearFocusedField();
        });
    }

    void renderGlslModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int pad = screenW < 560 ? 12 : 40;
        int mx = pad;
        int my = ui.topBarHeight + 12;
        int mw = Math.max(320, screenW - pad * 2);
        int mh = Math.min(screenH - 12, Math.max(220, screenH - ui.topBarHeight - 28));
        my = Math.max(6, Math.min(my, screenH - mh - 6));

        drawModalShell(ctx, tr, mx, my, mw, mh,
                AmbianticaI18n.text("gui.ambiantica.modal.glsl", "SHADER GLSL & IRIS DIAGNOSTICS"),
                () -> ui.isGlslModalOpen = false, mouseX, mouseY, screenW, screenH, theme);

        List<String> tabs = new java.util.ArrayList<>();
        tabs.add("Diagnostics");
        if (ui.lastCompilationResult != null && ui.lastCompilationResult.getShaderPack() != null) {
            tabs.addAll(ui.lastCompilationResult.getShaderPack().getFiles().keySet());
        }
        if (!tabs.contains(ui.selectedGlslTab)) ui.selectedGlslTab = "Diagnostics";

        int tabY = my + 38;
        Text copyTxt = AmbianticaI18n.text("gui.ambiantica.btn.copy", "Copy");
        int copyW = buttonWidth(tr, copyTxt);
        int tabEnd = mx + mw - 20 - copyW;
        // Diagnostics stays in place; the files after it are paged with arrows when they do not all fit
        int tabX = drawGlslTab(ctx, tr, mx + 12, tabY, tabs.get(0), mouseX, mouseY, theme);
        int filesW = 0;
        for (int i = 1; i < tabs.size(); i++) filesW += glslTabWidth(tr, tabs.get(i)) + 2;
        boolean paged = tabX + filesW > tabEnd;
        int first = 1;
        if (paged) {
            tabEnd -= 44;
            int selected = tabs.indexOf(ui.selectedGlslTab);
            int lastFirst = tabs.size() - 1;
            for (int w = glslTabWidth(tr, tabs.get(lastFirst)); lastFirst > 1; lastFirst--) {
                w += glslTabWidth(tr, tabs.get(lastFirst - 1)) + 2;
                if (tabX + w > tabEnd) break;
            }
            first = Math.max(1, Math.min(lastFirst, ui.glslTabOffset + 1));
            // Bring the open file into view once, when it changes; the arrows stay free afterwards
            if (selected > 0 && !ui.selectedGlslTab.equals(ui.glslTabShown)) {
                if (selected < first) first = selected;
                while (first < selected && tabX + glslTabSpan(tr, tabs, first, selected) > tabEnd) first++;
            }
            ui.glslTabShown = ui.selectedGlslTab;
            ui.glslTabOffset = first - 1;
            boolean canBack = first > 1;
            boolean canNext = first < lastFirst;
            drawTabArrow(ctx, tabEnd + 4, tabY, DrawUtils.Icon.CHEVRON_LEFT, canBack, mouseX, mouseY, theme, () -> ui.glslTabOffset--);
            drawTabArrow(ctx, tabEnd + 24, tabY, DrawUtils.Icon.CHEVRON_RIGHT, canNext, mouseX, mouseY, theme, () -> ui.glslTabOffset++);
        }
        for (int i = first; i < tabs.size(); i++) {
            if (tabX + glslTabWidth(tr, tabs.get(i)) > tabEnd) break;
            tabX = drawGlslTab(ctx, tr, tabX, tabY, tabs.get(i), mouseX, mouseY, theme);
        }

        String content = ui.screen.buildGlslTabContent(ui.selectedGlslTab);
        drawModalBtn(ctx, tr, mx + mw - 12 - copyW, tabY, copyW, 22, copyTxt, null, StudioUiContext.ButtonStyle.NORMAL, mouseX, mouseY, () -> {
            MinecraftClient.getInstance().keyboard.setClipboard(content);
            ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.copied", "Copied to clipboard"), theme.accentSuccess);
        });

        int viewTop = tabY + 27;
        int viewBottom = my + mh - 12;
        int viewH = viewBottom - viewTop;
        if (!ui.selectedGlslTab.equals(ui.lastGlslTabKey)
                || ui.lastGlslDirtyFlag != ui.shaderDirty
                || ui.lastGlslResultRef != ui.lastCompilationResult
                || ui.lastGlslReloadRef != ui.lastReloadReport
                || ui.lastGlslModalWidth != mw) {
            ui.lastGlslTabKey = ui.selectedGlslTab;
            ui.lastGlslDirtyFlag = ui.shaderDirty;
            ui.lastGlslResultRef = ui.lastCompilationResult;
            ui.lastGlslReloadRef = ui.lastReloadReport;
            ui.lastGlslModalWidth = mw;
            ui.cachedGlslLines = content.split("\n", -1);
            ui.cachedGlslLineTexts = new Text[ui.cachedGlslLines.length];
            for (int i = 0; i < ui.cachedGlslLines.length; i++) {
                String code = tr.trimToWidth(ui.cachedGlslLines[i], mw - 72);
                ui.cachedGlslLineTexts[i] = AmbianticaI18n.monoLiteral(code);
            }
        }
        int totalH = ui.cachedGlslLines.length * 11 + 16;
        ui.maxGlslModalScroll = Math.max(0.0, totalH - viewH);
        ui.glslModalScrollY = Math.max(0.0, Math.min(ui.maxGlslModalScroll, ui.glslModalScrollY));

        drawListFrame(ctx, mx + 12, viewTop, mw - 24, viewH, theme);
        DrawUtils.pushClip(ctx, mx + 12, viewTop, mx + mw - 12, viewBottom);

        int lineY = viewTop + 6 - (int) ui.glslModalScrollY;
        for (int i = 0; i < ui.cachedGlslLines.length; i++) {
            if (lineY >= viewTop - 12 && lineY <= viewBottom) {
                String num = String.format(Locale.US, "%3d ", i + 1);
                ctx.drawText(tr, AmbianticaI18n.monoLiteral(num), mx + 18, lineY, theme.textMuted, false);
                String raw = ui.cachedGlslLines[i];
                int lineCol = theme.textPrimary;
                if (isErrorLine(raw)) lineCol = theme.accentDanger;
                else if (raw.trim().startsWith("//") || raw.trim().startsWith("#")) lineCol = theme.textMuted;
                ctx.drawText(tr, ui.cachedGlslLineTexts[i], mx + 46, lineY, lineCol, false);
            }
            lineY += 11;
        }
        DrawUtils.popClip(ctx);

        StudioUiContext.drawScrollThumb(ctx, mx + mw - 16, viewTop + 3, viewH - 6, viewH, totalH,
                ui.glslModalScrollY, ui.maxGlslModalScroll);
    }

    private static Text glslTabLabel(String tab) {
        return "Diagnostics".equals(tab)
                ? AmbianticaI18n.text("gui.ambiantica.glsl.diagnostics", "Diagnostics")
                : AmbianticaI18n.cachedLiteral(tab.replace("shaders/", ""));
    }

    private static int glslTabWidth(TextRenderer tr, String tab) {
        return tr.getWidth(glslTabLabel(tab)) + 14;
    }

    private static int glslTabSpan(TextRenderer tr, List<String> tabs, int from, int to) {
        int w = 0;
        for (int i = from; i <= to; i++) w += glslTabWidth(tr, tabs.get(i)) + (i > from ? 2 : 0);
        return w;
    }

    private int drawGlslTab(DrawContext ctx, TextRenderer tr, int x, int y, String tab, int mouseX, int mouseY, UITheme.StudioTheme theme) {
        int w = glslTabWidth(tr, tab);
        boolean active = tab.equals(ui.selectedGlslTab);
        boolean hov = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 22;
        if (active || hov) {
            DrawUtils.fillRoundedRect(ctx, x, y, w, 22, UITheme.controlCornerRadius(), active ? theme.buttonBg : theme.cardBg);
        }
        ctx.drawText(tr, glslTabLabel(tab), x + 7, y + 7, active || hov ? theme.textBright : theme.textMuted, false);
        ui.modalClicks.add(x, y, w, 22, () -> { ui.selectedGlslTab = tab; ui.glslModalScrollY = 0; });
        return x + w + 2;
    }

    private void drawTabArrow(DrawContext ctx, int x, int y, DrawUtils.Icon icon, boolean enabled,
                              int mouseX, int mouseY, UITheme.StudioTheme theme, Runnable action) {
        boolean hov = enabled && mouseX >= x && mouseX < x + 20 && mouseY >= y && mouseY < y + 22;
        if (hov) DrawUtils.fillRoundedRect(ctx, x, y, 20, 22, UITheme.controlCornerRadius(), theme.buttonBg);
        DrawUtils.drawIcon(ctx, icon, x + 5.0f, y + 6.0f, 10.0f,
                enabled ? (hov ? theme.textBright : theme.textPrimary) : theme.buttonHover);
        if (enabled) ui.modalClicks.add(x, y, 20, 22, action);
    }

    /** True for lines reporting a problem, not for "Errors: 0" or "No ... errors detected". */
    private static boolean isErrorLine(String raw) {
        String line = raw.trim().toLowerCase(Locale.ROOT);
        return line.contains("error") && !line.equals("errors: 0") && !line.startsWith("no ") && !line.startsWith("//");
    }

    void renderDebugModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int mw = Math.min(screenW - 12, Math.min(720, Math.max(460, screenW - 64)));
        int mh = Math.min(screenH - 12, Math.min(540, Math.max(340, screenH - ui.topBarHeight - 28)));
        // Not enough height for the full form: one-line description, no status line, tighter rows
        boolean dense = mh < 320;
        int mx = (screenW - mw) / 2;
        int my = ui.topBarHeight + (screenH - ui.topBarHeight - mh) / 2;
        // Short windows: slide over the toolbar rather than push the footer buttons off screen
        my = Math.max(0, Math.min(my, screenH - mh - 6));

        drawModalShell(ctx, tr, mx, my, mw, mh,
                AmbianticaI18n.text("gui.ambiantica.modal.debug", "DEBUG & BUG REPORTER [F8]"),
                () -> { ui.isDebugModalOpen = false; ui.clearFocusedField(); }, mouseX, mouseY, screenW, screenH, theme);

        BugReportManager mgr = BugReportManager.getInstance();
        boolean compOk = ui.lastCompilationResult != null && ui.lastCompilationResult.isSuccess();
        Node sel = ui.canvas.getSelectedNode();
        String compile = ui.lastCompilationResult == null
                ? AmbianticaI18n.tr("gui.ambiantica.bug.compile_none", "not compiled")
                : (compOk ? AmbianticaI18n.tr("gui.ambiantica.bug.compile_ok", "compiled")
                : AmbianticaI18n.tr("gui.ambiantica.bug.compile_err", "compile errors: %d", ui.lastCompilationResult.getErrors().size()));
        String iris = ui.lastReloadReport == null
                ? AmbianticaI18n.tr("gui.ambiantica.bug.iris_none", "Iris not reloaded")
                : (ui.lastReloadReport.success() ? AmbianticaI18n.tr("gui.ambiantica.bug.iris_ok", "Iris active")
                : AmbianticaI18n.tr("gui.ambiantica.bug.iris_err", "Iris inactive"));
        String statusLine = AmbianticaI18n.tr("gui.ambiantica.bug.graph", "%d nodes, %d connections",
                ui.graph.getNodes().size(), ui.graph.getConnections().size())
                + SEP + compile + SEP + iris + (sel != null ? SEP + sel.getTitle() : "");
        if (!dense) ctx.drawText(tr, StudioUiContext.fit(tr, statusLine, mw - 28), mx + 14, my + MODAL_HEADER_H + 10, theme.textMuted, false);

        // Title + Severity row
        int curY = my + MODAL_HEADER_H + (dense ? 6 : 26);
        int sevW = 120;
        int titleW = mw - 28 - sevW - 6;
        ui.bugTitleField.setPlaceholder(AmbianticaI18n.text("gui.ambiantica.bug.title_ph", "Short bug title (optional)..."));
        ui.bugDescField.setPlaceholder(AmbianticaI18n.text("gui.ambiantica.bug.desc_ph", "Describe what happened / steps to reproduce (Ctrl+V paste)..."));
        ui.bugTitleField.setX(mx + 14);
        ui.bugTitleField.setY(curY);
        ui.bugTitleField.setWidth(titleW);
        ui.bugTitleField.setHeight(22);
        ui.bugTitleField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(mx + 14, curY, titleW, 22, () -> ui.focusField(ui.bugTitleField));

        int sevX = mx + mw - 14 - sevW;
        drawModalBtn(ctx, tr, sevX, curY, sevW, 22,
                AmbianticaI18n.cachedLiteral(AmbianticaI18n.tr("gui.ambiantica.bug.severity", "Severity: %s", ui.bugSeverity.getLabel())),
                null, StudioUiContext.ButtonStyle.NORMAL, mouseX, mouseY, () -> {
            BugReportManager.BugSeverity[] all = BugReportManager.BugSeverity.values();
            ui.bugSeverity = all[(ui.bugSeverity.ordinal() + 1) % all.length];
        });

        DrawUtils.drawCircle(ctx, sevX + 9.0f, curY + 11.0f, 2.5f, severityColor(ui.bugSeverity, theme));

        // Multiline description field
        curY += dense ? 25 : 28;
        int descH = dense ? 22 : 46;
        ui.bugDescField.setX(mx + 14);
        ui.bugDescField.setY(curY);
        ui.bugDescField.setWidth(mw - 28);
        ui.bugDescField.setHeight(descH);
        ui.bugDescField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(mx + 14, curY, mw - 28, descH, () -> ui.focusField(ui.bugDescField));

        // Category + Context Toggles + Add Bug button row
        curY += dense ? 25 : 52;
        Text addTxt = AmbianticaI18n.text("gui.ambiantica.bug.add", "Add");
        Text catTxt = AmbianticaI18n.cachedLiteral(AmbianticaI18n.tr("gui.ambiantica.bug.category", "Category: %s", ui.bugCategory.getLabel()));
        int addW = buttonWidth(tr, addTxt);
        Text graphTxt = AmbianticaI18n.text("gui.ambiantica.bug.with_graph", "Attach graph");
        Text logsTxt = AmbianticaI18n.text("gui.ambiantica.bug.with_logs", "Attach logs");
        // Room left for the category once the two checkboxes and "Add" are placed
        int catRoom = mw - 28 - addW - 78 - tr.getWidth(graphTxt) - tr.getWidth(logsTxt);
        if (buttonWidth(tr, catTxt) > catRoom) {
            catTxt = AmbianticaI18n.cachedLiteral(ui.bugCategory.getLabel());
        }
        if (buttonWidth(tr, catTxt) > catRoom) {
            catRoom += tr.getWidth(graphTxt) + tr.getWidth(logsTxt);
            graphTxt = AmbianticaI18n.text("gui.ambiantica.bug.with_graph_short", "Graph");
            logsTxt = AmbianticaI18n.text("gui.ambiantica.bug.with_logs_short", "Logs");
            catRoom -= tr.getWidth(graphTxt) + tr.getWidth(logsTxt);
        }
        int catW = Math.min(buttonWidth(tr, catTxt), Math.max(40, catRoom));
        drawModalBtn(ctx, tr, mx + 14, curY, catW, 22, catTxt, null, StudioUiContext.ButtonStyle.NORMAL, mouseX, mouseY, () -> {
            BugReportManager.BugCategory[] all = BugReportManager.BugCategory.values();
            ui.bugCategory = all[(ui.bugCategory.ordinal() + 1) % all.length];
        });
        int gx = mx + 14 + catW + 14;
        gx += drawModalCheckbox(ctx, tr, gx, curY, graphTxt,
                ui.bugIncludeGraph, mouseX, mouseY, theme, () -> ui.bugIncludeGraph = !ui.bugIncludeGraph);
        drawModalCheckbox(ctx, tr, gx, curY, logsTxt,
                ui.bugIncludeDiagnostics, mouseX, mouseY, theme, () -> ui.bugIncludeDiagnostics = !ui.bugIncludeDiagnostics);
        drawModalBtn(ctx, tr, mx + mw - 14 - addW, curY, addW, 22, addTxt, null,
                StudioUiContext.ButtonStyle.PRIMARY, mouseX, mouseY, ui.screen::submitCurrentBugReport);

        // Recorded Bugs Header
        curY += dense ? 25 : 34;
        ctx.fill(mx + 1, curY, mx + mw - 1, curY + 1, theme.borderColor);
        curY += dense ? 2 : 8;
        List<BugReportManager.BugEntry> bugs = mgr.getEntries();
        int total = bugs.size();
        int openCount = mgr.getOpenCount();
        boolean confirming = total > 0 && StudioUiContext.PENDING_BUGS.equals(ui.pendingDelete);
        Text clearAll = AmbianticaI18n.text("gui.ambiantica.bug.clear_all", "Delete all");
        int clearAllW = buttonWidth(tr, clearAll);
        int headerButtonsW = 0;
        if (confirming) {
            headerButtonsW = Math.max(clearAllW, buttonWidth(tr, AmbianticaI18n.text("gui.ambiantica.btn.cancel", "Cancel")))
                    + buttonWidth(tr, AmbianticaI18n.text("gui.ambiantica.btn.delete", "Delete")) + 8;
        } else if (total > 0) {
            headerButtonsW = clearAllW + (total > openCount
                    ? buttonWidth(tr, AmbianticaI18n.text("gui.ambiantica.bug.clear_fixed", "Delete fixed")) + 4 : 0);
        }
        String countLabel = confirming
                ? AmbianticaI18n.tr("gui.ambiantica.confirm.bugs", "Reports to delete: %d", total)
                : AmbianticaI18n.tr("gui.ambiantica.bug.count", "Reports: %d, open: %d", total, openCount);
        ctx.drawText(tr, StudioUiContext.fit(tr, countLabel, Math.max(20, mw - 28 - headerButtonsW)),
                mx + 14, curY + 6, confirming ? theme.textBright : theme.textMuted, false);

        if (confirming) {
            // Cancel covers the whole "Delete all" button, so a double click never deletes
            Text cancelTxt = AmbianticaI18n.text("gui.ambiantica.btn.cancel", "Cancel");
            Text deleteTxt = AmbianticaI18n.text("gui.ambiantica.btn.delete", "Delete");
            int cancelW = Math.max(clearAllW, buttonWidth(tr, cancelTxt));
            int deleteW = buttonWidth(tr, deleteTxt);
            drawModalBtn(ctx, tr, mx + mw - 18 - cancelW - deleteW, curY, deleteW, 20, deleteTxt, null,
                    StudioUiContext.ButtonStyle.DANGER, mouseX, mouseY, () -> {
                ui.pendingDelete = null;
                mgr.clearAll();
            });
            drawModalBtn(ctx, tr, mx + mw - 14 - cancelW, curY, cancelW, 20, cancelTxt, null,
                    StudioUiContext.ButtonStyle.NORMAL, mouseX, mouseY, () -> ui.pendingDelete = null);
        } else if (total > 0) {
            drawModalBtn(ctx, tr, mx + mw - 14 - clearAllW, curY, clearAllW, 20, clearAll, null,
                    StudioUiContext.ButtonStyle.GHOST, mouseX, mouseY, () -> ui.pendingDelete = StudioUiContext.PENDING_BUGS);
            if (total > openCount) {
                Text clearFixed = AmbianticaI18n.text("gui.ambiantica.bug.clear_fixed", "Delete fixed");
                int clearFixW = buttonWidth(tr, clearFixed);
                drawModalBtn(ctx, tr, mx + mw - 16 - clearAllW - clearFixW, curY, clearFixW, 20, clearFixed, null,
                        StudioUiContext.ButtonStyle.GHOST, mouseX, mouseY, mgr::clearFixed);
            }
        }

        // Scrollable Bug List
        int viewTop = curY + (dense ? 21 : 24);
        int viewBottom = my + mh - (dense ? 30 : 42);
        int viewH = Math.max(40, viewBottom - viewTop);
        int rowStride = 48;
        int totalH = Math.max(viewH, bugs.size() * rowStride + 8);
        ui.maxDebugModalScroll = Math.max(0.0, bugs.isEmpty() ? 0.0 : (bugs.size() * rowStride + 8 - viewH));
        ui.debugModalScrollY = Math.max(0.0, Math.min(ui.maxDebugModalScroll, ui.debugModalScrollY));

        drawListFrame(ctx, mx + 14, viewTop, mw - 28, viewH, theme);
        DrawUtils.pushClip(ctx, mx + 14, viewTop, mx + mw - 14, viewBottom);

        if (bugs.isEmpty()) {
            ctx.drawText(tr, StudioUiContext.fit(tr, AmbianticaI18n.text("gui.ambiantica.bug.empty", "No report yet"), mw - 52),
                    mx + 24, viewTop + 12, theme.textMuted, false);
        } else {
            int rowY = viewTop + 5 - (int) ui.debugModalScrollY;
            for (int i = bugs.size() - 1; i >= 0; i--) {
                BugReportManager.BugEntry entry = bugs.get(i);
                if (rowY + 44 >= viewTop && rowY <= viewBottom) {
                    boolean fixed = entry.status == BugReportManager.BugStatus.FIXED;
                    int textX = mx + 34;
                    if (rowY > viewTop + 5) {
                        ctx.fill(mx + 22, rowY - 2, mx + mw - 22, rowY - 1, theme.borderColor);
                    }
                    DrawUtils.drawCircle(ctx, mx + 25.0f, rowY + 10.0f, 2.5f, fixed ? theme.buttonHover : severityColor(entry.severity, theme));

                    Text status = fixed
                            ? AmbianticaI18n.text("gui.ambiantica.bug.fixed", "Fixed")
                            : AmbianticaI18n.text("gui.ambiantica.bug.open", "Open");
                    int statusW = buttonWidth(tr, status);
                    int textW = mw - 90 - statusW;
                    ctx.drawText(tr, StudioUiContext.fit(tr, entry.title, textW), textX, rowY + 6,
                            fixed ? theme.textMuted : theme.textBright, false);

                    StringBuilder meta = new StringBuilder(entry.id)
                            .append(SEP).append(entry.category.getLabel())
                            .append(SEP).append(entry.projectName != null ? entry.projectName : "Untitled");
                    if (entry.selectedNode != null) meta.append(SEP).append(entry.selectedNode.typeId());
                    if (entry.compiler != null && entry.compiler.compiled() && !entry.compiler.success()) {
                        meta.append(SEP).append(AmbianticaI18n.tr("gui.ambiantica.bug.compile_fail", "compilation failed"));
                    }
                    if (entry.iris != null && entry.iris.reloadAttempted()) {
                        meta.append(SEP).append(entry.iris.pipelineOk()
                                ? AmbianticaI18n.tr("gui.ambiantica.bug.iris_ok", "Iris active")
                                : AmbianticaI18n.tr("gui.ambiantica.bug.iris_err", "Iris inactive"));
                    }
                    if (entry.graphHash != null) meta.append(SEP).append(entry.graphHash);
                    ctx.drawText(tr, StudioUiContext.fit(tr, meta.toString(), textW), textX, rowY + 18, theme.textMuted, false);
                    if (entry.description != null && !entry.description.isBlank()) {
                        ctx.drawText(tr, StudioUiContext.fit(tr, entry.description.replace('\n', ' '), textW),
                                textX, rowY + 30, fixed ? theme.textMuted : theme.textPrimary, false);
                    }

                    final String targetId = entry.id;
                    drawClippedModalBtn(ctx, tr, mx + mw - 48 - statusW, rowY + 11, statusW, 20, status, null,
                            fixed ? StudioUiContext.ButtonStyle.GHOST : StudioUiContext.ButtonStyle.NORMAL,
                            viewTop, viewBottom, mouseX, mouseY, () -> mgr.toggleStatus(targetId));
                    drawClippedModalBtn(ctx, tr, mx + mw - 44, rowY + 11, 20, 20, null, DrawUtils.Icon.CLOSE,
                            StudioUiContext.ButtonStyle.GHOST, viewTop, viewBottom, mouseX, mouseY,
                            () -> mgr.deleteBug(targetId));
                }
                rowY += rowStride;
            }
        }
        DrawUtils.popClip(ctx);

        StudioUiContext.drawScrollThumb(ctx, mx + mw - 18, viewTop + 3, viewH - 6, viewH, totalH,
                ui.debugModalScrollY, ui.maxDebugModalScroll);

        // Bottom export bar
        int botY = my + mh - (dense ? 26 : 32);
        Text copy = AmbianticaI18n.text("gui.ambiantica.bug.copy_report", "Copy report");
        Text json = AmbianticaI18n.text("gui.ambiantica.bug.export_json", "Export .json");
        Text plain = AmbianticaI18n.text("gui.ambiantica.bug.export_txt", "Export .txt");
        if (buttonWidth(tr, copy) + buttonWidth(tr, json) + buttonWidth(tr, plain) + 12 > mw - 28) {
            copy = AmbianticaI18n.text("gui.ambiantica.btn.copy", "Copy");
        }
        int copyW = buttonWidth(tr, copy);
        int jsonW = buttonWidth(tr, json);
        int txtW = buttonWidth(tr, plain);
        drawModalBtn(ctx, tr, mx + 14, botY, copyW, 22, copy, null, StudioUiContext.ButtonStyle.NORMAL,
                mouseX, mouseY, ui.screen::copyBugReportToClipboard);

        if (ui.lastBugExportNotice != null) {
            ctx.drawText(tr, StudioUiContext.fit(tr, ui.lastBugExportNotice, mw - 60 - copyW - jsonW - txtW),
                    mx + 24 + copyW, botY + 7, theme.textMuted, false);
        }
        drawModalBtn(ctx, tr, mx + mw - 20 - jsonW - txtW, botY, txtW, 22, plain, null, StudioUiContext.ButtonStyle.NORMAL,
                mouseX, mouseY, () -> ui.screen.exportBugReport(false));
        drawModalBtn(ctx, tr, mx + mw - 14 - jsonW, botY, jsonW, 22, json, null, StudioUiContext.ButtonStyle.NORMAL,
                mouseX, mouseY, () -> ui.screen.exportBugReport(true));
    }

    private static final String SEP = "  \u00B7  ";

    private static int severityColor(BugReportManager.BugSeverity severity, UITheme.StudioTheme theme) {
        return switch (severity) {
            case HIGH -> theme.accentDanger;
            case MEDIUM -> theme.accentWarning;
            case LOW -> theme.textMuted;
        };
    }

    private int drawModalCheckbox(DrawContext ctx, TextRenderer tr, int x, int y, Text label, boolean checked,
                                  int mouseX, int mouseY, UITheme.StudioTheme theme, Runnable action) {
        int w = 18 + tr.getWidth(label);
        boolean hov = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 22;
        DrawUtils.drawFlatCheckbox(ctx, x, y + 5, 12, checked, hov, theme);
        ctx.drawText(tr, label, x + 18, y + 7, hov ? theme.textBright : theme.textPrimary, false);
        ui.modalClicks.add(x, y, w, 22, action);
        return w + 14;
    }

    void renderPresetDropdown(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenH) {
        ui.dropdownClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int dropX = ui.presetAnchorX;
        int dropY = ui.topBarHeight + 4;
        int dropW = 256;

        List<PresetLibrary.Preset> presets = PresetLibrary.getAvailablePresets();
        List<String> userPresets = ProjectManager.getInstance().listUserPresets();
        int totalItems = presets.size() + (userPresets.isEmpty() ? 0 : userPresets.size() + 1);
        int maxH = Math.min(screenH - ui.topBarHeight - 24, totalItems * 25 + 12);

        StudioUiContext.drawSurface(ctx, dropX, dropY, dropW, maxH, theme);

        int contentH = totalItems * 25 + 12;
        ui.maxPresetDropdownScroll = Math.max(0.0, contentH - maxH);
        ui.presetDropdownScrollY = Math.max(0.0, Math.min(ui.maxPresetDropdownScroll, ui.presetDropdownScrollY));

        int clipTop = dropY + 2;
        int clipBot = dropY + maxH - 2;
        DrawUtils.pushClip(ctx, dropX, clipTop, dropX + dropW, clipBot);
        int curY = dropY + 6 - (int) ui.presetDropdownScrollY;
        for (PresetLibrary.Preset p : presets) {
            boolean inBounds = curY + 23 >= clipTop && curY <= clipBot;
            boolean hov = inBounds && mouseX >= dropX + 6 && mouseX <= dropX + dropW - 6 && mouseY >= curY && mouseY < curY + 23;
            if (hov) DrawUtils.fillRoundedRect(ctx, dropX + 5, curY, dropW - 10, 23, UITheme.controlCornerRadius(), theme.buttonBg);
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(p.name()), dropX + 12, curY + 7,
                    hov ? theme.textBright : theme.textPrimary, false);
            if (inBounds) {
                int y0 = Math.max(clipTop, curY), y1 = Math.min(clipBot, curY + 23);
                ui.dropdownClicks.add(dropX + 6, y0, dropW - 12, y1 - y0, () -> {
                    ui.screen.loadPreset(p.id());
                    ui.isPresetDropdownOpen = false;
                });
            }
            curY += 25;
        }
        if (!userPresets.isEmpty()) {
            ctx.fill(dropX + 1, curY + 1, dropX + dropW - 1, curY + 2, theme.borderColor);
            ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.presets.user", "My presets"), dropX + 12, curY + 10, theme.textMuted, false);
            curY += 25;
            for (String up : userPresets) {
                boolean inBounds = curY + 23 >= clipTop && curY <= clipBot;
                boolean hov = inBounds && mouseX >= dropX + 6 && mouseX <= dropX + dropW - 6 && mouseY >= curY && mouseY < curY + 23;
                if (hov) DrawUtils.fillRoundedRect(ctx, dropX + 5, curY, dropW - 10, 23, UITheme.controlCornerRadius(), theme.buttonBg);
                ctx.drawText(tr, StudioUiContext.fit(tr, up, dropW - 24), dropX + 12, curY + 7,
                        hov ? theme.textBright : theme.textPrimary, false);
                if (inBounds) {
                    int y0 = Math.max(clipTop, curY), y1 = Math.min(clipBot, curY + 23);
                    ui.dropdownClicks.add(dropX + 6, y0, dropW - 12, y1 - y0, () -> {
                        try {
                            NodeGraph loaded = ProjectManager.getInstance().loadUserPreset(up);
                            ui.screen.applyGraphContents(loaded, "User Preset " + up);
                            ui.isPresetDropdownOpen = false;
                            ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.preset_loaded", "Loaded preset: %s", up), theme.accentPrimary);
                        } catch (IOException e) {
                            ui.showToast("Error: " + e.getMessage(), theme.accentDanger);
                        }
                    });
                }
                curY += 25;
            }
        }
        DrawUtils.popClip(ctx);
        StudioUiContext.drawScrollThumb(ctx, dropX + dropW - 4, dropY + 4, maxH - 8, maxH, contentH,
                ui.presetDropdownScrollY, ui.maxPresetDropdownScroll);
    }

    void renderOptionDropdown(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.dropdownClicks.reset();
        if (!ui.isOptionDropdownOpen || ui.dropdownNode == null
                || ui.dropdownValues == null || ui.dropdownLabels == null || ui.dropdownValues.length == 0) {
            return;
        }
        UITheme.StudioTheme theme = UITheme.current();
        int dropW = ui.dropdownMinW;
        for (String lbl : ui.dropdownLabels) {
            dropW = Math.max(dropW, tr.getWidth(AmbianticaI18n.cachedLiteral(lbl)) + 30);
        }
        dropW = Math.min(dropW, Math.max(120, screenW - 24));

        int itemH = 22;
        int contentH = ui.dropdownValues.length * itemH + 8;
        int maxH = Math.min(screenH - 24, Math.min(242, contentH));
        ui.maxOptionDropdownScroll = Math.max(0.0, contentH - maxH);
        ui.optionDropdownScrollY = Math.max(0.0, Math.min(ui.maxOptionDropdownScroll, ui.optionDropdownScrollY));

        int dropX = Math.max(8, Math.min(screenW - dropW - 8, ui.dropdownAnchorX));
        int dropY = ui.dropdownAnchorY;
        if (dropY + maxH > screenH - 8) {
            if (ui.dropdownAnchorY - maxH - 22 >= ui.topBarHeight + 4) {
                dropY = ui.dropdownAnchorY - maxH - 22;
            } else {
                dropY = Math.max(ui.topBarHeight + 4, screenH - maxH - 8);
            }
        }

        StudioUiContext.drawSurface(ctx, dropX, dropY, dropW, maxH, theme);

        String currentVal = ui.dropdownNode.getProperty(ui.dropdownPropKey, ui.dropdownValues[0]);
        DrawUtils.pushClip(ctx, dropX, dropY + 2, dropX + dropW, dropY + maxH - 2);
        int curY = dropY + 4 - (int) ui.optionDropdownScrollY;
        for (int i = 0; i < ui.dropdownValues.length; i++) {
            String val = ui.dropdownValues[i];
            String lbl = ui.dropdownLabels[i];
            boolean active = val.equalsIgnoreCase(currentVal);
            boolean inBounds = curY + itemH >= dropY + 2 && curY <= dropY + maxH - 2;
            boolean hov = inBounds && mouseX >= dropX + 4 && mouseX <= dropX + dropW - 4
                    && mouseY >= curY && mouseY < curY + itemH;
            if (hov) {
                DrawUtils.fillRoundedRect(ctx, dropX + 4, curY, dropW - 8, itemH - 1, UITheme.controlCornerRadius(), theme.buttonBg);
            }
            if (active) {
                DrawUtils.drawIcon(ctx, DrawUtils.Icon.CHECK, dropX + 8.0f, curY + 6.5f, 8.0f, theme.textBright);
            }
            ctx.drawText(tr, StudioUiContext.fit(tr, lbl, dropW - 28), dropX + 21, curY + 7,
                    active || hov ? theme.textBright : theme.textPrimary, false);

            if (inBounds) {
                final Node targetNode = ui.dropdownNode;
                final String targetProp = ui.dropdownPropKey;
                final String targetUndo = ui.dropdownUndoLabel;
                int y0 = Math.max(dropY + 2, curY);
                int y1 = Math.min(dropY + maxH - 2, curY + itemH - 1);
                ui.dropdownClicks.add(dropX + 4, y0, dropW - 8, y1 - y0, () -> {
                    ui.canvas.recordMutation(targetUndo, () -> targetNode.setProperty(targetProp, val));
                    ui.markGraphModified();
                    ui.closeOptionDropdown();
                });
            }
            curY += itemH;
        }
        DrawUtils.popClip(ctx);

        StudioUiContext.drawScrollThumb(ctx, dropX + dropW - 4, dropY + 4, maxH - 8, maxH, contentH,
                ui.optionDropdownScrollY, ui.maxOptionDropdownScroll);
    }

    void renderStatusToast(DrawContext ctx, TextRenderer tr, int screenW, int screenH) {
        long elapsed = System.currentTimeMillis() - ui.statusMessageTime;
        if (elapsed >= 0L && elapsed < 5000L) {
            float alpha = 1.0f;
            float slideOffset = 0.0f;
            if (UITheme.currentAnimationPreset() != UITheme.AnimationPreset.OFF) {
                if (elapsed < 180L) {
                    float t = UiAnimator.easeOutCubic(elapsed / 180.0f);
                    alpha = t;
                    slideOffset = (1.0f - t) * 10.0f;
                } else if (elapsed > 4550L) {
                    alpha = Math.max(0.0f, (5000L - elapsed) / 450.0f);
                    slideOffset = (1.0f - alpha) * 4.0f;
                }
            }
            if (alpha <= 0.02f) return;

            UITheme.StudioTheme theme = UITheme.current();
            boolean modal = ui.isSettingsModalOpen || ui.isProjectModalOpen || ui.isExportModalOpen || ui.isGlslModalOpen || ui.isDebugModalOpen;
            // Above the shortcut bar on the canvas, or above the minimap when too wide; at the top when a dialog is open, clear of its buttons.
            int canvasX = ui.getLeftWidth() + 12;
            int maxW = modal ? screenW - 96 : Math.max(160, screenW - ui.getRightWidth() - canvasX - 12);
            Text shown = StudioUiContext.fit(tr, ui.statusToastText, maxW - 28);
            int toastW = tr.getWidth(shown) + 28;
            int tx = modal ? (screenW - toastW) / 2 : canvasX;
            boolean overMinimap = !modal && ProjectManager.getInstance().isShowMinimap() && tx + toastW > screenW - ui.getRightWidth() - 148;
            int ty = modal ? 8 - Math.round(slideOffset) : screenH - (overMinimap ? 122 : 58) + Math.round(slideOffset);
            int cr = UITheme.controlCornerRadius();
            DrawUtils.fillRoundedRect(ctx, tx, ty, toastW, 22, cr, DrawUtils.scaleAlpha(0xFF000000 | theme.cardBg, alpha));
            DrawUtils.strokeRoundedRect(ctx, tx, ty, toastW, 22, cr, 1.0f, DrawUtils.scaleAlpha(theme.buttonHover, alpha));
            DrawUtils.drawCircle(ctx, tx + 10.0f, ty + 11.0f, 2.5f, DrawUtils.scaleAlpha(ui.statusColor, alpha));
            ctx.drawText(tr, shown, tx + 19, ty + 7, DrawUtils.scaleAlpha(theme.textPrimary, alpha), false);
        }
    }

    private static final int MODAL_HEADER_H = 32;

    private void drawModalShell(DrawContext ctx, TextRenderer tr, int mx, int my, int mw, int mh,
                                Text title, Runnable onClose,
                                int mouseX, int mouseY, int screenW, int screenH, UITheme.StudioTheme theme) {
        ctx.fill(0, 0, screenW, screenH, 0x8C000000);
        StudioUiContext.drawSurface(ctx, mx, my, mw, mh, theme);
        ctx.drawText(tr, title, mx + 14, my + 12, theme.textBright, false);
        ctx.fill(mx + 1, my + MODAL_HEADER_H - 1, mx + mw - 1, my + MODAL_HEADER_H, theme.borderColor);
        drawModalBtn(ctx, tr, mx + mw - 28, my + 6, 20, 20, null, DrawUtils.Icon.CLOSE,
                StudioUiContext.ButtonStyle.GHOST, mouseX, mouseY, onClose);
    }

    private void drawModalBtn(DrawContext ctx, TextRenderer tr, int x, int y, int bw, int bh,
                              Text label, DrawUtils.Icon icon, StudioUiContext.ButtonStyle style,
                              int mouseX, int mouseY, Runnable action) {
        String key = "mbtn_" + (label != null ? label.getString() : (icon != null ? icon.name() : "")) + "_" + x;
        StudioUiContext.drawButton(ctx, tr, x, y, bw, bh, label, icon, style, false, mouseX, mouseY, true, ui.animator, key);
        ui.modalClicks.add(x, y, bw, bh, action);
    }

    private void drawClippedModalBtn(DrawContext ctx, TextRenderer tr, int x, int y, int bw, int bh,
                                     Text label, DrawUtils.Icon icon, StudioUiContext.ButtonStyle style,
                                     int clipTop, int clipBottom, int mouseX, int mouseY, Runnable action) {
        boolean inClip = y + bh >= clipTop && y <= clipBottom;
        StudioUiContext.drawButton(ctx, tr, x, y, bw, bh, label, icon, style, false, mouseX, mouseY,
                inClip && mouseY >= clipTop && mouseY < clipBottom, null, null);
        if (inClip) {
            int y0 = Math.max(clipTop, y), y1 = Math.min(clipBottom, y + bh);
            ui.modalClicks.add(x, y0, bw, y1 - y0, action);
        }
    }

    private void drawListFrame(DrawContext ctx, int x, int y, int w, int h, UITheme.StudioTheme theme) {
        DrawUtils.fillRoundedRect(ctx, x, y, w, h, UITheme.controlCornerRadius(), theme.fieldBg);
    }

    private static int buttonWidth(TextRenderer tr, Text label) {
        return tr.getWidth(label) + 20;
    }
}
