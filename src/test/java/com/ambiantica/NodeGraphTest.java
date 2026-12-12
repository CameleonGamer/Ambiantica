package com.ambiantica;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.graph.*;
import com.ambiantica.core.preset.PresetLibrary;
import com.ambiantica.ui.NodeGraphCanvas;
import com.ambiantica.ui.UITheme;
import com.ambiantica.ui.UiAnimator;
import com.ambiantica.ui.UndoRedoManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class NodeGraphTest {

    @Test
    public void testGraphTopologicalSortAndCycleDetection() {
        NodeGraph graph = new NodeGraph();
        NodeRegistry reg = NodeRegistry.getInstance();

        Node n1 = reg.createNode("input_time", "n1");
        Node n2 = reg.createNode("math_op", "n2");
        Node n3 = reg.createNode("output_master", "n3");

        graph.addNode(n1);
        graph.addNode(n2);
        graph.addNode(n3);

        assertTrue(graph.connect("n1", "time", "n2", "a"));
        assertTrue(graph.connect("n2", "out", "n3", "color"));

        assertFalse(graph.detectCycle());
        List<Node> sorted = graph.topologicalSort();
        assertEquals(3, sorted.size());
        assertEquals("n1", sorted.get(0).getId());
        assertEquals("n2", sorted.get(1).getId());
        assertEquals("n3", sorted.get(2).getId());

        // Attempting to create a cycle should be rejected
        assertFalse(graph.connect("n3", "color", "n1", "time"));
    }

    @Test
    public void testSerializationRoundTrip() {
        NodeGraph original = PresetLibrary.createPresetGraph("anime_cel_shaded");
        String json = GraphSerializer.serialize(original);

        assertNotNull(json);
        assertTrue(json.contains("lighting_cel_shading"));

        NodeGraph restored = GraphSerializer.deserialize(json);
        assertEquals(original.getNodes().size(), restored.getNodes().size());
        assertEquals(original.getConnections().size(), restored.getConnections().size());
    }

    @Test
    public void testAutoHeightAndUndoRedoCanvas() {
        NodeGraph graph = new NodeGraph();
        com.ambiantica.ui.UndoRedoManager undo = new com.ambiantica.ui.UndoRedoManager();
        com.ambiantica.ui.NodeGraphCanvas canvas = new com.ambiantica.ui.NodeGraphCanvas(graph, undo);
        NodeRegistry reg = NodeRegistry.getInstance();

        Node cam = reg.createNode("input_camera_info", "cam1");
        assertTrue(cam.getHeight() >= 170.0, "6-output node must grow vertically, got: " + cam.getHeight());

        canvas.recordMutation("Add Cam", () -> graph.addNode(cam));
        Node out = reg.createNode("output_master", "out1");
        canvas.recordMutation("Add Out", () -> graph.addNode(out));
        assertEquals(2, graph.getNodes().size());

        canvas.setSelectedNode(cam);
        canvas.deleteSelectedNode();
        assertEquals(1, graph.getNodes().size());

        String undone = undo.undoWithLabel();
        assertNotNull(undone);
        assertEquals(2, graph.getNodes().size(), "Undo delete must restore node");

        String redone = undo.redoWithLabel();
        assertNotNull(redone);
        assertEquals(1, graph.getNodes().size(), "Redo delete must remove node again");
    }

    @Test
    public void testCanvasBoxSelectGroupMoveDuplicateMuteKnifeAndFrame() {
        NodeGraph graph = new NodeGraph();
        UndoRedoManager undo = new UndoRedoManager();
        NodeGraphCanvas canvas = new NodeGraphCanvas(graph, undo);
        canvas.setPanX(0);
        canvas.setPanY(0);
        canvas.setZoom(1.0);

        NodeRegistry reg = NodeRegistry.getInstance();
        Node n1 = reg.createNode("input_texture", "n1");
        n1.setX(100);
        n1.setY(100);
        Node n2 = reg.createNode("color_correction", "n2");
        n2.setX(320);
        n2.setY(100);
        Node n3 = reg.createNode("output_master", "n3");
        n3.setX(600);
        n3.setY(100);

        graph.addNode(n1);
        graph.addNode(n2);
        graph.addNode(n3);
        assertTrue(graph.connect("n1", "rgba", "n2", "color"));
        assertTrue(graph.connect("n2", "out", "n3", "color"));

        // 1. Shift+drag marquee box selection around n1 and n2
        assertTrue(canvas.onMouseDown(50, 50, 0, true, false, false));
        canvas.onMouseMove(540, 260);
        canvas.onMouseUp(540, 260, 0);
        assertEquals(2, canvas.getMultiSelection().size(), "Box select should select n1 and n2");

        // 2. Group drag moves both n1 and n2 together in one undo step
        assertTrue(canvas.onMouseDown(150, 140, 0, false, false, false));
        canvas.onMouseMove(200, 180); // +50, +40
        canvas.onMouseUp(200, 180, 0);
        assertEquals(150.0, n1.getX(), 1.0);
        assertEquals(370.0, n2.getX(), 1.0);
        assertEquals(140.0, n1.getY(), 1.0);
        assertEquals(140.0, n2.getY(), 1.0);

        assertNotNull(undo.undoWithLabel());
        assertEquals(100.0, graph.getNode("n1").getX(), 1.0);
        assertEquals(320.0, graph.getNode("n2").getX(), 1.0);
        assertEquals(2, canvas.getMultiSelection().size());

        // 3. Duplicate preserves properties & internal wire between selected nodes
        List<Node> dupes = canvas.duplicateSelection();
        assertEquals(2, dupes.size());
        assertEquals(5, graph.getNodes().size());
        assertEquals(3, graph.getConnections().size(), "Duplicated pair must keep internal connection");

        // 4. Mute selection + JSON persistence
        assertEquals(2, canvas.toggleMuteSelection());
        assertTrue(dupes.stream().allMatch(Node::isMuted));
        String serialized = GraphSerializer.serialize(graph);
        NodeGraph restored = GraphSerializer.deserialize(serialized);
        for (Node d : dupes) {
            assertTrue(restored.getNode(d.getId()).isMuted(), "Muted state must survive JSON serialization");
        }

        // 5. Knife cut (Ctrl+drag) across wire between n1 (right edge ~295) and n2 (left edge 320)
        canvas.onMouseDown(308, 60, 0, false, true, false);
        canvas.onMouseMove(308, 220);
        canvas.onMouseUp(308, 220, 0);
        assertEquals(2, graph.getConnections().size(), "Knife cut should sever wire n1 -> n2");

        // 6. Frame graph (including wide graphs zooming well below old 0.35 floor)
        canvas.frameGraph(232, 42, 800, 600);
        assertTrue(canvas.getZoom() >= NodeGraphCanvas.MIN_ZOOM && canvas.getZoom() <= 1.25);

        Node farRight = reg.createNode("math_op", "n_far");
        farRight.setX(4200);
        farRight.setY(1800);
        graph.addNode(farRight);
        canvas.frameGraph(232, 42, 800, 600);
        assertTrue(canvas.getZoom() < 0.35, "Large graphs should zoom out below 0.35, was: " + canvas.getZoom());
        assertTrue(canvas.getZoom() >= NodeGraphCanvas.MIN_ZOOM);

        canvas.setZoom(0.01);
        assertEquals(NodeGraphCanvas.MIN_ZOOM, canvas.getZoom(), 0.0001);
        canvas.setZoom(10.0);
        assertEquals(NodeGraphCanvas.MAX_ZOOM, canvas.getZoom(), 0.0001);
    }

    @Test
    public void testProjectManagerPersistenceAndNamedProjects(@TempDir Path tempDir) throws IOException {
        ProjectManager pm = ProjectManager.getInstance();
        pm.setStorageDirectoryForTest(tempDir);

        NodeGraph g = PresetLibrary.createPresetGraph("dreamy_fantasy");
        pm.setPanX(225.5);
        pm.setPanY(-40.0);
        pm.setZoom(1.4);
        pm.setBackdropOpacity(0.25f);
        pm.setAutoReloadEnabled(false);

        String saved = pm.saveNamedProject("My:Fantasy?Shader", g);
        assertEquals("My_Fantasy_Shader", saved);
        assertTrue(pm.listNamedProjects().contains(saved));

        pm.saveUserPreset("CustomGlow", g);
        assertTrue(pm.listUserPresets().contains("CustomGlow"));

        // Simulate restart / reload into fresh ProjectManager storage state
        pm.setPanX(0);
        pm.setZoom(0.5);
        pm.setAutoReloadEnabled(true);
        pm.loadAutosave();

        assertEquals(225.5, pm.getPanX(), 0.01);
        assertEquals(-40.0, pm.getPanY(), 0.01);
        assertEquals(1.4, pm.getZoom(), 0.01);
        assertEquals(0.25f, pm.getBackdropOpacity(), 0.01);
        assertFalse(pm.isAutoReloadEnabled());
        assertEquals(saved, pm.getCurrentProjectName());

        NodeGraph loaded = pm.loadNamedProject(saved);
        assertEquals(g.getNodes().size(), loaded.getNodes().size());
        assertTrue(pm.deleteNamedProject(saved));
        assertFalse(pm.listNamedProjects().contains(saved));
    }

    @Test
    public void testAllNodesHavePlainLanguageDocsAndTranslations() throws IOException {
        NodeRegistry reg = NodeRegistry.getInstance();
        String enRaw = java.nio.file.Files.readString(Path.of("src/main/resources/assets/ambiantica/lang/en_us.json"));
        String frRaw = java.nio.file.Files.readString(Path.of("src/main/resources/assets/ambiantica/lang/fr_fr.json"));
        com.google.gson.JsonObject enJson = com.google.gson.JsonParser.parseString(enRaw).getAsJsonObject();
        com.google.gson.JsonObject frJson = com.google.gson.JsonParser.parseString(frRaw).getAsJsonObject();

        for (Node template : reg.getAllTemplates()) {
            String typeId = template.getTypeId();
            assertTrue(com.ambiantica.ui.NodeDocumentation.hasEntry(typeId),
                    "Missing NodeDocumentation fallback for node typeId: " + typeId);
            com.ambiantica.ui.NodeDocumentation.Entry entry = com.ambiantica.ui.NodeDocumentation.get(template);
            assertNotNull(entry.description());
            assertFalse(entry.description().isBlank(), "Empty description for: " + typeId);
            assertNotNull(entry.tip());
            assertFalse(entry.tip().isBlank(), "Empty tip for: " + typeId);

            String descKey = "node.ambiantica." + typeId + ".desc";
            String tipKey = "node.ambiantica." + typeId + ".tip";
            assertTrue(enJson.has(descKey) && !enJson.get(descKey).getAsString().isBlank(),
                    "Missing English doc key: " + descKey);
            assertTrue(enJson.has(tipKey) && !enJson.get(tipKey).getAsString().isBlank(),
                    "Missing English tip key: " + tipKey);
            assertTrue(frJson.has(descKey) && !frJson.get(descKey).getAsString().isBlank(),
                    "Missing French doc key: " + descKey);
            assertTrue(frJson.has(tipKey) && !frJson.get(tipKey).getAsString().isBlank(),
                    "Missing French tip key: " + tipKey);
        }
    }

    @Test
    public void testStudioPreferencesPersistenceAndDefaults(@TempDir Path tempDir) {
        ProjectManager pm = ProjectManager.getInstance();
        pm.setStorageDirectoryForTest(tempDir);
        try {
            pm.setLanguageMode("fr_fr");
            pm.setStudioTheme("NORD_SLATE");
            pm.setWireStyle("STEP");
            pm.setGridStyle("LINES");
            pm.setSnapToGrid(false);
            pm.setShowMinimap(false);
            pm.setShowHoverTooltips(false);
            pm.setShowInspectorGuide(false);
            pm.setBackdropOpacity(0.55f);
            pm.setAutoReloadEnabled(false);
            pm.setLeftPanelWidth(148);
            pm.setRightPanelWidth(182);
            pm.setLeftPanelVisible(false);
            pm.setRightPanelVisible(false);
            pm.saveAutosave();

            // Mutate in-memory state away before reloading saved state
            pm.setLanguageMode("en_us");
            pm.setStudioTheme("OBSIDIAN");
            pm.setWireStyle("STRAIGHT");
            pm.setGridStyle("NONE");
            pm.setSnapToGrid(true);
            pm.setShowMinimap(true);
            pm.setShowHoverTooltips(true);
            pm.setShowInspectorGuide(true);
            pm.setBackdropOpacity(0.15f);
            pm.setAutoReloadEnabled(true);
            pm.setLeftPanelWidth(300);
            pm.setRightPanelWidth(340);
            pm.setLeftPanelVisible(true);
            pm.setRightPanelVisible(true);

            pm.loadAutosave();

            assertEquals("fr_fr", pm.getLanguageMode());
            assertEquals("NORD_SLATE", pm.getStudioTheme());
            assertEquals("STEP", pm.getWireStyle());
            assertEquals("LINES", pm.getGridStyle());
            assertFalse(pm.isSnapToGrid());
            assertFalse(pm.isShowMinimap());
            assertFalse(pm.isShowHoverTooltips());
            assertFalse(pm.isShowInspectorGuide());
            assertEquals(0.55f, pm.getBackdropOpacity(), 0.01f);
            assertFalse(pm.isAutoReloadEnabled());
            assertEquals(148, pm.getLeftPanelWidth());
            assertEquals(182, pm.getRightPanelWidth());
            assertFalse(pm.isLeftPanelVisible());
            assertFalse(pm.isRightPanelVisible());

            // Verify panel widths clamp cleanly to valid bounds
            pm.setLeftPanelWidth(10);
            pm.setRightPanelWidth(9999);
            assertEquals(ProjectManager.MIN_LEFT_PANEL_WIDTH, pm.getLeftPanelWidth());
            assertEquals(ProjectManager.MAX_RIGHT_PANEL_WIDTH, pm.getRightPanelWidth());

            // Verify new personalization preferences persist, clamp, and reject invalid tokens
            pm.setStudioTheme("EMERALD_NOIR");
            pm.setAccentPreset("VIOLET");
            pm.setCornerPreset("SOFT");
            pm.setPanelOpacity(0.75f);
            pm.setWireThickness("BOLD");
            pm.setWireFlowAnimation(false);
            pm.setAnimationPreset("SMOOTH");
            pm.saveAutosave();
            pm.loadAutosave();

            assertEquals("EMERALD_NOIR", pm.getStudioTheme());
            assertEquals("VIOLET", pm.getAccentPreset());
            assertEquals("SOFT", pm.getCornerPreset());
            assertEquals(0.75f, pm.getPanelOpacity(), 0.01f);
            assertEquals("BOLD", pm.getWireThickness());
            assertFalse(pm.isWireFlowAnimation());
            assertEquals("SMOOTH", pm.getAnimationPreset());

            pm.setPanelOpacity(0.10f);
            assertEquals(0.55f, pm.getPanelOpacity(), 0.001f);
            pm.setPanelOpacity(2.50f);
            assertEquals(1.0f, pm.getPanelOpacity(), 0.001f);

            pm.setStudioTheme("AMBER_GRAPHITE");
            assertEquals("AMBER_GRAPHITE", pm.getStudioTheme());
            pm.setStudioTheme("MIDNIGHT_VIOLET");
            assertEquals("MIDNIGHT_VIOLET", pm.getStudioTheme());
            pm.setStudioTheme("UNKNOWN_THEME");
            assertEquals("BLENDER_DARK", pm.getStudioTheme());
            pm.setAccentPreset("UNKNOWN_ACCENT");
            assertEquals("THEME_DEFAULT", pm.getAccentPreset());
            pm.setCornerPreset("UNKNOWN_CORNER");
            assertEquals("BALANCED", pm.getCornerPreset());
            pm.setWireThickness("UNKNOWN_THICK");
            assertEquals("NORMAL", pm.getWireThickness());
            pm.setAnimationPreset("UNKNOWN_ANIM");
            assertEquals("SNAPPY", pm.getAnimationPreset());

            pm.resetSettingsToDefaults();
            assertEquals("auto", pm.getLanguageMode());
            assertEquals("BLENDER_DARK", pm.getStudioTheme());
            assertEquals("THEME_DEFAULT", pm.getAccentPreset());
            assertEquals("BALANCED", pm.getCornerPreset());
            assertEquals(0.94f, pm.getPanelOpacity(), 0.01f);
            assertEquals("BEZIER", pm.getWireStyle());
            assertEquals("NORMAL", pm.getWireThickness());
            assertTrue(pm.isWireFlowAnimation());
            assertEquals("SNAPPY", pm.getAnimationPreset());
            assertEquals("LINES", pm.getGridStyle());
            assertTrue(pm.isSnapToGrid());
            assertTrue(pm.isShowMinimap());
            assertTrue(pm.isShowHoverTooltips());
            assertTrue(pm.isShowInspectorGuide());
            assertEquals(0.50f, pm.getBackdropOpacity(), 0.01f);
            assertTrue(pm.isAutoReloadEnabled());
            assertEquals(ProjectManager.DEFAULT_LEFT_PANEL_WIDTH, pm.getLeftPanelWidth());
            assertEquals(ProjectManager.DEFAULT_RIGHT_PANEL_WIDTH, pm.getRightPanelWidth());
            assertTrue(pm.isLeftPanelVisible());
            assertTrue(pm.isRightPanelVisible());
        } finally {
            pm.resetSettingsToDefaults();
        }
    }

    @Test
    public void testUiAnimatorThemesAndSmoothCameraGlide(@TempDir Path tempDir) {
        ProjectManager pm = ProjectManager.getInstance();
        pm.setStorageDirectoryForTest(tempDir);
        try {
            // 1. UiAnimator damping and Off/instant snapping
            UiAnimator anim = new UiAnimator();
            anim.seed("panel", 0.0f);
            anim.stepDt(0.016f, 1.0f);
            float mid = anim.damp("panel", 1.0f, 12.0f);
            assertTrue(mid > 0.05f && mid < 0.99f, "Expected smooth intermediate value, got " + mid);
            for (int i = 0; i < 60; i++) {
                anim.stepDt(0.016f, 1.0f);
                anim.damp("panel", 1.0f, 12.0f);
            }
            assertEquals(1.0f, anim.damp("panel", 1.0f, 12.0f), 0.002f);

            anim.seed("btn", 0.0f);
            anim.stepDt(0.016f, 0.0f);
            assertTrue(anim.isInstant());
            assertEquals(1.0f, anim.toggle("btn", true), 0.0001f);
            assertEquals(0.0f, UiAnimator.easeOutCubic(0.0f), 0.0001f);
            assertEquals(1.0f, UiAnimator.easeOutCubic(1.0f), 0.0001f);
            assertTrue(UiAnimator.easeOutCubic(0.5f) > 0.8f);

            // 2. UITheme enums, accent overrides, corner radii, and panel alpha scaling
            assertEquals(6, UITheme.StudioTheme.values().length);
            assertEquals(8, UITheme.AccentPreset.values().length);
            assertEquals(3, UITheme.CornerPreset.values().length);
            assertEquals(3, UITheme.WireThickness.values().length);
            assertEquals(3, UITheme.AnimationPreset.values().length);

            pm.setStudioTheme("NORD_SLATE");
            pm.setAccentPreset("THEME_DEFAULT");
            assertEquals(UITheme.StudioTheme.NORD_SLATE.accentPrimary,
                    UITheme.effectiveAccentPrimary(UITheme.current()));
            pm.setAccentPreset("EMERALD");
            assertEquals(UITheme.AccentPreset.EMERALD.primary,
                    UITheme.effectiveAccentPrimary(UITheme.current()));
            assertEquals(UITheme.AccentPreset.EMERALD.highlight,
                    UITheme.effectiveAccentHighlight(UITheme.current()));

            pm.setCornerPreset("SHARP");
            assertEquals(2, UITheme.nodeCornerRadius());
            pm.setCornerPreset("SOFT");
            assertEquals(7, UITheme.nodeCornerRadius());
            assertEquals(6, UITheme.panelCornerRadius());
            assertEquals(5, UITheme.controlCornerRadius());

            pm.setPanelOpacity(0.60f);
            int bgAlpha = (UITheme.effectivePanelBg(UITheme.current()) >>> 24) & 0xFF;
            assertEquals(Math.round(0.60f * 255.0f), bgAlpha);

            // 3. NodeGraphCanvas smooth camera glide & manual cancellation
            NodeGraph g = PresetLibrary.createPresetGraph("dreamy_fantasy");
            NodeGraphCanvas canvas = new NodeGraphCanvas(g, new UndoRedoManager());
            canvas.setPanX(-500.0);
            canvas.setPanY(-400.0);
            canvas.setZoom(0.5);

            canvas.animateFrameGraph(0, 0, 800, 600);
            assertTrue(canvas.stepCameraAnimation(0.016, 1.0));
            assertTrue(canvas.getZoom() > 0.5, "Zoom should glide toward framed target");

            boolean stillMoving = true;
            for (int i = 0; i < 120 && stillMoving; i++) {
                stillMoving = canvas.stepCameraAnimation(0.016, 1.0);
            }
            assertFalse(stillMoving, "Camera glide should converge cleanly");

            canvas.animateZoomCentered(400.0, 300.0, 1.25);
            canvas.animateToPan(42.0, 84.0);
            canvas.cancelCameraGlide();
            assertFalse(canvas.stepCameraAnimation(0.016, 1.0));
        } finally {
            pm.resetSettingsToDefaults();
        }
    }

    @Test
    public void testCollapsedNodePersistenceAndCompactGeometry() {
        NodeGraph graph = new NodeGraph();
        UndoRedoManager undo = new UndoRedoManager();
        NodeGraphCanvas canvas = new NodeGraphCanvas(graph, undo);
        Node math = NodeRegistry.getInstance().createNode("math_op", "m1");
        math.setX(100);
        math.setY(100);
        graph.addNode(math);

        double expandedW = math.getDisplayWidth();
        double expandedH = math.getDisplayHeight();
        assertFalse(math.isCollapsed());
        assertTrue(expandedH >= 88.0);

        canvas.setSelectedNode(math);
        assertEquals(1, canvas.toggleCollapseSelection());
        assertTrue(math.isCollapsed());
        assertTrue(math.getDisplayWidth() < expandedW);
        assertTrue(math.getDisplayHeight() < expandedH);

        String json = GraphSerializer.serialize(graph);
        assertTrue(json.contains("\"collapsed\": true"));
        NodeGraph restored = GraphSerializer.deserialize(json);
        assertTrue(restored.getNode("m1").isCollapsed());
    }

    @Test
    public void testLiveLanguageSwitchingAndGridSnapping() {
        String prevLang = com.ambiantica.ui.AmbianticaI18n.getLanguageMode();
        try {
            com.ambiantica.ui.AmbianticaI18n.setLanguageMode("fr_fr");
            assertEquals("fr_fr", com.ambiantica.ui.AmbianticaI18n.getLanguageMode());
            assertEquals("Paramètres", com.ambiantica.ui.AmbianticaI18n.tr("gui.ambiantica.btn.settings", "Settings"));
            assertEquals("Atmosphère & Ciel", NodeCategory.ATMOSPHERE.getDisplayName());
            Node cf = NodeRegistry.getInstance().createNode("const_float", "cf_lang");
            assertTrue(com.ambiantica.ui.NodeDocumentation.get(cf).description().contains("nombre"),
                    "Expected French documentation when language is fr_fr");

            com.ambiantica.ui.AmbianticaI18n.setLanguageMode("en_us");
            assertEquals("en_us", com.ambiantica.ui.AmbianticaI18n.getLanguageMode());
            assertEquals("Settings", com.ambiantica.ui.AmbianticaI18n.tr("gui.ambiantica.btn.settings", "Settings"));
            assertEquals("Atmosphere & Sky", NodeCategory.ATMOSPHERE.getDisplayName());
            assertTrue(com.ambiantica.ui.NodeDocumentation.get(cf).description().toLowerCase(java.util.Locale.ROOT).contains("single number"),
                    "Expected English documentation when language is en_us");

            NodeGraph graph = new NodeGraph();
            NodeGraphCanvas canvas = new NodeGraphCanvas(graph, new UndoRedoManager());
            canvas.setSnapToGrid(true);
            assertEquals(120.0, canvas.snapCoord(123.0), 0.001);
            assertEquals(130.0, canvas.snapCoord(127.0), 0.001);
            canvas.setSnapToGrid(false);
            assertEquals(123.0, canvas.snapCoord(123.0), 0.001);
        } finally {
            com.ambiantica.ui.AmbianticaI18n.setLanguageMode(prevLang);
        }
    }

    @Test
    public void testInlineSelectorNodeHeightsEncompassSelectorButton() {
        NodeRegistry reg = NodeRegistry.getInstance();
        String[] selectorNodeTypes = {
                "input_texture", "math_op", "logic_compare",
                "logic_gate", "logic_if_branch", "cond_biome", "tone_mapping", "fx_godrays", "post_blur", "post_distortion",
                "fx_rain_puddles", "fx_rain_style", "post_screen_droplets"
        };
        for (String typeId : selectorNodeTypes) {
            Node n = reg.createNode(typeId, "n_" + typeId);
            int maxPins = Math.max(n.getInputs().size(), n.getOutputs().size());
            int selectorWorldY = "input_texture".equals(typeId) ? 58 : (36 + maxPins * 22 + 4);
            double selectorBottom = selectorWorldY + 18.0;
            assertTrue(n.getDisplayHeight() >= selectorBottom,
                    "Node " + typeId + " displayHeight (" + n.getDisplayHeight()
                            + ") must cover inline selector bottom (" + selectorBottom + ")");
        }
    }

    @Test
    public void testAutoArrangeGraphOrdersFlowMinimizesOverlapsAndSupportsUndo() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();
        UndoRedoManager undo = new UndoRedoManager();
        NodeGraphCanvas canvas = new NodeGraphCanvas(g, undo);

        Node tex = reg.createNode("input_texture", "tex");
        Node flt = reg.createNode("const_float", "flt");
        Node math = reg.createNode("math_op", "math");
        Node tone = reg.createNode("tone_mapping", "tone");
        Node out = reg.createNode("output_master", "out");
        Node loose = reg.createNode("post_blur", "loose");

        // Deliberately scramble nodes backwards and overlapping on the same coordinate
        tex.setX(600); tex.setY(200);
        flt.setX(600); flt.setY(200);
        math.setX(200); math.setY(200);
        tone.setX(100); tone.setY(200);
        out.setX(50); out.setY(200);
        loose.setX(50); loose.setY(200);

        g.addNode(tex);
        g.addNode(flt);
        g.addNode(math);
        g.addNode(tone);
        g.addNode(out);
        g.addNode(loose);
        g.connect("tex", "rgba", "tone", "color");
        g.connect("flt", "val", "math", "a");
        g.connect("math", "out", "tone", "gamma");
        g.connect("tone", "out", "out", "color");

        canvas.autoArrangeGraph();

        // Dataflow strictly flows left -> right without backward edges
        for (Connection c : g.getConnections()) {
            Node from = g.getNode(c.getFromNodeId());
            Node to = g.getNode(c.getToNodeId());
            assertTrue(from.getX() + from.getDisplayWidth() < to.getX(),
                    "Source node " + from.getId() + " must sit cleanly left of target " + to.getId());
        }

        // Zero overlapping bounding boxes across all nodes (connected and loose)
        List<Node> all = new java.util.ArrayList<>(g.getNodes());
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                Node a = all.get(i), b = all.get(j);
                boolean overlap = a.getX() < b.getX() + b.getDisplayWidth()
                        && a.getX() + a.getDisplayWidth() > b.getX()
                        && a.getY() < b.getY() + b.getDisplayHeight()
                        && a.getY() + a.getDisplayHeight() > b.getY();
                assertFalse(overlap, "Nodes " + a.getId() + " and " + b.getId() + " must not overlap");
            }
        }

        // Helper chain tex should be pulled beside tone instead of stranded 2 columns back
        assertEquals(math.getX(), tex.getX(), 1.0,
                "Direct source tex feeding tone should be pulled near its consumer");

        // Ctrl+Z undo restores original positions cleanly
        assertTrue(undo.canUndo());
        undo.undo();
        assertEquals(600.0, g.getNode("tex").getX(), 0.01);
        assertEquals(50.0, g.getNode("out").getX(), 0.01);
    }

    @Test
    public void testCrossTypeConnectionsCastToAndSamplerIsolation() {
        assertTrue(PinType.COLOR.canConnectTo(PinType.FLOAT));
        assertTrue(PinType.VEC3.canConnectTo(PinType.VEC2));
        assertTrue(PinType.VEC2.canConnectTo(PinType.VEC3));
        assertTrue(PinType.VEC2.canConnectTo(PinType.COLOR));
        assertTrue(PinType.VEC2.canConnectTo(PinType.FLOAT));
        assertTrue(PinType.BOOLEAN.canConnectTo(PinType.VEC3));
        assertTrue(PinType.INT.canConnectTo(PinType.VEC2));

        assertFalse(PinType.SAMPLER2D.canConnectTo(PinType.FLOAT));
        assertFalse(PinType.FLOAT.canConnectTo(PinType.SAMPLER2D));
        assertTrue(PinType.SAMPLER2D.canConnectTo(PinType.SAMPLER2D));

        assertEquals("dot((c).rgb, vec3(0.299, 0.587, 0.114))", PinType.COLOR.castTo(PinType.FLOAT, "c"));
        assertEquals("(v).xy", PinType.VEC3.castTo(PinType.VEC2, "v"));
        assertEquals("vec4((uv), 0.0, 1.0)", PinType.VEC2.castTo(PinType.COLOR, "uv"));
        assertEquals("vec3((uv), 0.0)", PinType.VEC2.castTo(PinType.VEC3, "uv"));

        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();
        Node tex = reg.createNode("input_texture", "tex");
        Node wpos = reg.createNode("input_world_pos", "wpos");
        Node noise = reg.createNode("noise_simplex", "noise");
        Node math = reg.createNode("math_op", "math");
        Node sc = reg.createNode("input_screen", "sc");
        Node out = reg.createNode("output_master", "out");
        g.addNode(tex); g.addNode(wpos); g.addNode(noise); g.addNode(math); g.addNode(sc); g.addNode(out);

        assertTrue(g.connect("wpos", "worldPos", "noise", "uv")); // VEC3 -> VEC2
        assertTrue(g.connect("tex", "rgba", "math", "a")); // COLOR -> FLOAT
        assertTrue(g.connect("sc", "uv", "math", "b")); // VEC2 -> FLOAT
        assertTrue(g.connect("noise", "noise", "out", "color")); // FLOAT -> COLOR
        assertTrue(g.connect("math", "out", "out", "color")); // replaces cleanly

        com.ambiantica.core.compiler.ShaderCompiler compiler = new com.ambiantica.core.compiler.ShaderCompiler();
        var res = compiler.compile(g, "CrossTypeTest");
        assertTrue(res.isSuccess(), "Cross-type shader compile failed: " + res.getErrors());
    }

    @Test
    public void testCollapsedPinGeometryClosestPinAndRobustWireDrop() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();
        NodeGraphCanvas canvas = new NodeGraphCanvas(g, new UndoRedoManager());
        canvas.setPanX(0);
        canvas.setPanY(0);
        canvas.setZoom(0.5);

        Node math = reg.createNode("math_op", "m");
        math.setX(100);
        math.setY(100);
        math.setCollapsed(true);
        g.addNode(math);

        // Collapsed pins stay below the 24px header with 14px pitch and fit cleanly
        Pin pinA = math.getInputPin("a");
        Pin pinB = math.getInputPin("b");
        Pin pinOut = math.getOutputPin("out");
        assertTrue(math.getPinLocalY(pinA) >= 34.0, "Collapsed pin 0 must sit below header, got: " + math.getPinLocalY(pinA));
        assertTrue(math.getPinLocalY(pinB) - math.getPinLocalY(pinA) >= 13.0);
        assertTrue(math.getPinLocalY(pinOut) >= 24.0);
        assertTrue(math.getPinLocalY(pinB) + 6.0 <= math.getDisplayHeight());

        // Const color card must have enough room below RGBA/RGB pins (y>=76)
        Node col = reg.createNode("const_color", "col");
        assertTrue(col.getPinLocalY(col.getOutputPin("rgb")) < 72.0);
        assertTrue(col.getDisplayHeight() >= 141.0);

        // At 0.5x zoom, clicking near pinB grabs pinB (closest) rather than pinA
        double[] bCoords = canvas.getPinWorldCoords(math, pinB);
        Pin hitB = canvas.getHitPin(math, bCoords[0], bCoords[1] + 2.0);
        assertSame(pinB, hitB, "Closest collapsed pin should win even when zoomed out");

        // Overlapping wrong-direction node above does not break valid wire drop to compatible neighbor
        Node flt = reg.createNode("const_float", "flt");
        flt.setX(-350);
        flt.setY(100);
        g.addNode(flt);

        Node out = reg.createNode("output_master", "out");
        out.setX(350);
        out.setY(100);
        g.addNode(out);

        // First wire flt -> m.a, then verify cycle attempt rolls back without erasing existing wire
        assertTrue(g.connect("flt", "val", "m", "a"));
        assertTrue(g.connect("m", "out", "out", "color"));
        assertEquals(2, g.getConnections().size());

        // Overlapping same-direction pin next to valid target does not cause early-break failure
        Node nPrev = reg.createNode("math_lerp_float", "fl");
        nPrev.setX(-95);
        nPrev.setY(115); // nPrev right-edge output 'out' sits at (100, 150) right on top of collapsed math.b (100, 150)!
        g.addNode(nPrev);
        assertTrue(g.connect("flt", "val", "fl", "a"));

        double[] fltOutScreen = { canvas.worldToScreenX(flt.getX() + flt.getDisplayWidth()),
                canvas.worldToScreenY(flt.getY() + flt.getPinLocalY(flt.getOutputPin("val"))) };
        double[] mbCoords = canvas.getPinWorldCoords(math, pinB);
        double[] mbScreen = { canvas.worldToScreenX(mbCoords[0]), canvas.worldToScreenY(mbCoords[1]) };

        assertTrue(canvas.onMouseDown(fltOutScreen[0], fltOutScreen[1], 0, false, false, false));
        assertTrue(canvas.isConnecting());
        canvas.onMouseMove(mbScreen[0], mbScreen[1]);
        assertSame(pinB, canvas.getSnapTargetPin());
        canvas.onMouseUp(mbScreen[0], mbScreen[1], 0);
        assertNull(canvas.consumeLastConnectionError());
        assertTrue(g.getConnections().stream().anyMatch(c -> c.getFromNodeId().equals("flt")
                && c.getToNodeId().equals("m") && c.getToPinId().equals("b")));

        // Same-direction attempt (Output -> Output with no Input nearby) sets clear error reason
        double[] mOutCoords = canvas.getPinWorldCoords(math, pinOut);
        canvas.onMouseDown(fltOutScreen[0], fltOutScreen[1], 0, false, false, false);
        canvas.onMouseUp(canvas.worldToScreenX(mOutCoords[0]), canvas.worldToScreenY(mOutCoords[1]), 0);
        String dirErr = canvas.consumeLastConnectionError();
        assertNotNull(dirErr, "Output-to-Output drop should produce an informative reason");

        // Cycle attempt on already-connected input preserves previous connection cleanly
        assertFalse(g.connect("out", "color", "flt", "val")); // out doesn't have output 'color' anyway; create direct cycle fl -> m -> out:
        Node m2 = reg.createNode("math_op", "m2");
        m2.setX(220); m2.setY(280);
        g.addNode(m2);
        assertTrue(g.connect("flt", "val", "m2", "a"));
        Node m3 = reg.createNode("math_op", "m3");
        m3.setX(240); m3.setY(280);
        g.addNode(m3);
        assertTrue(g.connect("m2", "out", "m3", "a"));
        assertFalse(g.connect("m3", "out", "m2", "a"), "Cycle m3 -> m2 must be rejected");
        assertTrue(g.getConnections().stream().anyMatch(c -> c.getFromNodeId().equals("flt")
                && c.getToNodeId().equals("m2") && c.getToPinId().equals("a")),
                "Rejected cycle must NOT destroy existing connection on target input");

        // Top-most Z-order node pin steals over lower node at same pin coordinate, and occluded pins underneath are skipped
        Node bot = reg.createNode("const_float", "bot");
        bot.setX(700); bot.setY(100);
        Node top = reg.createNode("const_float", "top");
        top.setX(700); top.setY(100);
        g.addNode(bot);
        g.addNode(top);
        double[] topOut = canvas.getPinWorldCoords(top, top.getOutputPin("val"));
        assertSame(top.getOutputPin("val"), canvas.findStartPin(topOut[0], topOut[1]));

        Node wideOccluder = reg.createNode("const_float", "occ");
        wideOccluder.setX(820); wideOccluder.setY(80);
        g.addNode(wideOccluder);
        // Shift bot's output under wideOccluder's interior and verify bot's pin is occluded
        bot.setX(660); // 660 + 195 = 855, inside wideOccluder [822..1013]
        assertNull(canvas.findStartPin(bot.getX() + bot.getDisplayWidth(), bot.getY() + bot.getPinLocalY(bot.getOutputPin("val"))));
    }
}
