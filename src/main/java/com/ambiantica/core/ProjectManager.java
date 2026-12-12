package com.ambiantica.core;

import com.ambiantica.core.graph.GraphSerializer;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.preset.PresetLibrary;
import com.ambiantica.ui.AmbianticaI18n;
import com.ambiantica.ui.NodeGraphCanvas;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Manages active project persistence, studio viewport/UI state, named projects,
 * and user-saved presets across screen closes and game sessions.
 */
public class ProjectManager {
    private static final ProjectManager INSTANCE = new ProjectManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final int DEFAULT_LEFT_PANEL_WIDTH = 232;
    public static final int DEFAULT_RIGHT_PANEL_WIDTH = 276;
    public static final int MIN_LEFT_PANEL_WIDTH = 120;
    public static final int MAX_LEFT_PANEL_WIDTH = 440;
    public static final int MIN_RIGHT_PANEL_WIDTH = 155;
    public static final int MAX_RIGHT_PANEL_WIDTH = 500;
    public static final int MIN_CANVAS_WIDTH = 140;

    public static ProjectManager getInstance() {
        return INSTANCE;
    }

    private Path customStorageDir = null;
    private NodeGraph activeGraph;
    private String currentProjectName = "Untitled";

    // Persistent Studio UI State & Preferences
    private double panX = 100.0;
    private double panY = 100.0;
    private double zoom = 1.0;
    private float backdropOpacity = 0.50f;
    private boolean autoReloadEnabled = true;

    private String languageMode = "auto";      // "auto", "fr_fr", "en_us"
    private String studioTheme = "BLENDER_DARK"; // BLENDER_DARK, OBSIDIAN, NORD_SLATE, AMBER_GRAPHITE, MIDNIGHT_VIOLET, EMERALD_NOIR
    private String accentPreset = "THEME_DEFAULT";
    private String cornerPreset = "BALANCED";    // "SHARP", "BALANCED", "SOFT"
    private float panelOpacity = 0.94f;
    private String wireStyle = "BEZIER";       // "BEZIER", "STRAIGHT", "STEP"
    private String wireThickness = "NORMAL";   // "THIN", "NORMAL", "BOLD"
    private boolean wireFlowAnimation = true;
    private String animationPreset = "SNAPPY"; // "SNAPPY", "SMOOTH", "OFF"
    private String gridStyle = "LINES";        // "LINES" (2-level Blender), "DOTS", "NONE"
    private boolean snapToGrid = true;
    private boolean showMinimap = true;
    private boolean showHoverTooltips = true;
    private boolean showInspectorGuide = true;
    private int leftPanelWidth = DEFAULT_LEFT_PANEL_WIDTH;
    private int rightPanelWidth = DEFAULT_RIGHT_PANEL_WIDTH;
    private boolean leftPanelVisible = true;
    private boolean rightPanelVisible = true;

    private ProjectManager() {
        loadAutosave();
    }

    /**
     * Redirects storage root for isolated headless unit tests without a running Minecraft client.
     */
    public void setStorageDirectoryForTest(Path dir) {
        this.customStorageDir = dir;
        loadAutosave();
    }

    public NodeGraph getActiveGraph() {
        if (activeGraph == null) {
            activeGraph = PresetLibrary.createPresetGraph("realistic_cinematic");
        }
        return activeGraph;
    }

    public void setActiveGraph(NodeGraph graph) {
        this.activeGraph = graph;
        saveAutosave();
    }

    public String getCurrentProjectName() {
        return currentProjectName;
    }

    public void setCurrentProjectName(String name) {
        if (name != null && !name.isBlank()) {
            this.currentProjectName = name.trim();
        }
    }

    public double getPanX() {
        return panX;
    }

    public void setPanX(double panX) {
        this.panX = panX;
    }

    public double getPanY() {
        return panY;
    }

    public void setPanY(double panY) {
        this.panY = panY;
    }

    public double getZoom() {
        return zoom;
    }

    public void setZoom(double zoom) {
        this.zoom = Math.max(NodeGraphCanvas.MIN_ZOOM, Math.min(NodeGraphCanvas.MAX_ZOOM, zoom));
    }

    public float getBackdropOpacity() {
        return backdropOpacity;
    }

    public void setBackdropOpacity(float backdropOpacity) {
        this.backdropOpacity = Math.max(0.0f, Math.min(1.0f, backdropOpacity));
    }

    public boolean isAutoReloadEnabled() {
        return autoReloadEnabled;
    }

    public void setAutoReloadEnabled(boolean autoReloadEnabled) {
        this.autoReloadEnabled = autoReloadEnabled;
    }

    public String getLanguageMode() { return languageMode; }

    public void setLanguageMode(String languageMode) {
        AmbianticaI18n.setLanguageMode(languageMode);
        this.languageMode = AmbianticaI18n.getLanguageMode();
    }

    public String getStudioTheme() { return studioTheme; }

    public void setStudioTheme(String studioTheme) {
        if (studioTheme != null) {
            String upper = studioTheme.toUpperCase(Locale.ROOT);
            if ("OBSIDIAN".equals(upper) || "NORD_SLATE".equals(upper) || "BLENDER_DARK".equals(upper)
                    || "AMBER_GRAPHITE".equals(upper) || "MIDNIGHT_VIOLET".equals(upper) || "EMERALD_NOIR".equals(upper)) {
                this.studioTheme = upper;
                return;
            }
        }
        this.studioTheme = "BLENDER_DARK";
    }

    public String getAccentPreset() { return accentPreset; }

    public void setAccentPreset(String accentPreset) {
        if (accentPreset != null) {
            String upper = accentPreset.toUpperCase(Locale.ROOT);
            if ("THEME_DEFAULT".equals(upper) || "BLUE".equals(upper) || "ORANGE".equals(upper)
                    || "EMERALD".equals(upper) || "VIOLET".equals(upper) || "ROSE".equals(upper)
                    || "GOLD".equals(upper) || "CYAN".equals(upper)) {
                this.accentPreset = upper;
                return;
            }
        }
        this.accentPreset = "THEME_DEFAULT";
    }

    public String getCornerPreset() { return cornerPreset; }

    public void setCornerPreset(String cornerPreset) {
        if (cornerPreset != null) {
            String upper = cornerPreset.toUpperCase(Locale.ROOT);
            if ("SHARP".equals(upper) || "BALANCED".equals(upper) || "SOFT".equals(upper)) {
                this.cornerPreset = upper;
                return;
            }
        }
        this.cornerPreset = "BALANCED";
    }

    public float getPanelOpacity() { return panelOpacity; }

    public void setPanelOpacity(float panelOpacity) {
        this.panelOpacity = Math.max(0.55f, Math.min(1.0f, panelOpacity));
    }

    public String getWireThickness() { return wireThickness; }

    public void setWireThickness(String wireThickness) {
        if (wireThickness != null) {
            String upper = wireThickness.toUpperCase(Locale.ROOT);
            if ("THIN".equals(upper) || "NORMAL".equals(upper) || "BOLD".equals(upper)) {
                this.wireThickness = upper;
                return;
            }
        }
        this.wireThickness = "NORMAL";
    }

    public boolean isWireFlowAnimation() { return wireFlowAnimation; }
    public void setWireFlowAnimation(boolean wireFlowAnimation) { this.wireFlowAnimation = wireFlowAnimation; }

    public String getAnimationPreset() { return animationPreset; }

    public void setAnimationPreset(String animationPreset) {
        if (animationPreset != null) {
            String upper = animationPreset.toUpperCase(Locale.ROOT);
            if ("SNAPPY".equals(upper) || "SMOOTH".equals(upper) || "OFF".equals(upper)) {
                this.animationPreset = upper;
                return;
            }
        }
        this.animationPreset = "SNAPPY";
    }

    public String getWireStyle() { return wireStyle; }

    public void setWireStyle(String wireStyle) {
        if ("STRAIGHT".equalsIgnoreCase(wireStyle) || "STEP".equalsIgnoreCase(wireStyle) || "BEZIER".equalsIgnoreCase(wireStyle)) {
            this.wireStyle = wireStyle.toUpperCase(Locale.ROOT);
        } else {
            this.wireStyle = "BEZIER";
        }
    }

    public String getGridStyle() { return gridStyle; }

    public void setGridStyle(String gridStyle) {
        if ("LINES".equalsIgnoreCase(gridStyle) || "NONE".equalsIgnoreCase(gridStyle) || "DOTS".equalsIgnoreCase(gridStyle)) {
            this.gridStyle = gridStyle.toUpperCase(Locale.ROOT);
        } else {
            this.gridStyle = "LINES";
        }
    }

    public boolean isSnapToGrid() { return snapToGrid; }
    public void setSnapToGrid(boolean snapToGrid) { this.snapToGrid = snapToGrid; }

    public boolean isShowMinimap() { return showMinimap; }
    public void setShowMinimap(boolean showMinimap) { this.showMinimap = showMinimap; }

    public boolean isShowHoverTooltips() { return showHoverTooltips; }
    public void setShowHoverTooltips(boolean showHoverTooltips) { this.showHoverTooltips = showHoverTooltips; }

    public boolean isShowInspectorGuide() { return showInspectorGuide; }
    public void setShowInspectorGuide(boolean showInspectorGuide) { this.showInspectorGuide = showInspectorGuide; }

    public int getLeftPanelWidth() { return leftPanelWidth; }
    public void setLeftPanelWidth(int leftPanelWidth) {
        this.leftPanelWidth = Math.max(MIN_LEFT_PANEL_WIDTH, Math.min(MAX_LEFT_PANEL_WIDTH, leftPanelWidth));
    }

    public int getRightPanelWidth() { return rightPanelWidth; }
    public void setRightPanelWidth(int rightPanelWidth) {
        this.rightPanelWidth = Math.max(MIN_RIGHT_PANEL_WIDTH, Math.min(MAX_RIGHT_PANEL_WIDTH, rightPanelWidth));
    }

    public boolean isLeftPanelVisible() { return leftPanelVisible; }
    public void setLeftPanelVisible(boolean leftPanelVisible) { this.leftPanelVisible = leftPanelVisible; }

    public boolean isRightPanelVisible() { return rightPanelVisible; }
    public void setRightPanelVisible(boolean rightPanelVisible) { this.rightPanelVisible = rightPanelVisible; }

    public void resetSettingsToDefaults() {
        setLanguageMode("auto");
        setStudioTheme("BLENDER_DARK");
        setAccentPreset("THEME_DEFAULT");
        setCornerPreset("BALANCED");
        setPanelOpacity(0.94f);
        setWireStyle("BEZIER");
        setWireThickness("NORMAL");
        setWireFlowAnimation(true);
        setAnimationPreset("SNAPPY");
        setGridStyle("LINES");
        this.snapToGrid = true;
        this.showMinimap = true;
        this.showHoverTooltips = true;
        this.showInspectorGuide = true;
        this.backdropOpacity = 0.50f;
        this.autoReloadEnabled = true;
        this.leftPanelWidth = DEFAULT_LEFT_PANEL_WIDTH;
        this.rightPanelWidth = DEFAULT_RIGHT_PANEL_WIDTH;
        this.leftPanelVisible = true;
        this.rightPanelVisible = true;
        saveAutosave();
    }

    public Path getStorageDir() {
        if (customStorageDir != null) {
            return customStorageDir;
        }
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.runDirectory != null) {
                return mc.runDirectory.toPath().resolve("ambiantica");
            }
        } catch (Throwable ignored) {
            // Headless JUnit environment
        }
        return Path.of(System.getProperty("java.io.tmpdir"), "ambiantica-studio");
    }

    private Path getAutosavePath() {
        return getStorageDir().resolve("autosave.json");
    }

    private Path getStudioStatePath() {
        return getStorageDir().resolve("studio-state.json");
    }

    private Path getProjectsDir() {
        return getStorageDir().resolve("projects");
    }

    private Path getUserPresetsDir() {
        return getStorageDir().resolve("user-presets");
    }

    public String sanitizeFileName(String rawName) {
        String clean = (rawName == null ? "" : rawName.trim())
                .replaceAll("[\\\\/:*?\"<>|]+", "_")
                .replaceAll("\\s+", " ")
                .trim();
        return clean.isEmpty() ? "Ambiantica-Shader" : clean;
    }

    public void saveAutosave() {
        if (activeGraph == null) return;
        try {
            Path dir = getStorageDir();
            Files.createDirectories(dir);
            Files.writeString(getAutosavePath(), GraphSerializer.serialize(activeGraph), StandardCharsets.UTF_8);

            JsonObject state = new JsonObject();
            state.addProperty("panX", panX);
            state.addProperty("panY", panY);
            state.addProperty("zoom", zoom);
            state.addProperty("backdropOpacity", backdropOpacity);
            state.addProperty("autoReloadEnabled", autoReloadEnabled);
            state.addProperty("currentProjectName", currentProjectName);
            state.addProperty("languageMode", languageMode);
            state.addProperty("studioTheme", studioTheme);
            state.addProperty("accentPreset", accentPreset);
            state.addProperty("cornerPreset", cornerPreset);
            state.addProperty("panelOpacity", panelOpacity);
            state.addProperty("wireStyle", wireStyle);
            state.addProperty("wireThickness", wireThickness);
            state.addProperty("wireFlowAnimation", wireFlowAnimation);
            state.addProperty("animationPreset", animationPreset);
            state.addProperty("gridStyle", gridStyle);
            state.addProperty("snapToGrid", snapToGrid);
            state.addProperty("showMinimap", showMinimap);
            state.addProperty("showHoverTooltips", showHoverTooltips);
            state.addProperty("showInspectorGuide", showInspectorGuide);
            state.addProperty("leftPanelWidth", leftPanelWidth);
            state.addProperty("rightPanelWidth", rightPanelWidth);
            state.addProperty("leftPanelVisible", leftPanelVisible);
            state.addProperty("rightPanelVisible", rightPanelVisible);
            Files.writeString(getStudioStatePath(), GSON.toJson(state), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[Ambiantica] Failed to autosave project: " + e.getMessage());
        }
    }

    public void loadAutosave() {
        // Load persisted Studio UI state first
        try {
            Path statePath = getStudioStatePath();
            if (Files.exists(statePath)) {
                JsonObject obj = JsonParser.parseString(Files.readString(statePath, StandardCharsets.UTF_8)).getAsJsonObject();
                if (obj.has("panX")) this.panX = obj.get("panX").getAsDouble();
                if (obj.has("panY")) this.panY = obj.get("panY").getAsDouble();
                if (obj.has("zoom")) setZoom(obj.get("zoom").getAsDouble());
                if (obj.has("backdropOpacity")) setBackdropOpacity(obj.get("backdropOpacity").getAsFloat());
                if (obj.has("autoReloadEnabled")) this.autoReloadEnabled = obj.get("autoReloadEnabled").getAsBoolean();
                if (obj.has("currentProjectName")) this.currentProjectName = obj.get("currentProjectName").getAsString();
                if (obj.has("languageMode")) setLanguageMode(obj.get("languageMode").getAsString());
                if (obj.has("studioTheme")) setStudioTheme(obj.get("studioTheme").getAsString());
                if (obj.has("accentPreset")) setAccentPreset(obj.get("accentPreset").getAsString());
                if (obj.has("cornerPreset")) setCornerPreset(obj.get("cornerPreset").getAsString());
                if (obj.has("panelOpacity")) setPanelOpacity(obj.get("panelOpacity").getAsFloat());
                if (obj.has("wireStyle")) setWireStyle(obj.get("wireStyle").getAsString());
                if (obj.has("wireThickness")) setWireThickness(obj.get("wireThickness").getAsString());
                if (obj.has("wireFlowAnimation")) this.wireFlowAnimation = obj.get("wireFlowAnimation").getAsBoolean();
                if (obj.has("animationPreset")) setAnimationPreset(obj.get("animationPreset").getAsString());
                if (obj.has("gridStyle")) setGridStyle(obj.get("gridStyle").getAsString());
                if (obj.has("snapToGrid")) this.snapToGrid = obj.get("snapToGrid").getAsBoolean();
                if (obj.has("showMinimap")) this.showMinimap = obj.get("showMinimap").getAsBoolean();
                if (obj.has("showHoverTooltips")) this.showHoverTooltips = obj.get("showHoverTooltips").getAsBoolean();
                if (obj.has("showInspectorGuide")) this.showInspectorGuide = obj.get("showInspectorGuide").getAsBoolean();
                if (obj.has("leftPanelWidth")) setLeftPanelWidth(obj.get("leftPanelWidth").getAsInt());
                if (obj.has("rightPanelWidth")) setRightPanelWidth(obj.get("rightPanelWidth").getAsInt());
                if (obj.has("leftPanelVisible")) this.leftPanelVisible = obj.get("leftPanelVisible").getAsBoolean();
                if (obj.has("rightPanelVisible")) this.rightPanelVisible = obj.get("rightPanelVisible").getAsBoolean();
            }
        } catch (Exception e) {
            System.err.println("[Ambiantica] Could not load studio state: " + e.getMessage());
        }

        // Load active node graph
        try {
            Path path = getAutosavePath();
            if (Files.exists(path)) {
                String json = Files.readString(path, StandardCharsets.UTF_8);
                this.activeGraph = GraphSerializer.deserialize(json);
                return;
            }
        } catch (Exception e) {
            System.err.println("[Ambiantica] Could not load autosave: " + e.getMessage());
        }
        this.activeGraph = PresetLibrary.createPresetGraph("realistic_cinematic");
    }

    public String saveNamedProject(String name, NodeGraph graph) throws IOException {
        String clean = sanitizeFileName(name);
        Path dir = getProjectsDir();
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(clean + ".ambiantica"), GraphSerializer.serialize(graph), StandardCharsets.UTF_8);
        this.currentProjectName = clean;
        this.activeGraph = graph;
        saveAutosave();
        return clean;
    }

    public NodeGraph loadNamedProject(String name) throws IOException {
        String clean = sanitizeFileName(name);
        Path file = getProjectsDir().resolve(clean + ".ambiantica");
        if (!Files.exists(file)) {
            throw new IOException("Project not found: " + clean);
        }
        NodeGraph loaded = GraphSerializer.deserialize(Files.readString(file, StandardCharsets.UTF_8));
        this.currentProjectName = clean;
        return loaded;
    }

    public boolean deleteNamedProject(String name) throws IOException {
        String clean = sanitizeFileName(name);
        return Files.deleteIfExists(getProjectsDir().resolve(clean + ".ambiantica"));
    }

    public List<String> listNamedProjects() {
        return listStemsInDir(getProjectsDir(), ".ambiantica");
    }

    public String saveUserPreset(String name, NodeGraph graph) throws IOException {
        String clean = sanitizeFileName(name);
        Path dir = getUserPresetsDir();
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(clean + ".ambiantica"), GraphSerializer.serialize(graph), StandardCharsets.UTF_8);
        return clean;
    }

    public NodeGraph loadUserPreset(String name) throws IOException {
        String clean = sanitizeFileName(name);
        Path file = getUserPresetsDir().resolve(clean + ".ambiantica");
        if (!Files.exists(file)) {
            throw new IOException("User preset not found: " + clean);
        }
        return GraphSerializer.deserialize(Files.readString(file, StandardCharsets.UTF_8));
    }

    public boolean deleteUserPreset(String name) throws IOException {
        String clean = sanitizeFileName(name);
        return Files.deleteIfExists(getUserPresetsDir().resolve(clean + ".ambiantica"));
    }

    public List<String> listUserPresets() {
        return listStemsInDir(getUserPresetsDir(), ".ambiantica");
    }

    private List<String> listStemsInDir(Path dir, String ext) {
        if (!Files.isDirectory(dir)) return Collections.emptyList();
        List<String> list = new ArrayList<>();
        try (Stream<Path> walk = Files.list(dir)) {
            walk.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(f -> f.endsWith(ext))
                    .map(f -> f.substring(0, f.length() - ext.length()))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(list::add);
        } catch (IOException ignored) {}
        return list;
    }
}
