package com.ambiantica.core.debug;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.graph.*;
import com.ambiantica.ui.AmbianticaI18n;
import com.ambiantica.ui.NodeGraphCanvas;
import com.google.gson.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * In-game bug tracker and diagnostic exporter for Ambiantica.
 * Persists a draft list of user-reported bugs with captured node/graph/compiler/Iris snapshots
 * and exports clean AI-readable {@code .json} or {@code .txt} files.
 */
public class BugReportManager {

    private static final BugReportManager INSTANCE = new BugReportManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);

    public enum BugCategory {
        VISUAL_UI("gui.ambiantica.bug.cat.visual", "Node UI / Visual"),
        CONNECTION("gui.ambiantica.bug.cat.connection", "Pin Wiring"),
        SHADER_RENDER("gui.ambiantica.bug.cat.shader", "In-World Shader Render"),
        GLSL_COMPILE("gui.ambiantica.bug.cat.glsl", "GLSL / Iris Error"),
        CRASH_PERF("gui.ambiantica.bug.cat.perf", "Freeze / Crash / Perf"),
        OTHER("gui.ambiantica.bug.cat.other", "Other");

        private final String i18nKey;
        private final String fallback;

        BugCategory(String i18nKey, String fallback) {
            this.i18nKey = i18nKey;
            this.fallback = fallback;
        }

        public String getLabel() {
            return AmbianticaI18n.tr(i18nKey, fallback);
        }
    }

    public enum BugSeverity {
        HIGH("gui.ambiantica.bug.sev.high", "High"),
        MEDIUM("gui.ambiantica.bug.sev.medium", "Medium"),
        LOW("gui.ambiantica.bug.sev.low", "Low");

        private final String i18nKey;
        private final String fallback;

        BugSeverity(String i18nKey, String fallback) {
            this.i18nKey = i18nKey;
            this.fallback = fallback;
        }

        public String getLabel() {
            return AmbianticaI18n.tr(i18nKey, fallback);
        }
    }

    public enum BugStatus {
        OPEN,
        FIXED
    }

    public record EnvironmentInfo(
            String minecraftVersion,
            String modVersion,
            String irisVersion,
            String sodiumVersion,
            String gpuRenderer,
            String glVersion,
            String dimension,
            int fps,
            String languageMode,
            String studioTheme
    ) {}

    public record CanvasSnapshot(
            double zoom,
            double panX,
            double panY,
            int nodeCount,
            int connectionCount,
            int screenWidth,
            int screenHeight
    ) {}

    public record NodeSnapshot(
            String id,
            String typeId,
            String title,
            String category,
            boolean collapsed,
            boolean muted,
            double x,
            double y,
            double displayWidth,
            double displayHeight,
            Map<String, String> properties,
            List<String> inputPins,
            List<String> outputPins
    ) {}

    public record CompilerSnapshot(
            boolean compiled,
            boolean success,
            List<String> errors,
            List<String> warnings,
            List<String> generatedFiles
    ) {}

    public record IrisSnapshot(
            boolean reloadAttempted,
            boolean irisDetected,
            boolean pipelineOk,
            String summary,
            String details
    ) {}

    public record CapturedContext(
            String projectName,
            String isolatedPreviewNodeId,
            EnvironmentInfo environment,
            CanvasSnapshot canvas,
            NodeSnapshot selectedNode,
            CompilerSnapshot compiler,
            IrisSnapshot iris,
            List<String> recentLogLines,
            NodeGraph graph
    ) {}

    public static final class BugEntry {
        public String id;
        public String createdAt;
        public BugStatus status;
        public BugSeverity severity;
        public BugCategory category;
        public String title;
        public String description;
        public String projectName;
        public String isolatedPreviewNodeId;
        public EnvironmentInfo environment;
        public CanvasSnapshot canvas;
        public NodeSnapshot selectedNode;
        public CompilerSnapshot compiler;
        public IrisSnapshot iris;
        public List<String> recentLogLines = new ArrayList<>();
        public String graphHash;
    }

    public record ExportResult(Path archiveFile, Path latestFile, int bugCount, String format) {}

    private final List<BugEntry> entries = new ArrayList<>();
    private final Map<String, String> graphSnapshots = new LinkedHashMap<>();
    private EnvironmentInfo latestEnvironment;
    private int nextSequence = 1;
    private Path loadedStorageDir = null;

    private BugReportManager() {}

    public static BugReportManager getInstance() {
        return INSTANCE;
    }

    public synchronized Path getReportsDir() {
        return ProjectManager.getInstance().getStorageDir().resolve("bug-reports");
    }

    private Path getDraftPath() {
        return getReportsDir().resolve("bugs-draft.json");
    }

    private synchronized void ensureLoaded() {
        Path currentDir = ProjectManager.getInstance().getStorageDir();
        if (!Objects.equals(loadedStorageDir, currentDir)) {
            loadedStorageDir = currentDir;
            loadDraftInternal();
        }
    }

    public synchronized void reloadFromStorage() {
        loadedStorageDir = ProjectManager.getInstance().getStorageDir();
        loadDraftInternal();
    }

    public synchronized List<BugEntry> getEntries() {
        ensureLoaded();
        return Collections.unmodifiableList(new ArrayList<>(entries));
    }

    public synchronized int getTotalCount() {
        ensureLoaded();
        return entries.size();
    }

    public synchronized int getOpenCount() {
        ensureLoaded();
        int c = 0;
        for (BugEntry e : entries) {
            if (e.status == BugStatus.OPEN) c++;
        }
        return c;
    }

    public synchronized BugEntry addBug(String rawTitle, String rawDescription,
                                        BugCategory category, BugSeverity severity,
                                        boolean includeGraphSnapshot, boolean includeDiagnostics,
                                        CapturedContext ctx) {
        ensureLoaded();
        BugEntry entry = new BugEntry();
        entry.id = String.format(Locale.US, "BUG-%03d", nextSequence++);
        entry.createdAt = OffsetDateTime.now().withNano(0).toString();
        entry.status = BugStatus.OPEN;
        entry.category = category != null ? category : BugCategory.OTHER;
        entry.severity = severity != null ? severity : BugSeverity.MEDIUM;

        String cleanTitle = rawTitle == null ? "" : rawTitle.trim();
        String cleanDesc = rawDescription == null ? "" : rawDescription.trim();
        if (cleanTitle.isEmpty()) {
            String nodeSuffix = (ctx != null && ctx.selectedNode() != null)
                    ? (" - " + ctx.selectedNode().title() + " (" + ctx.selectedNode().typeId() + ")")
                    : "";
            cleanTitle = "[" + entry.category.getLabel() + "]" + nodeSuffix + " #" + entry.id;
        }
        entry.title = cleanTitle;
        entry.description = cleanDesc;

        if (ctx != null) {
            entry.projectName = ctx.projectName();
            entry.isolatedPreviewNodeId = ctx.isolatedPreviewNodeId();
            entry.environment = ctx.environment();
            if (ctx.environment() != null) {
                this.latestEnvironment = ctx.environment();
            }
            entry.canvas = ctx.canvas();
            entry.selectedNode = ctx.selectedNode();
            if (includeDiagnostics) {
                entry.compiler = ctx.compiler();
                entry.iris = ctx.iris();
                if (ctx.recentLogLines() != null) {
                    entry.recentLogLines = new ArrayList<>(ctx.recentLogLines());
                }
            }
            if (includeGraphSnapshot && ctx.graph() != null) {
                String json = GraphSerializer.serialize(ctx.graph());
                String hash = shortHash(json);
                graphSnapshots.putIfAbsent(hash, json);
                entry.graphHash = hash;
            }
        }

        entries.add(entry);
        pruneUnusedGraphSnapshots();
        saveDraftInternal();
        return entry;
    }

    public synchronized boolean toggleStatus(String bugId) {
        ensureLoaded();
        for (BugEntry e : entries) {
            if (Objects.equals(e.id, bugId)) {
                e.status = (e.status == BugStatus.OPEN) ? BugStatus.FIXED : BugStatus.OPEN;
                saveDraftInternal();
                return true;
            }
        }
        return false;
    }

    public synchronized boolean deleteBug(String bugId) {
        ensureLoaded();
        boolean removed = entries.removeIf(e -> Objects.equals(e.id, bugId));
        if (removed) {
            pruneUnusedGraphSnapshots();
            saveDraftInternal();
        }
        return removed;
    }

    public synchronized void clearFixed() {
        ensureLoaded();
        if (entries.removeIf(e -> e.status == BugStatus.FIXED)) {
            pruneUnusedGraphSnapshots();
            saveDraftInternal();
        }
    }

    public synchronized void clearAll() {
        ensureLoaded();
        entries.clear();
        graphSnapshots.clear();
        nextSequence = 1;
        saveDraftInternal();
    }

    public synchronized String buildJsonReport(EnvironmentInfo fallbackEnv) {
        ensureLoaded();
        EnvironmentInfo env = latestEnvironment != null ? latestEnvironment : fallbackEnv;
        JsonObject root = new JsonObject();
        root.addProperty("format", "ambiantica-bug-report-v1");
        root.addProperty("exportedAt", OffsetDateTime.now().withNano(0).toString());
        root.addProperty("totalBugs", entries.size());
        root.addProperty("openBugs", getOpenCount());
        root.addProperty("fixedBugs", entries.size() - getOpenCount());
        if (env != null) {
            root.add("environment", GSON.toJsonTree(env));
        }

        JsonArray bugsArr = new JsonArray();
        for (BugEntry e : entries) {
            bugsArr.add(GSON.toJsonTree(e));
        }
        root.add("bugs", bugsArr);

        JsonObject snapsObj = new JsonObject();
        for (Map.Entry<String, String> snap : graphSnapshots.entrySet()) {
            try {
                snapsObj.add(snap.getKey(), JsonParser.parseString(snap.getValue()));
            } catch (Exception ex) {
                snapsObj.addProperty(snap.getKey(), snap.getValue());
            }
        }
        root.add("graphSnapshots", snapsObj);
        return GSON.toJson(root);
    }

    public synchronized String buildTextReport(EnvironmentInfo fallbackEnv) {
        ensureLoaded();
        EnvironmentInfo env = latestEnvironment != null ? latestEnvironment : fallbackEnv;
        StringBuilder sb = new StringBuilder();
        sb.append("====================================================================\n");
        sb.append("AMBIANTICA BUG REPORT\n");
        sb.append("Exported: ").append(OffsetDateTime.now().withNano(0)).append("\n");
        sb.append("Summary : ").append(entries.size()).append(" total | ")
                .append(getOpenCount()).append(" OPEN | ")
                .append(entries.size() - getOpenCount()).append(" FIXED\n");
        if (env != null) {
            sb.append("Env     : MC ").append(safeStr(env.minecraftVersion()))
                    .append(" | Ambiantica ").append(safeStr(env.modVersion()))
                    .append(" | Iris ").append(safeStr(env.irisVersion()))
                    .append(" | Sodium ").append(safeStr(env.sodiumVersion())).append("\n");
            sb.append("Graphics: GPU=").append(safeStr(env.gpuRenderer()))
                    .append(" | GL=").append(safeStr(env.glVersion()))
                    .append(" | FPS=").append(env.fps())
                    .append(" | Dim=").append(safeStr(env.dimension())).append("\n");
            sb.append("Studio  : lang=").append(safeStr(env.languageMode()))
                    .append(" | theme=").append(safeStr(env.studioTheme())).append("\n");
        }
        sb.append("====================================================================\n\n");

        if (entries.isEmpty()) {
            sb.append("(No bugs recorded yet)\n");
            return sb.toString();
        }

        for (BugEntry e : entries) {
            sb.append("--------------------------------------------------------------------\n");
            sb.append("[").append(safeStr(e.id)).append("] ")
                    .append("[").append(e.status).append("] ")
                    .append("[").append(e.severity).append("] ")
                    .append("[").append(e.category).append("] ")
                    .append(safeStr(e.title)).append("\n");
            sb.append("Time    : ").append(safeStr(e.createdAt))
                    .append(" | Project: ").append(safeStr(e.projectName));
            if (e.isolatedPreviewNodeId != null) {
                sb.append(" | IsolatedPreview: ").append(e.isolatedPreviewNodeId);
            }
            sb.append("\n");

            if (e.canvas != null) {
                sb.append(String.format(Locale.US,
                        "Canvas  : zoom=%.2f pan=(%.1f, %.1f) screen=%dx%d nodes=%d wires=%d%n",
                        e.canvas.zoom(), e.canvas.panX(), e.canvas.panY(),
                        e.canvas.screenWidth(), e.canvas.screenHeight(),
                        e.canvas.nodeCount(), e.canvas.connectionCount()));
            }
            if (e.description != null && !e.description.isBlank()) {
                sb.append("\nDescription:\n");
                for (String line : e.description.split("\n", -1)) {
                    sb.append("  ").append(line).append("\n");
                }
            }
            if (e.selectedNode != null) {
                NodeSnapshot sn = e.selectedNode;
                sb.append("\nSelected Node:\n");
                sb.append(String.format(Locale.US,
                        "  id=%s typeId=%s title=\"%s\" cat=%s collapsed=%s muted=%s pos=(%.1f, %.1f) size=(%.1fx%.1f)%n",
                        sn.id(), sn.typeId(), sn.title(), sn.category(),
                        sn.collapsed(), sn.muted(), sn.x(), sn.y(), sn.displayWidth(), sn.displayHeight()));
                if (sn.properties() != null && !sn.properties().isEmpty()) {
                    sb.append("  properties=").append(sn.properties()).append("\n");
                }
            }
            if (e.compiler != null) {
                sb.append("\nCompiler: compiled=").append(e.compiler.compiled())
                        .append(" success=").append(e.compiler.success())
                        .append(" errors=").append(e.compiler.errors() != null ? e.compiler.errors().size() : 0)
                        .append(" warnings=").append(e.compiler.warnings() != null ? e.compiler.warnings().size() : 0)
                        .append("\n");
                if (e.compiler.errors() != null) {
                    for (String err : e.compiler.errors()) {
                        sb.append("  ERROR: ").append(err).append("\n");
                    }
                }
                if (e.compiler.warnings() != null) {
                    for (String w : e.compiler.warnings()) {
                        sb.append("  WARN : ").append(w).append("\n");
                    }
                }
            }
            if (e.iris != null && e.iris.reloadAttempted()) {
                sb.append("\nIris Runtime: detected=").append(e.iris.irisDetected())
                        .append(" ok=").append(e.iris.pipelineOk())
                        .append(" summary=\"").append(safeStr(e.iris.summary())).append("\"\n");
                if (e.iris.details() != null && !e.iris.details().isBlank()) {
                    for (String line : e.iris.details().split("\n", -1)) {
                        sb.append("  ").append(line).append("\n");
                    }
                }
            }
            if (e.recentLogLines != null && !e.recentLogLines.isEmpty()) {
                sb.append("\nRecent Log Errors/Warnings:\n");
                for (String logLine : e.recentLogLines) {
                    sb.append("  ").append(logLine).append("\n");
                }
            }
            if (e.graphHash != null) {
                sb.append("\nGraph Snapshot Hash: ").append(e.graphHash).append("\n");
            }
            sb.append("\n");
        }

        if (!graphSnapshots.isEmpty()) {
            sb.append("====================================================================\n");
            sb.append("GRAPH SNAPSHOTS (DEDUPLICATED)\n");
            sb.append("====================================================================\n");
            for (Map.Entry<String, String> snap : graphSnapshots.entrySet()) {
                sb.append("\n### Snapshot ").append(snap.getKey()).append(" ###\n");
                appendReadableGraphSummary(sb, snap.getValue());
                sb.append("Raw Graph JSON:\n").append(snap.getValue()).append("\n");
            }
        }

        return sb.toString();
    }

    public synchronized ExportResult exportJson(EnvironmentInfo fallbackEnv) throws IOException {
        return exportInternal("json", buildJsonReport(fallbackEnv));
    }

    public synchronized ExportResult exportText(EnvironmentInfo fallbackEnv) throws IOException {
        return exportInternal("txt", buildTextReport(fallbackEnv));
    }

    private ExportResult exportInternal(String ext, String content) throws IOException {
        ensureLoaded();
        Path dir = getReportsDir();
        Files.createDirectories(dir);
        String stamp = OffsetDateTime.now().format(FILE_TS);
        Path archive = dir.resolve("bug-report-" + stamp + "." + ext);
        Path latest = dir.resolve("latest-bug-report." + ext);
        Files.writeString(archive, content, StandardCharsets.UTF_8);
        Files.writeString(latest, content, StandardCharsets.UTF_8);
        return new ExportResult(archive, latest, entries.size(), ext.toUpperCase(Locale.ROOT));
    }

    public static CapturedContext buildHeadlessContext(
            String projectName,
            String isolatedPreviewNodeId,
            NodeGraph graph,
            NodeGraphCanvas canvas,
            ShaderCompiler.CompilationResult compilerResult,
            EnvironmentInfo env
    ) {
        Node sel = canvas != null ? canvas.getSelectedNode() : null;
        return new CapturedContext(
                projectName,
                isolatedPreviewNodeId,
                env,
                buildCanvasSnapshot(graph, canvas, 0, 0),
                buildNodeSnapshot(sel),
                buildCompilerSnapshot(compilerResult),
                null,
                Collections.emptyList(),
                graph
        );
    }

    public static CanvasSnapshot buildCanvasSnapshot(NodeGraph graph, NodeGraphCanvas canvas, int screenW, int screenH) {
        int nc = graph != null ? graph.getNodes().size() : 0;
        int cc = graph != null ? graph.getConnections().size() : 0;
        if (canvas == null) {
            return new CanvasSnapshot(1.0, 0.0, 0.0, nc, cc, screenW, screenH);
        }
        return new CanvasSnapshot(canvas.getZoom(), canvas.getPanX(), canvas.getPanY(), nc, cc, screenW, screenH);
    }

    public static NodeSnapshot buildNodeSnapshot(Node n) {
        if (n == null) return null;
        List<String> ins = new ArrayList<>();
        for (Pin p : n.getInputs()) {
            ins.add(p.getId() + ":" + p.getType().name() + "=" + p.getDefaultValue());
        }
        List<String> outs = new ArrayList<>();
        for (Pin p : n.getOutputs()) {
            outs.add(p.getId() + ":" + p.getType().name());
        }
        return new NodeSnapshot(
                n.getId(), n.getTypeId(), n.getTitle(), n.getCategory().name(),
                n.isCollapsed(), n.isMuted(),
                n.getX(), n.getY(), n.getDisplayWidth(), n.getDisplayHeight(),
                new LinkedHashMap<>(n.getProperties()),
                ins, outs
        );
    }

    public static CompilerSnapshot buildCompilerSnapshot(ShaderCompiler.CompilationResult res) {
        if (res == null) {
            return new CompilerSnapshot(false, false, List.of(), List.of(), List.of());
        }
        List<String> files = res.getShaderPack() != null
                ? new ArrayList<>(res.getShaderPack().getFiles().keySet())
                : List.of();
        return new CompilerSnapshot(
                true, res.isSuccess(),
                new ArrayList<>(res.getErrors()),
                new ArrayList<>(res.getWarnings()),
                files
        );
    }

    private void saveDraftInternal() {
        try {
            Path dir = getReportsDir();
            Files.createDirectories(dir);
            JsonObject draft = new JsonObject();
            draft.addProperty("nextSequence", nextSequence);
            if (latestEnvironment != null) {
                draft.add("latestEnvironment", GSON.toJsonTree(latestEnvironment));
            }
            JsonArray arr = new JsonArray();
            for (BugEntry e : entries) {
                arr.add(GSON.toJsonTree(e));
            }
            draft.add("bugs", arr);

            JsonObject snaps = new JsonObject();
            for (Map.Entry<String, String> snap : graphSnapshots.entrySet()) {
                snaps.addProperty(snap.getKey(), snap.getValue());
            }
            draft.add("graphSnapshots", snaps);
            Files.writeString(getDraftPath(), GSON.toJson(draft), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[Ambiantica] Failed to save bug draft: " + e.getMessage());
        }
    }

    private void loadDraftInternal() {
        entries.clear();
        graphSnapshots.clear();
        latestEnvironment = null;
        nextSequence = 1;
        Path path = getDraftPath();
        if (!Files.exists(path)) return;
        try {
            JsonObject draft = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            if (draft.has("nextSequence")) {
                nextSequence = Math.max(1, draft.get("nextSequence").getAsInt());
            }
            if (draft.has("latestEnvironment") && draft.get("latestEnvironment").isJsonObject()) {
                latestEnvironment = GSON.fromJson(draft.get("latestEnvironment"), EnvironmentInfo.class);
            }
            if (draft.has("graphSnapshots") && draft.get("graphSnapshots").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : draft.get("graphSnapshots").getAsJsonObject().entrySet()) {
                    graphSnapshots.put(e.getKey(), e.getValue().getAsString());
                }
            }
            if (draft.has("bugs") && draft.get("bugs").isJsonArray()) {
                for (JsonElement el : draft.get("bugs").getAsJsonArray()) {
                    BugEntry parsed = GSON.fromJson(el, BugEntry.class);
                    if (parsed != null) {
                        if (parsed.status == null) parsed.status = BugStatus.OPEN;
                        if (parsed.category == null) parsed.category = BugCategory.OTHER;
                        if (parsed.severity == null) parsed.severity = BugSeverity.MEDIUM;
                        if (parsed.recentLogLines == null) parsed.recentLogLines = new ArrayList<>();
                        entries.add(parsed);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[Ambiantica] Could not load bug draft: " + e.getMessage());
        }
    }

    private void pruneUnusedGraphSnapshots() {
        Set<String> used = new HashSet<>();
        for (BugEntry e : entries) {
            if (e.graphHash != null) used.add(e.graphHash);
        }
        graphSnapshots.keySet().retainAll(used);
    }

    private static void appendReadableGraphSummary(StringBuilder sb, String graphJson) {
        try {
            NodeGraph g = GraphSerializer.deserialize(graphJson);
            sb.append("Nodes (").append(g.getNodes().size()).append("):\n");
            for (Node n : g.getNodes()) {
                sb.append(String.format(Locale.US, "  - %s (%s) pos=(%.0f,%.0f) collapsed=%s muted=%s props=%s%n",
                        n.getId(), n.getTypeId(), n.getX(), n.getY(), n.isCollapsed(), n.isMuted(), n.getProperties()));
            }
            sb.append("Connections (").append(g.getConnections().size()).append("):\n");
            for (Connection c : g.getConnections()) {
                sb.append("  - ").append(c.getFromNodeId()).append(".").append(c.getFromPinId())
                        .append(" -> ").append(c.getToNodeId()).append(".").append(c.getToPinId()).append("\n");
            }
        } catch (Exception ignored) {}
    }

    private static String shortHash(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(12);
            for (int i = 0; i < 6; i++) {
                hex.append(String.format(Locale.ROOT, "%02x", dig[i] & 0xFF));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private static String safeStr(String s) {
        return s == null ? "" : s;
    }
}
