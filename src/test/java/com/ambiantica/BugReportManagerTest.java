package com.ambiantica;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.debug.BugReportManager;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.ui.NodeGraphCanvas;
import com.ambiantica.ui.UndoRedoManager;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class BugReportManagerTest {

    @Test
    public void testLogPersistDeduplicateAndExportJsonAndText(@TempDir Path tempDir) throws IOException {
        ProjectManager pm = ProjectManager.getInstance();
        pm.setStorageDirectoryForTest(tempDir);
        BugReportManager mgr = BugReportManager.getInstance();
        mgr.reloadFromStorage();
        mgr.clearAll();

        try {
            NodeRegistry reg = NodeRegistry.getInstance();
            NodeGraph g = new NodeGraph();
            Node tex = reg.createNode("input_texture", "tex1");
            Node blur = reg.createNode("post_blur", "blur1");
            blur.setProperty("mode", "RETRO_SURFACE");
            blur.setCollapsed(true);
            Node out = reg.createNode("output_master", "out1");
            g.addNode(tex); g.addNode(blur); g.addNode(out);
            g.connect("tex1", "rgba", "blur1", "color");
            g.connect("blur1", "out", "out1", "color");

            NodeGraphCanvas canvas = new NodeGraphCanvas(g, new UndoRedoManager());
            canvas.setZoom(0.65);
            canvas.setSelectedNode(blur);

            ShaderCompiler.CompilationResult compRes = new ShaderCompiler().compile(g, "BugTestPack");
            BugReportManager.EnvironmentInfo env = new BugReportManager.EnvironmentInfo(
                    "1.21.1", "1.0.0", "1.8.14-beta.1", "0.8.13",
                    "Test GPU", "OpenGL 4.6", "minecraft:overworld", 120, "fr_fr", "BLENDER_DARK"
            );

            BugReportManager.CapturedContext ctx = BugReportManager.buildHeadlessContext(
                    "TestProj", null, g, canvas, compRes, env);

            // Log two bugs sharing same graph snapshot -> deduplicated into 1 graphSnapshot entry
            BugReportManager.BugEntry b1 = mgr.addBug(
                    "Contour étrange sur le flou rétro",
                    "Visible quand je regarde un bloc proche de l'eau.",
                    BugReportManager.BugCategory.SHADER_RENDER,
                    BugReportManager.BugSeverity.HIGH,
                    true, true, ctx);

            BugReportManager.BugEntry b2 = mgr.addBug(
                    "",
                    "Deuxième souci de test",
                    BugReportManager.BugCategory.VISUAL_UI,
                    BugReportManager.BugSeverity.LOW,
                    true, false, ctx);

            assertEquals("BUG-001", b1.id);
            assertEquals("BUG-002", b2.id);
            assertTrue(b2.title.contains("blur1") || b2.title.contains("Blur"));
            assertNotNull(b1.graphHash);
            assertEquals(b1.graphHash, b2.graphHash);
            assertEquals(2, mgr.getTotalCount());
            assertEquals(2, mgr.getOpenCount());

            // Simulate game restart -> draft must restore cleanly
            mgr.reloadFromStorage();
            assertEquals(2, mgr.getTotalCount());
            assertEquals("Contour étrange sur le flou rétro", mgr.getEntries().get(0).title);

            // Toggle status to FIXED and export JSON + TXT
            assertTrue(mgr.toggleStatus("BUG-002"));
            assertEquals(1, mgr.getOpenCount());

            BugReportManager.ExportResult jsonRes = mgr.exportJson(env);
            assertTrue(Files.exists(jsonRes.archiveFile()));
            assertTrue(Files.exists(jsonRes.latestFile()));
            String jsonRaw = Files.readString(jsonRes.latestFile(), StandardCharsets.UTF_8);
            JsonObject parsed = JsonParser.parseString(jsonRaw).getAsJsonObject();
            assertEquals("ambiantica-bug-report-v1", parsed.get("format").getAsString());
            assertEquals(2, parsed.get("totalBugs").getAsInt());
            assertEquals(1, parsed.get("openBugs").getAsInt());
            assertEquals(1, parsed.get("fixedBugs").getAsInt());
            assertEquals(1, parsed.getAsJsonObject("graphSnapshots").size(),
                    "Duplicate graph snapshots should be deduplicated by hash");
            assertEquals("Test GPU", parsed.getAsJsonObject("environment").get("gpuRenderer").getAsString());

            BugReportManager.ExportResult txtRes = mgr.exportText(env);
            assertTrue(Files.exists(txtRes.archiveFile()));
            assertTrue(Files.exists(txtRes.latestFile()));
            String txtRaw = Files.readString(txtRes.latestFile(), StandardCharsets.UTF_8);
            assertTrue(txtRaw.contains("BUG-001"));
            assertTrue(txtRaw.contains("Contour étrange sur le flou rétro"));
            assertTrue(txtRaw.contains("typeId=post_blur"));
            assertTrue(txtRaw.contains("tex1.rgba -> blur1.color"));
            assertTrue(txtRaw.contains("GRAPH SNAPSHOTS"));

            // Delete and clear fixed prune unused draft state cleanly
            mgr.clearFixed();
            assertEquals(1, mgr.getTotalCount());
            assertTrue(mgr.deleteBug("BUG-001"));
            assertEquals(0, mgr.getTotalCount());
        } finally {
            mgr.clearAll();
            pm.resetSettingsToDefaults();
        }
    }
}
