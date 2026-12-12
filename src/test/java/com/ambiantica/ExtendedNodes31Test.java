package com.ambiantica;

import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.graph.GraphSerializer;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.ui.NodeDocumentation;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests covering the 31 new community & advanced shader nodes:
 * registration, bilingual documentation (EN + FR), clone/serialization round-trips,
 * world shader hooks (World Curvature, Lava ID 10006, Stained-Glass Shadow Buffer),
 * custom GLSL expression compilation, and all multi-mode post-processing passes.
 */
public class ExtendedNodes31Test {

    private static final List<String> NEW_31_IDS = List.of(
            "input_world_dynamics", "math_lerp_float", "math_clamp", "logic_switch", "noise_world_3d", "util_custom_glsl",
            "fx_water_absorption", "fx_water_shoreline_foam", "fx_lava_surface",
            "atmosphere_milkyway_nebula", "atmosphere_rainbow", "atmosphere_ground_mist", "atmosphere_dimension_sky",
            "fx_ambient_particles", "fx_world_curvature",
            "shadow_colored_glass", "rt_colored_emissive_light", "lighting_ambient_darkness", "lighting_player_flashlight",
            "post_anti_aliasing", "post_halation", "post_action_feedback", "post_glitch_vhs",
            "post_kuwahara_paint", "post_sketch_blueprint", "post_tilt_shift", "post_retro_palette",
            "color_lift_gamma_gain", "color_channel_mixer", "color_cinematic_look", "color_gradient_map"
    );

    @Test
    public void testAll31NewNodesRegisteredDocumentedAndLocalized() throws Exception {
        assertEquals(31, NEW_31_IDS.size());
        NodeRegistry reg = NodeRegistry.getInstance();
        assertEquals(117, reg.getAllTemplates().size(), "Expected 86 + 31 = 117 registered nodes total");

        JsonObject en = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/ambiantica/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject fr = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/ambiantica/lang/fr_fr.json"), StandardCharsets.UTF_8)).getAsJsonObject();

        for (String typeId : NEW_31_IDS) {
            Node node = reg.createNode(typeId, "test_" + typeId);
            assertNotNull(node, "Missing node in registry: " + typeId);
            assertTrue(NodeDocumentation.hasEntry(typeId), "Missing fallback doc entry for " + typeId);
            assertTrue(en.has("node.ambiantica." + typeId + ".desc"), "Missing en_us .desc for " + typeId);
            assertTrue(en.has("node.ambiantica." + typeId + ".tip"), "Missing en_us .tip for " + typeId);
            assertTrue(fr.has("node.ambiantica." + typeId + ".desc"), "Missing fr_fr .desc for " + typeId);
            assertTrue(fr.has("node.ambiantica." + typeId + ".tip"), "Missing fr_fr .tip for " + typeId);

            Node cloned = node.cloneNode("clone_" + typeId);
            assertEquals(node.getProperties(), cloned.getProperties(), "Clone properties mismatch on " + typeId);
        }
    }

    @Test
    public void testWorldCurvatureLavaMaterialAndColoredGlassShadows() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tex = reg.createNode("input_texture", "tex");
        Node lava = reg.createNode("fx_lava_surface", "lava");
        Node glass = reg.createNode("shadow_colored_glass", "glass");
        Node curve = reg.createNode("fx_world_curvature", "curve");
        curve.setProperty("mode", "ACID_WAVE");
        curve.getInputPin("curvature").setDefaultValue("0.0025");
        curve.getInputPin("startDist").setDefaultValue("6.0");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tex);
        g.addNode(lava);
        g.addNode(glass);
        g.addNode(curve);
        g.addNode(out);

        assertTrue(g.connect("tex", "rgba", "lava", "color"));
        assertTrue(g.connect("lava", "out", "glass", "color"));
        assertTrue(g.connect("glass", "out", "curve", "color"));
        assertTrue(g.connect("curve", "out", "out", "color"));

        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "WorldHooksTest");
        assertTrue(res.isSuccess(), "Compile failed: " + res.getErrors());

        Map<String, String> files = res.getShaderPack().getFiles();
        String props = files.get("shaders/block.properties");
        String terrainVsh = files.get("shaders/gbuffers_terrain.vsh");
        String waterVsh = files.get("shaders/gbuffers_water.vsh");
        String entityVsh = files.get("shaders/gbuffers_entities.vsh");
        String handVsh = files.get("shaders/gbuffers_hand.vsh");
        String shadowVsh = files.get("shaders/shadow.vsh");
        String shadowFsh = files.get("shaders/shadow.fsh");
        String composite = files.get("shaders/composite.fsh");

        assertTrue(props.contains("block.10006 = minecraft:lava minecraft:magma_block"));
        assertTrue(terrainVsh.contains("evalWorldCurvatureOffset("));
        assertTrue(waterVsh.contains("evalWorldCurvatureOffset("));
        assertTrue(entityVsh.contains("evalWorldCurvatureOffset("));
        assertFalse(handVsh.contains("evalWorldCurvatureOffset("), "First-person hand must stay uncurved");
        assertTrue(shadowVsh.contains("evalWorldCurvatureOffset("), "Shadows must match curved world geometry");
        assertTrue(shadowFsh.contains("isCutoutFoliage"), "Shadow fragment must keep cutout leaves crisp while passing stained glass");
        assertTrue(composite.contains("shadowcolor0") && composite.contains("shadowtex0") && composite.contains("shadowtex1"));
        assertTrue(composite.contains("evalLavaSurface("));
    }

    @Test
    public void testCustomGlslNodeAndRoundTripSerialization() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tex = reg.createNode("input_texture", "tex");
        Node dyn = reg.createNode("input_world_dynamics", "dyn");
        Node clamp = reg.createNode("math_clamp", "clp");
        clamp.setProperty("mode", "PING_PONG");
        Node custom = reg.createNode("util_custom_glsl", "cglsl");
        custom.setProperty("snippet", "CUSTOM_EXPR");
        custom.setProperty("customColorExpr", "vec4(col.rgb * (0.8 + a * 0.2), col.a)");
        custom.setProperty("customFloatExpr", "clamp(a * 0.5 + b * 0.5, 0.0, 1.0)");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tex);
        g.addNode(dyn);
        g.addNode(clamp);
        g.addNode(custom);
        g.addNode(out);

        assertTrue(g.connect("dyn", "wetness", "clp", "value"));
        assertTrue(g.connect("clp", "out", "cglsl", "a"));
        assertTrue(g.connect("tex", "rgba", "cglsl", "color"));
        assertTrue(g.connect("cglsl", "outColor", "out", "color"));

        NodeGraph roundTrip = GraphSerializer.deserialize(GraphSerializer.serialize(g));
        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(roundTrip, "CustomGlslTest");
        assertTrue(res.isSuccess(), "Compile failed: " + res.getErrors());

        String composite = res.getShaderPack().getFile("shaders/composite.fsh");
        assertTrue(composite.contains("uniform float wetness;"));
        assertTrue(composite.contains("cglsl_outc_cglsl"));
        assertTrue(composite.contains("(0.8 + cglsl_a_cglsl * 0.2)"));
        assertTrue(composite.contains("cglsl_col_cglsl.a"), "Swizzle .a must not be rewritten into variable cglsl_a_cglsl:\n" + composite);
        assertFalse(composite.contains(".cglsl_a"), "Detected swizzle corruption:\n" + composite);

        // Unbalanced parentheses in live typing must safely fall back instead of producing invalid GLSL
        custom.setProperty("customColorExpr", "vec4(col.rgb, col.a");
        ShaderCompiler.CompilationResult badExprRes = new ShaderCompiler().compile(g, "CustomGlslFallback");
        assertTrue(badExprRes.isSuccess());
        assertTrue(badExprRes.getShaderPack().getFile("shaders/composite.fsh").contains("= cglsl_col_cglsl;"));
    }

    @Test
    public void testAllRegisteredNodesCompileDuplicatedWithHyphenatedIds() {
        NodeRegistry reg = NodeRegistry.getInstance();
        ShaderCompiler compiler = new ShaderCompiler();
        for (Node template : reg.getAllTemplates()) {
            String typeId = template.getTypeId();
            if ("output_master".equals(typeId)) continue;

            NodeGraph g = new NodeGraph();
            Node tex = reg.createNode("input_texture", "tex");
            Node n1 = reg.createNode(typeId, "node-a1");
            Node n2 = reg.createNode(typeId, "node-b2");
            Node out = reg.createNode("output_master", "out");
            g.addNode(tex); g.addNode(n1); g.addNode(n2); g.addNode(out);

            if (n1.getInputPin("color") != null && n1.getOutputPin("out") != null) {
                g.connect("tex", "rgba", "node-a1", "color");
                g.connect("node-a1", "out", "node-b2", "color");
                g.connect("node-b2", "out", "out", "color");
            } else if (!n1.getOutputs().isEmpty() && !n1.getOutputs().get(0).getType().canConnectTo(out.getInputPin("color").getType())) {
                Node blend = reg.createNode("math_lerp", "blend");
                g.addNode(blend);
                g.connect("tex", "rgba", "blend", "a");
                g.connect("node-b2", n2.getOutputs().get(0).getId(), "blend", "t");
                g.connect("blend", "out", "out", "color");
            } else if (!n1.getOutputs().isEmpty()) {
                g.connect("node-b2", n2.getOutputs().get(0).getId(), "out", "color");
            }

            ShaderCompiler.CompilationResult res = compiler.compile(g, "Dup_" + typeId);
            assertTrue(res.isSuccess(), "Duplicated node " + typeId + " failed: " + res.getErrors());
        }
    }

    @Test
    public void testEachNewNodeCompilesIndividuallyWithValidGlsl() {
        NodeRegistry reg = NodeRegistry.getInstance();
        for (String typeId : NEW_31_IDS) {
            NodeGraph g = new NodeGraph();
            Node tex = reg.createNode("input_texture", "tex");
            Node tested = reg.createNode(typeId, "n_test");
            Node out = reg.createNode("output_master", "out");
            g.addNode(tex);
            g.addNode(tested);
            g.addNode(out);

            if (tested.getInputPin("color") != null) {
                assertTrue(g.connect("tex", "rgba", "n_test", "color"), "Wire color failed for " + typeId);
            }
            if (tested.getOutputPin("out") != null) {
                assertTrue(g.connect("n_test", "out", "out", "color"), "Wire out->master failed for " + typeId);
            } else if (tested.getOutputPin("outColor") != null) {
                assertTrue(g.connect("n_test", "outColor", "out", "color"), "Wire outColor->master failed for " + typeId);
            } else {
                // Float-output utility nodes (math_lerp_float, math_clamp, input_world_dynamics, noise_world_3d)
                Node cLerp = reg.createNode("math_lerp", "c_lerp");
                g.addNode(cLerp);
                String pinOut = tested.getOutputs().get(0).getId();
                assertTrue(g.connect("tex", "rgba", "c_lerp", "a"));
                assertTrue(g.connect("n_test", pinOut, "c_lerp", "t"));
                assertTrue(g.connect("c_lerp", "out", "out", "color"));
            }

            ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "Single_" + typeId);
            assertTrue(res.isSuccess(), "Node " + typeId + " failed compilation: " + res.getErrors());
            assertTrue(res.getErrors().isEmpty(), "Node " + typeId + " produced errors: " + res.getErrors());
        }
    }
}
