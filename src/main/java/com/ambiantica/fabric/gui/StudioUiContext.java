package com.ambiantica.fabric.gui;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.debug.BugReportManager;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.fabric.IrisReloader;
import com.ambiantica.ui.*;
import com.ambiantica.ui.widget.BlenderTextFieldWidget;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.*;
import java.util.function.Consumer;

/**
 * Pooled interaction state, widget instances, and cached text/documentation layouts shared
 * across {@link NodeEditorScreen}, {@link StudioPanelsView}, and {@link StudioModalsView}
 * to keep {@code render()} allocation-free after initial warmup.
 */
final class StudioUiContext {

    static final class ClickSlot {
        int x, y, w, h;
        Runnable action;

        void set(int x, int y, int w, int h, Runnable action) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.action = action;
        }

        boolean hit(double mx, double my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    static final class SliderSlot {
        int trackX, trackY, trackW, trackH;
        float min, max, curVal;
        Consumer<Float> onUpdate;

        void set(int trackX, int trackY, int trackW, int trackH, float min, float max, float curVal, Consumer<Float> onUpdate) {
            this.trackX = trackX;
            this.trackY = trackY;
            this.trackW = trackW;
            this.trackH = trackH;
            this.min = min;
            this.max = max;
            this.curVal = curVal;
            this.onUpdate = onUpdate;
        }

        boolean hit(double mx, double my) {
            return mx >= trackX && mx <= trackX + trackW && my >= trackY && my <= trackY + trackH;
        }
    }

    static final class ClickPool {
        private final List<ClickSlot> backing = new ArrayList<>(64);
        private int count = 0;

        void reset() {
            count = 0;
        }

        void add(int x, int y, int w, int h, Runnable action) {
            if (w <= 0 || h <= 0 || action == null) return;
            if (count >= backing.size()) {
                backing.add(new ClickSlot());
            }
            backing.get(count++).set(x, y, w, h, action);
        }

        boolean dispatch(double mx, double my) {
            for (int i = count - 1; i >= 0; i--) {
                ClickSlot slot = backing.get(i);
                if (slot.hit(mx, my)) {
                    slot.action.run();
                    return true;
                }
            }
            return false;
        }
    }

    static final class SliderPool {
        private final List<SliderSlot> backing = new ArrayList<>(24);
        private int count = 0;

        void reset() {
            count = 0;
        }

        void add(int x, int y, int w, int h, float min, float max, float curVal, Consumer<Float> onUpdate) {
            if (w <= 0 || h <= 0 || onUpdate == null) return;
            if (count >= backing.size()) {
                backing.add(new SliderSlot());
            }
            backing.get(count++).set(x, y, w, h, min, max, curVal, onUpdate);
        }

        SliderSlot hit(double mx, double my) {
            for (int i = count - 1; i >= 0; i--) {
                SliderSlot slot = backing.get(i);
                if (slot.hit(mx, my)) return slot;
            }
            return null;
        }
    }

    static final class CachedDocLayout {
        final List<Text> descLines;
        final List<Text> tipLines;
        final int bodyHeight;

        CachedDocLayout(List<Text> descLines, List<Text> tipLines, int bodyHeight) {
            this.descLines = descLines;
            this.tipLines = tipLines;
            this.bodyHeight = bodyHeight;
        }
    }

    // Pools
    final ClickPool toolbarClicks = new ClickPool();
    final ClickPool leftPanelClicks = new ClickPool();
    final ClickPool inspectorClicks = new ClickPool();
    final ClickPool modalClicks = new ClickPool();
    final ClickPool dropdownClicks = new ClickPool();
    final SliderPool inspectorSliders = new SliderPool();
    final SliderPool modalSliders = new SliderPool();

    SliderSlot activeSlider = null;
    SliderSlot activeModalSlider = null;
    String sliderStartSnapshot = null;

    // Studio state & geometry
    final NodeGraph graph;
    final UndoRedoManager undoManager;
    final NodeGraphCanvas canvas;
    final ShaderCompiler compiler = new ShaderCompiler();
    final NodeEditorScreen screen;

    enum ResizingPanel {
        NONE, LEFT, RIGHT
    }

    static final int SPLITTER_GRAB_INNER = 2;
    static final int SPLITTER_GRAB_OUTER = 5;

    final int topBarHeight = 38;
    int leftPanelWidth = ProjectManager.DEFAULT_LEFT_PANEL_WIDTH;
    int rightPanelWidth = ProjectManager.DEFAULT_RIGHT_PANEL_WIDTH;
    boolean leftPanelVisible = true;
    boolean rightPanelVisible = true;
    int lastScreenWidth = 1280;
    ResizingPanel resizingPanel = ResizingPanel.NONE;

    double leftPanelScrollY = 0.0, maxLeftScroll = 0.0;
    double rightPanelScrollY = 0.0, maxRightScroll = 0.0;
    int lastRightContentHeight = 200;
    String lastSelectedNodeId = null;

    boolean isRotatingCamera = false;
    boolean rightClickPending = false;
    double rightClickStartX, rightClickStartY;
    boolean isSpaceDown = false;
    boolean isDraggingMinimap = false;
    String isolatedPreviewNodeId = null;

    // Collapsible library + hierarchical context menu + beginner docs
    final Set<NodeCategory> collapsedCategories = EnumSet.noneOf(NodeCategory.class);
    final Set<NodeCategory> menuCollapsedCategories = EnumSet.noneOf(NodeCategory.class);
    Node hoveredPaletteNode = null;
    int hoveredPaletteAnchorX = 0, hoveredPaletteAnchorY = 0;
    boolean hoveredPaletteAlignLeft = false;
    boolean showInspectorGuide = true;

    // Custom Blender widgets for text inputs (zero vanilla EditBox)
    final BlenderTextFieldWidget leftSearchField;
    final BlenderTextFieldWidget quickAddSearchField;
    final BlenderTextFieldWidget projectNameField;
    final BlenderTextFieldWidget exportNameField;
    final BlenderTextFieldWidget optionNameField;
    final BlenderTextFieldWidget irisMinField;
    final BlenderTextFieldWidget irisMaxField;
    final BlenderTextFieldWidget irisStepField;
    final BlenderTextFieldWidget irisChoicesField;
    final BlenderTextFieldWidget customColorExprField;
    final BlenderTextFieldWidget customFloatExprField;
    final BlenderTextFieldWidget bugTitleField;
    final BlenderTextFieldWidget bugDescField;
    BlenderTextFieldWidget focusedTextField = null;
    String optionNameNodeId = null;
    String irisFieldsNodeId = null;

    // Quick-Add hierarchical context menu
    boolean isQuickAddOpen = false;
    int quickAddScreenX, quickAddScreenY;
    double quickAddWorldX, quickAddWorldY;
    int quickAddSelectedIdx = 0;
    double quickAddScrollY = 0.0;
    double maxQuickAddScroll = 0.0;
    long suppressQuickAddCharUntilMs = 0L;
    int lastMouseX = -1, lastMouseY = -1;
    final List<Node> quickAddMatches = new ArrayList<>(64);

    // Inline numeric editor for sliders
    String activeNumericKey = null;
    String activeNumericBuffer = "";
    Consumer<Float> activeNumericCommit = null;

    // Animation & smooth scroll targets
    final UiAnimator animator = new UiAnimator();
    float leftPanelSlide = 1.0f;
    float rightPanelSlide = 1.0f;
    double leftScrollTarget = 0.0, rightScrollTarget = 0.0;
    double quickAddScrollTarget = 0.0, presetScrollTarget = 0.0, optionScrollTarget = 0.0;
    double glslScrollTarget = 0.0, projectScrollTarget = 0.0, settingsScrollTarget = 0.0, debugScrollTarget = 0.0;
    int settingsTab = 0; // 0: Appearance, 1: Editor & Motion, 2: Compiler & Shortcuts
    float modalAnimProgress = 1.0f;
    float quickAddAnimProgress = 1.0f;
    float dropdownAnimProgress = 1.0f;
    float tooltipAnimProgress = 0.0f;
    String lastTooltipNodeKey = null;
    private boolean prevAnyModalOpen = false;
    private boolean prevQuickAddOpen = false;
    private boolean prevDropdownOpen = false;

    // Modals & Dropdowns
    boolean isPresetDropdownOpen = false;
    double presetDropdownScrollY = 0.0;
    double maxPresetDropdownScroll = 0.0;
    boolean isOptionDropdownOpen = false;
    Node dropdownNode = null;
    String dropdownPropKey = null;
    String dropdownUndoLabel = null;
    String[] dropdownValues = null;
    String[] dropdownLabels = null;
    int dropdownAnchorX, dropdownAnchorY, dropdownMinW;
    double optionDropdownScrollY = 0.0;
    double maxOptionDropdownScroll = 0.0;
    boolean isGlslModalOpen = false;
    boolean isProjectModalOpen = false;
    boolean isExportModalOpen = false;
    boolean isSettingsModalOpen = false;
    boolean isDebugModalOpen = false;
    String selectedGlslTab = "Diagnostics";
    double glslModalScrollY = 0.0, maxGlslModalScroll = 0.0;
    double projectModalScrollY = 0.0, maxProjectModalScroll = 0.0;
    double settingsModalScrollY = 0.0, maxSettingsModalScroll = 0.0;
    double debugModalScrollY = 0.0, maxDebugModalScroll = 0.0;
    BugReportManager.BugCategory bugCategory = BugReportManager.BugCategory.VISUAL_UI;
    BugReportManager.BugSeverity bugSeverity = BugReportManager.BugSeverity.HIGH;
    boolean bugIncludeGraph = true;
    boolean bugIncludeDiagnostics = true;
    String lastBugExportNotice = null;

    // Live diagnostics & toast
    long pendingAutoReloadAt = 0L;
    boolean shaderDirty = false;
    ShaderCompiler.CompilationResult lastCompilationResult = null;
    IrisReloader.ReloadReport lastReloadReport = null;
    Text statusToastText = AmbianticaI18n.studioLiteral("Ready");
    int statusColor = UITheme.TEXT_MUTED;
    long statusMessageTime = 0L;

    // Reusable buffers/caches to eliminate render() heap churn
    final Map<String, CachedDocLayout> docLayoutCache = new HashMap<>();
    final Map<NodeCategory, List<Node>> filteredLibraryCache = new EnumMap<>(NodeCategory.class);
    int lastZoomReadoutPercent = -1;
    Text cachedZoomText = Text.empty();
    String lastGlslTabKey = null;
    boolean lastGlslDirtyFlag = true;
    ShaderCompiler.CompilationResult lastGlslResultRef = null;
    IrisReloader.ReloadReport lastGlslReloadRef = null;
    int lastGlslModalWidth = -1;
    String[] cachedGlslLines = new String[0];
    Text[] cachedGlslLineTexts = new Text[0];

    StudioUiContext(NodeEditorScreen screen, NodeGraph graph, UndoRedoManager undoManager, NodeGraphCanvas canvas) {
        this.screen = screen;
        this.graph = graph;
        this.undoManager = undoManager;
        this.canvas = canvas;

        ProjectManager pm = ProjectManager.getInstance();
        this.leftPanelWidth = pm.getLeftPanelWidth();
        this.rightPanelWidth = pm.getRightPanelWidth();
        this.leftPanelVisible = pm.isLeftPanelVisible();
        this.rightPanelVisible = pm.isRightPanelVisible();
        this.leftPanelSlide = this.leftPanelVisible ? 1.0f : 0.0f;
        this.rightPanelSlide = this.rightPanelVisible ? 1.0f : 0.0f;

        this.leftSearchField = new BlenderTextFieldWidget(0, 0, 180, 19,
                AmbianticaI18n.text("gui.ambiantica.search_placeholder", "Search nodes..."));
        this.leftSearchField.setMaxLength(32);
        this.leftSearchField.setOnChange(s -> {
            leftPanelScrollY = 0.0;
            leftScrollTarget = 0.0;
        });

        this.quickAddSearchField = new BlenderTextFieldWidget(0, 0, 200, 19,
                AmbianticaI18n.text("gui.ambiantica.search_placeholder", "Search nodes..."));
        this.quickAddSearchField.setMaxLength(32);
        this.quickAddSearchField.setOnChange(s -> {
            quickAddSelectedIdx = 0;
            quickAddScrollY = 0.0;
            quickAddScrollTarget = 0.0;
        });

        this.projectNameField = new BlenderTextFieldWidget(0, 0, 240, 21,
                AmbianticaI18n.studioLiteral("Project Name"));
        this.projectNameField.setTextValue("MonShader");

        this.exportNameField = new BlenderTextFieldWidget(0, 0, 320, 21,
                AmbianticaI18n.studioLiteral("Ambiantica-Custom"));
        this.exportNameField.setTextValue("Ambiantica-Custom");

        this.optionNameField = new BlenderTextFieldWidget(0, 0, 220, 19,
                AmbianticaI18n.studioLiteral("Option Label"));
        this.optionNameField.setMaxLength(32);

        this.irisMinField = new BlenderTextFieldWidget(0, 0, 66, 19, AmbianticaI18n.studioLiteral("Auto"));
        this.irisMinField.setMaxLength(12);
        this.irisMaxField = new BlenderTextFieldWidget(0, 0, 66, 19, AmbianticaI18n.studioLiteral("Auto"));
        this.irisMaxField.setMaxLength(12);
        this.irisStepField = new BlenderTextFieldWidget(0, 0, 66, 19, AmbianticaI18n.studioLiteral("Auto"));
        this.irisStepField.setMaxLength(12);
        this.irisChoicesField = new BlenderTextFieldWidget(0, 0, 220, 19, AmbianticaI18n.studioLiteral("0.5 1.0 1.5 2.0"));
        this.irisChoicesField.setMaxLength(96);

        this.customColorExprField = new BlenderTextFieldWidget(0, 0, 220, 19, AmbianticaI18n.studioLiteral("vec4(col.rgb, col.a)"));
        this.customColorExprField.setMaxLength(160);
        this.customFloatExprField = new BlenderTextFieldWidget(0, 0, 220, 19, AmbianticaI18n.studioLiteral("a * 0.5 + b"));
        this.customFloatExprField.setMaxLength(160);

        this.bugTitleField = new BlenderTextFieldWidget(0, 0, 320, 20,
                AmbianticaI18n.text("gui.ambiantica.bug.title_ph", "Short bug title (optional)..."));
        this.bugTitleField.setMaxLength(120);
        this.bugDescField = new BlenderTextFieldWidget(0, 0, 420, 46,
                AmbianticaI18n.text("gui.ambiantica.bug.desc_ph", "Describe what happened / steps to reproduce (Ctrl+V paste)..."));
        this.bugDescField.setMaxLength(800);
        this.bugDescField.setMultiline(true);
    }

    void stepAnimations() {
        float speedScale = UITheme.currentAnimationPreset().speedScale;
        animator.beginFrame(speedScale);
        float dt = animator.getDt();
        canvas.stepCameraAnimation(dt, speedScale);

        float leftTarget = leftPanelVisible ? 1.0f : 0.0f;
        float rightTarget = rightPanelVisible ? 1.0f : 0.0f;
        if (speedScale <= 0.001f || resizingPanel != ResizingPanel.NONE) {
            leftPanelSlide = leftTarget;
            rightPanelSlide = rightTarget;
        } else {
            leftPanelSlide = UiAnimator.stepTowards(leftPanelSlide, leftTarget, 18.0f * speedScale, dt);
            rightPanelSlide = UiAnimator.stepTowards(rightPanelSlide, rightTarget, 18.0f * speedScale, dt);
        }

        // Smooth scroll damping across panels & modals
        double scrollSpeed = 22.0 * speedScale;
        leftPanelScrollY = dampScroll(leftPanelScrollY, leftScrollTarget, maxLeftScroll, scrollSpeed, dt);
        rightPanelScrollY = dampScroll(rightPanelScrollY, rightScrollTarget, maxRightScroll, scrollSpeed, dt);
        quickAddScrollY = dampScroll(quickAddScrollY, quickAddScrollTarget, maxQuickAddScroll, scrollSpeed, dt);
        presetDropdownScrollY = dampScroll(presetDropdownScrollY, presetScrollTarget, maxPresetDropdownScroll, scrollSpeed, dt);
        optionDropdownScrollY = dampScroll(optionDropdownScrollY, optionScrollTarget, maxOptionDropdownScroll, scrollSpeed, dt);
        glslModalScrollY = dampScroll(glslModalScrollY, glslScrollTarget, maxGlslModalScroll, scrollSpeed, dt);
        projectModalScrollY = dampScroll(projectModalScrollY, projectScrollTarget, maxProjectModalScroll, scrollSpeed, dt);
        settingsModalScrollY = dampScroll(settingsModalScrollY, settingsScrollTarget, maxSettingsModalScroll, scrollSpeed, dt);
        debugModalScrollY = dampScroll(debugModalScrollY, debugScrollTarget, maxDebugModalScroll, scrollSpeed, dt);

        leftScrollTarget = Math.max(0.0, Math.min(maxLeftScroll, leftScrollTarget));
        rightScrollTarget = Math.max(0.0, Math.min(maxRightScroll, rightScrollTarget));
        quickAddScrollTarget = Math.max(0.0, Math.min(maxQuickAddScroll, quickAddScrollTarget));
        presetScrollTarget = Math.max(0.0, Math.min(maxPresetDropdownScroll, presetScrollTarget));
        optionScrollTarget = Math.max(0.0, Math.min(maxOptionDropdownScroll, optionScrollTarget));
        glslScrollTarget = Math.max(0.0, Math.min(maxGlslModalScroll, glslScrollTarget));
        projectScrollTarget = Math.max(0.0, Math.min(maxProjectModalScroll, projectScrollTarget));
        settingsScrollTarget = Math.max(0.0, Math.min(maxSettingsModalScroll, settingsScrollTarget));
        debugScrollTarget = Math.max(0.0, Math.min(maxDebugModalScroll, debugScrollTarget));

        boolean anyModal = isSettingsModalOpen || isProjectModalOpen || isExportModalOpen || isGlslModalOpen || isDebugModalOpen;
        if (anyModal && !prevAnyModalOpen) modalAnimProgress = 0.0f;
        prevAnyModalOpen = anyModal;
        modalAnimProgress = anyModal ? dampOpen(modalAnimProgress, 1.0f, 18.0f * speedScale, dt) : 0.0f;

        if (isQuickAddOpen && !prevQuickAddOpen) quickAddAnimProgress = 0.0f;
        prevQuickAddOpen = isQuickAddOpen;
        quickAddAnimProgress = isQuickAddOpen ? dampOpen(quickAddAnimProgress, 1.0f, 20.0f * speedScale, dt) : 0.0f;

        boolean anyDropdown = isPresetDropdownOpen || isOptionDropdownOpen;
        if (anyDropdown && !prevDropdownOpen) dropdownAnimProgress = 0.0f;
        prevDropdownOpen = anyDropdown;
        dropdownAnimProgress = anyDropdown ? dampOpen(dropdownAnimProgress, 1.0f, 22.0f * speedScale, dt) : 0.0f;

        String hoverKey = hoveredPaletteNode != null ? hoveredPaletteNode.getTypeId() : null;
        if (hoverKey == null) {
            tooltipAnimProgress = 0.0f;
            lastTooltipNodeKey = null;
        } else {
            if (!Objects.equals(hoverKey, lastTooltipNodeKey)) {
                lastTooltipNodeKey = hoverKey;
                tooltipAnimProgress = 0.0f;
            }
            tooltipAnimProgress = dampOpen(tooltipAnimProgress, 1.0f, 18.0f * speedScale, dt);
        }
    }

    private static float dampOpen(float cur, float target, float speed, float dt) {
        return speed <= 0.001f ? target : UiAnimator.stepTowards(cur, target, speed, dt);
    }

    private static double dampScroll(double cur, double target, double maxScroll, double speed, float dt) {
        double clampedTarget = Math.max(0.0, Math.min(maxScroll, target));
        if (speed <= 0.001) return clampedTarget;
        double next = UiAnimator.stepTowards(cur, clampedTarget, speed, dt);
        return Math.max(0.0, Math.min(maxScroll, next));
    }

    int getRawLeftWidth() {
        int minRight = rightPanelVisible ? Math.min(rightPanelWidth, ProjectManager.MIN_RIGHT_PANEL_WIDTH) : 0;
        int maxAllowed = Math.max(ProjectManager.MIN_LEFT_PANEL_WIDTH, lastScreenWidth - minRight - ProjectManager.MIN_CANVAS_WIDTH);
        return Math.max(ProjectManager.MIN_LEFT_PANEL_WIDTH,
                Math.min(Math.min(ProjectManager.MAX_LEFT_PANEL_WIDTH, maxAllowed), leftPanelWidth));
    }

    int getRawRightWidth() {
        int activeLeft = leftPanelVisible ? getRawLeftWidth() : 0;
        int maxAllowed = Math.max(ProjectManager.MIN_RIGHT_PANEL_WIDTH, lastScreenWidth - activeLeft - ProjectManager.MIN_CANVAS_WIDTH);
        return Math.max(ProjectManager.MIN_RIGHT_PANEL_WIDTH,
                Math.min(Math.min(ProjectManager.MAX_RIGHT_PANEL_WIDTH, maxAllowed), rightPanelWidth));
    }

    int getLeftWidth() {
        if (leftPanelSlide <= 0.005f) return 0;
        float eased = UiAnimator.easeOutCubic(leftPanelSlide);
        return Math.max(0, Math.round(getRawLeftWidth() * eased));
    }

    int getRightWidth() {
        if (rightPanelSlide <= 0.005f) return 0;
        float eased = UiAnimator.easeOutCubic(rightPanelSlide);
        return Math.max(0, Math.round(getRawRightWidth() * eased));
    }

    boolean isAnyOverlayOpen() {
        return isQuickAddOpen || isPresetDropdownOpen || isOptionDropdownOpen
                || isSettingsModalOpen || isProjectModalOpen || isExportModalOpen
                || isGlslModalOpen || isDebugModalOpen;
    }

    boolean isHoveringLeftSplitter(double mx, double my) {
        if (!leftPanelVisible || my <= topBarHeight) return false;
        int lw = getLeftWidth();
        return mx >= lw - SPLITTER_GRAB_INNER && mx <= lw + SPLITTER_GRAB_OUTER;
    }

    boolean isHoveringRightSplitter(double mx, double my, int screenW) {
        if (!rightPanelVisible || my <= topBarHeight) return false;
        int rx = screenW - getRightWidth();
        return mx >= rx - SPLITTER_GRAB_OUTER && mx <= rx + SPLITTER_GRAB_INNER;
    }

    void focusField(BlenderTextFieldWidget field) {
        if (focusedTextField != null && focusedTextField != field) {
            focusedTextField.setFocusedState(false);
        }
        focusedTextField = field;
        if (field != null) {
            field.setFocusedState(true);
        }
    }

    void clearFocusedField() {
        focusField(null);
    }

    void openOptionDropdown(Node node, String propKey, String undoLabel,
                            String[] values, String[] labels,
                            int anchorX, int anchorY, int minW) {
        if (node == null || values == null || labels == null || values.length == 0) return;
        this.isPresetDropdownOpen = false;
        this.isQuickAddOpen = false;
        this.dropdownNode = node;
        this.dropdownPropKey = propKey;
        this.dropdownUndoLabel = undoLabel;
        this.dropdownValues = values;
        this.dropdownLabels = labels;
        this.dropdownAnchorX = anchorX;
        this.dropdownAnchorY = anchorY;
        this.dropdownMinW = Math.max(120, minW);
        this.optionDropdownScrollY = 0.0;
        this.optionScrollTarget = 0.0;
        this.maxOptionDropdownScroll = 0.0;
        this.isOptionDropdownOpen = true;
    }

    void closeOptionDropdown() {
        this.isOptionDropdownOpen = false;
        this.dropdownNode = null;
        this.dropdownValues = null;
        this.dropdownLabels = null;
    }

    void markGraphModified() {
        shaderDirty = true;
        if (isolatedPreviewNodeId != null && graph.getNode(isolatedPreviewNodeId) == null) {
            isolatedPreviewNodeId = null;
        }
        ProjectManager.getInstance().saveAutosave();
        if (ProjectManager.getInstance().isAutoReloadEnabled()) {
            pendingAutoReloadAt = System.currentTimeMillis() + 350L;
        }
    }

    void showToast(String message, int color) {
        this.statusToastText = AmbianticaI18n.studioLiteral(message);
        this.statusColor = color;
        this.statusMessageTime = System.currentTimeMillis();
    }

    CachedDocLayout getOrBuildDocLayout(TextRenderer tr, Node node, int maxWidth) {
        String key = AmbianticaI18n.getLanguageMode() + "|" + node.getTypeId() + "|" + maxWidth;
        CachedDocLayout cached = docLayoutCache.get(key);
        if (cached != null) return cached;

        NodeDocumentation.Entry doc = NodeDocumentation.get(node);
        List<Text> desc = wrapToStyledTexts(tr, doc.description(), maxWidth);
        List<Text> tip = doc.tip().isBlank()
                ? Collections.emptyList()
                : wrapToStyledTexts(tr, AmbianticaI18n.tr("gui.ambiantica.doc.tip", "Tip: ") + doc.tip(), maxWidth);
        int h = 5 + desc.size() * 10 + (tip.isEmpty() ? 0 : 4 + tip.size() * 10) + 5;
        cached = new CachedDocLayout(desc, tip, h);
        docLayoutCache.put(key, cached);
        return cached;
    }

    private List<Text> wrapToStyledTexts(TextRenderer tr, String raw, int maxW) {
        List<Text> lines = new ArrayList<>();
        if (raw == null || raw.isBlank() || maxW <= 20) return lines;
        String[] paragraphs = raw.split("\\n");
        StringBuilder current = new StringBuilder();
        for (String para : paragraphs) {
            String[] words = para.trim().split("\\s+");
            current.setLength(0);
            for (String w : words) {
                if (w.isEmpty()) continue;
                String candidate = current.isEmpty() ? w : (current + " " + w);
                if (tr.getWidth(Text.literal(candidate).setStyle(UITheme.STUDIO_STYLE)) <= maxW) {
                    current.setLength(0);
                    current.append(candidate);
                } else {
                    if (!current.isEmpty()) {
                        lines.add(AmbianticaI18n.studioLiteral(current.toString()));
                        current.setLength(0);
                    }
                    if (tr.getWidth(Text.literal(w).setStyle(UITheme.STUDIO_STYLE)) <= maxW) {
                        current.append(w);
                    } else {
                        StringBuilder chunk = new StringBuilder();
                        for (int i = 0; i < w.length(); i++) {
                            char c = w.charAt(i);
                            if (tr.getWidth(Text.literal(chunk.toString() + c).setStyle(UITheme.STUDIO_STYLE)) > maxW && !chunk.isEmpty()) {
                                lines.add(AmbianticaI18n.studioLiteral(chunk.toString()));
                                chunk.setLength(0);
                            }
                            chunk.append(c);
                        }
                        if (!chunk.isEmpty()) current.append(chunk);
                    }
                }
            }
            if (!current.isEmpty()) lines.add(AmbianticaI18n.studioLiteral(current.toString()));
        }
        return lines;
    }

    static boolean matchesNodeQuery(Node n, String q) {
        if (q == null || q.isEmpty()) return true;
        if (n.getTitle().toLowerCase(Locale.ROOT).contains(q)
                || n.getTypeId().toLowerCase(Locale.ROOT).contains(q)
                || n.getCategory().getDisplayName().toLowerCase(Locale.ROOT).contains(q)) {
            return true;
        }
        NodeDocumentation.Entry doc = NodeDocumentation.get(n);
        return doc.description().toLowerCase(Locale.ROOT).contains(q)
                || doc.tip().toLowerCase(Locale.ROOT).contains(q);
    }

    static void drawBlenderSliderBar(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                                     String label, String valStr, float curVal, float min, float max,
                                     int fillColor, boolean editing, String numericBuffer,
                                     int mouseX, int mouseY, boolean interactive, UITheme.StudioTheme theme) {
        boolean hov = interactive && mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY < y + h;
        int cr = UITheme.controlCornerRadius();
        int effFill = UITheme.effectiveAccentHighlight(theme);
        int fill = DrawUtils.blendArgb(fillColor, UITheme.effectiveAccentPrimary(theme), 0.35f);
        DrawUtils.fillRoundedRect(ctx, x, y, w, h, cr, hov ? theme.buttonHover : theme.sliderTrack);

        float span = Math.max(0.0001f, max - min);
        float ratio = Math.max(0.0f, Math.min(1.0f, (curVal - min) / span));
        int fillW = Math.round((w - 2) * ratio);
        if (fillW >= 3) {
            DrawUtils.fillRoundedRect(ctx, x + 1, y + 1, fillW, h - 2, Math.max(1, cr - 1),
                    hov ? DrawUtils.blendArgb(fill, 0xFFFFFFFF, 0.14f) : fill);
        }
        DrawUtils.strokeRoundedRect(ctx, x, y, w, h, cr, 1.0f,
                editing || hov ? effFill : theme.borderColor);

        if (editing) {
            boolean blink = ((System.currentTimeMillis() / 450L) % 2L) == 0L;
            String shown = numericBuffer + (blink ? "|" : "");
            DrawUtils.fillRoundedRect(ctx, x + 2, y + 2, w - 4, h - 4, Math.max(1, cr - 1), theme.fieldBg);
            String trim = tr.trimToWidth(shown, w - 10);
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(trim), x + 6, y + (h - 8) / 2, theme.textBright, false);
            return;
        }

        if (hov) {
            DrawUtils.drawIcon(ctx, DrawUtils.Icon.CHEVRON_LEFT, x + 3.0f, y + (h - 8.0f) * 0.5f, 8.0f, theme.textBright);
            DrawUtils.drawIcon(ctx, DrawUtils.Icon.CHEVRON_RIGHT, x + w - 11.0f, y + (h - 8.0f) * 0.5f, 8.0f, theme.textBright);
        }

        int leftPad = hov ? 13 : 6;
        int rightPad = hov ? 12 : 6;
        Text valTxt = AmbianticaI18n.cachedLiteral(valStr);
        int valW = tr.getWidth(valTxt);
        if (label != null && !label.isEmpty()) {
            int maxLblW = Math.max(12, w - leftPad - rightPad - valW - 8);
            String trimmed = tr.trimToWidth(label, maxLblW);
            ctx.drawText(tr, AmbianticaI18n.cachedLiteral(trimmed), x + leftPad, y + (h - 8) / 2, theme.textBright, false);
        }
        ctx.drawText(tr, valTxt, x + w - rightPad - valW, y + (h - 8) / 2, theme.textBright, false);
    }

    static void drawFlatButton(DrawContext ctx, TextRenderer tr, int x, int y, int bw, int bh,
                               Text label, DrawUtils.Icon icon, int baseBg, int borderCol, int textCol,
                               int mouseX, int mouseY, boolean interactive) {
        drawFlatButton(ctx, tr, x, y, bw, bh, label, icon, baseBg, borderCol, textCol, mouseX, mouseY, interactive, null, null);
    }

    static void drawFlatButton(DrawContext ctx, TextRenderer tr, int x, int y, int bw, int bh,
                               Text label, DrawUtils.Icon icon, int baseBg, int borderCol, int textCol,
                               int mouseX, int mouseY, boolean interactive, UiAnimator anim, String hoverKey) {
        UITheme.StudioTheme theme = UITheme.current();
        boolean hov = interactive && mouseX >= x && mouseX <= x + bw && mouseY >= y && mouseY <= y + bh;
        float hovWeight = (anim != null && hoverKey != null) ? anim.hover(hoverKey, hov) : (hov ? 1.0f : 0.0f);
        int fill = DrawUtils.blendArgb(baseBg, theme.buttonHover, 0.72f * hovWeight);
        int stroke = DrawUtils.blendArgb(borderCol, UITheme.effectiveAccentHighlight(theme), 0.75f * hovWeight);
        int cr = UITheme.controlCornerRadius();

        DrawUtils.fillRoundedRect(ctx, x, y, bw, bh, cr, fill);
        DrawUtils.strokeRoundedRect(ctx, x, y, bw, bh, cr, 1.0f, stroke);

        int col = hovWeight > 0.3f ? DrawUtils.blendArgb(textCol, theme.textBright, hovWeight) : textCol;
        boolean hasText = label != null && !label.getString().isEmpty();
        if (icon != null && !hasText) {
            DrawUtils.drawIcon(ctx, icon, x + (bw - 10.0f) * 0.5f, y + (bh - 10.0f) * 0.5f, 10.0f, col);
            return;
        }
        if (hasText) {
            int iconRes = icon != null ? 13 : 0;
            String raw = label.getString();
            int maxW = Math.max(8, bw - 8 - iconRes);
            Text txt = tr.getWidth(label) <= maxW ? label : AmbianticaI18n.cachedLiteral(tr.trimToWidth(raw, maxW));
            int tw = tr.getWidth(txt);
            int startX = x + Math.max(4, (bw - tw - iconRes) / 2);
            if (icon != null) {
                DrawUtils.drawIcon(ctx, icon, startX, y + (bh - 10.0f) * 0.5f, 10.0f, col);
                startX += 13;
            }
            ctx.drawText(tr, txt, startX, y + (bh - 8) / 2, col, false);
        }
    }
}
