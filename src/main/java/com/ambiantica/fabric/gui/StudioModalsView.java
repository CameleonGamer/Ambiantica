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
        int effPrimary = UITheme.effectiveAccentPrimary(theme);
        int effHighlight = UITheme.effectiveAccentHighlight(theme);
        float openAnim = UiAnimator.easeOutCubic(ui.quickAddAnimProgress);
        int popW = 248;
        int popH = 264;
        int leftEdge = ui.getLeftWidth() + 8;
        int rightEdge = screenW - ui.getRightWidth() - popW - 8;
        int px = rightEdge >= leftEdge ? Math.max(leftEdge, Math.min(rightEdge, ui.quickAddScreenX))
                : Math.max(8, (screenW - popW) / 2);
        int py = Math.max(ui.topBarHeight + 8, Math.min(screenH - popH - 8, ui.quickAddScreenY))
                + Math.round((1.0f - openAnim) * -6.0f);
        int pr = UITheme.panelCornerRadius() + 2;

        DrawUtils.fillShadow(ctx, px, py, popW, popH, pr, 5);
        DrawUtils.fillRoundedRect(ctx, px, py, popW, popH, pr, UITheme.effectivePanelBg(theme));
        DrawUtils.fillRoundedTopRect(ctx, px, py, popW, 24, pr, theme.panelHeaderBg);
        ctx.fill(px + 1, py + 23, px + popW - 1, py + 24, theme.borderColor);
        DrawUtils.strokeRoundedRect(ctx, px, py, popW, popH, pr, 1.0f, effPrimary);

        DrawUtils.drawIcon(ctx, DrawUtils.Icon.PLUS, px + 8.0f, py + 7.5f, 9.0f, effHighlight);
        ctx.drawText(tr, AmbianticaI18n.text("gui.ambiantica.quick_add", "ADD NODE (Shift+A / Right Click)"),
                px + 21, py + 8, theme.textBright, false);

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
            totalContentH += ui.quickAddMatches.size() * 21;
        } else {
            for (NodeCategory cat : NodeCategory.values()) {
                List<Node> list = reg.getTemplatesByCategory(cat);
                if (list.isEmpty()) continue;
                boolean expanded = !ui.menuCollapsedCategories.contains(cat);
                totalContentH += 21 + (expanded ? list.size() * 20 : 0);
            }
        }

        ui.maxQuickAddScroll = Math.max(0.0, totalContentH - viewH);
        ui.quickAddScrollY = Math.max(0.0, Math.min(ui.maxQuickAddScroll, ui.quickAddScrollY));

        boolean allowHover = !ui.isProjectModalOpen && !ui.isExportModalOpen && !ui.isGlslModalOpen && !ui.isSettingsModalOpen;
        ctx.enableScissor(px + 4, viewTop, px + popW - 4, viewBottom);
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
                    DrawUtils.fillRoundedRect(ctx, px + 8, curY, popW - 18, 19, 3, active ? theme.buttonHover : theme.cardBg);
                    DrawUtils.drawCircle(ctx, px + 16.0f, curY + 9.5f, 2.8f, n.getCategory().getHeaderColor());
                    if (active) {
                        DrawUtils.strokeRoundedRect(ctx, px + 8, curY, popW - 18, 19, 3, 1.0f, theme.accentPrimary);
                    }
                    if (hovered) {
                        setHoverDocNode(n, px, popW, curY, screenW);
                    }
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(n.getTitle(), popW - 36)),
                            px + 24, curY + 6, active ? theme.textBright : theme.textPrimary, false);
                    int y0 = Math.max(viewTop, curY), y1 = Math.min(viewBottom, curY + 19);
                    ui.modalClicks.add(px + 8, y0, popW - 18, y1 - y0, () -> {
                        ui.screen.addNodeAtWorld(n, ui.quickAddWorldX - n.getDisplayWidth() * 0.5, ui.quickAddWorldY - n.getDisplayHeight() * 0.5);
                        ui.screen.closeQuickAdd();
                    });
                }
                curY += 21;
            }
            if (ui.quickAddMatches.isEmpty()) {
                ctx.drawText(tr, AmbianticaI18n.cachedLiteral("No matches"), px + 14, viewTop + 8, theme.textMuted, false);
            }
        } else {
            for (NodeCategory cat : NodeCategory.values()) {
                List<Node> list = reg.getTemplatesByCategory(cat);
                if (list.isEmpty()) continue;
                boolean expanded = !ui.menuCollapsedCategories.contains(cat);
                if (curY + 19 >= viewTop && curY <= viewBottom) {
                    boolean hov = allowHover && mouseX >= px + 8 && mouseX <= px + popW - 10
                            && mouseY >= Math.max(viewTop, curY) && mouseY < Math.min(viewBottom, curY + 19);
                    DrawUtils.fillRoundedRect(ctx, px + 8, curY, popW - 18, 19, 3, hov ? theme.buttonHover : theme.cardBg);
                    DrawUtils.fillRoundedRect(ctx, px + 8, curY + 3, 3, 13, 1, cat.getHeaderColor());
                    DrawUtils.drawIcon(ctx, expanded ? DrawUtils.Icon.CHEVRON_DOWN : DrawUtils.Icon.CHEVRON_RIGHT,
                            px + 14.0f, curY + 5.5f, 8.0f, theme.textBright);
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(cat.getDisplayName() + " (" + list.size() + ")", popW - 36)),
                            px + 25, curY + 6, theme.textBright, false);
                    int y0 = Math.max(viewTop, curY), y1 = Math.min(viewBottom, curY + 19);
                    ui.modalClicks.add(px + 8, y0, popW - 18, y1 - y0, () -> {
                        if (ui.menuCollapsedCategories.contains(cat)) ui.menuCollapsedCategories.remove(cat);
                        else ui.menuCollapsedCategories.add(cat);
                    });
                }
                curY += 21;
                if (expanded) {
                    for (Node n : list) {
                        if (curY + 18 >= viewTop && curY <= viewBottom) {
                            boolean hovered = allowHover && mouseX >= px + 14 && mouseX <= px + popW - 10
                                    && mouseY >= Math.max(viewTop, curY) && mouseY < Math.min(viewBottom, curY + 18);
                            if (hovered) {
                                DrawUtils.fillRoundedRect(ctx, px + 14, curY, popW - 24, 18, 3, theme.buttonHover);
                                setHoverDocNode(n, px, popW, curY, screenW);
                            }
                            DrawUtils.drawCircle(ctx, px + 21.0f, curY + 9.0f, 2.3f, cat.getHeaderColor());
                            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(n.getTitle(), popW - 38)),
                                    px + 28, curY + 5, hovered ? theme.textBright : theme.textPrimary, false);
                            int y0 = Math.max(viewTop, curY), y1 = Math.min(viewBottom, curY + 18);
                            ui.modalClicks.add(px + 14, y0, popW - 24, y1 - y0, () -> {
                                ui.screen.addNodeAtWorld(n, ui.quickAddWorldX - n.getDisplayWidth() * 0.5, ui.quickAddWorldY - n.getDisplayHeight() * 0.5);
                                ui.screen.closeQuickAdd();
                            });
                        }
                        curY += 20;
                    }
                }
            }
        }
        ctx.disableScissor();

        if (ui.maxQuickAddScroll > 0) {
            int trackH = viewH - 6;
            int thumbH = Math.max(16, (int) (trackH * (viewH / (double) totalContentH)));
            int thumbY = viewTop + 3 + (int) ((ui.quickAddScrollY / ui.maxQuickAddScroll) * (trackH - thumbH));
            DrawUtils.fillRoundedRect(ctx, px + popW - 6, thumbY, 3, thumbH, 1, (0x88 << 24) | (theme.accentHighlight & 0x00FFFFFF));
        }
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
        int effPrimary = UITheme.effectiveAccentPrimary(theme);
        int effHighlight = UITheme.effectiveAccentHighlight(theme);
        float openAnim = UiAnimator.easeOutCubic(ui.modalAnimProgress);

        int mw = Math.min(590, screenW - 44);
        int mh = Math.min(460, screenH - ui.topBarHeight - 24);
        int mx = (screenW - mw) / 2;
        int my = ui.topBarHeight + (screenH - ui.topBarHeight - mh) / 2 + Math.round((1.0f - openAnim) * 8.0f);

        drawModalShell(ctx, tr, mx, my, mw, mh, DrawUtils.Icon.SETTINGS,
                AmbianticaI18n.text("gui.ambiantica.modal.settings", "STUDIO PREFERENCES"),
                () -> ui.isSettingsModalOpen = false, mouseX, mouseY, screenW, screenH, theme);

        // Top 3-tab bar inside Settings modal
        int tabBarY = my + 37;
        int tabBarH = 22;
        int tabGap = 6;
        int tabW = (mw - 28 - tabGap * 2) / 3;
        Text[] tabTitles = {
                AmbianticaI18n.text("gui.ambiantica.settings.tab.appearance", "Appearance & Theme"),
                AmbianticaI18n.text("gui.ambiantica.settings.tab.editor", "Editor & Animations"),
                AmbianticaI18n.text("gui.ambiantica.settings.tab.compiler", "Compiler & Shortcuts")
        };
        for (int t = 0; t < 3; t++) {
            int tx = mx + 14 + t * (tabW + tabGap);
            boolean active = ui.settingsTab == t;
            boolean hov = mouseX >= tx && mouseX <= tx + tabW && mouseY >= tabBarY && mouseY < tabBarY + tabBarH;
            float hf = ui.animator.hover("set_tab_" + t, hov);
            int bg = active ? effPrimary : DrawUtils.blendArgb(theme.cardBg, theme.buttonHover, hf);
            int brd = active ? effHighlight : DrawUtils.blendArgb(theme.borderColor, effHighlight, hf * 0.5f);
            int cr = UITheme.controlCornerRadius();
            DrawUtils.fillRoundedRect(ctx, tx, tabBarY, tabW, tabBarH, cr, bg);
            DrawUtils.strokeRoundedRect(ctx, tx, tabBarY, tabW, tabBarH, cr, 1.0f, brd);
            Text txt = tr.getWidth(tabTitles[t]) <= tabW - 10
                    ? tabTitles[t]
                    : AmbianticaI18n.cachedLiteral(tr.trimToWidth(tabTitles[t].getString(), tabW - 10));
            ctx.drawText(tr, txt, tx + (tabW - tr.getWidth(txt)) / 2, tabBarY + 7,
                    active ? 0xFFFFFFFF : (hov ? theme.textBright : theme.textPrimary), false);
            final int targetTab = t;
            ui.modalClicks.add(tx, tabBarY, tabW, tabBarH, () -> {
                ui.settingsTab = targetTab;
                ui.settingsModalScrollY = 0.0;
                ui.settingsScrollTarget = 0.0;
            });
        }

        int viewTop = tabBarY + tabBarH + 8;
        int viewBottom = my + mh - 42;
        int viewH = viewBottom - viewTop;
        int cardX = mx + 14;
        int cardW = mw - 32;

        int totalH = switch (ui.settingsTab) {
            case 0 -> 18 + 38 + 10 + 18 + 108 + 10 + 18 + 120 + 12;
            case 1 -> 18 + 90 + 10 + 18 + 132 + 12;
            default -> 18 + 86 + 10 + 18 + 150 + 12;
        };
        ui.maxSettingsModalScroll = Math.max(0.0, totalH - viewH);
        ui.settingsModalScrollY = Math.max(0.0, Math.min(ui.maxSettingsModalScroll, ui.settingsModalScrollY));

        ctx.enableScissor(mx + 8, viewTop, mx + mw - 8, viewBottom);
        int curY = viewTop + 4 - (int) ui.settingsModalScrollY;

        if (ui.settingsTab == 0) {
            curY = renderAppearanceSettingsTab(ctx, tr, pm, cardX, curY, cardW, viewTop, viewBottom, mouseX, mouseY, theme);
        } else if (ui.settingsTab == 1) {
            curY = renderEditorSettingsTab(ctx, tr, pm, cardX, curY, cardW, viewTop, viewBottom, mouseX, mouseY, theme);
        } else {
            curY = renderCompilerSettingsTab(ctx, tr, pm, cardX, curY, cardW, viewTop, viewBottom, mouseX, mouseY, theme);
        }

        ctx.disableScissor();

        if (ui.maxSettingsModalScroll > 0) {
            int trackH = viewH - 8;
            int thumbH = Math.max(20, (int) (trackH * (viewH / (double) totalH)));
            int thumbY = viewTop + 4 + (int) ((ui.settingsModalScrollY / ui.maxSettingsModalScroll) * (trackH - thumbH));
            DrawUtils.fillRoundedRect(ctx, mx + mw - 10, thumbY, 4, thumbH, 2, effPrimary);
        }

        int footerTop = my + mh - 38;
        ctx.fill(mx + 1, footerTop, mx + mw - 1, footerTop + 1, theme.borderColor);
        Text resetTxt = AmbianticaI18n.text("gui.ambiantica.settings.reset", "Reset Defaults");
        int resetW = Math.min(180, Math.max(116, tr.getWidth(resetTxt) + 26));
        drawModalBtn(ctx, tr, mx + 14, footerTop + 7, resetW, 24, resetTxt, DrawUtils.Icon.RESET, mouseX, mouseY, () -> {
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
                    UITheme.current().accentWarning);
        });

        Text closeTxt = AmbianticaI18n.text("gui.ambiantica.btn.close", "Close");
        int closeW = 104;
        boolean closeHov = mouseX >= mx + mw - closeW - 14 && mouseX <= mx + mw - 14
                && mouseY >= footerTop + 7 && mouseY <= footerTop + 31;
        StudioUiContext.drawFlatButton(ctx, tr, mx + mw - closeW - 14, footerTop + 7, closeW, 24,
                closeTxt, DrawUtils.Icon.CHECK, effPrimary, effHighlight, 0xFFFFFFFF,
                mouseX, mouseY, true, ui.animator, "set_close");
        if (closeHov) {
            DrawUtils.strokeRoundedRect(ctx, mx + mw - closeW - 14, footerTop + 7, closeW, 24,
                    UITheme.controlCornerRadius(), 1.0f, 0xFFFFFFFF);
        }
        ui.modalClicks.add(mx + mw - closeW - 14, footerTop + 7, closeW, 24, () -> ui.isSettingsModalOpen = false);
    }

    private int renderAppearanceSettingsTab(DrawContext ctx, TextRenderer tr, ProjectManager pm,
                                            int cardX, int curY, int cardW, int viewTop, int viewBottom,
                                            int mouseX, int mouseY, UITheme.StudioTheme theme) {
        int pr = UITheme.panelCornerRadius() + 1;
        int effPrimary = UITheme.effectiveAccentPrimary(theme);
        int effHighlight = UITheme.effectiveAccentHighlight(theme);

        // Section 1: Language
        curY = drawSettingsSectionHeader(ctx, tr, cardX, curY,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.interface", "Interface & Language"), theme);
        DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, 38, pr, theme.cardBg);
        DrawUtils.strokeRoundedRect(ctx, cardX, curY, cardW, 38, pr, 1.0f, theme.borderColor);
        drawSettingsSegmentedRow(ctx, tr, cardX, curY + 8, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.lang", "Interface Language"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.lang.auto", "Auto (MC)"),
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
                            UITheme.effectiveAccentPrimary(UITheme.current()));
                },
                mouseX, mouseY, theme);
        curY += 48;

        // Section 2: 2x3 Visual Theme Cards
        curY = drawSettingsSectionHeader(ctx, tr, cardX, curY,
                AmbianticaI18n.text("gui.ambiantica.settings.theme", "Color Theme"), theme);
        int themeSecH = 104;
        DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, themeSecH, pr, theme.cardBg);
        DrawUtils.strokeRoundedRect(ctx, cardX, curY, cardW, themeSecH, pr, 1.0f, theme.borderColor);
        UITheme.StudioTheme[] themes = UITheme.StudioTheme.values();
        int cols = 3;
        int cellGap = 6;
        int cellW = (cardW - 20 - cellGap * (cols - 1)) / cols;
        int cellH = 40;
        for (int i = 0; i < themes.length; i++) {
            UITheme.StudioTheme st = themes[i];
            int col = i % cols;
            int row = i / cols;
            int cx = cardX + 10 + col * (cellW + cellGap);
            int cy = curY + 8 + row * (cellH + cellGap);
            boolean active = st == theme;
            boolean inClip = cy + cellH >= viewTop && cy <= viewBottom;
            boolean hov = inClip && mouseX >= cx && mouseX <= cx + cellW && mouseY >= Math.max(viewTop, cy) && mouseY < Math.min(viewBottom, cy + cellH);
            float hf = ui.animator.hover("theme_" + st.name(), hov);
            int cr = UITheme.controlCornerRadius();
            int cardFill = DrawUtils.blendArgb(0xFF000000 | st.canvasBgRgb, st.panelHeaderBg, active ? 0.8f : 0.4f);
            DrawUtils.fillRoundedRect(ctx, cx, cy, cellW, cellH, cr, cardFill);
            DrawUtils.strokeRoundedRect(ctx, cx, cy, cellW, cellH, cr, active ? 1.5f : 1.0f,
                    active ? effHighlight : DrawUtils.blendArgb(st.borderColor, effHighlight, hf * 0.7f));

            // Miniature preview dots (panel, node, accent)
            DrawUtils.fillRoundedRect(ctx, cx + 6, cy + 7, 22, 12, 2, st.nodeBg);
            DrawUtils.fillRoundedRect(ctx, cx + 6, cy + 7, 22, 4, 1, st.accentPrimary);
            DrawUtils.drawCircle(ctx, cx + cellW - 18.0f, cy + 13.0f, 3.5f, st.accentPrimary);
            DrawUtils.drawCircle(ctx, cx + cellW - 10.0f, cy + 13.0f, 3.0f, st.nodeSelectedBorder);

            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(st.label, cellW - 12)),
                    cx + 6, cy + 25, active ? 0xFFFFFFFF : st.textPrimary, false);
            if (inClip) {
                int y0 = Math.max(viewTop, cy), y1 = Math.min(viewBottom, cy + cellH);
                ui.modalClicks.add(cx, y0, cellW, y1 - y0, () -> {
                    pm.setStudioTheme(st.name());
                    pm.saveAutosave();
                });
            }
        }
        curY += themeSecH + 10;

        // Section 3: Accent Color + Corners + Panel & Backdrop Opacity
        curY = drawSettingsSectionHeader(ctx, tr, cardX, curY,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.style", "Accent, Shape & Transparency"), theme);
        int styleH = 122;
        DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, styleH, pr, theme.cardBg);
        DrawUtils.strokeRoundedRect(ctx, cardX, curY, cardW, styleH, pr, 1.0f, theme.borderColor);

        int ry = curY + 8;
        Text accLbl = AmbianticaI18n.text("gui.ambiantica.settings.accent", "Accent Color");
        ctx.drawText(tr, accLbl, cardX + 12, ry + 6, theme.textPrimary, false);
        UITheme.AccentPreset[] accents = UITheme.AccentPreset.values();
        int swX0 = cardX + 140;
        int swAvail = cardW - 152;
        int swGap = 4;
        int swW = Math.max(20, (swAvail - swGap * (accents.length - 1)) / accents.length);
        boolean accInClip = ry + 20 >= viewTop && ry <= viewBottom;
        for (int i = 0; i < accents.length; i++) {
            UITheme.AccentPreset ap = accents[i];
            int bx = swX0 + i * (swW + swGap);
            int bw = (i == accents.length - 1) ? (swX0 + swAvail - bx) : swW;
            boolean sel = ap.name().equalsIgnoreCase(pm.getAccentPreset());
            boolean hov = accInClip && mouseX >= bx && mouseX <= bx + bw && mouseY >= Math.max(viewTop, ry) && mouseY < Math.min(viewBottom, ry + 20);
            int dotCol = (ap == UITheme.AccentPreset.THEME_DEFAULT) ? theme.accentPrimary : ap.primary;
            DrawUtils.fillRoundedRect(ctx, bx, ry, bw, 20, UITheme.controlCornerRadius(),
                    sel ? DrawUtils.blendArgb(dotCol, 0xFF000000, 0.25f) : (hov ? theme.buttonHover : theme.fieldBg));
            DrawUtils.strokeRoundedRect(ctx, bx, ry, bw, 20, UITheme.controlCornerRadius(), sel ? 1.4f : 1.0f,
                    sel ? 0xFFFFFFFF : (hov ? effHighlight : theme.borderColor));
            DrawUtils.drawCircle(ctx, bx + bw * 0.5f, ry + 10.0f, ap == UITheme.AccentPreset.THEME_DEFAULT ? 4.2f : 5.0f, dotCol);
            if (ap == UITheme.AccentPreset.THEME_DEFAULT) {
                DrawUtils.drawCircle(ctx, bx + bw * 0.5f, ry + 10.0f, 1.8f, theme.nodeSelectedBorder);
            }
            if (accInClip) {
                int y0 = Math.max(viewTop, ry), y1 = Math.min(viewBottom, ry + 20);
                ui.modalClicks.add(bx, y0, bw, y1 - y0, () -> {
                    pm.setAccentPreset(ap.name());
                    pm.saveAutosave();
                });
            }
        }
        ry += 28;

        ry = drawSettingsSegmentedRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.corners", "Corner Roundness"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.corners.sharp", "Sharp"),
                        AmbianticaI18n.text("gui.ambiantica.settings.corners.balanced", "Balanced"),
                        AmbianticaI18n.text("gui.ambiantica.settings.corners.soft", "Soft")
                },
                new String[]{"SHARP", "BALANCED", "SOFT"},
                pm.getCornerPreset(),
                val -> { pm.setCornerPreset(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        ry = drawSettingsSliderRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.panel_opacity", "Panel Opacity"),
                pm.getPanelOpacity(), 0.55f, 1.0f, effPrimary,
                v -> pm.setPanelOpacity(Math.round(v * 20.0f) / 20.0f),
                mouseX, mouseY, theme);

        drawSettingsSliderRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.opacity", "Canvas Background Opacity"),
                pm.getBackdropOpacity(), 0.05f, 0.95f, effPrimary,
                v -> pm.setBackdropOpacity(Math.round(v * 20.0f) / 20.0f),
                mouseX, mouseY, theme);

        return curY + styleH + 10;
    }

    private int renderEditorSettingsTab(DrawContext ctx, TextRenderer tr, ProjectManager pm,
                                         int cardX, int curY, int cardW, int viewTop, int viewBottom,
                                         int mouseX, int mouseY, UITheme.StudioTheme theme) {
        int pr = UITheme.panelCornerRadius() + 1;

        // Motion & Feedback card
        curY = drawSettingsSectionHeader(ctx, tr, cardX, curY,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.motion", "Animations & Visual Feedback"), theme);
        int mH = 88;
        DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, mH, pr, theme.cardBg);
        DrawUtils.strokeRoundedRect(ctx, cardX, curY, cardW, mH, pr, 1.0f, theme.borderColor);
        int ry = curY + 8;
        ry = drawSettingsSegmentedRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.animations", "UI Animations"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.anim.snappy", "Snappy"),
                        AmbianticaI18n.text("gui.ambiantica.settings.anim.smooth", "Smooth"),
                        AmbianticaI18n.text("gui.ambiantica.settings.anim.off", "Off")
                },
                new String[]{"SNAPPY", "SMOOTH", "OFF"},
                pm.getAnimationPreset(),
                val -> { pm.setAnimationPreset(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        ry = drawSettingsToggleRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.wire_flow", "Animated Wire Flow Pulse"),
                pm.isWireFlowAnimation(),
                () -> { pm.setWireFlowAnimation(!pm.isWireFlowAnimation()); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        drawSettingsToggleRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.minimap", "Show Canvas Minimap"),
                pm.isShowMinimap(),
                () -> { pm.setShowMinimap(!pm.isShowMinimap()); pm.saveAutosave(); },
                mouseX, mouseY, theme);
        curY += mH + 10;

        // Wires & Grid card
        curY = drawSettingsSectionHeader(ctx, tr, cardX, curY,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.editor", "Node Editor (Blender Style)"), theme);
        int eH = 120;
        DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, eH, pr, theme.cardBg);
        DrawUtils.strokeRoundedRect(ctx, cardX, curY, cardW, eH, pr, 1.0f, theme.borderColor);
        ry = curY + 8;
        ry = drawSettingsSegmentedRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.wire", "Wire Style"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.wire.bezier", "Blender Curves"),
                        AmbianticaI18n.text("gui.ambiantica.settings.wire.straight", "Straight"),
                        AmbianticaI18n.text("gui.ambiantica.settings.wire.step", "Circuit (90°)")
                },
                new String[]{"BEZIER", "STRAIGHT", "STEP"},
                pm.getWireStyle(),
                val -> { pm.setWireStyle(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        ry = drawSettingsSegmentedRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.wire_thick", "Wire Thickness"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.wire_thick.thin", "Thin"),
                        AmbianticaI18n.text("gui.ambiantica.settings.wire_thick.normal", "Normal"),
                        AmbianticaI18n.text("gui.ambiantica.settings.wire_thick.bold", "Bold")
                },
                new String[]{"THIN", "NORMAL", "BOLD"},
                pm.getWireThickness(),
                val -> { pm.setWireThickness(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        ry = drawSettingsSegmentedRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.grid", "Background Grid"),
                new Text[]{
                        AmbianticaI18n.text("gui.ambiantica.settings.grid.lines", "Blender Grid (2-Level)"),
                        AmbianticaI18n.text("gui.ambiantica.settings.grid.dots", "Dots Grid"),
                        AmbianticaI18n.text("gui.ambiantica.settings.grid.none", "None")
                },
                new String[]{"LINES", "DOTS", "NONE"},
                pm.getGridStyle(),
                val -> { pm.setGridStyle(val); pm.saveAutosave(); },
                mouseX, mouseY, theme);

        drawSettingsToggleRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.snap", "Snap Nodes to Grid (10px)"),
                pm.isSnapToGrid(),
                () -> {
                    boolean next = !pm.isSnapToGrid();
                    pm.setSnapToGrid(next);
                    ui.canvas.setSnapToGrid(next);
                    pm.saveAutosave();
                },
                mouseX, mouseY, theme);
        return curY + eH + 10;
    }

    private int renderCompilerSettingsTab(DrawContext ctx, TextRenderer tr, ProjectManager pm,
                                          int cardX, int curY, int cardW, int viewTop, int viewBottom,
                                          int mouseX, int mouseY, UITheme.StudioTheme theme) {
        int pr = UITheme.panelCornerRadius() + 1;
        curY = drawSettingsSectionHeader(ctx, tr, cardX, curY,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.iris", "Compilation & Live Reload"), theme);
        int secH = 88;
        DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, secH, pr, theme.cardBg);
        DrawUtils.strokeRoundedRect(ctx, cardX, curY, cardW, secH, pr, 1.0f, theme.borderColor);

        int ry = curY + 8;
        ry = drawSettingsToggleRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.autoreload", "Auto-Reload Iris on Edit"),
                pm.isAutoReloadEnabled(),
                () -> {
                    boolean next = !pm.isAutoReloadEnabled();
                    pm.setAutoReloadEnabled(next);
                    if (next && ui.shaderDirty) ui.pendingAutoReloadAt = System.currentTimeMillis() + 100L;
                    pm.saveAutosave();
                },
                mouseX, mouseY, theme);
        ry = drawSettingsToggleRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.tooltips", "Hover Node Descriptions"),
                pm.isShowHoverTooltips(),
                () -> { pm.setShowHoverTooltips(!pm.isShowHoverTooltips()); pm.saveAutosave(); },
                mouseX, mouseY, theme);
        drawSettingsToggleRow(ctx, tr, cardX, ry, cardW, viewTop, viewBottom,
                AmbianticaI18n.text("gui.ambiantica.settings.guide", "Show Guide in Node Inspector"),
                pm.isShowInspectorGuide(),
                () -> {
                    boolean next = !pm.isShowInspectorGuide();
                    pm.setShowInspectorGuide(next);
                    ui.showInspectorGuide = next;
                    pm.saveAutosave();
                },
                mouseX, mouseY, theme);
        curY += secH + 10;

        curY = drawSettingsSectionHeader(ctx, tr, cardX, curY,
                AmbianticaI18n.text("gui.ambiantica.settings.sec.keys", "Keyboard Shortcuts"), theme);
        String[][] shortcuts = {
                {"O / Esc", "Open / Close Studio"},
                {"F8", "Bug Reporter / Debug"},
                {"Shift+A / RMB", "Quick Add Node Menu"},
                {"F5", "Compile & Live Reload"},
                {"F / L", "Frame Graph / Auto-Arrange"},
                {"H / M", "Collapse / Mute Selected"},
                {"T / N", "Toggle Left / Right Panels"},
                {"Ctrl + Drag", "Knife Cut Wires"},
                {"Ctrl + Shift + Click", "Isolate Node Preview"},
                {"Ctrl + Z / Y", "Undo / Redo"}
        };
        int ksH = 12 + ((shortcuts.length + 1) / 2) * 20;
        DrawUtils.fillRoundedRect(ctx, cardX, curY, cardW, ksH, pr, theme.cardBg);
        DrawUtils.strokeRoundedRect(ctx, cardX, curY, cardW, ksH, pr, 1.0f, theme.borderColor);
        int effHighlight = UITheme.effectiveAccentHighlight(theme);
        int halfW = (cardW - 24) / 2;
        for (int i = 0; i < shortcuts.length; i++) {
            int col = i % 2;
            int row = i / 2;
            int sx = cardX + 12 + col * (halfW + 8);
            int sy = curY + 8 + row * 20;
            ctx.drawText(tr, AmbianticaI18n.monoLiteral(shortcuts[i][0]), sx, sy + 2, effHighlight, false);
            int keyW = Math.min(115, tr.getWidth(AmbianticaI18n.monoLiteral(shortcuts[i][0])) + 8);
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(shortcuts[i][1], Math.max(40, halfW - keyW))),
                    sx + keyW, sy + 2, theme.textPrimary, false);
        }
        return curY + ksH + 10;
    }

    private int drawSettingsSliderRow(DrawContext ctx, TextRenderer tr, int cardX, int rowY, int cardW,
                                      int clipTop, int clipBottom, Text label,
                                      float val, float min, float max, int accentColor,
                                      Consumer<Float> onDrag, int mouseX, int mouseY, UITheme.StudioTheme theme) {
        int labelW = Math.min(200, cardW / 2 - 8);
        ctx.drawText(tr, tr.getWidth(label) <= labelW ? label : AmbianticaI18n.cachedLiteral(tr.trimToWidth(label.getString(), labelW)),
                cardX + 12, rowY + 6, theme.textPrimary, false);
        int sliderX = cardX + 12 + labelW + 10;
        int sliderW = cardX + cardW - 12 - sliderX;
        int sliderH = 18;
        String pct = Math.round(val * 100.0f) + "%";
        boolean inClip = (rowY + sliderH >= clipTop && rowY <= clipBottom);
        StudioUiContext.drawBlenderSliderBar(ctx, tr, sliderX, rowY + 1, sliderW, sliderH,
                "", pct, val, min, max, accentColor, false, "", mouseX, mouseY, inClip, theme);
        if (inClip) {
            int sy0 = Math.max(viewTopClamp(clipTop), rowY + 1), sy1 = Math.min(clipBottom, rowY + 1 + sliderH);
            if (sy1 > sy0) {
                ui.modalSliders.add(sliderX, sy0, sliderW, sy1 - sy0, min, max, val, onDrag);
            }
        }
        return rowY + 24;
    }

    private static int viewTopClamp(int clipTop) {
        return clipTop;
    }

    private int drawSettingsSectionHeader(DrawContext ctx, TextRenderer tr, int x, int y, Text title, UITheme.StudioTheme theme) {
        ctx.drawText(tr, title, x + 2, y + 3, UITheme.effectiveAccentHighlight(theme), false);
        return y + 16;
    }

    private int drawSettingsSegmentedRow(DrawContext ctx, TextRenderer tr, int cardX, int rowY, int cardW,
                                         int clipTop, int clipBottom, Text label, Text[] labels, String[] values,
                                         String activeValue, Consumer<String> onSelect,
                                         int mouseX, int mouseY, UITheme.StudioTheme theme) {
        int rowH = 22;
        int labelMaxW = Math.max(120, Math.min(188, cardW / 2 - 14));
        ctx.drawText(tr, tr.getWidth(label) <= labelMaxW ? label : AmbianticaI18n.cachedLiteral(tr.trimToWidth(label.getString(), labelMaxW)),
                cardX + 12, rowY + 6, theme.textPrimary, false);

        int segX = cardX + 12 + labelMaxW + 8;
        int segW = cardX + cardW - 12 - segX;
        int count = values.length;
        int gap = 3;
        int pillW = (segW - gap * (count - 1)) / count;
        boolean inClip = rowY + rowH >= clipTop && rowY <= clipBottom;
        int effPrimary = UITheme.effectiveAccentPrimary(theme);
        int effHighlight = UITheme.effectiveAccentHighlight(theme);
        int cr = UITheme.controlCornerRadius();

        for (int i = 0; i < count; i++) {
            int px = segX + i * (pillW + gap);
            int pw = (i == count - 1) ? (segX + segW - px) : pillW;
            boolean sel = values[i].equalsIgnoreCase(activeValue);
            boolean hov = inClip && mouseX >= px && mouseX <= px + pw && mouseY >= Math.max(clipTop, rowY) && mouseY < Math.min(clipBottom, rowY + rowH);
            float hf = ui.animator.hover("seg_" + label.getString() + "_" + values[i], hov);
            int bg = sel ? effPrimary : DrawUtils.blendArgb(theme.fieldBg, theme.buttonHover, hf);
            DrawUtils.fillRoundedRect(ctx, px, rowY, pw, rowH, cr, bg);
            DrawUtils.strokeRoundedRect(ctx, px, rowY, pw, rowH, cr, 1.0f,
                    sel ? effHighlight : DrawUtils.blendArgb(theme.borderColor, effHighlight, hf * 0.5f));
            Text txt = tr.getWidth(labels[i]) <= pw - 8 ? labels[i] : AmbianticaI18n.cachedLiteral(tr.trimToWidth(labels[i].getString(), pw - 8));
            int tw = tr.getWidth(txt);
            ctx.drawText(tr, txt, px + (pw - tw) / 2, rowY + 7,
                    sel ? 0xFFFFFFFF : (hov ? theme.textBright : theme.textMuted), false);
            if (inClip) {
                final String target = values[i];
                int y0 = Math.max(clipTop, rowY), y1 = Math.min(clipBottom, rowY + rowH);
                ui.modalClicks.add(px, y0, pw, y1 - y0, () -> onSelect.accept(target));
            }
        }
        return rowY + 28;
    }

    private int drawSettingsToggleRow(DrawContext ctx, TextRenderer tr, int cardX, int rowY, int cardW,
                                      int clipTop, int clipBottom, Text label, boolean enabled, Runnable onToggle,
                                      int mouseX, int mouseY, UITheme.StudioTheme theme) {
        int swW = 32, swH = 16;
        int swX = cardX + cardW - 12 - swW;
        int swY = rowY + 2;
        boolean inClip = rowY + 20 >= clipTop && rowY <= clipBottom;
        boolean hov = inClip && mouseX >= cardX + 8 && mouseX <= cardX + cardW - 8
                && mouseY >= Math.max(clipTop, rowY) && mouseY < Math.min(clipBottom, rowY + 20);
        int maxLblW = cardW - swW - 34;
        ctx.drawText(tr, tr.getWidth(label) <= maxLblW ? label : AmbianticaI18n.cachedLiteral(tr.trimToWidth(label.getString(), maxLblW)),
                cardX + 12, rowY + 6, hov ? theme.textBright : theme.textPrimary, false);
        float switchAnim = ui.animator.toggle("sw_" + label.getString(), enabled);
        DrawUtils.drawToggleSwitch(ctx, swX, swY, swW, swH, switchAnim, hov, theme);
        if (inClip) {
            int y0 = Math.max(clipTop, rowY), y1 = Math.min(clipBottom, rowY + 20);
            ui.modalClicks.add(cardX + 8, y0, cardW - 16, y1 - y0, onToggle);
        }
        return rowY + 24;
    }

    // --- Project Manager, Export & GLSL Diagnostics Modals ---

    void renderProjectModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int mw = Math.min(500, screenW - 72);
        int mh = Math.min(380, screenH - ui.topBarHeight - 36);
        int mx = (screenW - mw) / 2;
        int my = ui.topBarHeight + (screenH - ui.topBarHeight - mh) / 2;

        drawModalShell(ctx, tr, mx, my, mw, mh, DrawUtils.Icon.FOLDER,
                AmbianticaI18n.text("gui.ambiantica.modal.projects", "PROJECT MANAGER"),
                () -> { ui.isProjectModalOpen = false; ui.clearFocusedField(); }, mouseX, mouseY, screenW, screenH, theme);

        ProjectManager pm = ProjectManager.getInstance();
        int curY = my + 42;
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral("Active: " + pm.getCurrentProjectName()), mx + 14, curY, theme.textMuted, false);
        curY += 16;

        ui.projectNameField.setX(mx + 14);
        ui.projectNameField.setY(curY);
        ui.projectNameField.setWidth(mw - 202);
        ui.projectNameField.setHeight(21);
        ui.projectNameField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(mx + 14, curY, mw - 202, 21, () -> ui.focusField(ui.projectNameField));

        drawModalBtn(ctx, tr, mx + mw - 182, curY, 80, 21, AmbianticaI18n.text("gui.ambiantica.btn.save", "Save"),
                DrawUtils.Icon.SAVE, mouseX, mouseY, () -> {
            try {
                String saved = pm.saveNamedProject(ui.projectNameField.getTextValue(), ui.graph);
                ui.projectNameField.setTextValue(saved);
                ui.exportNameField.setTextValue(saved);
                ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.project_saved", "Saved project: %s", saved), theme.accentSuccess);
            } catch (IOException e) {
                ui.showToast("Error: " + e.getMessage(), theme.accentDanger);
            }
        });
        drawModalBtn(ctx, tr, mx + mw - 96, curY, 82, 21, AmbianticaI18n.cachedLiteral("Preset"),
                DrawUtils.Icon.STAR, mouseX, mouseY, () -> {
            try {
                String saved = pm.saveUserPreset(ui.projectNameField.getTextValue(), ui.graph);
                ui.showToast("Saved User Preset: " + saved, theme.accentSuccess);
            } catch (IOException e) {
                ui.showToast("Error: " + e.getMessage(), theme.accentDanger);
            }
        });
        curY += 30;

        drawModalBtn(ctx, tr, mx + 14, curY, mw - 28, 22,
                AmbianticaI18n.text("gui.ambiantica.btn.new_project", "New Empty Project"),
                DrawUtils.Icon.PLUS, mouseX, mouseY, () -> {
            ui.screen.createFreshEmptyGraph();
            ui.isProjectModalOpen = false;
            ui.clearFocusedField();
        });
        curY += 32;

        ctx.drawText(tr, AmbianticaI18n.cachedLiteral("Saved Projects (.ambiantica):"), mx + 14, curY, theme.textBright, false);
        curY += 14;

        List<String> projects = pm.listNamedProjects();
        int viewBottom = my + mh - 14;
        int viewH = viewBottom - curY;
        int totalH = projects.size() * 28 + 10;
        ui.maxProjectModalScroll = Math.max(0.0, totalH - viewH);
        ui.projectModalScrollY = Math.max(0.0, Math.min(ui.maxProjectModalScroll, ui.projectModalScrollY));

        DrawUtils.fillRoundedRect(ctx, mx + 14, curY, mw - 28, viewH, 5, theme.fieldBg);
        DrawUtils.strokeRoundedRect(ctx, mx + 14, curY, mw - 28, viewH, 5, 1.0f, theme.borderColor);
        ctx.enableScissor(mx + 14, curY, mx + mw - 14, viewBottom);

        int rowY = curY + 6 - (int) ui.projectModalScrollY;
        for (String name : projects) {
            if (rowY + 24 >= curY && rowY <= viewBottom) {
                DrawUtils.fillRoundedRect(ctx, mx + 20, rowY, mw - 40, 24, 4, theme.cardBg);
                ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(name, mw - 170)),
                        mx + 28, rowY + 8, theme.textPrimary, false);
                drawClippedModalBtn(ctx, tr, mx + mw - 130, rowY + 2, 68, 20,
                        AmbianticaI18n.text("gui.ambiantica.btn.load", "Load"), null, curY, viewBottom, mouseX, mouseY, () -> {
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
                drawClippedModalBtn(ctx, tr, mx + mw - 56, rowY + 2, 28, 20, null, DrawUtils.Icon.CLOSE, curY, viewBottom, mouseX, mouseY, () -> {
                    try { pm.deleteNamedProject(name); } catch (IOException ignored) {}
                });
            }
            rowY += 28;
        }
        ctx.disableScissor();
    }

    void renderExportModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int mw = Math.min(450, screenW - 72);
        int mh = 196;
        int mx = (screenW - mw) / 2;
        int my = ui.topBarHeight + (screenH - ui.topBarHeight - mh) / 2;

        drawModalShell(ctx, tr, mx, my, mw, mh, DrawUtils.Icon.SAVE,
                AmbianticaI18n.text("gui.ambiantica.modal.export", "EXPORT IRIS SHADERPACK (.ZIP)"),
                () -> { ui.isExportModalOpen = false; ui.clearFocusedField(); }, mouseX, mouseY, screenW, screenH, theme);

        int curY = my + 44;
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral("Shaderpack ZIP Name:"), mx + 16, curY, theme.textMuted, false);
        curY += 14;
        ui.exportNameField.setX(mx + 16);
        ui.exportNameField.setY(curY);
        ui.exportNameField.setWidth(mw - 32);
        ui.exportNameField.setHeight(21);
        ui.exportNameField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(mx + 16, curY, mw - 32, 21, () -> ui.focusField(ui.exportNameField));
        curY += 34;

        int fileCount = (ui.lastCompilationResult != null && ui.lastCompilationResult.getShaderPack() != null)
                ? ui.lastCompilationResult.getShaderPack().getFiles().size() : 0;
        long exposedCount = ui.graph.getNodes().stream()
                .filter(n -> "true".equalsIgnoreCase(n.getProperty("exposed", "false"))).count();
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral("Files: " + fileCount + " | Iris Exposed Option Nodes: " + exposedCount),
                mx + 16, curY, theme.textMuted, false);
        curY += 28;

        drawModalBtn(ctx, tr, mx + mw - 210, curY, 90, 24,
                AmbianticaI18n.text("gui.ambiantica.btn.cancel", "Cancel"), null, mouseX, mouseY, () -> {
            ui.isExportModalOpen = false;
            ui.clearFocusedField();
        });
        drawModalBtn(ctx, tr, mx + mw - 112, curY, 96, 24,
                AmbianticaI18n.cachedLiteral("Export .zip"), DrawUtils.Icon.SAVE, mouseX, mouseY, () -> {
            ui.screen.exportShaderPackNamed(ui.exportNameField.getTextValue());
            ui.isExportModalOpen = false;
            ui.clearFocusedField();
        });
    }

    void renderGlslModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int pad = 40;
        int mx = pad;
        int my = ui.topBarHeight + 12;
        int mw = Math.max(320, screenW - pad * 2);
        int mh = Math.max(220, screenH - ui.topBarHeight - 28);

        drawModalShell(ctx, tr, mx, my, mw, mh, DrawUtils.Icon.CODE,
                AmbianticaI18n.text("gui.ambiantica.modal.glsl", "SHADER GLSL & IRIS DIAGNOSTICS"),
                () -> ui.isGlslModalOpen = false, mouseX, mouseY, screenW, screenH, theme);

        List<String> tabs = new java.util.ArrayList<>();
        tabs.add("Diagnostics");
        if (ui.lastCompilationResult != null && ui.lastCompilationResult.getShaderPack() != null) {
            tabs.addAll(ui.lastCompilationResult.getShaderPack().getFiles().keySet());
        }
        if (!tabs.contains(ui.selectedGlslTab)) ui.selectedGlslTab = "Diagnostics";

        int tabY = my + 38;
        int tabX = mx + 12;
        for (String tab : tabs) {
            String shortLabel = tab.replace("shaders/", "");
            Text tabTxt = AmbianticaI18n.cachedLiteral(shortLabel);
            int tw = Math.min(130, tr.getWidth(tabTxt) + 16);
            if (tabX + tw > mx + mw - 98) break;
            boolean active = tab.equals(ui.selectedGlslTab);
            boolean hov = mouseX >= tabX && mouseX <= tabX + tw && mouseY >= tabY && mouseY < tabY + 21;
            DrawUtils.fillRoundedRect(ctx, tabX, tabY, tw, 21, 4,
                    active ? theme.accentPrimary : (hov ? theme.buttonHover : theme.cardBg));
            DrawUtils.strokeRoundedRect(ctx, tabX, tabY, tw, 21, 4, 1.0f,
                    active ? theme.accentHighlight : theme.borderColor);
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(shortLabel, tw - 10)),
                    tabX + 8, tabY + 6, active ? 0xFFFFFFFF : theme.textPrimary, false);
            final String targetTab = tab;
            ui.modalClicks.add(tabX, tabY, tw, 21, () -> { ui.selectedGlslTab = targetTab; ui.glslModalScrollY = 0; });
            tabX += tw + 5;
        }

        String content = ui.screen.buildGlslTabContent(ui.selectedGlslTab);
        drawModalBtn(ctx, tr, mx + mw - 88, tabY, 76, 21,
                AmbianticaI18n.text("gui.ambiantica.btn.copy", "Copy"), null, mouseX, mouseY, () -> {
            MinecraftClient.getInstance().keyboard.setClipboard(content);
            ui.showToast("Copied " + ui.selectedGlslTab + " to clipboard", theme.accentSuccess);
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

        DrawUtils.fillRoundedRect(ctx, mx + 12, viewTop, mw - 24, viewH, 5, theme.fieldBg);
        DrawUtils.strokeRoundedRect(ctx, mx + 12, viewTop, mw - 24, viewH, 5, 1.0f, theme.borderColor);
        ctx.enableScissor(mx + 12, viewTop, mx + mw - 12, viewBottom);

        int lineY = viewTop + 6 - (int) ui.glslModalScrollY;
        for (int i = 0; i < ui.cachedGlslLines.length; i++) {
            if (lineY >= viewTop - 12 && lineY <= viewBottom) {
                String num = String.format(Locale.US, "%3d ", i + 1);
                ctx.drawText(tr, AmbianticaI18n.monoLiteral(num), mx + 18, lineY, theme.textMuted, false);
                String raw = ui.cachedGlslLines[i];
                int lineCol = theme.textPrimary;
                if (raw.toLowerCase(Locale.ROOT).contains("error")) lineCol = theme.accentDanger;
                else if (raw.trim().startsWith("//") || raw.trim().startsWith("#")) lineCol = theme.accentHighlight;
                ctx.drawText(tr, ui.cachedGlslLineTexts[i], mx + 46, lineY, lineCol, false);
            }
            lineY += 11;
        }
        ctx.disableScissor();

        if (ui.maxGlslModalScroll > 0) {
            int trackH = viewH - 6;
            int thumbH = Math.max(16, (int) (trackH * (viewH / (double) totalH)));
            int thumbY = viewTop + 3 + (int) ((ui.glslModalScrollY / ui.maxGlslModalScroll) * (trackH - thumbH));
            DrawUtils.fillRoundedRect(ctx, mx + mw - 17, thumbY, 4, thumbH, 2, theme.accentHighlight);
        }
    }

    void renderDebugModal(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH) {
        ui.modalClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int mw = Math.min(720, Math.max(460, screenW - 64));
        int mh = Math.min(540, Math.max(340, screenH - ui.topBarHeight - 28));
        int mx = (screenW - mw) / 2;
        int my = ui.topBarHeight + (screenH - ui.topBarHeight - mh) / 2;

        drawModalShell(ctx, tr, mx, my, mw, mh, DrawUtils.Icon.BUG,
                AmbianticaI18n.text("gui.ambiantica.modal.debug", "DEBUG & BUG REPORTER [F8]"),
                () -> { ui.isDebugModalOpen = false; ui.clearFocusedField(); }, mouseX, mouseY, screenW, screenH, theme);

        BugReportManager mgr = BugReportManager.getInstance();
        boolean compOk = ui.lastCompilationResult != null && ui.lastCompilationResult.isSuccess();
        String irisStr = ui.lastReloadReport == null ? "NotReloaded"
                : (ui.lastReloadReport.success() ? "Iris:OK" : "Iris:ERR");
        Node sel = ui.canvas.getSelectedNode();
        String statusLine = String.format(Locale.US, "Graph: %d nodes, %d wires | Compile: %s | %s%s",
                ui.graph.getNodes().size(), ui.graph.getConnections().size(),
                ui.lastCompilationResult == null ? "Pending" : (compOk ? "OK" : "ERR(" + ui.lastCompilationResult.getErrors().size() + ")"),
                irisStr,
                sel != null ? (" | Node: " + sel.getTitle()) : "");
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(statusLine, mw - 28)),
                mx + 14, my + 37, theme.textMuted, false);

        // Title + Severity row
        int curY = my + 52;
        int sevW = 114;
        int titleW = mw - 28 - sevW - 6;
        ui.bugTitleField.setX(mx + 14);
        ui.bugTitleField.setY(curY);
        ui.bugTitleField.setWidth(titleW);
        ui.bugTitleField.setHeight(20);
        ui.bugTitleField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(mx + 14, curY, titleW, 20, () -> ui.focusField(ui.bugTitleField));

        int sevCol = switch (ui.bugSeverity) {
            case HIGH -> theme.accentDanger;
            case MEDIUM -> theme.accentWarning;
            case LOW -> theme.accentSuccess;
        };
        drawTintedModalBtn(ctx, tr, mx + mw - 14 - sevW, curY, sevW, 20,
                AmbianticaI18n.cachedLiteral("Sev: " + ui.bugSeverity.getLabel()),
                null, theme.buttonBg, sevCol, theme.textBright, mouseX, mouseY, () -> {
            BugReportManager.BugSeverity[] all = BugReportManager.BugSeverity.values();
            ui.bugSeverity = all[(ui.bugSeverity.ordinal() + 1) % all.length];
        });

        // Multiline description field
        curY += 24;
        ui.bugDescField.setX(mx + 14);
        ui.bugDescField.setY(curY);
        ui.bugDescField.setWidth(mw - 28);
        ui.bugDescField.setHeight(46);
        ui.bugDescField.render(ctx, mouseX, mouseY, 0.0f);
        ui.modalClicks.add(mx + 14, curY, mw - 28, 46, () -> ui.focusField(ui.bugDescField));

        // Category + Context Toggles + Add Bug button row
        curY += 50;
        int addW = 104;
        int graphTogW = 64;
        int logTogW = 62;
        int catW = Math.max(96, mw - 28 - addW - graphTogW - logTogW - 18);
        drawModalBtn(ctx, tr, mx + 14, curY, catW, 21,
                AmbianticaI18n.cachedLiteral(ui.bugCategory.getLabel()),
                null, mouseX, mouseY, () -> {
            BugReportManager.BugCategory[] all = BugReportManager.BugCategory.values();
            ui.bugCategory = all[(ui.bugCategory.ordinal() + 1) % all.length];
        });
        int gx = mx + 14 + catW + 6;
        drawTintedModalBtn(ctx, tr, gx, curY, graphTogW, 21,
                AmbianticaI18n.cachedLiteral(ui.bugIncludeGraph ? "+Graph" : "NoGraph"), null,
                ui.bugIncludeGraph ? 0xFF1F3B4D : theme.buttonBg,
                ui.bugIncludeGraph ? theme.accentHighlight : theme.borderColor,
                ui.bugIncludeGraph ? theme.textBright : theme.textMuted,
                mouseX, mouseY, () -> ui.bugIncludeGraph = !ui.bugIncludeGraph);
        int lx = gx + graphTogW + 6;
        drawTintedModalBtn(ctx, tr, lx, curY, logTogW, 21,
                AmbianticaI18n.cachedLiteral(ui.bugIncludeDiagnostics ? "+Logs" : "NoLogs"), null,
                ui.bugIncludeDiagnostics ? 0xFF1E402E : theme.buttonBg,
                ui.bugIncludeDiagnostics ? theme.accentSuccess : theme.borderColor,
                ui.bugIncludeDiagnostics ? theme.textBright : theme.textMuted,
                mouseX, mouseY, () -> ui.bugIncludeDiagnostics = !ui.bugIncludeDiagnostics);
        drawTintedModalBtn(ctx, tr, mx + mw - 14 - addW, curY, addW, 21,
                AmbianticaI18n.text("gui.ambiantica.bug.add", "+ Add Bug"), DrawUtils.Icon.PLUS,
                theme.accentPrimary, theme.accentHighlight, 0xFFFFFFFF,
                mouseX, mouseY, ui.screen::submitCurrentBugReport);

        // Recorded Bugs Header
        curY += 29;
        List<BugReportManager.BugEntry> bugs = mgr.getEntries();
        int total = bugs.size();
        int openCount = mgr.getOpenCount();
        String listHeader = String.format(Locale.US, "Bugs (%d total, %d open)", total, openCount);
        ctx.drawText(tr, AmbianticaI18n.cachedLiteral(listHeader), mx + 14, curY + 3, theme.textBright, false);

        if (total > 0) {
            int clearAllW = 68;
            int clearFixW = 76;
            drawModalBtn(ctx, tr, mx + mw - 14 - clearAllW, curY - 1, clearAllW, 17,
                    AmbianticaI18n.text("gui.ambiantica.bug.clear_all", "Clear All"), null,
                    mouseX, mouseY, mgr::clearAll);
            if (total > openCount) {
                drawModalBtn(ctx, tr, mx + mw - 14 - clearAllW - 6 - clearFixW, curY - 1, clearFixW, 17,
                        AmbianticaI18n.text("gui.ambiantica.bug.clear_fixed", "Clear Fixed"), null,
                        mouseX, mouseY, mgr::clearFixed);
            }
        }

        // Scrollable Bug List
        int viewTop = curY + 20;
        int viewBottom = my + mh - 42;
        int viewH = Math.max(40, viewBottom - viewTop);
        int rowStride = 48;
        int totalH = Math.max(viewH, bugs.size() * rowStride + 8);
        ui.maxDebugModalScroll = Math.max(0.0, bugs.isEmpty() ? 0.0 : (bugs.size() * rowStride + 8 - viewH));
        ui.debugModalScrollY = Math.max(0.0, Math.min(ui.maxDebugModalScroll, ui.debugModalScrollY));

        DrawUtils.fillRoundedRect(ctx, mx + 14, viewTop, mw - 28, viewH, 5, theme.fieldBg);
        DrawUtils.strokeRoundedRect(ctx, mx + 14, viewTop, mw - 28, viewH, 5, 1.0f, theme.borderColor);
        ctx.enableScissor(mx + 14, viewTop, mx + mw - 14, viewBottom);

        if (bugs.isEmpty()) {
            String emptyHint = AmbianticaI18n.tr("gui.ambiantica.bug.empty",
                    "No bugs logged yet. Fill fields above and click '+ Add Bug', then export .json or .txt.");
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(emptyHint, mw - 52)),
                    mx + 24, viewTop + 14, theme.textMuted, false);
        } else {
            int rowY = viewTop + 5 - (int) ui.debugModalScrollY;
            for (int i = bugs.size() - 1; i >= 0; i--) {
                BugReportManager.BugEntry entry = bugs.get(i);
                if (rowY + 44 >= viewTop && rowY <= viewBottom) {
                    boolean fixed = entry.status == BugReportManager.BugStatus.FIXED;
                    int cardBg = fixed ? DrawUtils.blendArgb(theme.cardBg, 0xFF1A3A28, 0.35f) : theme.cardBg;
                    int cardBorder = fixed ? theme.accentSuccess : switch (entry.severity) {
                        case HIGH -> theme.accentDanger;
                        case MEDIUM -> theme.accentWarning;
                        case LOW -> theme.borderColor;
                    };
                    DrawUtils.fillRoundedRect(ctx, mx + 20, rowY, mw - 42, 44, 4, cardBg);
                    DrawUtils.strokeRoundedRect(ctx, mx + 20, rowY, mw - 42, 44, 4, 1.0f, cardBorder);

                    String line1 = "[" + entry.id + "] [" + entry.severity.getLabel() + "] ["
                            + entry.category.getLabel() + "] " + entry.title;
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(line1, mw - 140)),
                            mx + 27, rowY + 5, fixed ? theme.textMuted : theme.textBright, false);

                    String descOneLine = (entry.description == null || entry.description.isBlank())
                            ? "(No extra description)"
                            : entry.description.replace('\n', ' ');
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(descOneLine, mw - 140)),
                            mx + 27, rowY + 18, theme.textPrimary, false);

                    StringBuilder meta = new StringBuilder();
                    meta.append(entry.projectName != null ? entry.projectName : "Untitled");
                    if (entry.selectedNode != null) {
                        meta.append(" | node: ").append(entry.selectedNode.typeId());
                    }
                    if (entry.compiler != null && entry.compiler.compiled() && !entry.compiler.success()) {
                        meta.append(" | compileERR");
                    }
                    if (entry.iris != null && entry.iris.reloadAttempted()) {
                        meta.append(entry.iris.pipelineOk() ? " | IrisOK" : " | IrisERR");
                    }
                    if (entry.graphHash != null) {
                        meta.append(" | snap:").append(entry.graphHash);
                    }
                    ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(meta.toString(), mw - 140)),
                            mx + 27, rowY + 31, theme.textMuted, false);

                    final String targetId = entry.id;
                    drawClippedTintedModalBtn(ctx, tr, mx + mw - 102, rowY + 11, 52, 20,
                            AmbianticaI18n.cachedLiteral(fixed ? "FIXED" : "OPEN"), null,
                            fixed ? 0xFF1F4C34 : theme.buttonBg,
                            fixed ? theme.accentSuccess : theme.borderColor,
                            fixed ? 0xFFFFFFFF : theme.textPrimary,
                            viewTop, viewBottom, mouseX, mouseY, () -> mgr.toggleStatus(targetId));
                    drawClippedModalBtn(ctx, tr, mx + mw - 45, rowY + 11, 20, 20,
                            null, DrawUtils.Icon.CLOSE, viewTop, viewBottom, mouseX, mouseY,
                            () -> mgr.deleteBug(targetId));
                }
                rowY += rowStride;
            }
        }
        ctx.disableScissor();

        if (ui.maxDebugModalScroll > 0) {
            int trackH = viewH - 6;
            int thumbH = Math.max(16, (int) (trackH * (viewH / (double) totalH)));
            int thumbY = viewTop + 3 + (int) ((ui.debugModalScrollY / ui.maxDebugModalScroll) * (trackH - thumbH));
            DrawUtils.fillRoundedRect(ctx, mx + mw - 19, thumbY, 4, thumbH, 2, theme.accentHighlight);
        }

        // Bottom Export Bar
        int botY = my + mh - 32;
        drawModalBtn(ctx, tr, mx + 14, botY, 86, 22,
                AmbianticaI18n.text("gui.ambiantica.bug.copy_report", "Copy Text"), DrawUtils.Icon.CODE,
                mouseX, mouseY, ui.screen::copyBugReportToClipboard);

        if (ui.lastBugExportNotice != null) {
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(tr.trimToWidth(ui.lastBugExportNotice, mw - 320)),
                    mx + 108, botY + 7, theme.accentSuccess, false);
        }

        int jsonW = 104;
        int txtW = 94;
        drawModalBtn(ctx, tr, mx + mw - 14 - jsonW - 6 - txtW, botY, txtW, 22,
                AmbianticaI18n.text("gui.ambiantica.bug.export_txt", "Export .txt"), DrawUtils.Icon.SAVE,
                mouseX, mouseY, () -> ui.screen.exportBugReport(false));
        drawTintedModalBtn(ctx, tr, mx + mw - 14 - jsonW, botY, jsonW, 22,
                AmbianticaI18n.text("gui.ambiantica.bug.export_json", "Export .json"), DrawUtils.Icon.SAVE,
                theme.accentPrimary, theme.accentHighlight, 0xFFFFFFFF,
                mouseX, mouseY, () -> ui.screen.exportBugReport(true));
    }

    void renderPresetDropdown(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenH) {
        ui.dropdownClicks.reset();
        UITheme.StudioTheme theme = UITheme.current();
        int dropX = 140;
        int dropY = ui.topBarHeight + 4;
        int dropW = 256;

        List<PresetLibrary.Preset> presets = PresetLibrary.getAvailablePresets();
        List<String> userPresets = ProjectManager.getInstance().listUserPresets();
        int totalItems = presets.size() + (userPresets.isEmpty() ? 0 : userPresets.size() + 1);
        int maxH = Math.min(screenH - ui.topBarHeight - 24, totalItems * 25 + 12);

        DrawUtils.fillShadow(ctx, dropX, dropY, dropW, maxH, 6, 4);
        DrawUtils.fillRoundedRect(ctx, dropX, dropY, dropW, maxH, 6, theme.panelBg);
        DrawUtils.strokeRoundedRect(ctx, dropX, dropY, dropW, maxH, 6, 1.0f, theme.borderColor);

        int contentH = totalItems * 25 + 12;
        ui.maxPresetDropdownScroll = Math.max(0.0, contentH - maxH);
        ui.presetDropdownScrollY = Math.max(0.0, Math.min(ui.maxPresetDropdownScroll, ui.presetDropdownScrollY));

        int clipTop = dropY + 2;
        int clipBot = dropY + maxH - 2;
        ctx.enableScissor(dropX, clipTop, dropX + dropW, clipBot);
        int curY = dropY + 6 - (int) ui.presetDropdownScrollY;
        for (PresetLibrary.Preset p : presets) {
            boolean inBounds = curY + 23 >= clipTop && curY <= clipBot;
            boolean hov = inBounds && mouseX >= dropX + 6 && mouseX <= dropX + dropW - 6 && mouseY >= curY && mouseY < curY + 23;
            if (hov) DrawUtils.fillRoundedRect(ctx, dropX + 6, curY, dropW - 12, 23, 3, theme.buttonHover);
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
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral("-- User Presets --"), dropX + 12, curY + 7, theme.textMuted, false);
            curY += 25;
            for (String up : userPresets) {
                boolean inBounds = curY + 23 >= clipTop && curY <= clipBot;
                boolean hov = inBounds && mouseX >= dropX + 6 && mouseX <= dropX + dropW - 6 && mouseY >= curY && mouseY < curY + 23;
                if (hov) DrawUtils.fillRoundedRect(ctx, dropX + 6, curY, dropW - 12, 23, 3, theme.buttonHover);
                DrawUtils.drawIcon(ctx, DrawUtils.Icon.STAR, dropX + 10.0f, curY + 7.0f, 8.0f, theme.accentSuccess);
                ctx.drawText(tr, AmbianticaI18n.cachedLiteral(up), dropX + 22, curY + 7,
                        hov ? theme.textBright : theme.accentSuccess, false);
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
        ctx.disableScissor();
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

        DrawUtils.fillShadow(ctx, dropX, dropY, dropW, maxH, 6, 4);
        DrawUtils.fillRoundedRect(ctx, dropX, dropY, dropW, maxH, 6, theme.panelBg);
        DrawUtils.strokeRoundedRect(ctx, dropX, dropY, dropW, maxH, 6, 1.0f, theme.borderColor);

        String currentVal = ui.dropdownNode.getProperty(ui.dropdownPropKey, ui.dropdownValues[0]);
        ctx.enableScissor(dropX, dropY + 2, dropX + dropW, dropY + maxH - 2);
        int curY = dropY + 4 - (int) ui.optionDropdownScrollY;
        for (int i = 0; i < ui.dropdownValues.length; i++) {
            String val = ui.dropdownValues[i];
            String lbl = ui.dropdownLabels[i];
            boolean active = val.equalsIgnoreCase(currentVal);
            boolean inBounds = curY + itemH >= dropY + 2 && curY <= dropY + maxH - 2;
            boolean hov = inBounds && mouseX >= dropX + 4 && mouseX <= dropX + dropW - 4
                    && mouseY >= curY && mouseY < curY + itemH;
            if (active) {
                DrawUtils.fillRoundedRect(ctx, dropX + 4, curY, dropW - 8, itemH - 1, 3,
                        (0x44 << 24) | (theme.accentPrimary & 0x00FFFFFF));
            } else if (hov) {
                DrawUtils.fillRoundedRect(ctx, dropX + 4, curY, dropW - 8, itemH - 1, 3, theme.buttonHover);
            }
            if (active) {
                DrawUtils.drawIcon(ctx, DrawUtils.Icon.CHECK, dropX + 8.0f, curY + 6.5f, 8.5f, theme.accentHighlight);
            }
            String shown = tr.trimToWidth(lbl, dropW - 26);
            int textCol = active ? theme.textBright : (hov ? theme.textBright : theme.textPrimary);
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(shown), dropX + 20, curY + 7, textCol, false);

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
        ctx.disableScissor();

        if (ui.maxOptionDropdownScroll > 0) {
            int trackH = maxH - 8;
            int thumbH = Math.max(14, (int) (trackH * (maxH / (double) contentH)));
            int thumbY = dropY + 4 + (int) ((ui.optionDropdownScrollY / ui.maxOptionDropdownScroll) * (trackH - thumbH));
            DrawUtils.fillRoundedRect(ctx, dropX + dropW - 5, thumbY, 3, thumbH, 1, theme.accentHighlight);
        }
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
            int toastW = tr.getWidth(ui.statusToastText) + 34;
            int tx = (screenW - toastW) / 2;
            int ty = screenH - 38 + Math.round(slideOffset);
            int cr = Math.max(6, UITheme.panelCornerRadius() + 4);
            DrawUtils.fillShadow(ctx, tx, ty, toastW, 24, cr, 3);
            DrawUtils.fillRoundedRect(ctx, tx, ty, toastW, 24, cr,
                    DrawUtils.scaleAlpha((UITheme.effectivePanelBg(theme) & 0x00FFFFFF) | 0xF2000000, alpha));
            DrawUtils.strokeRoundedRect(ctx, tx, ty, toastW, 24, cr, 1.0f, DrawUtils.scaleAlpha(ui.statusColor, alpha));
            DrawUtils.drawCircle(ctx, tx + 12.0f, ty + 11.5f, 3.0f, DrawUtils.scaleAlpha(ui.statusColor, alpha));
            ctx.drawText(tr, ui.statusToastText, tx + 21, ty + 7, DrawUtils.scaleAlpha(theme.textBright, alpha), false);

            // Subtle progress bar along toast bottom
            float remain = Math.max(0.0f, 1.0f - (elapsed / 5000.0f));
            int barW = Math.round((toastW - 20) * remain);
            if (barW > 2) {
                ctx.fill(tx + 10, ty + 21, tx + 10 + barW, ty + 22, DrawUtils.scaleAlpha(ui.statusColor, alpha * 0.7f));
            }
        }
    }

    private void drawModalShell(DrawContext ctx, TextRenderer tr, int mx, int my, int mw, int mh,
                                DrawUtils.Icon icon, Text title, Runnable onClose,
                                int mouseX, int mouseY, int screenW, int screenH, UITheme.StudioTheme theme) {
        int pr = UITheme.panelCornerRadius() + 2;
        int effHighlight = UITheme.effectiveAccentHighlight(theme);
        ctx.fill(0, 0, screenW, screenH, 0xAA080A0F);
        DrawUtils.fillShadow(ctx, mx, my, mw, mh, pr, 5);
        DrawUtils.fillRoundedRect(ctx, mx, my, mw, mh, pr, UITheme.effectivePanelBg(theme));
        DrawUtils.fillRoundedTopRect(ctx, mx, my, mw, 31, pr, theme.panelHeaderBg);
        ctx.fill(mx + 1, my + 30, mx + mw - 1, my + 31, theme.borderColor);
        DrawUtils.strokeRoundedRect(ctx, mx, my, mw, mh, pr, 1.0f, theme.borderColor);
        if (icon != null) {
            DrawUtils.drawIcon(ctx, icon, mx + 12.0f, my + 10.5f, 10.0f, effHighlight);
        }
        ctx.drawText(tr, title, mx + (icon != null ? 27 : 14), my + 11, theme.textBright, false);
        drawModalBtn(ctx, tr, mx + mw - 76, my + 5, 66, 21,
                AmbianticaI18n.text("gui.ambiantica.btn.close", "Close"), DrawUtils.Icon.CLOSE, mouseX, mouseY, onClose);
    }

    private void drawModalBtn(DrawContext ctx, TextRenderer tr, int x, int y, int bw, int bh,
                              Text label, DrawUtils.Icon icon, int mouseX, int mouseY, Runnable action) {
        UITheme.StudioTheme theme = UITheme.current();
        String key = "mbtn_" + (label != null ? label.getString() : (icon != null ? icon.name() : "")) + "_" + x;
        StudioUiContext.drawFlatButton(ctx, tr, x, y, bw, bh, label, icon, theme.buttonBg, theme.borderColor, theme.textPrimary,
                mouseX, mouseY, true, ui.animator, key);
        ui.modalClicks.add(x, y, bw, bh, action);
    }

    private void drawTintedModalBtn(DrawContext ctx, TextRenderer tr, int x, int y, int bw, int bh,
                                    Text label, DrawUtils.Icon icon, int bg, int border, int textCol,
                                    int mouseX, int mouseY, Runnable action) {
        String key = "mtbtn_" + (label != null ? label.getString() : (icon != null ? icon.name() : "")) + "_" + x;
        StudioUiContext.drawFlatButton(ctx, tr, x, y, bw, bh, label, icon, bg, border, textCol,
                mouseX, mouseY, true, ui.animator, key);
        ui.modalClicks.add(x, y, bw, bh, action);
    }

    private void drawClippedModalBtn(DrawContext ctx, TextRenderer tr, int x, int y, int bw, int bh,
                                     Text label, DrawUtils.Icon icon, int clipTop, int clipBottom,
                                     int mouseX, int mouseY, Runnable action) {
        UITheme.StudioTheme theme = UITheme.current();
        drawClippedTintedModalBtn(ctx, tr, x, y, bw, bh, label, icon, theme.buttonBg, theme.borderColor, theme.textPrimary,
                clipTop, clipBottom, mouseX, mouseY, action);
    }

    private void drawClippedTintedModalBtn(DrawContext ctx, TextRenderer tr, int x, int y, int bw, int bh,
                                           Text label, DrawUtils.Icon icon, int bg, int border, int textCol,
                                           int clipTop, int clipBottom, int mouseX, int mouseY, Runnable action) {
        boolean inClip = y + bh >= clipTop && y <= clipBottom;
        StudioUiContext.drawFlatButton(ctx, tr, x, y, bw, bh, label, icon, bg, border, textCol, mouseX, mouseY, inClip);
        if (inClip) {
            int y0 = Math.max(clipTop, y), y1 = Math.min(clipBottom, y + bh);
            ui.modalClicks.add(x, y0, bw, y1 - y0, action);
        }
    }
}
