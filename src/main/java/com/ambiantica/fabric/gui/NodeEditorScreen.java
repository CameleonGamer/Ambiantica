/*
 * Modified with the assistance of an AI (Claude): interface redesign.
 * Original implementation, architecture and source: https://github.com/CameleonGamer/Ambiantica
 */
package com.ambiantica.fabric.gui;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.debug.BugReportManager;
import com.ambiantica.core.graph.*;
import com.ambiantica.core.preset.PresetLibrary;
import com.ambiantica.fabric.IrisReloader;
import com.ambiantica.ui.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Blender-style Node Editor screen for Ambiantica:
 * zero vanilla GUI components or pixelated default fonts, strict central scissor clipping,
 * two-level procedural grid, cached {@link NodeWidget}/{@link ConnectionRenderer},
 * collapsible `T`/`N` panels, hierarchical right-click Add menu, Settings & GLSL/Export modals.
 */
public class NodeEditorScreen extends Screen {

    private final StudioUiContext ui;
    private final ConnectionRenderer connectionRenderer = new ConnectionRenderer();
    private final Map<String, NodeWidget> nodeWidgetCache = new LinkedHashMap<>();
    private final List<NodeWidget> orderedWidgets = new ArrayList<>();
    private final StudioPanelsView panelsView;
    private final StudioModalsView modalsView;

    private final double[] minimapBoundsScratch = new double[4];
    private boolean openDebugOnInit = false;

    public NodeEditorScreen() {
        this(ProjectManager.getInstance().getActiveGraph());
    }

    public NodeEditorScreen(NodeGraph initialGraph) {
        super(AmbianticaI18n.text("gui.ambiantica.title", "Ambiantica"));
        ProjectManager pm = ProjectManager.getInstance();
        NodeGraph g = initialGraph != null ? initialGraph : pm.getActiveGraph();
        UndoRedoManager undo = new UndoRedoManager();
        NodeGraphCanvas canvas = new NodeGraphCanvas(g, undo);

        canvas.setPanX(pm.getPanX());
        canvas.setPanY(pm.getPanY());
        canvas.setZoom(pm.getZoom());
        canvas.setSnapToGrid(pm.isSnapToGrid());

        this.ui = new StudioUiContext(this, g, undo, canvas);
        this.ui.showInspectorGuide = pm.isShowInspectorGuide();

        String curName = pm.getCurrentProjectName();
        if (curName != null && !curName.isBlank() && !"Untitled".equals(curName)) {
            this.ui.projectNameField.setTextValue(curName);
            this.ui.exportNameField.setTextValue(curName);
        }

        this.panelsView = new StudioPanelsView(ui);
        this.modalsView = new StudioModalsView(ui);
    }

    public void openDebugModalOnInit() {
        this.openDebugOnInit = true;
    }

    @Override
    protected void init() {
        super.init();
        ui.lastScreenWidth = this.width;
        if (UITheme.syncFontScale(this.client != null ? this.client.getWindow().getScaleFactor() : 1.0)) {
            ui.clearTextCaches();
            nodeWidgetCache.clear();
        }
        if (openDebugOnInit) {
            openDebugOnInit = false;
            openDebugModal();
        }
    }

    @Override
    public void close() {
        ProjectManager pm = ProjectManager.getInstance();
        pm.setPanX(ui.canvas.getPanX());
        pm.setPanY(ui.canvas.getPanY());
        pm.setZoom(ui.canvas.getZoom());
        pm.setLeftPanelWidth(ui.leftPanelWidth);
        pm.setRightPanelWidth(ui.rightPanelWidth);
        pm.setLeftPanelVisible(ui.leftPanelVisible);
        pm.setRightPanelVisible(ui.rightPanelVisible);
        pm.setActiveGraph(ui.graph);
        pm.saveAutosave();
        super.close();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (ui.pendingAutoReloadAt > 0 && ProjectManager.getInstance().isAutoReloadEnabled()
                && System.currentTimeMillis() >= ui.pendingAutoReloadAt
                && ui.activeSlider == null && !ui.canvas.isConnecting()) {
            ui.pendingAutoReloadAt = 0;
            compileAndLiveReload();
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        UITheme.StudioTheme theme = UITheme.current();
        ProjectManager pm = ProjectManager.getInstance();
        ui.lastScreenWidth = this.width;
        ui.lastMouseX = mouseX;
        ui.lastMouseY = mouseY;
        ui.stepAnimations();

        int leftW = ui.getLeftWidth();
        int rightW = ui.getRightWidth();
        int canvasX = leftW;
        int canvasY = ui.topBarHeight;
        int canvasW = Math.max(1, this.width - leftW - rightW);
        int canvasH = Math.max(1, this.height - ui.topBarHeight);

        // 1. Central Canvas strictly clipped by enableScissor (never bleeds behind sidebars or header)
        DrawUtils.pushClip(context, canvasX, canvasY, canvasX + canvasW, canvasY + canvasH);

        DrawUtils.drawGrid(context, canvasX, canvasY, canvasW, canvasH,
                ui.canvas.getPanX(), ui.canvas.getPanY(), ui.canvas.getZoom(),
                pm.getBackdropOpacity(), pm.getGridStyle(), theme);

        connectionRenderer.render(context, ui.canvas, ui.graph);

        syncNodeWidgets();
        Node activeSelected = ui.canvas.getSelectedNode();
        Pin dragPin = ui.canvas.isConnecting() ? ui.canvas.getConnectingPin() : null;
        for (int i = 0; i < orderedWidgets.size(); i++) {
            NodeWidget nw = orderedWidgets.get(i);
            Node n = nw.getNode();
            boolean primary = (n == activeSelected);
            boolean multi = !primary && ui.canvas.isNodeSelected(n);
            boolean isolated = n.getId().equals(ui.isolatedPreviewNodeId);
            nw.render(context, this.textRenderer, ui.canvas, primary, multi, isolated,
                    mouseX, mouseY, dragPin, theme);
        }

        connectionRenderer.renderForeground(context, ui.canvas);

        renderBoxSelection(context, theme);
        if (pm.isShowMinimap()) {
            renderMinimap(context, leftW, rightW, theme);
        }
        renderWorldCameraHint(context, leftW, rightW, theme);

        DrawUtils.popClip(context);

        ui.hoveredPaletteNode = null;

        // 2. Collapsible Left (T) & Right (N) Docked Blender Panels + Top Toolbar (elevated Z over shadowed node text)
        context.getMatrices().push();
        context.getMatrices().translate(0.0f, 0.0f, 20.0f);
        panelsView.renderLeftPanel(context, this.textRenderer, mouseX, mouseY, this.height);
        panelsView.renderRightPanel(context, this.textRenderer, mouseX, mouseY, this.width, this.height);

        // 3. Top Header Bar
        panelsView.renderTopToolbar(context, this.textRenderer, mouseX, mouseY, this.width);
        context.getMatrices().pop();

        // 4. Overlays / Popups / Modals (elevated Z above panels & canvas)
        context.getMatrices().push();
        context.getMatrices().translate(0.0f, 0.0f, 100.0f);
        if (ui.isPresetDropdownOpen) {
            modalsView.renderPresetDropdown(context, this.textRenderer, mouseX, mouseY, this.height);
        } else if (ui.isOptionDropdownOpen) {
            modalsView.renderOptionDropdown(context, this.textRenderer, mouseX, mouseY, this.width, this.height);
        }
        if (ui.isQuickAddOpen) {
            modalsView.renderQuickAddPopup(context, this.textRenderer, mouseX, mouseY, this.width, this.height);
        }
        // A pending deletion never outlives the dialog it was asked in
        if (ui.pendingDelete != null
                && !(StudioUiContext.PENDING_BUGS.equals(ui.pendingDelete) ? ui.isDebugModalOpen : ui.isProjectModalOpen)) {
            ui.pendingDelete = null;
        }
        if (ui.isSettingsModalOpen) {
            modalsView.renderSettingsModal(context, this.textRenderer, mouseX, mouseY, this.width, this.height);
        } else if (ui.isProjectModalOpen) {
            modalsView.renderProjectModal(context, this.textRenderer, mouseX, mouseY, this.width, this.height);
        } else if (ui.isExportModalOpen) {
            modalsView.renderExportModal(context, this.textRenderer, mouseX, mouseY, this.width, this.height);
        } else if (ui.isGlslModalOpen) {
            modalsView.renderGlslModal(context, this.textRenderer, mouseX, mouseY, this.width, this.height);
        } else if (ui.isDebugModalOpen) {
            modalsView.renderDebugModal(context, this.textRenderer, mouseX, mouseY, this.width, this.height);
        } else if (pm.isShowHoverTooltips()) {
            panelsView.renderNodeHoverTooltip(context, this.textRenderer, this.width, this.height);
        }
        context.getMatrices().pop();

        context.getMatrices().push();
        context.getMatrices().translate(0.0f, 0.0f, 160.0f);
        modalsView.renderStatusToast(context, this.textRenderer, this.width, this.height);
        context.getMatrices().pop();
    }

    private void syncNodeWidgets() {
        Collection<Node> nodes = ui.graph.getNodes();
        orderedWidgets.clear();
        for (Node n : nodes) {
            NodeWidget w = nodeWidgetCache.get(n.getId());
            if (w == null || w.getNode() != n) {
                w = new NodeWidget(n);
                nodeWidgetCache.put(n.getId(), w);
            }
            orderedWidgets.add(w);
        }
        if (nodeWidgetCache.size() > orderedWidgets.size()) {
            nodeWidgetCache.entrySet().removeIf(e -> ui.graph.getNode(e.getKey()) == null);
        }
    }

    private void renderBoxSelection(DrawContext ctx, UITheme.StudioTheme theme) {
        if (!ui.canvas.isBoxSelecting()) return;
        int x1 = (int) Math.min(ui.canvas.getBoxStartX(), ui.canvas.getBoxEndX());
        int y1 = (int) Math.min(ui.canvas.getBoxStartY(), ui.canvas.getBoxEndY());
        int x2 = (int) Math.max(ui.canvas.getBoxStartX(), ui.canvas.getBoxEndX());
        int y2 = (int) Math.max(ui.canvas.getBoxStartY(), ui.canvas.getBoxEndY());
        int w = Math.max(2, x2 - x1);
        int h = Math.max(2, y2 - y1);
        DrawUtils.fillRoundedRect(ctx, x1, y1, w, h, 3, (0x24 << 24) | (theme.nodeSelectedBorder & 0x00FFFFFF));
        DrawUtils.strokeRoundedRect(ctx, x1, y1, w, h, 3, 1.2f, theme.nodeSelectedBorder);
    }

    private void getMinimapBounds(int leftW, int rightW, int[] outRect) {
        int mw = 128, mh = 80;
        outRect[0] = this.width - rightW - mw - 12;
        outRect[1] = this.height - mh - 12;
        outRect[2] = mw;
        outRect[3] = mh;
    }

    private final int[] minimapRectScratch = new int[4];

    private void computeMinimapWorldBounds(int leftW, int rightW, double[] out) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (Node n : ui.graph.getNodes()) {
            minX = Math.min(minX, n.getX());
            minY = Math.min(minY, n.getY());
            maxX = Math.max(maxX, n.getX() + n.getDisplayWidth());
            maxY = Math.max(maxY, n.getY() + n.getDisplayHeight());
        }
        double vw0 = ui.canvas.screenToWorldX(leftW);
        double vy0 = ui.canvas.screenToWorldY(ui.topBarHeight);
        double vw1 = ui.canvas.screenToWorldX(this.width - rightW);
        double vy1 = ui.canvas.screenToWorldY(this.height);

        if (minX == Double.POSITIVE_INFINITY) {
            minX = vw0; minY = vy0; maxX = vw1; maxY = vy1;
        } else {
            minX = Math.min(minX, vw0); minY = Math.min(minY, vy0);
            maxX = Math.max(maxX, vw1); maxY = Math.max(maxY, vy1);
        }
        out[0] = minX - 60.0;
        out[1] = minY - 60.0;
        out[2] = maxX + 60.0;
        out[3] = maxY + 60.0;
    }

    private void renderMinimap(DrawContext ctx, int leftW, int rightW, UITheme.StudioTheme theme) {
        if ((this.width - leftW - rightW) < 260) return;
        getMinimapBounds(leftW, rightW, minimapRectScratch);
        int mx = minimapRectScratch[0], my = minimapRectScratch[1], mw = minimapRectScratch[2], mh = minimapRectScratch[3];

        int cr = UITheme.controlCornerRadius();
        DrawUtils.fillRoundedRect(ctx, mx, my, mw, mh, cr, DrawUtils.withAlpha(theme.panelBg, 0xD8));
        DrawUtils.strokeRoundedRect(ctx, mx, my, mw, mh, cr, 1.0f, theme.borderColor);

        computeMinimapWorldBounds(leftW, rightW, minimapBoundsScratch);
        double spanX = Math.max(100.0, minimapBoundsScratch[2] - minimapBoundsScratch[0]);
        double spanY = Math.max(100.0, minimapBoundsScratch[3] - minimapBoundsScratch[1]);
        double scale = Math.min((mw - 8.0) / spanX, (mh - 8.0) / spanY);
        double offX = mx + (mw - spanX * scale) * 0.5;
        double offY = my + (mh - spanY * scale) * 0.5;

        for (Node n : ui.graph.getNodes()) {
            int nx = (int) (offX + (n.getX() - minimapBoundsScratch[0]) * scale);
            int ny = (int) (offY + (n.getY() - minimapBoundsScratch[1]) * scale);
            int nw = Math.max(4, (int) (n.getDisplayWidth() * scale));
            int nh = Math.max(3, (int) (n.getDisplayHeight() * scale));
            int col = ui.canvas.isNodeSelected(n) ? theme.nodeSelectedBorder : n.getCategory().getHeaderColor();
            DrawUtils.fillRoundedRect(ctx, nx, ny, nw, nh, 1, col);
        }

        int vx1 = (int) (offX + (ui.canvas.screenToWorldX(leftW) - minimapBoundsScratch[0]) * scale);
        int vy1 = (int) (offY + (ui.canvas.screenToWorldY(ui.topBarHeight) - minimapBoundsScratch[1]) * scale);
        int vx2 = (int) (offX + (ui.canvas.screenToWorldX(this.width - rightW) - minimapBoundsScratch[0]) * scale);
        int vy2 = (int) (offY + (ui.canvas.screenToWorldY(this.height) - minimapBoundsScratch[1]) * scale);
        vx1 = Math.max(mx + 2, Math.min(mx + mw - 3, vx1));
        vy1 = Math.max(my + 2, Math.min(my + mh - 3, vy1));
        vx2 = Math.max(vx1 + 4, Math.min(mx + mw - 2, vx2));
        vy2 = Math.max(vy1 + 4, Math.min(my + mh - 2, vy2));
        DrawUtils.strokeRoundedRect(ctx, vx1, vy1, vx2 - vx1, vy2 - vy1, 1, 1.0f, DrawUtils.withAlpha(theme.textMuted, 0xB0));
    }

    private void jumpPanViaMinimap(double mouseX, double mouseY) {
        int leftW = ui.getLeftWidth(), rightW = ui.getRightWidth();
        getMinimapBounds(leftW, rightW, minimapRectScratch);
        int mx = minimapRectScratch[0], my = minimapRectScratch[1], mw = minimapRectScratch[2], mh = minimapRectScratch[3];
        computeMinimapWorldBounds(leftW, rightW, minimapBoundsScratch);
        double spanX = Math.max(100.0, minimapBoundsScratch[2] - minimapBoundsScratch[0]);
        double spanY = Math.max(100.0, minimapBoundsScratch[3] - minimapBoundsScratch[1]);
        double scale = Math.min((mw - 8.0) / spanX, (mh - 8.0) / spanY);
        double offX = mx + (mw - spanX * scale) * 0.5;
        double offY = my + (mh - spanY * scale) * 0.5;

        double targetWorldX = minimapBoundsScratch[0] + (mouseX - offX) / scale;
        double targetWorldY = minimapBoundsScratch[1] + (mouseY - offY) / scale;
        double centerSX = leftW + (this.width - leftW - rightW) * 0.5;
        double centerSY = ui.topBarHeight + (this.height - ui.topBarHeight) * 0.5;
        ui.canvas.setPanX(centerSX - targetWorldX * ui.canvas.getZoom());
        ui.canvas.setPanY(centerSY - targetWorldY * ui.canvas.getZoom());
    }

    private void renderWorldCameraHint(DrawContext ctx, int leftW, int rightW, UITheme.StudioTheme theme) {
        // "Gesture: action | Gesture: action", drawn as key/action pairs; pairs that do not fit are dropped whole
        String raw = AmbianticaI18n.text("gui.ambiantica.hint.controls",
                "Drag: Pan | Shift: Box select | Ctrl: Cut | H: Collapse | L: Arrange | Right drag: Look around").getString();
        if (!raw.equals(hintSource)) {
            hintSource = raw;
            hintPairs = raw.split("\\s*\\|\\s*");
        }
        int maxW = this.width - leftW - rightW - 164;
        int count = 0;
        int contentW = 0;
        while (count < hintPairs.length) {
            int next = contentW + (count > 0 ? 14 : 0) + hintPairWidth(hintPairs[count]);
            if (next + 16 > maxW) break;
            contentW = next;
            count++;
        }
        if (count == 0) return;
        int bh = 20, bx = leftW + 12, by = this.height - bh - 12;
        DrawUtils.fillRoundedRect(ctx, bx, by, contentW + 16, bh, UITheme.controlCornerRadius(), DrawUtils.withAlpha(theme.panelBg, 0xD8));
        int x = bx + 8;
        for (int i = 0; i < count; i++) {
            String[] pair = hintPairs[i].split("\\s*:\\s*", 2);
            Text key = AmbianticaI18n.cachedLiteral(pair[0]);
            ctx.drawText(this.textRenderer, key, x, by + 6, theme.textPrimary, false);
            if (pair.length > 1) {
                ctx.drawText(this.textRenderer, AmbianticaI18n.cachedLiteral(pair[1]),
                        x + this.textRenderer.getWidth(key) + 5, by + 6, theme.textMuted, false);
            }
            x += hintPairWidth(hintPairs[i]) + 14;
        }
    }

    private String hintSource = null;
    private String[] hintPairs = new String[0];

    private int hintPairWidth(String rawPair) {
        String[] pair = rawPair.split("\\s*:\\s*", 2);
        int w = this.textRenderer.getWidth(AmbianticaI18n.cachedLiteral(pair[0]));
        return pair.length > 1 ? w + 5 + this.textRenderer.getWidth(AmbianticaI18n.cachedLiteral(pair[1])) : w;
    }

    // --- Input Handling ---

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (ui.isProjectModalOpen || ui.isExportModalOpen || ui.isGlslModalOpen || ui.isSettingsModalOpen || ui.isDebugModalOpen || ui.isQuickAddOpen) {
            if (ui.modalClicks.dispatch(mouseX, mouseY)) return true;
            StudioUiContext.SliderSlot modalHit = ui.modalSliders.hit(mouseX, mouseY);
            if (modalHit != null) {
                ui.activeModalSlider = modalHit;
                float ratio = (float) Math.max(0.0, Math.min(1.0, (mouseX - modalHit.trackX) / (double) Math.max(1, modalHit.trackW)));
                modalHit.onUpdate.accept(modalHit.min + ratio * (modalHit.max - modalHit.min));
                return true;
            }
            if (ui.isQuickAddOpen) {
                closeQuickAdd();
                return false;
            }
            return true;
        }

        if (ui.isPresetDropdownOpen) {
            if (ui.dropdownClicks.dispatch(mouseX, mouseY)) return true;
            ui.isPresetDropdownOpen = false;
            if (mouseY <= ui.topBarHeight) {
                ui.toolbarClicks.dispatch(mouseX, mouseY);
            }
            return true;
        }

        if (ui.isOptionDropdownOpen) {
            if (ui.dropdownClicks.dispatch(mouseX, mouseY)) return true;
            ui.closeOptionDropdown();
            if (mouseY <= ui.topBarHeight) {
                ui.toolbarClicks.dispatch(mouseX, mouseY);
            }
            return true;
        }

        if (mouseY <= ui.topBarHeight) {
            commitNumericInput();
            commitTextInput();
            ui.toolbarClicks.dispatch(mouseX, mouseY);
            return true;
        }

        if (button == 0) {
            if (ui.isHoveringLeftSplitter(mouseX, mouseY)) {
                commitNumericInput();
                commitTextInput();
                ui.resizingPanel = StudioUiContext.ResizingPanel.LEFT;
                return true;
            }
            if (ui.isHoveringRightSplitter(mouseX, mouseY, this.width)) {
                commitNumericInput();
                commitTextInput();
                ui.resizingPanel = StudioUiContext.ResizingPanel.RIGHT;
                return true;
            }
        }

        int leftW = ui.getLeftWidth();
        int rightW = ui.getRightWidth();

        if (leftW > 0 && mouseX <= leftW) {
            commitNumericInput();
            commitTextInput();
            ui.leftPanelClicks.dispatch(mouseX, mouseY);
            return true;
        }

        if (rightW > 0 && mouseX >= this.width - rightW) {
            if (ui.focusedTextField != null && !ui.focusedTextField.isMouseOver(mouseX, mouseY)) {
                commitTextInput();
            }
            if (ui.inspectorClicks.dispatch(mouseX, mouseY)) return true;
            commitNumericInput();
            commitTextInput();
            StudioUiContext.SliderSlot hit = ui.inspectorSliders.hit(mouseX, mouseY);
            if (hit != null) {
                ui.sliderStartSnapshot = GraphSerializer.serialize(ui.graph);
                ui.activeSlider = hit;
                float ratio = (float) Math.max(0.0, Math.min(1.0, (mouseX - hit.trackX) / (double) Math.max(1, hit.trackW)));
                hit.onUpdate.accept(hit.min + ratio * (hit.max - hit.min));
                return true;
            }
            return true;
        }

        commitNumericInput();
        commitTextInput();

        // Central canvas area
        getMinimapBounds(leftW, rightW, minimapRectScratch);
        if (button == 0 && ProjectManager.getInstance().isShowMinimap() && (this.width - leftW - rightW) >= 260
                && mouseX >= minimapRectScratch[0] && mouseX <= minimapRectScratch[0] + minimapRectScratch[2]
                && mouseY >= minimapRectScratch[1] && mouseY <= minimapRectScratch[1] + minimapRectScratch[3]) {
            ui.isDraggingMinimap = true;
            jumpPanViaMinimap(mouseX, mouseY);
            return true;
        }

        if (button == 1) {
            ui.rightClickPending = true;
            ui.rightClickStartX = mouseX;
            ui.rightClickStartY = mouseY;
            ui.isRotatingCamera = false;
            return true;
        }

        boolean shift = Screen.hasShiftDown();
        boolean ctrl = Screen.hasControlDown();
        if (button == 0 && ctrl && shift) {
            Node hit = ui.canvas.getHitNodeAtScreen(mouseX, mouseY);
            if (hit != null) {
                toggleIsolatePreview(hit.getId());
                return true;
            }
        }

        // Dispatch embedded node controls & collapse chevron before starting drag (skip if over any socket pin)
        if (button == 0 && !shift && !ctrl && !ui.isSpaceDown) {
            double wx = ui.canvas.screenToWorldX(mouseX);
            double wy = ui.canvas.screenToWorldY(mouseY);
            if (ui.canvas.findStartPin(wx, wy) == null) {
                Node hitNode = ui.canvas.getHitNode(wx, wy);
                if (hitNode != null && ui.canvas.getHitPin(hitNode, wx, wy) == null) {
                    NodeWidget widget = nodeWidgetCache.get(hitNode.getId());
                    if (widget != null && widget.handleMouseClicked(mouseX, mouseY, button, ui.canvas,
                            ui::markGraphModified, ui::openOptionDropdown)) {
                        ui.canvas.setSelectedNode(hitNode);
                        return true;
                    }
                }
            }
        }

        return ui.canvas.onMouseDown(mouseX, mouseY, button, shift, ctrl, ui.isSpaceDown);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 1 && ui.rightClickPending) {
            boolean wasTap = !ui.isRotatingCamera && Math.hypot(mouseX - ui.rightClickStartX, mouseY - ui.rightClickStartY) < 4.0;
            ui.rightClickPending = false;
            ui.isRotatingCamera = false;
            if (wasTap) {
                openQuickAdd((int) mouseX, (int) mouseY);
            }
            return true;
        }
        ui.isRotatingCamera = false;
        ui.isDraggingMinimap = false;

        if (ui.resizingPanel != StudioUiContext.ResizingPanel.NONE) {
            ui.resizingPanel = StudioUiContext.ResizingPanel.NONE;
            ProjectManager pm = ProjectManager.getInstance();
            pm.setLeftPanelWidth(ui.leftPanelWidth);
            pm.setRightPanelWidth(ui.rightPanelWidth);
            pm.saveAutosave();
            return true;
        }

        if (ui.activeModalSlider != null) {
            ui.activeModalSlider = null;
            ProjectManager.getInstance().saveAutosave();
            return true;
        }
        if (ui.activeSlider != null) {
            ui.canvas.recordSnapshot(ui.sliderStartSnapshot, AmbianticaI18n.tr("gui.ambiantica.undo.slider", "Adjust slider"));
            ui.sliderStartSnapshot = null;
            ui.activeSlider = null;
            ui.markGraphModified();
        }

        for (int i = 0; i < orderedWidgets.size(); i++) {
            NodeWidget w = orderedWidgets.get(i);
            if (w.isDraggingInlineControl() && w.handleMouseReleased(ui.canvas, ui::markGraphModified)) {
                return true;
            }
        }

        String beforeUp = GraphSerializer.serialize(ui.graph);
        ui.canvas.onMouseUp(mouseX, mouseY, button);
        String wireErr = ui.canvas.consumeLastConnectionError();
        if (wireErr != null) {
            ui.showToast(wireErr, UITheme.current().accentWarning);
        }
        if (!beforeUp.equals(GraphSerializer.serialize(ui.graph))) {
            ui.markGraphModified();
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (ui.rightClickPending) {
            if (!ui.isRotatingCamera && Math.hypot(mouseX - ui.rightClickStartX, mouseY - ui.rightClickStartY) >= 4.0) {
                ui.isRotatingCamera = true;
            }
            if (ui.isRotatingCamera) {
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc.player != null) {
                    mc.player.setYaw(mc.player.getYaw() + (float) deltaX * 0.45f);
                    mc.player.setPitch(Math.max(-90f, Math.min(90f, mc.player.getPitch() + (float) deltaY * 0.45f)));
                }
            }
            return true;
        }
        if (ui.isDraggingMinimap) {
            jumpPanViaMinimap(mouseX, mouseY);
            return true;
        }
        if (ui.resizingPanel != StudioUiContext.ResizingPanel.NONE) {
            updatePanelResize(mouseX);
            return true;
        }
        if (ui.activeModalSlider != null) {
            float ratio = (float) Math.max(0.0, Math.min(1.0, (mouseX - ui.activeModalSlider.trackX) / (double) Math.max(1, ui.activeModalSlider.trackW)));
            ui.activeModalSlider.onUpdate.accept(ui.activeModalSlider.min + ratio * (ui.activeModalSlider.max - ui.activeModalSlider.min));
            return true;
        }
        if (ui.isAnyOverlayOpen()) {
            return true;
        }
        if (ui.activeSlider != null) {
            float ratio = (float) Math.max(0.0, Math.min(1.0, (mouseX - ui.activeSlider.trackX) / (double) Math.max(1, ui.activeSlider.trackW)));
            ui.activeSlider.onUpdate.accept(ui.activeSlider.min + ratio * (ui.activeSlider.max - ui.activeSlider.min));
            return true;
        }
        for (int i = 0; i < orderedWidgets.size(); i++) {
            NodeWidget w = orderedWidgets.get(i);
            if (w.isDraggingInlineControl() && w.handleMouseDragged(mouseX, ui.canvas, ui::markGraphModified)) {
                return true;
            }
        }
        ui.canvas.onMouseMove(mouseX, mouseY);
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        boolean instant = UITheme.currentAnimationPreset() == UITheme.AnimationPreset.OFF;
        if (ui.isQuickAddOpen) {
            ui.quickAddScrollTarget = Math.max(0.0, Math.min(ui.maxQuickAddScroll, ui.quickAddScrollTarget - verticalAmount * 28.0));
            if (instant) ui.quickAddScrollY = ui.quickAddScrollTarget;
            return true;
        }
        if (ui.isSettingsModalOpen) {
            ui.settingsScrollTarget = Math.max(0.0, Math.min(ui.maxSettingsModalScroll, ui.settingsScrollTarget - verticalAmount * 28.0));
            if (instant) ui.settingsModalScrollY = ui.settingsScrollTarget;
            return true;
        }
        if (ui.isProjectModalOpen) {
            ui.projectScrollTarget = Math.max(0.0, Math.min(ui.maxProjectModalScroll, ui.projectScrollTarget - verticalAmount * 28.0));
            if (instant) ui.projectModalScrollY = ui.projectScrollTarget;
            return true;
        }
        if (ui.isGlslModalOpen) {
            ui.glslScrollTarget = Math.max(0.0, Math.min(ui.maxGlslModalScroll, ui.glslScrollTarget - verticalAmount * 28.0));
            if (instant) ui.glslModalScrollY = ui.glslScrollTarget;
            return true;
        }
        if (ui.isDebugModalOpen) {
            ui.debugScrollTarget = Math.max(0.0, Math.min(ui.maxDebugModalScroll, ui.debugScrollTarget - verticalAmount * 28.0));
            if (instant) ui.debugModalScrollY = ui.debugScrollTarget;
            return true;
        }
        if (ui.isPresetDropdownOpen) {
            ui.presetScrollTarget = Math.max(0.0, Math.min(ui.maxPresetDropdownScroll, ui.presetScrollTarget - verticalAmount * 28.0));
            if (instant) ui.presetDropdownScrollY = ui.presetScrollTarget;
            return true;
        }
        if (ui.isOptionDropdownOpen) {
            ui.optionScrollTarget = Math.max(0.0, Math.min(ui.maxOptionDropdownScroll, ui.optionScrollTarget - verticalAmount * 28.0));
            if (instant) ui.optionDropdownScrollY = ui.optionScrollTarget;
            return true;
        }
        int leftW = ui.getLeftWidth(), rightW = ui.getRightWidth();
        if (leftW > 0 && mouseX <= leftW && mouseY > ui.topBarHeight) {
            ui.leftScrollTarget = Math.max(0.0, Math.min(ui.maxLeftScroll, ui.leftScrollTarget - verticalAmount * 30.0));
            if (instant) ui.leftPanelScrollY = ui.leftScrollTarget;
            return true;
        }
        if (rightW > 0 && mouseX >= this.width - rightW && mouseY > ui.topBarHeight) {
            ui.rightScrollTarget = Math.max(0.0, Math.min(ui.maxRightScroll, ui.rightScrollTarget - verticalAmount * 30.0));
            if (instant) ui.rightPanelScrollY = ui.rightScrollTarget;
            return true;
        }
        if (mouseX > leftW && mouseX < this.width - rightW && mouseY > ui.topBarHeight) {
            if (instant) {
                ui.canvas.onMouseScroll(mouseX, mouseY, verticalAmount);
            } else {
                ui.canvas.animateZoomCentered(mouseX, mouseY, verticalAmount > 0 ? 1.12 : 0.88);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 32 && ui.focusedTextField == null && ui.activeNumericKey == null) {
            ui.isSpaceDown = true;
            return true;
        }
        if (keyCode == 256) {
            if (ui.isQuickAddOpen) { closeQuickAdd(); return true; }
            if (ui.isSettingsModalOpen) { ui.isSettingsModalOpen = false; return true; }
            if (ui.pendingDelete != null) { ui.pendingDelete = null; return true; }
            if (ui.isProjectModalOpen) { ui.isProjectModalOpen = false; ui.clearFocusedField(); return true; }
            if (ui.isExportModalOpen) { ui.isExportModalOpen = false; ui.clearFocusedField(); return true; }
            if (ui.isGlslModalOpen) { ui.isGlslModalOpen = false; return true; }
            if (ui.isDebugModalOpen) { ui.isDebugModalOpen = false; ui.clearFocusedField(); return true; }
            if (ui.isPresetDropdownOpen) { ui.isPresetDropdownOpen = false; return true; }
            if (ui.isOptionDropdownOpen) { ui.closeOptionDropdown(); return true; }
            if (ui.activeNumericKey != null) { ui.activeNumericKey = null; ui.activeNumericCommit = null; return true; }
            if (ui.focusedTextField != null) { commitTextInput(); return true; }
        }
        if (keyCode == GLFW.GLFW_KEY_F8) {
            if (ui.isDebugModalOpen) {
                ui.isDebugModalOpen = false;
                ui.clearFocusedField();
            } else {
                openDebugModal();
            }
            return true;
        }
        if (keyCode == 294) { // F5 Live Reload
            commitTextInput();
            commitNumericInput();
            compileAndLiveReload();
            return true;
        }
        if (ui.activeNumericKey != null) {
            if (keyCode == 257 || keyCode == 335) {
                commitNumericInput();
                ui.markGraphModified();
                return true;
            }
            if (keyCode == 259 && !ui.activeNumericBuffer.isEmpty()) {
                ui.activeNumericBuffer = ui.activeNumericBuffer.substring(0, ui.activeNumericBuffer.length() - 1);
                return true;
            }
            return true;
        }
        if (ui.focusedTextField != null) {
            if (ui.focusedTextField == ui.quickAddSearchField) {
                int matchCount = ui.quickAddMatches.size();
                if (keyCode == 264 && matchCount > 0) {
                    ui.quickAddSelectedIdx = (ui.quickAddSelectedIdx + 1) % matchCount;
                    return true;
                }
                if (keyCode == 265 && matchCount > 0) {
                    ui.quickAddSelectedIdx = (ui.quickAddSelectedIdx - 1 + matchCount) % matchCount;
                    return true;
                }
                if ((keyCode == 257 || keyCode == 335) && matchCount > 0) {
                    Node picked = ui.quickAddMatches.get(Math.min(ui.quickAddSelectedIdx, matchCount - 1));
                    addNodeAtWorld(picked, ui.quickAddWorldX - picked.getDisplayWidth() * 0.5, ui.quickAddWorldY - picked.getDisplayHeight() * 0.5);
                    closeQuickAdd();
                    return true;
                }
            } else if (keyCode == GLFW.GLFW_KEY_TAB) {
                if (ui.focusedTextField == ui.bugTitleField) {
                    ui.focusField(ui.bugDescField);
                    return true;
                }
                if (ui.focusedTextField == ui.bugDescField) {
                    ui.focusField(ui.bugTitleField);
                    return true;
                }
            } else if (keyCode == 257 || keyCode == 335) {
                if (ui.focusedTextField == ui.bugTitleField) {
                    ui.focusField(ui.bugDescField);
                    return true;
                }
                if (ui.focusedTextField == ui.bugDescField) {
                    if (Screen.hasControlDown() || (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
                        submitCurrentBugReport();
                        return true;
                    }
                    ui.bugDescField.keyPressed(keyCode, scanCode, modifiers);
                    return true;
                }
                if (ui.focusedTextField == ui.exportNameField) {
                    exportShaderPackNamed(ui.exportNameField.getTextValue());
                    ui.isExportModalOpen = false;
                }
                commitTextInput();
                return true;
            }
            ui.focusedTextField.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }

        boolean alt = Screen.hasAltDown() || (modifiers & GLFW.GLFW_MOD_ALT) != 0;
        boolean ctrl = !alt && (Screen.hasControlDown() || (modifiers & GLFW.GLFW_MOD_CONTROL) != 0);
        boolean shift = Screen.hasShiftDown() || (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;

        if (ctrl && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_COMMA, ",")) { // Ctrl+, : Settings
            openSettingsModal();
            return true;
        }
        if (isAnyModalOpen()) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        if (ctrl && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_Z, "z")) { // Ctrl+Z
            String undone = ui.undoManager.undoWithLabel();
            if (undone != null) ui.markGraphModified();
            ui.showToast(undone != null ? AmbianticaI18n.tr("gui.ambiantica.toast.undo", "Undo: %s", undone)
                    : AmbianticaI18n.tr("gui.ambiantica.toast.nothing_undo", "Nothing to undo"), UITheme.current().textMuted);
            return true;
        }
        if (ctrl && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_Y, "y")) { // Ctrl+Y
            String redone = ui.undoManager.redoWithLabel();
            if (redone != null) ui.markGraphModified();
            ui.showToast(redone != null ? AmbianticaI18n.tr("gui.ambiantica.toast.redo", "Redo: %s", redone)
                    : AmbianticaI18n.tr("gui.ambiantica.toast.nothing_redo", "Nothing to redo"), UITheme.current().textMuted);
            return true;
        }
        if (ctrl && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_D, "d")) { // Ctrl+D
            if (!ui.canvas.duplicateSelection().isEmpty()) ui.markGraphModified();
            return true;
        }
        if (shift && !ctrl && !alt && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_A, "a")) { // Shift+A
            openQuickAddAtCursorOrCenter();
            return true;
        }
        if (!ctrl && !alt && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_T, "t")) { // T: Toggle Library panel
            ui.leftPanelVisible = !ui.leftPanelVisible;
            ProjectManager.getInstance().setLeftPanelVisible(ui.leftPanelVisible);
            ProjectManager.getInstance().saveAutosave();
            return true;
        }
        if (!ctrl && !alt && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_N, "n")) { // N: Toggle Properties panel
            ui.rightPanelVisible = !ui.rightPanelVisible;
            ProjectManager.getInstance().setRightPanelVisible(ui.rightPanelVisible);
            ProjectManager.getInstance().saveAutosave();
            return true;
        }
        if (!ctrl && !alt && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_H, "h")) { // H: Collapse / Expand selected nodes (Blender style)
            if (ui.canvas.toggleCollapseSelection() > 0) ui.markGraphModified();
            return true;
        }
        if (!ctrl && !alt && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_F, "f")) { // F: Frame entire graph
            frameEntireGraph();
            return true;
        }
        if (!ctrl && !alt && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_L, "l")) { // L: Auto-Arrange graph cleanly
            arrangeGraphCleanly();
            return true;
        }
        if (!ctrl && !alt && isLogicalKey(keyCode, scanCode, GLFW.GLFW_KEY_M, "m")) { // M: Mute toggle
            if (ui.canvas.toggleMuteSelection() > 0) ui.markGraphModified();
            return true;
        }
        if (keyCode == 261 || keyCode == 259) { // Delete / Backspace
            if (ui.canvas.deleteSelectedNodes() > 0) ui.markGraphModified();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 32) ui.isSpaceDown = false;
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (ui.suppressQuickAddCharUntilMs > 0L) {
            long deadline = ui.suppressQuickAddCharUntilMs;
            ui.suppressQuickAddCharUntilMs = 0L;
            if (Character.toLowerCase(chr) == 'a' && System.currentTimeMillis() <= deadline) {
                return true;
            }
        }
        if (ui.activeNumericKey != null) {
            if ((Character.isDigit(chr) || chr == '.' || chr == ',' || chr == '-') && ui.activeNumericBuffer.length() < 12) {
                ui.activeNumericBuffer += chr;
            }
            return true;
        }
        if (ui.focusedTextField != null) {
            return ui.focusedTextField.charTyped(chr, modifiers);
        }
        if (!ui.isQuickAddOpen && !isAnyModalOpen() && !Screen.hasControlDown() && !Screen.hasAltDown()
                && (Screen.hasShiftDown() || (modifiers & GLFW.GLFW_MOD_SHIFT) != 0)
                && Character.toLowerCase(chr) == 'a') {
            openQuickAddAtCursorOrCenter();
            return true;
        }
        return super.charTyped(chr, modifiers);
    }

    /** Matches a GLFW key event against its OS keyboard-layout key name (e.g. AZERTY 'A' = keyCode Q), falling back to keyCode. */
    public static boolean matchesLogicalKey(String resolvedKeyName, int keyCode, int fallbackGlfwKey, String expectedName) {
        if (resolvedKeyName != null && !resolvedKeyName.isEmpty()) {
            return resolvedKeyName.equalsIgnoreCase(expectedName);
        }
        return keyCode == fallbackGlfwKey;
    }

    private static boolean isLogicalKey(int keyCode, int scanCode, int fallbackGlfwKey, String expectedName) {
        return matchesLogicalKey(GLFW.glfwGetKeyName(keyCode, scanCode), keyCode, fallbackGlfwKey, expectedName);
    }

    private boolean isAnyModalOpen() {
        return ui.isProjectModalOpen || ui.isExportModalOpen || ui.isGlslModalOpen
                || ui.isSettingsModalOpen || ui.isDebugModalOpen;
    }

    private void openQuickAddAtCursorOrCenter() {
        int leftW = ui.getLeftWidth(), rightW = ui.getRightWidth();
        int mx = ui.lastMouseX, my = ui.lastMouseY;
        boolean inCanvas = mx >= leftW && mx <= this.width - rightW && my >= ui.topBarHeight && my <= this.height;
        int sx = inCanvas ? mx : leftW + (this.width - leftW - rightW) / 2;
        int sy = inCanvas ? my : ui.topBarHeight + (this.height - ui.topBarHeight) / 2;
        ui.suppressQuickAddCharUntilMs = System.currentTimeMillis() + 80L;
        openQuickAdd(sx, sy);
    }

    // --- Actions & Compiler Integration ---

    private void updatePanelResize(double mouseX) {
        if (ui.resizingPanel == StudioUiContext.ResizingPanel.LEFT) {
            int otherW = ui.rightPanelVisible ? ui.getRightWidth() : 0;
            int maxAllowed = Math.max(ProjectManager.MIN_LEFT_PANEL_WIDTH,
                    Math.min(ProjectManager.MAX_LEFT_PANEL_WIDTH, this.width - otherW - ProjectManager.MIN_CANVAS_WIDTH));
            ui.leftPanelWidth = Math.max(ProjectManager.MIN_LEFT_PANEL_WIDTH,
                    Math.min(maxAllowed, (int) Math.round(mouseX)));
        } else if (ui.resizingPanel == StudioUiContext.ResizingPanel.RIGHT) {
            int otherW = ui.leftPanelVisible ? ui.getLeftWidth() : 0;
            int maxAllowed = Math.max(ProjectManager.MIN_RIGHT_PANEL_WIDTH,
                    Math.min(ProjectManager.MAX_RIGHT_PANEL_WIDTH, this.width - otherW - ProjectManager.MIN_CANVAS_WIDTH));
            ui.rightPanelWidth = Math.max(ProjectManager.MIN_RIGHT_PANEL_WIDTH,
                    Math.min(maxAllowed, (int) Math.round(this.width - mouseX)));
        }
    }

    void commitNumericInput() {
        if (ui.activeNumericKey != null && ui.activeNumericCommit != null) {
            try {
                float val = Float.parseFloat(ui.activeNumericBuffer.trim().replace(',', '.'));
                if (!Float.isNaN(val) && !Float.isInfinite(val)) {
                    ui.activeNumericCommit.accept(val);
                }
            } catch (NumberFormatException ignored) {
                ui.showToast("Invalid number format", UITheme.current().accentWarning);
            }
        }
        ui.activeNumericKey = null;
        ui.activeNumericBuffer = "";
        ui.activeNumericCommit = null;
    }

    void commitTextInput() {
        if (ui.focusedTextField == ui.optionNameField && ui.optionNameNodeId != null) {
            commitNodeStringProperty(ui.optionNameNodeId, "optionName", "Edit Option Name", ui.optionNameField.getTextValue().trim(), false);
        } else if (ui.focusedTextField == ui.irisMinField && ui.irisFieldsNodeId != null) {
            commitNodeStringProperty(ui.irisFieldsNodeId, "irisMin", "Edit Iris Min", ui.irisMinField.getTextValue().trim(), true);
        } else if (ui.focusedTextField == ui.irisMaxField && ui.irisFieldsNodeId != null) {
            commitNodeStringProperty(ui.irisFieldsNodeId, "irisMax", "Edit Iris Max", ui.irisMaxField.getTextValue().trim(), true);
        } else if (ui.focusedTextField == ui.irisStepField && ui.irisFieldsNodeId != null) {
            commitNodeStringProperty(ui.irisFieldsNodeId, "irisStep", "Edit Iris Step", ui.irisStepField.getTextValue().trim(), true);
        } else if (ui.focusedTextField == ui.irisChoicesField && ui.irisFieldsNodeId != null) {
            commitNodeStringProperty(ui.irisFieldsNodeId, "irisChoices", "Edit Iris Values", ui.irisChoicesField.getTextValue().trim(), false);
        } else if (ui.focusedTextField == ui.customColorExprField && ui.irisFieldsNodeId != null) {
            commitNodeStringProperty(ui.irisFieldsNodeId, "customColorExpr", "Edit GLSL Color Expr", ui.customColorExprField.getTextValue().trim(), false);
        } else if (ui.focusedTextField == ui.customFloatExprField && ui.irisFieldsNodeId != null) {
            commitNodeStringProperty(ui.irisFieldsNodeId, "customFloatExpr", "Edit GLSL Float Expr", ui.customFloatExprField.getTextValue().trim(), false);
        }
        ui.clearFocusedField();
    }

    private void commitNodeStringProperty(String nodeId, String propKey, String undoLabel, String rawVal, boolean numeric) {
        Node target = ui.graph.getNode(nodeId);
        if (target == null) return;
        String clean = rawVal;
        if (numeric && !clean.isEmpty()) {
            String normalized = clean.replace(',', '.');
            try {
                float v = Float.parseFloat(normalized);
                if (!Float.isFinite(v)) return;
                clean = normalized;
            } catch (NumberFormatException ignored) {
                ui.showToast("Invalid number format", UITheme.current().accentWarning);
                return;
            }
        }
        final String valueToSave = clean;
        if (!Objects.equals(valueToSave, target.getProperty(propKey, ""))) {
            ui.canvas.recordMutation(undoLabel, () -> target.setProperty(propKey, valueToSave));
            ui.markGraphModified();
        }
    }

    void frameEntireGraph() {
        int leftW = ui.leftPanelVisible ? ui.getRawLeftWidth() : 0;
        int rightW = ui.rightPanelVisible ? ui.getRawRightWidth() : 0;
        int vw = Math.max(100, this.width - leftW - rightW);
        int vh = Math.max(100, this.height - ui.topBarHeight);
        if (UITheme.currentAnimationPreset() == UITheme.AnimationPreset.OFF) {
            ui.canvas.frameGraph(leftW, ui.topBarHeight, vw, vh);
        } else {
            ui.canvas.animateFrameGraph(leftW, ui.topBarHeight, vw, vh);
        }
    }

    void arrangeGraphCleanly() {
        ui.canvas.autoArrangeGraph();
        frameEntireGraph();
        ProjectManager.getInstance().saveAutosave();
        ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.arranged", "Graph arranged cleanly [L]"),
                UITheme.current().accentPrimary);
    }

    void addNodeAtCenter(Node template) {
        int leftW = ui.getLeftWidth(), rightW = ui.getRightWidth();
        double cx = leftW + (this.width - leftW - rightW) * 0.5;
        double cy = ui.topBarHeight + (this.height - ui.topBarHeight) * 0.5;
        addNodeAtWorld(template,
                ui.canvas.screenToWorldX(cx) - template.getDisplayWidth() * 0.5,
                ui.canvas.screenToWorldY(cy) - template.getDisplayHeight() * 0.5);
    }

    void addNodeAtWorld(Node template, double worldX, double worldY) {
        NodeRegistry registry = NodeRegistry.getInstance();
        ui.canvas.recordMutation("Add " + template.getTitle(), () -> {
            Node newNode = registry.createNode(template.getTypeId(), "n_" + UUID.randomUUID().toString().substring(0, 6));
            newNode.setX(ui.canvas.snapCoord(worldX));
            newNode.setY(ui.canvas.snapCoord(worldY));
            ui.graph.addNode(newNode);
            ui.canvas.setSelectedNode(newNode);
        });
        ui.markGraphModified();
        ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.added", "Added node: %s", template.getTitle()), UITheme.current().accentPrimary);
    }

    void openQuickAdd(int sx, int sy) {
        commitNumericInput();
        commitTextInput();
        ui.isPresetDropdownOpen = false;
        ui.isDebugModalOpen = false;
        ui.closeOptionDropdown();
        ui.isQuickAddOpen = true;
        ui.quickAddScreenX = sx;
        ui.quickAddScreenY = sy;
        ui.quickAddWorldX = ui.canvas.screenToWorldX(sx);
        ui.quickAddWorldY = ui.canvas.screenToWorldY(sy);
        ui.quickAddSearchField.setTextValue("");
        ui.quickAddSelectedIdx = 0;
        ui.quickAddScrollY = 0.0;
        ui.quickAddScrollTarget = 0.0;
        ui.focusField(ui.quickAddSearchField);
    }

    void closeQuickAdd() {
        ui.isQuickAddOpen = false;
        ui.suppressQuickAddCharUntilMs = 0L;
        if (ui.focusedTextField == ui.quickAddSearchField) ui.clearFocusedField();
    }

    void openSettingsModal() {
        commitNumericInput();
        commitTextInput();
        ui.isProjectModalOpen = false;
        ui.isExportModalOpen = false;
        ui.isGlslModalOpen = false;
        ui.isDebugModalOpen = false;
        ui.isPresetDropdownOpen = false;
        ui.isQuickAddOpen = false;
        ui.settingsModalScrollY = 0.0;
        ui.settingsScrollTarget = 0.0;
        ui.isSettingsModalOpen = !ui.isSettingsModalOpen;
    }

    void openExportModal() {
        ui.isPresetDropdownOpen = false;
        ui.isProjectModalOpen = false;
        ui.isGlslModalOpen = false;
        ui.isSettingsModalOpen = false;
        ui.isDebugModalOpen = false;
        String cur = ProjectManager.getInstance().getCurrentProjectName();
        if (ui.exportNameField.getTextValue().isBlank() && cur != null && !cur.isBlank()) {
            ui.exportNameField.setTextValue(ProjectManager.getInstance().sanitizeFileName(cur));
        }
        ui.lastCompilationResult = ui.compiler.compile(ui.graph, ui.exportNameField.getTextValue(), ui.isolatedPreviewNodeId);
        ui.isExportModalOpen = true;
        ui.focusField(ui.exportNameField);
    }

    void openGlslDiagnosticsModal() {
        ui.isProjectModalOpen = false;
        ui.isExportModalOpen = false;
        ui.isSettingsModalOpen = false;
        ui.isDebugModalOpen = false;
        ui.isPresetDropdownOpen = false;
        if (ui.lastCompilationResult == null || ui.shaderDirty) {
            ui.lastCompilationResult = ui.compiler.compile(ui.graph, "Ambiantica-Live", ui.isolatedPreviewNodeId);
        }
        ui.glslModalScrollY = 0.0;
        ui.glslScrollTarget = 0.0;
        ui.isGlslModalOpen = true;
    }

    void openDebugModal() {
        commitNumericInput();
        commitTextInput();
        ui.isProjectModalOpen = false;
        ui.isExportModalOpen = false;
        ui.isSettingsModalOpen = false;
        ui.isGlslModalOpen = false;
        ui.isPresetDropdownOpen = false;
        ui.isQuickAddOpen = false;
        ui.closeOptionDropdown();
        if (ui.lastCompilationResult == null || ui.shaderDirty) {
            ui.lastCompilationResult = ui.compiler.compile(ui.graph, "Ambiantica-Live", ui.isolatedPreviewNodeId);
        }
        ui.debugModalScrollY = 0.0;
        ui.debugScrollTarget = 0.0;
        ui.isDebugModalOpen = true;
        ui.focusField(ui.bugTitleField);
    }

    void submitCurrentBugReport() {
        UITheme.StudioTheme theme = UITheme.current();
        BugReportManager.CapturedContext ctx = StudioBugCollector.collectContext(ui, this.width, this.height);
        BugReportManager.BugEntry entry = BugReportManager.getInstance().addBug(
                ui.bugTitleField.getTextValue(),
                ui.bugDescField.getTextValue(),
                ui.bugCategory,
                ui.bugSeverity,
                ui.bugIncludeGraph,
                ui.bugIncludeDiagnostics,
                ctx
        );
        ui.bugTitleField.setTextValue("");
        ui.bugDescField.setTextValue("");
        ui.debugModalScrollY = 0.0;
        ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.bug_added",
                "Bug recorded: %s (auto-captured state)", entry.id), theme.accentSuccess);
    }

    void exportBugReport(boolean asJson) {
        UITheme.StudioTheme theme = UITheme.current();
        try {
            BugReportManager.EnvironmentInfo env = StudioBugCollector.collectEnvironment();
            BugReportManager mgr = BugReportManager.getInstance();
            BugReportManager.ExportResult res = asJson ? mgr.exportJson(env) : mgr.exportText(env);
            String absPath = res.latestFile().toAbsolutePath().normalize().toString();
            String displayPath = StudioBugCollector.formatDisplayPath(res.latestFile());
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.keyboard != null) {
                mc.keyboard.setClipboard(absPath);
            }
            ui.lastBugExportNotice = "Saved: " + displayPath;
            ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.bug_exported",
                    "Bug report exported (%s): %s (path copied!)", res.format(), displayPath), theme.accentSuccess);
        } catch (IOException e) {
            ui.showToast("Bug export error: " + e.getMessage(), theme.accentDanger);
        }
    }

    void copyBugReportToClipboard() {
        String txt = BugReportManager.getInstance().buildTextReport(StudioBugCollector.collectEnvironment());
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.keyboard != null) {
            mc.keyboard.setClipboard(txt);
        }
        ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.bug_copied",
                "Full bug report copied to clipboard"), UITheme.current().accentSuccess);
    }

    void toggleIsolatePreview(String nodeId) {
        ui.isolatedPreviewNodeId = Objects.equals(ui.isolatedPreviewNodeId, nodeId) ? null : nodeId;
        ui.shaderDirty = true;
        compileAndLiveReload();
    }

    public void compileAndLiveReload() {
        ui.pendingAutoReloadAt = 0;
        UITheme.StudioTheme theme = UITheme.current();
        ShaderCompiler.CompilationResult result = ui.compiler.compile(ui.graph, "Ambiantica-Live", ui.isolatedPreviewNodeId);
        ui.lastCompilationResult = result;
        if (result.isSuccess()) {
            try {
                Path runDir = MinecraftClient.getInstance().runDirectory.toPath();
                Path shaderDir = runDir.resolve("shaderpacks").resolve("Ambiantica-Live");
                result.getShaderPack().exportToDirectory(shaderDir);

                IrisReloader.ReloadReport report = IrisReloader.reloadShadersDetailed("Ambiantica-Live");
                ui.lastReloadReport = report;
                ui.shaderDirty = false;

                String prefix = ui.isolatedPreviewNodeId != null ? AmbianticaI18n.tr("gui.ambiantica.toast.preview_prefix", "Preview: ") : "";
                if (report.success()) {
                    ui.showToast(prefix + AmbianticaI18n.tr("gui.ambiantica.toast.iris_ok", "Shaderpack active in Iris"), theme.accentSuccess);
                } else if (report.irisDetected()) {
                    ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.iris_error", "Iris reported a problem. See GLSL, Diagnostics tab"), theme.accentDanger);
                } else {
                    ui.showToast(prefix + AmbianticaI18n.tr("gui.ambiantica.toast.iris_missing", "Written to shaderpacks/%s (Iris is not installed)", "Ambiantica-Live"), theme.accentWarning);
                }
                ProjectManager.getInstance().saveAutosave();
            } catch (IOException e) {
                ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.write_failed", "Could not write the shaderpack: %s", e.getMessage()), theme.accentDanger);
            }
        } else {
            String err = result.getErrors().isEmpty() ? AmbianticaI18n.tr("gui.ambiantica.toast.unknown_error", "unknown error") : result.getErrors().get(0);
            ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.compile_failed", "Compilation error: %s", err), theme.accentDanger);
        }
    }

    public void exportShaderPackNamed(String rawName) {
        UITheme.StudioTheme theme = UITheme.current();
        String cleanName = ProjectManager.getInstance().sanitizeFileName(rawName);
        ShaderCompiler.CompilationResult result = ui.compiler.compile(ui.graph, cleanName, null);
        if (result.isSuccess()) {
            try {
                Path runDir = MinecraftClient.getInstance().runDirectory.toPath();
                Path zipPath = runDir.resolve("shaderpacks").resolve(cleanName + ".zip");
                result.getShaderPack().exportToZip(zipPath);
                ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.exported", "Exported to .minecraft/shaderpacks/%s.zip", cleanName),
                        theme.accentSuccess);
            } catch (IOException e) {
                ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.export_failed", "Export failed: %s", e.getMessage()), theme.accentDanger);
            }
        } else {
            ui.showToast("Cannot export invalid shader!", theme.accentDanger);
        }
    }

    void loadPreset(String presetId) {
        NodeGraph newGraph = PresetLibrary.createPresetGraph(presetId);
        applyGraphContents(newGraph, "Preset " + presetId);
        ui.showToast(AmbianticaI18n.tr("gui.ambiantica.toast.preset_loaded", "Loaded preset: %s", presetId),
                UITheme.current().accentPrimary);
    }

    void createFreshEmptyGraph() {
        NodeGraph empty = new NodeGraph();
        NodeRegistry reg = NodeRegistry.getInstance();
        Node tex = reg.createNode("input_texture", "n_tex");
        tex.setX(120); tex.setY(180);
        Node out = reg.createNode("output_master", "n_out");
        out.setX(460); out.setY(180);
        empty.addNode(tex);
        empty.addNode(out);
        empty.connect("n_tex", "rgba", "n_out", "color");
        ProjectManager.getInstance().setCurrentProjectName("Untitled");
        ui.projectNameField.setTextValue("MonShader");
        applyGraphContents(empty, "New Empty Project");
    }

    void applyGraphContents(NodeGraph newGraph, String undoLabel) {
        ui.isolatedPreviewNodeId = null;
        ui.canvas.recordMutation(undoLabel, () -> {
            ui.graph.clear();
            for (Node n : newGraph.getNodes()) ui.graph.addNode(n);
            ui.graph.setMasterOutputNodeId(newGraph.getMasterOutputNodeId());
            for (Connection c : newGraph.getConnections()) {
                ui.graph.connect(c.getFromNodeId(), c.getFromPinId(), c.getToNodeId(), c.getToPinId());
            }
            nodeWidgetCache.clear();
            ui.canvas.clearSelection();
            frameEntireGraph();
        });
        ProjectManager.getInstance().saveAutosave();
        ui.shaderDirty = true;
        if (ProjectManager.getInstance().isAutoReloadEnabled()) {
            ui.pendingAutoReloadAt = System.currentTimeMillis() + 100L;
        }
    }

    String buildGlslTabContent(String tab) {
        if ("Diagnostics".equals(tab)) {
            StringBuilder sb = new StringBuilder();
            sb.append("=== Ambiantica Compiler Status ===\n");
            if (ui.isolatedPreviewNodeId != null) {
                sb.append("ISOLATE PREVIEW ACTIVE ON NODE: ").append(ui.isolatedPreviewNodeId).append("\n");
            }
            if (ui.lastCompilationResult == null) {
                sb.append("Not compiled yet.\n");
            } else {
                sb.append("Success: ").append(ui.lastCompilationResult.isSuccess()).append("\n");
                sb.append("Errors: ").append(ui.lastCompilationResult.getErrors().size()).append("\n");
                for (String err : ui.lastCompilationResult.getErrors()) sb.append("  ERROR: ").append(err).append("\n");
                sb.append("Warnings: ").append(ui.lastCompilationResult.getWarnings().size()).append("\n");
                for (String warn : ui.lastCompilationResult.getWarnings()) sb.append("  WARN: ").append(warn).append("\n");
                if (ui.lastCompilationResult.getShaderPack() != null) {
                    sb.append("Generated Files (").append(ui.lastCompilationResult.getShaderPack().getFiles().size()).append("):\n");
                    for (String f : ui.lastCompilationResult.getShaderPack().getFiles().keySet()) {
                        sb.append("  - ").append(f).append("\n");
                    }
                }
            }
            sb.append("\n=== Iris Live Pipeline Status ===\n");
            if (ui.lastReloadReport == null) {
                sb.append("Press 'Live Reload' or F5 to load into Iris and check runtime OpenGL status.\n");
            } else {
                sb.append("Iris Installed: ").append(ui.lastReloadReport.irisDetected()).append("\n");
                sb.append("Pipeline OK: ").append(ui.lastReloadReport.success()).append("\n");
                sb.append("Summary: ").append(ui.lastReloadReport.summary()).append("\n");
                if (!ui.lastReloadReport.details().isBlank()) {
                    sb.append("\nDetails / Log Tail:\n").append(ui.lastReloadReport.details()).append("\n");
                }
            }
            return sb.toString();
        }
        if (ui.lastCompilationResult != null && ui.lastCompilationResult.getShaderPack() != null) {
            String content = ui.lastCompilationResult.getShaderPack().getFile(tab);
            if (content != null) return content;
        }
        return "// No content";
    }
}
