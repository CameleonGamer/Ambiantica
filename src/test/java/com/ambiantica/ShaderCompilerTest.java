package com.ambiantica;

import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.core.preset.PresetLibrary;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ShaderCompilerTest {

    @Test
    public void testCompileRealisticPreset() {
        NodeGraph graph = PresetLibrary.createPresetGraph("realistic_cinematic");
        ShaderCompiler compiler = new ShaderCompiler();

        ShaderCompiler.CompilationResult result = compiler.compile(graph, "RealisticTest");
        assertTrue(result.isSuccess(), "Compilation should succeed without errors: " + result.getErrors());
        assertNotNull(result.getShaderPack());

        String glsl = result.getGeneratedGlsl();
        assertTrue(glsl.contains("#version 330 compatibility"));
        assertTrue(glsl.contains("/* DRAWBUFFERS:0 */"));
        assertTrue(glsl.contains("linearizeDepthAcc"));
        assertTrue(glsl.contains("tonemapACES"));
        assertTrue(glsl.contains("gl_FragData[0] ="));

        // Check ShaderPack structure
        assertEquals(5, result.getShaderPack().getFiles().size());
        assertTrue(result.getShaderPack().getFiles().containsKey("shaders/composite.fsh"));
        assertTrue(result.getShaderPack().getFiles().containsKey("shaders/composite.vsh"));
        assertTrue(result.getShaderPack().getFiles().containsKey("shaders/shaders.properties"));
    }

    @Test
    public void testCompileToonCelPreset() {
        NodeGraph graph = PresetLibrary.createPresetGraph("anime_cel_shaded");
        ShaderCompiler compiler = new ShaderCompiler();

        ShaderCompiler.CompilationResult result = compiler.compile(graph, "AnimeTest");
        assertTrue(result.isSuccess(), "Compilation should succeed: " + result.getErrors());

        String glsl = result.getGeneratedGlsl();
        assertTrue(glsl.contains("applyCelShading"));
        assertTrue(glsl.contains("applyColorGrading"));
    }

    @Test
    public void testCompileBlockOutlinesPreset() {
        NodeGraph graph = PresetLibrary.createPresetGraph("comic_block_outlines");
        ShaderCompiler compiler = new ShaderCompiler();

        ShaderCompiler.CompilationResult result = compiler.compile(graph, "ComicTest");
        assertTrue(result.isSuccess(), "Compilation should succeed: " + result.getErrors());

        String glsl = result.getGeneratedGlsl();
        assertTrue(glsl.contains("calculateBlockEdges"));
        assertTrue(glsl.contains("edge_"));
    }

    @Test
    public void testCompileAllPresets() {
        ShaderCompiler compiler = new ShaderCompiler();
        for (PresetLibrary.Preset p : PresetLibrary.getAvailablePresets()) {
            NodeGraph graph = PresetLibrary.createPresetGraph(p.id());
            ShaderCompiler.CompilationResult result = compiler.compile(graph, p.name());
            assertTrue(result.isSuccess(), "Preset " + p.id() + " failed to compile: " + result.getErrors());
            assertNotNull(result.getGeneratedGlsl());
        }
    }

    @Test
    public void testAllRegistryNodesCompile() {
        NodeRegistry reg = NodeRegistry.getInstance();
        ShaderCompiler compiler = new ShaderCompiler();

        // Ensure we have at least 40 node templates registered
        assertTrue(reg.getAllTemplates().size() >= 40, "Should have 40+ registered nodes, found: " + reg.getAllTemplates().size());

        for (Node template : reg.getAllTemplates()) {
            if ("output_master".equals(template.getTypeId())) continue;

            NodeGraph graph = new NodeGraph();
            Node node = reg.createNode(template.getTypeId(), "n_test");
            Node out = reg.createNode("output_master", "n_out");

            graph.addNode(node);
            graph.addNode(out);

            // Connect first output if available to output node color
            if (!node.getOutputs().isEmpty()) {
                var firstOut = node.getOutputs().get(0);
                if (firstOut.getType().canConnectTo(out.getInputPin("color").getType())) {
                    graph.connect(node.getId(), firstOut.getId(), out.getId(), "color");
                }
            }

            ShaderCompiler.CompilationResult result = compiler.compile(graph, "Test_" + template.getTypeId());
            assertTrue(result.isSuccess(), "Node " + template.getTypeId() + " failed to compile: " + result.getErrors());
            assertNotNull(result.getGeneratedGlsl());
        }
    }

    @Test
    public void testSurfaceMaskNode() {
        NodeGraph graph = new NodeGraph();
        var reg = com.ambiantica.core.graph.NodeRegistry.getInstance();
        var tex = reg.createNode("input_texture", "tex");
        var cel = reg.createNode("lighting_cel_shading", "cel");
        var mask = reg.createNode("mask_surface", "mask");
        var out = reg.createNode("output_master", "out");

        graph.addNode(tex);
        graph.addNode(cel);
        graph.addNode(mask);
        graph.addNode(out);

        graph.connect("tex", "rgba", "cel", "color");
        graph.connect("cel", "out", "mask", "surfaceColor");
        graph.connect("tex", "rgba", "mask", "skyColor");
        graph.connect("mask", "out", "out", "color");

        ShaderCompiler compiler = new ShaderCompiler();
        var res = compiler.compile(graph, "MaskTest");
        assertTrue(res.isSuccess());
        assertTrue(res.getGeneratedGlsl().contains("mask_surf_"));
    }

    @Test
    public void testPhase1ShaderFixes() {
        NodeGraph graph = new NodeGraph();
        var reg = NodeRegistry.getInstance();
        Node tone = reg.createNode("tone_mapping", "t1");
        tone.setProperty("operator", "FILMIC");
        Node detail = reg.createNode("fx_block_overlay", "d1");
        Node fog = reg.createNode("atmosphere_fog", "f1");
        Node tex = reg.createNode("input_texture", "tx1");
        tex.setProperty("sampler", "colortex1");
        Node out = reg.createNode("output_master", "out");

        graph.addNode(tex);
        graph.addNode(detail);
        graph.addNode(fog);
        graph.addNode(tone);
        graph.addNode(out);

        graph.connect("tx1", "rgba", "d1", "color");
        graph.connect("d1", "out", "f1", "color");
        graph.connect("f1", "out", "t1", "color");
        graph.connect("t1", "out", "out", "color");

        var res = new ShaderCompiler().compile(graph, "Phase1FixTest");
        assertTrue(res.isSuccess(), "Compile failed: " + res.getErrors());
        String glsl = res.getGeneratedGlsl();
        assertTrue(glsl.contains("tonemapFilmic"), "Filmic operator must emit tonemapFilmic");
        assertTrue(glsl.contains("reconstructDetailNormal"), "BlockDetailOverlay must use normal check for topOnly");
        assertTrue(glsl.contains("uniform sampler2D colortex1;"), "Custom texture sampler uniform should be required");
        assertTrue(glsl.contains("uniform sampler2D depthtex1;"), "VolumetricFog must require pre-translucent depthtex1 for clouds");
        assertTrue(glsl.contains("_isSkyOrCloud"), "VolumetricFog must classify sky/clouds consistently via depthtex1");
        assertTrue(glsl.contains("_borderBlend"), "VolumetricFog must blend chunk borders smoothly into horizon fog");
        assertTrue(glsl.contains("_skyElev"), "VolumetricFog sky blend must roll off smoothly into upper sky");
        assertTrue(glsl.contains("uniform float near;") && glsl.contains("uniform float far;"), "Real near/far uniforms must be emitted");
    }

    @Test
    public void testMultiPassBloomChaining() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph graph = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node cel = reg.createNode("lighting_cel_shading", "cel");
        Node bloom = reg.createNode("post_bloom", "bloom");
        Node chroma = reg.createNode("post_chromatic_aberration", "chroma");
        Node out = reg.createNode("output_master", "out");

        graph.addNode(tx);
        graph.addNode(cel);
        graph.addNode(bloom);
        graph.addNode(chroma);
        graph.addNode(out);

        graph.connect("tx", "rgba", "cel", "color");
        graph.connect("cel", "out", "bloom", "color");
        graph.connect("bloom", "out", "chroma", "color");
        graph.connect("chroma", "out", "out", "color");

        var res = new ShaderCompiler().compile(graph, "MultiPassTest");
        assertTrue(res.isSuccess(), "MultiPass compilation failed: " + res.getErrors());
        Map<String, String> files = res.getShaderPack().getFiles();
        assertTrue(files.containsKey("shaders/composite.fsh"));
        assertTrue(files.containsKey("shaders/composite1.fsh"));
        assertTrue(files.containsKey("shaders/composite2.fsh"));
        assertTrue(files.get("shaders/composite.fsh").contains("/* DRAWBUFFERS:0 */"));
        assertTrue(files.get("shaders/composite1.fsh").contains("/* DRAWBUFFERS:0 */"));
        assertTrue(files.get("shaders/composite2.fsh").contains("/* DRAWBUFFERS:0 */"));
    }

    @Test
    public void testCrossPassDiamondRoutingAndPruning() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph graph = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node cel = reg.createNode("lighting_cel_shading", "cel");
        Node bloom = reg.createNode("post_bloom", "bloom");
        Node lerp = reg.createNode("math_lerp", "lerp");
        Node orphan = reg.createNode("post_crt_scanlines", "orphan_unused");
        Node out = reg.createNode("output_master", "out");

        graph.addNode(tx);
        graph.addNode(cel);
        graph.addNode(bloom);
        graph.addNode(lerp);
        graph.addNode(orphan);
        graph.addNode(out);

        // Diamond: tx feeds cel (pass 0) -> bloom (pass 1), AND tx feeds lerp (pass 1)
        graph.connect("tx", "rgba", "cel", "color");
        graph.connect("cel", "out", "bloom", "color");
        graph.connect("tx", "rgba", "lerp", "a");
        graph.connect("bloom", "out", "lerp", "b");
        graph.connect("lerp", "out", "out", "color");

        var res = new ShaderCompiler().compile(graph, "DiamondTest");
        assertTrue(res.isSuccess(), "Diamond compilation failed: " + res.getErrors());
        Map<String, String> files = res.getShaderPack().getFiles();

        assertTrue(files.containsKey("shaders/composite.fsh"));
        assertTrue(files.containsKey("shaders/composite1.fsh"));
        String pass0 = files.get("shaders/composite.fsh");
        String pass1 = files.get("shaders/composite1.fsh");

        // Orphan scanlines must be pruned completely
        assertFalse(pass0.contains("crtDistort") || pass1.contains("crtDistort"), "Disconnected node must be pruned");
        // Cross-pass auxiliary colortex3 must be emitted in pass0 and read in pass1
        assertTrue(pass0.contains("/* DRAWBUFFERS:03 */"), "Expected DRAWBUFFERS:03 in pass0:\n" + pass0);
        assertTrue(pass1.contains("uniform sampler2D colortex3;"), "Expected colortex3 uniform in pass1:\n" + pass1);
    }

    @Test
    public void testWorldFeaturesAndBraceBalance() {
        for (String presetId : new String[]{"vibrant_3d_shadows", "glowing_ores_fantasy"}) {
            NodeGraph graph = PresetLibrary.createPresetGraph(presetId);
            var res = new ShaderCompiler().compile(graph, "World_" + presetId);
            assertTrue(res.isSuccess(), presetId + " compile failed: " + res.getErrors());

            Map<String, String> files = res.getShaderPack().getFiles();
            assertTrue(files.containsKey("shaders/block.properties"), presetId + " missing block.properties");
            assertTrue(files.containsKey("shaders/gbuffers_terrain.fsh"), presetId + " missing gbuffers_terrain.fsh");
            assertTrue(files.containsKey("shaders/gbuffers_terrain.vsh"), presetId + " missing gbuffers_terrain.vsh");
            assertTrue(files.containsKey("shaders/gbuffers_water.fsh"), presetId + " missing gbuffers_water.fsh");

            if ("vibrant_3d_shadows".equals(presetId)) {
                assertTrue(files.containsKey("shaders/shadow.fsh"), "Expected shadow.fsh for vibrant_3d_shadows");
                assertTrue(files.containsKey("shaders/shadow.vsh"), "Expected shadow.vsh for vibrant_3d_shadows");
                String waterPassGlsl = files.get("shaders/composite1.fsh");
                assertNotNull(waterPassGlsl, "Expected WaterSurfaceNode to isolate its pass after WavingFoliage");
                assertTrue(waterPassGlsl.contains("evalWaterSSR"), "Water shader must include Screen-Space World Reflections");
                assertTrue(waterPassGlsl.contains("gbufferProjection * vec4"), "SSR must project rays using gbufferProjection");
            }

            // Verify every generated GLSL shader file has balanced braces
            for (Map.Entry<String, String> entry : files.entrySet()) {
                if (entry.getKey().endsWith(".fsh") || entry.getKey().endsWith(".vsh")) {
                    String src = entry.getValue();
                    long opens = src.chars().filter(ch -> ch == '{').count();
                    long closes = src.chars().filter(ch -> ch == '}').count();
                    assertEquals(opens, closes, "Unbalanced braces in " + entry.getKey() + " for " + presetId);
                }
            }
        }
    }

    @Test
    public void testMuteAndIsolatePreview() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph graph = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node scan = reg.createNode("post_crt_scanlines", "scan");
        Node vig = reg.createNode("post_vignette", "vig");
        Node out = reg.createNode("output_master", "out");

        graph.addNode(tx);
        graph.addNode(scan);
        graph.addNode(vig);
        graph.addNode(out);

        graph.connect("tx", "rgba", "scan", "color");
        graph.connect("scan", "out", "vig", "color");
        graph.connect("vig", "out", "out", "color");

        // 1. Mute vignette -> vig effect omitted, scanlines remains
        vig.setMuted(true);
        var mutedRes = new ShaderCompiler().compile(graph, "MuteTest");
        assertTrue(mutedRes.isSuccess());
        String mutedGlsl = mutedRes.getGeneratedGlsl();
        assertTrue(mutedGlsl.contains("crtDistort"), "Unmuted upstream node should remain");
        assertFalse(mutedGlsl.contains("vig_"), "Muted vignette should be bypassed");

        // 2. Isolate Preview on scan node -> stops at scan even if vig is unmuted
        vig.setMuted(false);
        var isoRes = new ShaderCompiler().compile(graph, "IsoTest", "scan");
        assertTrue(isoRes.isSuccess(), "Isolate preview failed: " + isoRes.getErrors());
        String isoGlsl = isoRes.getGeneratedGlsl();
        assertTrue(isoGlsl.contains("crtDistort"), "Isolated node effect should appear");
        assertFalse(isoGlsl.contains("vig_"), "Downstream node after isolated node should not run");
    }

    @Test
    public void testExposedIrisOptionsAndLangGeneration() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph graph = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node fl = reg.createNode("const_float", "fexp");
        fl.setProperty("value", "1.75");
        fl.setProperty("exposed", "true");
        fl.setProperty("optionName", "Sun Boost");

        Node col = reg.createNode("const_color", "cexp");
        col.setProperty("r", "0.90");
        col.setProperty("g", "0.40");
        col.setProperty("b", "0.10");
        col.setProperty("exposed", "true");
        col.setProperty("optionName", "Sky Tint");

        Node blend = reg.createNode("color_blend", "bl");
        Node grade = reg.createNode("color_correction", "cc");
        Node out = reg.createNode("output_master", "out");

        graph.addNode(tx);
        graph.addNode(fl);
        graph.addNode(col);
        graph.addNode(blend);
        graph.addNode(grade);
        graph.addNode(out);

        graph.connect("tx", "rgba", "bl", "base");
        graph.connect("cexp", "rgba", "bl", "blend");
        graph.connect("bl", "out", "cc", "color");
        graph.connect("fexp", "val", "cc", "exposure");
        graph.connect("cc", "out", "out", "color");

        var res = new ShaderCompiler().compile(graph, "OptionsPack");
        assertTrue(res.isSuccess(), "Compilation failed: " + res.getErrors());

        Map<String, String> files = res.getShaderPack().getFiles();
        String props = files.get("shaders/shaders.properties");
        assertNotNull(props);
        assertTrue(props.contains("screen="), "Exposed options must generate screen= in shaders.properties");
        assertTrue(props.contains("AMBIANTICA_SUN_BOOST_FEXP"), "Missing float macro in properties:\n" + props);
        assertTrue(props.contains("AMBIANTICA_SKY_TINT_CEXP_R"), "Missing color macro in properties:\n" + props);

        assertTrue(files.containsKey("shaders/lang/en_us.lang"));
        assertTrue(files.containsKey("shaders/lang/fr_fr.lang"));
        String enLang = files.get("shaders/lang/en_us.lang");
        assertTrue(enLang.contains("option.AMBIANTICA_SUN_BOOST_FEXP=Sun Boost"));

        String glsl = res.getGeneratedGlsl();
        assertTrue(glsl.contains("#define AMBIANTICA_SUN_BOOST_FEXP 1.7500 // ["), "Missing Iris option #define:\n" + glsl);
        assertTrue(glsl.contains("1.7500"), "Default value must be included in option choices");
        String slidersLine = java.util.Arrays.stream(props.split("\n"))
                .filter(l -> l.startsWith("sliders="))
                .findFirst().orElse("");
        assertFalse(slidersLine.isEmpty(), "Default SLIDER mode must register sliders= in shaders.properties:\n" + props);
        assertTrue(slidersLine.contains("AMBIANTICA_SUN_BOOST_FEXP"), "Float slider macro must be in sliders= list:\n" + props);
        assertTrue(slidersLine.contains("AMBIANTICA_SKY_TINT_CEXP_R"), "Color slider macro must be in sliders= list:\n" + props);

        // Now verify Iris BUTTONS mode with custom choices omits macro from sliders= and emits exact choices
        fl.setProperty("irisType", "BUTTONS");
        fl.setProperty("irisChoices", "0.5 1.0 1.75 2.5");
        col.setProperty("irisType", "BUTTONS");
        var btnRes = new ShaderCompiler().compile(graph, "OptionsButtonsPack");
        assertTrue(btnRes.isSuccess(), "Buttons mode compile failed: " + btnRes.getErrors());
        String btnProps = btnRes.getShaderPack().getFiles().get("shaders/shaders.properties");
        assertFalse(btnProps.contains("sliders="), "BUTTONS mode must not emit sliders= in shaders.properties:\n" + btnProps);
        String btnGlsl = btnRes.getGeneratedGlsl();
        assertTrue(btnGlsl.contains("#define AMBIANTICA_SUN_BOOST_FEXP 1.7500 // [0.5000 1.0000 1.7500 2.5000]"),
                "Custom button choices must appear in option define:\n" + btnGlsl);

        // And verify SLIDER mode with custom min/max/step generates custom range
        fl.setProperty("irisType", "SLIDER");
        fl.setProperty("irisMin", "0.25");
        fl.setProperty("irisMax", "3.0");
        fl.setProperty("irisStep", "0.25");
        var customSliderRes = new ShaderCompiler().compile(graph, "CustomSliderPack");
        assertTrue(customSliderRes.isSuccess());
        String customGlsl = customSliderRes.getGeneratedGlsl();
        assertTrue(customGlsl.contains("0.2500") && customGlsl.contains("3.0000"),
                "Custom min/max slider bounds must appear in define:\n" + customGlsl);
    }

    @Test
    public void testVignetteNormalizedAndAllToneMappingOperators() {
        NodeRegistry reg = NodeRegistry.getInstance();
        String[] operators = {"ACES", "REINHARD", "FILMIC", "NEUTRAL"};
        for (String op : operators) {
            NodeGraph g = new NodeGraph();
            Node tx = reg.createNode("input_texture", "tx");
            Node vig = reg.createNode("post_vignette", "vig");
            Node tm = reg.createNode("tone_mapping", "tm");
            tm.setProperty("operator", op);
            Node out = reg.createNode("output_master", "out");
            g.addNode(tx);
            g.addNode(vig);
            g.addNode(tm);
            g.addNode(out);
            g.connect("tx", "rgba", "vig", "color");
            g.connect("vig", "out", "tm", "color");
            g.connect("tm", "out", "out", "color");

            var res = new ShaderCompiler().compile(g, "TM_" + op);
            assertTrue(res.isSuccess(), "Tone mapping operator " + op + " failed: " + res.getErrors());
            String glsl = res.getGeneratedGlsl();
            assertTrue(glsl.contains("1.41421356"), "Vignette must use normalized corner radial distance");
            switch (op) {
                case "ACES" -> assertTrue(glsl.contains("tonemapACES("));
                case "REINHARD" -> assertTrue(glsl.contains("tonemapReinhard("));
                case "FILMIC" -> assertTrue(glsl.contains("tonemapFilmic("));
                case "NEUTRAL" -> assertTrue(glsl.contains("tonemapNeutral("));
            }
        }
    }

    @Test
    public void testAllPresetsFullyConnectedAndNodeBugFixes() {
        for (PresetLibrary.Preset preset : PresetLibrary.getAvailablePresets()) {
            NodeGraph g = PresetLibrary.createPresetGraph(preset.id());
            assertTrue(g.getConnections().size() >= g.getNodes().size() - 1,
                    "Preset " + preset.id() + " has disconnected nodes! conns=" + g.getConnections().size() + ", nodes=" + g.getNodes().size());
            var res = new ShaderCompiler().compile(g, "Check_" + preset.id());
            assertTrue(res.isSuccess(), "Preset " + preset.id() + " failed: " + res.getErrors());
        }

        // Verify retro_arcade_crt multi-pass splits Pixelate -> CRT -> Chromatic cleanly
        NodeGraph crtGraph = PresetLibrary.createPresetGraph("retro_arcade_crt");
        var crtRes = new ShaderCompiler().compile(crtGraph, "RetroTest");
        assertTrue(crtRes.isSuccess());
        Map<String, String> crtFiles = crtRes.getShaderPack().getFiles();
        assertTrue(crtFiles.containsKey("shaders/composite.fsh"));
        assertTrue(crtFiles.containsKey("shaders/composite1.fsh"));
        assertTrue(crtFiles.containsKey("shaders/composite2.fsh"));
        assertTrue(crtFiles.get("shaders/composite.fsh").contains("pix_uv_"), "Pixelate should run in pass 0");
        assertTrue(crtFiles.get("shaders/composite1.fsh").contains("crtDistort"), "CRT should run in pass 1");

        // Verify World Constant wiring + Surface Direction Sky exclusion + BlockOutlines disparity
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g2 = new NodeGraph();
        Node tx = reg.createNode("input_texture", "tx");
        Node fl = reg.createNode("const_float", "fl");
        fl.setProperty("value", "0.25");
        Node dir = reg.createNode("fx_block_direction", "dir");
        Node outl = reg.createNode("fx_block_outlines", "outl");
        Node out = reg.createNode("output_master", "out");
        g2.addNode(tx);
        g2.addNode(fl);
        g2.addNode(dir);
        g2.addNode(outl);
        g2.addNode(out);
        g2.connect("tx", "rgba", "dir", "color");
        g2.connect("dir", "out", "outl", "color");
        g2.connect("outl", "out", "out", "color");
        g2.connect("fl", "val", "out", "waterWaveHeight");

        var res2 = new ShaderCompiler().compile(g2, "BugfixCheck");
        assertTrue(res2.isSuccess(), "BugfixCheck failed: " + res2.getErrors());
        String fsh = res2.getShaderPack().getFile("shaders/composite.fsh");
        assertTrue(fsh.contains("dispLap"), "BlockOutlines must use projective disparity Laplacian");
        assertTrue(fsh.contains("_isSurf"), "BlockSurfaceDirection must exclude sky via surface mask");
        assertTrue(res2.getShaderPack().getFiles().containsKey("shaders/gbuffers_water.vsh"));
        assertTrue(res2.getShaderPack().getFile("shaders/gbuffers_water.vsh").contains("0.2500"),
                "Connected FloatConstantNode must drive waterWaveHeight in gbuffers_water.vsh");
    }

    @Test
    public void testConditionLogicAndBiomeSwitching() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph graph = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node bio = reg.createNode("cond_biome", "bio");
        bio.setProperty("biome", "NETHER");
        Node env = reg.createNode("cond_world_env", "env");
        Node ply = reg.createNode("cond_player_state", "ply");
        Node cmp = reg.createNode("logic_compare", "cmp");
        cmp.setProperty("operator", "GREATER");
        Node gate = reg.createNode("logic_gate", "gate");
        gate.setProperty("gate", "OR");
        Node fx = reg.createNode("color_correction", "fx");
        Node branch = reg.createNode("logic_if_branch", "branch");
        branch.setProperty("mode", "HARD");
        Node out = reg.createNode("output_master", "out");

        graph.addNode(tx);
        graph.addNode(bio);
        graph.addNode(env);
        graph.addNode(ply);
        graph.addNode(cmp);
        graph.addNode(gate);
        graph.addNode(fx);
        graph.addNode(branch);
        graph.addNode(out);

        assertTrue(graph.connect("bio", "temperature", "cmp", "a"));
        assertTrue(graph.connect("cmp", "boolOut", "gate", "a"), "BOOLEAN -> FLOAT auto cast must succeed");
        assertTrue(graph.connect("env", "isNight", "gate", "b"));
        assertTrue(graph.connect("ply", "isSneaking", "branch", "trueFloat"));
        assertTrue(graph.connect("gate", "out", "branch", "condition"));
        assertTrue(graph.connect("tx", "rgba", "fx", "color"));
        assertTrue(graph.connect("fx", "out", "branch", "trueColor"));
        assertTrue(graph.connect("tx", "rgba", "branch", "falseColor"));
        assertTrue(graph.connect("branch", "out", "out", "color"));

        var res = new ShaderCompiler().compile(graph, "ConditionTest");
        assertTrue(res.isSuccess(), "Condition compilation failed: " + res.getErrors());
        String glsl = res.getGeneratedGlsl();
        String condProps = res.getShaderPack().getFiles().get("shaders/shaders.properties");

        assertTrue(glsl.contains("uniform int biome_category;"));
        assertTrue(glsl.contains("uniform int biome_precipitation;"));
        assertTrue(glsl.contains("uniform float bio_bio_sel;"), "Smoothed biome mode must declare custom float uniform");
        assertTrue(condProps.contains("uniform.float.bio_bio_sel=smooth(if(biome_category == 16, 1.0, 0.0), 3.75)"),
                "Default 1.5s smooth biome transition must register Iris smooth() uniform:\n" + condProps);
        assertTrue(glsl.contains("uniform bool is_sneaking;"));
        assertTrue(glsl.contains("uniform ivec2 eyeBrightnessSmooth;"));
        assertTrue(glsl.contains("? ("), "HARD branch mode must emit ternary branch");

        // Verify explicit instant biome switching (transition = 0.0) omits smooth() and emits direct GLSL check
        bio.setProperty("transition", "0.0");
        var instantRes = new ShaderCompiler().compile(graph, "ConditionInstantTest");
        assertTrue(instantRes.isSuccess(), "Instant biome compile failed: " + instantRes.getErrors());
        assertTrue(instantRes.getGeneratedGlsl().contains("biome_category == 16"),
                "Zero transition must check biome_category == 16 directly in GLSL");
        assertFalse(instantRes.getShaderPack().getFiles().get("shaders/shaders.properties").contains("uniform.float.bio_bio_sel"),
                "Zero transition must not emit custom smooth() uniform");

        // Also validate the built-in adaptive_night_biome preset compiles cleanly across multi-pass
        NodeGraph adaptive = PresetLibrary.createPresetGraph("adaptive_night_biome");
        var adapRes = new ShaderCompiler().compile(adaptive, "AdaptiveNightBiome");
        assertTrue(adapRes.isSuccess(), "Adaptive preset failed: " + adapRes.getErrors());
        assertTrue(adapRes.getShaderPack().getFiles().containsKey("shaders/composite1.fsh"),
                "Adaptive preset should split underwater pass after snow/night condition tree");
    }

    @Test
    public void testBlockMaterialTorchLightExcludesSkyAndClearsColortex1() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node mat = reg.createNode("mask_block_material", "mat");
        Node pow = reg.createNode("math_op", "pow");
        pow.setProperty("operator", "POW");
        Node col = reg.createNode("const_color", "col");
        Node blend = reg.createNode("color_blend", "blend");
        Node out = reg.createNode("output_master", "out");

        g.addNode(mat);
        g.addNode(pow);
        g.addNode(col);
        g.addNode(blend);
        g.addNode(out);

        assertTrue(g.connect("mat", "torchLight", "pow", "a"));
        assertTrue(g.connect("col", "rgba", "blend", "blend"));
        assertTrue(g.connect("pow", "out", "blend", "opacity"));
        assertTrue(g.connect("blend", "add", "out", "color"));

        var res = new ShaderCompiler().compile(g, "TorchSkySafe");
        assertTrue(res.isSuccess(), "Torch sky safety compile failed: " + res.getErrors());
        String glsl = res.getGeneratedGlsl();

        assertTrue(glsl.contains("const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);"),
                "colortex1 must clear to 0 so sky/clouds do not receive torchLight = 1.0");
        assertTrue(glsl.contains("matdata_mat.g * matid_mat_surf") && glsl.contains("> 0.00001) ? pow("),
                "torchLight must be masked by surface check and POW must guard base <= 0 against GLSL NaN:\n" + glsl);
    }

    @Test
    public void testUnderwaterGodraysNodeCompilesBothModes() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node gr = reg.createNode("fx_godrays", "gr");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx);
        g.addNode(gr);
        g.addNode(out);
        g.connect("tx", "rgba", "gr", "color");
        g.connect("gr", "out", "out", "color");

        var uwRes = new ShaderCompiler().compile(g, "GodraysUW");
        assertTrue(uwRes.isSuccess(), "Underwater Godrays compile failed: " + uwRes.getErrors());
        String uwGlsl = uwRes.getGeneratedGlsl();
        assertTrue(uwGlsl.contains("evalVolumetricGodrays"));
        assertTrue(uwGlsl.contains("uniform sampler2D shadowtex1;"));
        assertTrue(uwGlsl.contains("uniform int isEyeInWater;"));
        assertTrue(uwGlsl.contains(", 1.0);"), "Default UNDERWATER mode must pass 1.0 underwaterOnly flag:\n" + uwGlsl);
        assertTrue(uwRes.getShaderPack().getFiles().containsKey("shaders/shadow.fsh"),
                "Godrays must activate shadow map generation");

        gr.setProperty("mode", "ALWAYS");
        var alwaysRes = new ShaderCompiler().compile(g, "GodraysAlways");
        assertTrue(alwaysRes.isSuccess(), "Always Godrays compile failed: " + alwaysRes.getErrors());
        assertTrue(alwaysRes.getGeneratedGlsl().contains(", 0.0);"),
                "ALWAYS mode must pass 0.0 underwaterOnly flag:\n" + alwaysRes.getGeneratedGlsl());
    }

    @Test
    public void testBlurNodeCompilesAllModesAndSplitsPass() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node vig = reg.createNode("post_vignette", "vig");
        Node blur = reg.createNode("post_blur", "blur");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx);
        g.addNode(vig);
        g.addNode(blur);
        g.addNode(out);
        g.connect("tx", "rgba", "vig", "color");
        g.connect("vig", "out", "blur", "color");
        g.connect("blur", "out", "out", "color");

        String[] modes = {"GAUSSIAN", "RADIAL", "DIRECTIONAL", "EDGE", "SURFACE"};
        assertNotNull(blur.getInputPin("threshold"), "BlurNode must expose Edge Threshold input pin for Surface Blur");
        for (int i = 0; i < modes.length; i++) {
            blur.setProperty("mode", modes[i]);
            Node cloned = blur.cloneNode("blur_clone");
            assertEquals(modes[i], cloned.getProperty("mode", "GAUSSIAN"),
                    "cloneNode must preserve Blur mode");
            var res = new ShaderCompiler().compile(g, "Blur_" + modes[i]);
            assertTrue(res.isSuccess(), "Blur mode " + modes[i] + " failed: " + res.getErrors());
            assertTrue(res.getGeneratedGlsl().contains("applyPostBlur"),
                    "Missing applyPostBlur helper for " + modes[i]);
            assertTrue(res.getGeneratedGlsl().contains("ambBlurLinDepth"),
                    "Missing linear depth helper for Blur mode " + modes[i]);
            assertTrue(res.getGeneratedGlsl().contains(", " + i + ");"),
                    "Mode code " + i + " expected for " + modes[i] + ":\n" + res.getGeneratedGlsl());
            assertTrue(res.getShaderPack().getFiles().containsKey("shaders/composite1.fsh"),
                    "Blur downstream of Vignette must isolate into composite1.fsh");
        }
    }

    @Test
    public void testDistortionNodeCompilesAllModesAndClonePreservesMode() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node vig = reg.createNode("post_vignette", "vig");
        Node dist = reg.createNode("post_distortion", "dist");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx);
        g.addNode(vig);
        g.addNode(dist);
        g.addNode(out);
        g.connect("tx", "rgba", "vig", "color");
        g.connect("vig", "out", "dist", "color");
        g.connect("dist", "out", "out", "color");

        String[] modes = {"HEAT", "WAVE", "RIPPLE", "LENS", "SWIRL"};
        for (int i = 0; i < modes.length; i++) {
            dist.setProperty("mode", modes[i]);
            Node cloned = dist.cloneNode("dist_clone");
            assertEquals(modes[i], cloned.getProperty("mode", "HEAT"),
                    "cloneNode must preserve Distortion mode");

            var res = new ShaderCompiler().compile(g, "Distort_" + modes[i]);
            assertTrue(res.isSuccess(), "Distortion mode " + modes[i] + " failed: " + res.getErrors());
            assertTrue(res.getGeneratedGlsl().contains("computeDistortedUv"),
                    "Missing computeDistortedUv helper for " + modes[i]);
            assertTrue(res.getGeneratedGlsl().contains(", " + i + ");"),
                    "Mode code " + i + " expected for " + modes[i] + ":\n" + res.getGeneratedGlsl());
            assertTrue(res.getShaderPack().getFiles().containsKey("shaders/composite1.fsh"),
                    "Distortion downstream of Vignette must isolate into composite1.fsh");
        }

        // Also verify Distorted UV output chains cleanly into a second Distortion / Texture node
        Node dist2 = reg.createNode("post_distortion", "dist2");
        dist2.setProperty("mode", "WAVE");
        g.addNode(dist2);
        g.connect("dist", "outUv", "dist2", "uv");
        g.connect("dist2", "out", "out", "color");
        var chainRes = new ShaderCompiler().compile(g, "DistortChain");
        assertTrue(chainRes.isSuccess(), "Chained UV distortion failed: " + chainRes.getErrors());
        assertTrue(chainRes.getGeneratedGlsl().contains("dist_uv_dist"),
                "Chained Distortion must feed distorted UV into downstream node");
    }

    @Test
    public void testRainPuddlesRainStyleAndScreenDropletsCompile() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node puddles = reg.createNode("fx_rain_puddles", "pud");
        Node rain = reg.createNode("fx_rain_style", "rain");
        Node drops = reg.createNode("post_screen_droplets", "drops");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx);
        g.addNode(puddles);
        g.addNode(rain);
        g.addNode(drops);
        g.addNode(out);
        g.connect("tx", "rgba", "pud", "color");
        g.connect("pud", "out", "rain", "color");
        g.connect("rain", "out", "drops", "color");
        g.connect("drops", "out", "out", "color");

        rain.setProperty("mode", "COLORED");
        drops.setProperty("mode", "OUTDOOR_RAIN");
        puddles.setProperty("mode", "RAIN_AUTO");

        var res = new ShaderCompiler().compile(g, "RainSuite");
        assertTrue(res.isSuccess(), "Rain suite compilation failed: " + res.getErrors());
        assertTrue(res.getShaderPack().getFiles().containsKey("shaders/gbuffers_weather.vsh"),
                "RainStyleNode must generate shaders/gbuffers_weather.vsh");
        assertTrue(res.getShaderPack().getFiles().containsKey("shaders/gbuffers_weather.fsh"),
                "RainStyleNode must generate shaders/gbuffers_weather.fsh");
        assertTrue(res.getShaderPack().getFiles().containsKey("shaders/composite1.fsh"),
                "ScreenDroplets downstream of Puddles must isolate into composite1.fsh");
        String weatherFsh = res.getShaderPack().getFile("shaders/gbuffers_weather.fsh");
        assertTrue(weatherFsh.contains("DRAWBUFFERS:0"),
                "gbuffers_weather.fsh must only write colortex0 to preserve colortex1/colortex2 underneath");
        assertTrue(weatherFsh.contains("int mode = 2;"),
                "COLORED mode must emit mode 2 in gbuffers_weather.fsh");

        String glsl = res.getGeneratedGlsl();
        assertTrue(glsl.contains("evalRainPuddleMasks"), "Missing puddle mask evaluation");
        assertTrue(glsl.contains("evalScreenDropletField"), "Missing screen droplet field evaluation");
        assertTrue(glsl.contains("uniform ivec2 eyeBrightness;"), "Droplets must declare raw eyeBrightness");
        assertTrue(glsl.contains("uniform float ambDropSkyVis;"), "Droplets must declare ambDropSkyVis");
        assertFalse(glsl.contains("smoothstep(90.0, 210.0"), "Droplets must not stay active on low indoor skylight");
        assertTrue(glsl.contains("uniform int isEyeInWater;"), "Droplets must declare isEyeInWater");

        puddles.setProperty("mode", "ALWAYS");
        rain.setProperty("mode", "HEAVY_STORM");
        drops.setProperty("mode", "ALWAYS");
        assertEquals("ALWAYS", puddles.cloneNode("pud_c").getProperty("mode", "RAIN_AUTO"));
        assertEquals("HEAVY_STORM", rain.cloneNode("rain_c").getProperty("mode", "SOFT_REALISTIC"));
        assertEquals("ALWAYS", drops.cloneNode("drops_c").getProperty("mode", "OUTDOOR_RAIN"));

        var alwaysRes = new ShaderCompiler().compile(g, "RainSuiteAlways");
        assertTrue(alwaysRes.isSuccess(), "Always mode compilation failed: " + alwaysRes.getErrors());
        assertTrue(alwaysRes.getShaderPack().getFile("shaders/gbuffers_weather.fsh").contains("int mode = 1;"));
        assertTrue(alwaysRes.getGeneratedGlsl().contains(", 2);"), "ALWAYS droplets mode must emit mode code 2");
    }

    @Test
    public void testCrossPassPrimaryHandoffPreservedBeyondNextPassAndAuxOverflowWarns() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node grade = reg.createNode("color_correction", "grade");
        Node bloom = reg.createNode("post_bloom", "bloom");
        Node blur = reg.createNode("post_blur", "blur");
        Node blend = reg.createNode("color_blend", "blend");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx); g.addNode(grade); g.addNode(bloom);
        g.addNode(blur); g.addNode(blend); g.addNode(out);

        g.connect("tx", "rgba", "grade", "color");
        g.connect("grade", "out", "bloom", "color");   // pass 0 -> pass 1 (primary handoff)
        g.connect("bloom", "out", "blur", "color");    // pass 1 -> pass 2 (overwrites colortex0!)
        g.connect("blur", "out", "blend", "base");     // pass 2
        g.connect("grade", "out", "blend", "blend");   // pass 0 -> pass 2 MUST preserve grade via colortex3!
        g.connect("blend", "out", "out", "color");

        var res = new ShaderCompiler().compile(g, "SkipPassPreserve");
        assertTrue(res.isSuccess(), "Skip-pass compile failed: " + res.getErrors());
        String pass0 = res.getShaderPack().getFile("shaders/composite.fsh");
        String pass2 = res.getShaderPack().getFile("shaders/composite2.fsh");
        assertTrue(pass0.contains("DRAWBUFFERS:03"), "Pass 0 must write aux colortex3 for Pass 2 consumer:\n" + pass0);
        assertTrue(pass2.contains("uniform sampler2D colortex3;"), "Pass 2 must sample preserved grade from colortex3:\n" + pass2);

        // Exceeding 4 simultaneous aux buffers must warn rather than silently overflowing
        for (int i = 0; i < 5; i++) {
            Node f = reg.createNode("const_float", "cf_" + i);
            g.addNode(f);
            g.connect("cf_" + i, "val", "blur", i == 0 ? "radius" : (i == 1 ? "amount" : "angle"));
            if (i >= 3) {
                g.connect("cf_" + i, "val", "blend", "factor");
            }
        }
        // Create 5 distinct pass-0 float branches crossing into pass 2
        Node cA = reg.createNode("color_correction", "ca");
        Node cB = reg.createNode("color_correction", "cb");
        Node cC = reg.createNode("color_correction", "cc");
        Node cD = reg.createNode("color_correction", "cd");
        Node cE = reg.createNode("color_correction", "ce");
        g.addNode(cA); g.addNode(cB); g.addNode(cC); g.addNode(cD); g.addNode(cE);
        g.connect("tx", "rgba", "ca", "color"); g.connect("tx", "rgba", "cb", "color");
        g.connect("tx", "rgba", "cc", "color"); g.connect("tx", "rgba", "cd", "color"); g.connect("tx", "rgba", "ce", "color");
        Node b1 = reg.createNode("color_blend", "b1");
        Node b2 = reg.createNode("color_blend", "b2");
        Node b3 = reg.createNode("color_blend", "b3");
        Node b4 = reg.createNode("color_blend", "b4");
        g.addNode(b1); g.addNode(b2); g.addNode(b3); g.addNode(b4);
        g.connect("blur", "out", "b1", "base");
        g.connect("ca", "out", "b1", "blend");
        g.connect("b1", "out", "b2", "base");
        g.connect("cb", "out", "b2", "blend");
        g.connect("b2", "out", "b3", "base");
        g.connect("cc", "out", "b3", "blend");
        g.connect("b3", "out", "b4", "base");
        g.connect("cd", "out", "b4", "blend");
        g.connect("b4", "out", "blend", "base");
        g.connect("ce", "out", "blend", "factor");
        var warnRes = new ShaderCompiler().compile(g, "OverflowWarn");
        assertTrue(warnRes.isSuccess());
        assertFalse(warnRes.getWarnings().isEmpty(), "More than 4 simultaneous cross-pass branches must warn");
    }

    @Test
    public void testPostTargetScopesAndMaskPinsOnPostAndColorNodes() {
        NodeRegistry reg = NodeRegistry.getInstance();

        String[] newMaskIds = {
                "fx_pixelate", "post_bloom", "post_halation", "post_chromatic_aberration",
                "post_dof", "post_tilt_shift", "post_crt_scanlines", "post_film_grain",
                "color_posterize", "tone_mapping", "post_auto_exposure", "post_action_feedback",
                "post_lens_flare", "post_vignette", "color_dither",
                "color_correction", "color_hsv_vibrance", "color_split_toning", "color_lift_gamma_gain"
        };
        for (String id : newMaskIds) {
            Node n = reg.createNode(id, "m_" + id);
            assertNotNull(n.getInputPin("mask"), "Expected mask input pin on " + id);
            assertEquals("1.0", n.getInputPin("mask").getDefaultValue(), "Mask default must be 1.0 on " + id);
            assertNotNull(n.getSecondarySelectorSpec(), "Expected Apply To secondary selector on " + id);
            assertEquals("targetScope", n.getSecondarySelectorSpec().propertyKey());
            n.setProperty("targetScope", "WORLD_BLOCKS");
            Node cloned = n.cloneNode("c_" + id);
            assertEquals("WORLD_BLOCKS", cloned.getProperty("targetScope", "ALL"), "cloneNode must preserve targetScope on " + id);
        }

        // WORLD_BLOCKS Blur uses depthtex0 only without enabling terrain/water gbuffers
        NodeGraph worldBlurG = new NodeGraph();
        worldBlurG.addNode(reg.createNode("input_texture", "tx"));
        Node surfMask = reg.createNode("mask_surface", "sm");
        Node worldBlur = reg.createNode("post_blur", "blurW");
        worldBlur.setProperty("targetScope", "WORLD_BLOCKS");
        worldBlurG.addNode(surfMask);
        worldBlurG.addNode(worldBlur);
        worldBlurG.addNode(reg.createNode("output_master", "out"));
        worldBlurG.connect("tx", "rgba", "blurW", "color");
        worldBlurG.connect("sm", "isSurface", "blurW", "amount");
        worldBlurG.connect("blurW", "out", "out", "color");

        var worldRes = new ShaderCompiler().compile(worldBlurG, "WorldBlocksBlur");
        assertTrue(worldRes.isSuccess(), "WORLD_BLOCKS blur failed: " + worldRes.getErrors());
        String worldFsh = worldRes.getShaderPack().getFile("shaders/composite.fsh");
        assertTrue(worldFsh.contains("applyPostBlurDepth"), "WORLD_BLOCKS must emit edge-safe applyPostBlurDepth");
        assertTrue(worldFsh.contains("ambTargetMatchDepth"), "WORLD_BLOCKS must check neighbor depth targets");
        assertFalse(worldRes.getShaderPack().getFiles().containsKey("shaders/gbuffers_terrain.fsh"),
                "WORLD_BLOCKS must not force terrain gbuffer pass");
        assertFalse(worldFsh.contains("colortex1"), "WORLD_BLOCKS must not declare colortex1");

        // SOLID_BLOCKS / WATER_ONLY + parallel WORLD_BLOCKS in same pass
        NodeGraph multiTargetG = new NodeGraph();
        multiTargetG.addNode(reg.createNode("input_texture", "tx"));
        Node blurSky = reg.createNode("post_blur", "b_sky");
        blurSky.setProperty("targetScope", "SKY_ONLY");
        Node blurSolid = reg.createNode("post_blur", "b_solid");
        blurSolid.setProperty("mode", "SURFACE");
        blurSolid.setProperty("targetScope", "SOLID_BLOCKS");
        Node pixWater = reg.createNode("fx_pixelate", "pix_w");
        pixWater.setProperty("targetScope", "WATER_ONLY");
        Node blend = reg.createNode("color_blend", "bl");
        blend.setProperty("targetScope", "WORLD_BLOCKS");
        multiTargetG.addNode(blurSky);
        multiTargetG.addNode(blurSolid);
        multiTargetG.addNode(pixWater);
        multiTargetG.addNode(blend);
        multiTargetG.addNode(reg.createNode("output_master", "out"));
        multiTargetG.connect("tx", "rgba", "b_sky", "color");
        multiTargetG.connect("tx", "rgba", "b_solid", "color");
        multiTargetG.connect("b_sky", "out", "bl", "base");
        multiTargetG.connect("b_solid", "out", "bl", "blend");
        multiTargetG.connect("bl", "out", "pix_w", "color");
        multiTargetG.connect("pix_w", "outColor", "out", "color");

        var multiRes = new ShaderCompiler().compile(multiTargetG, "MultiTargetPost");
        assertTrue(multiRes.isSuccess(), "Multi-target post graph failed: " + multiRes.getErrors());
        assertTrue(multiRes.getShaderPack().getFiles().containsKey("shaders/gbuffers_terrain.fsh"),
                "SOLID_BLOCKS / WATER_ONLY must enable terrain material gbuffers");
        assertTrue(multiRes.getShaderPack().getFiles().containsKey("shaders/gbuffers_water.fsh"),
                "SOLID_BLOCKS / WATER_ONLY must enable water material gbuffers");
        assertTrue(multiRes.getShaderPack().getFiles().containsKey("shaders/gbuffers_hand.fsh"),
                "Must generate gbuffers_hand.fsh tagging first-person hand");
        assertTrue(multiRes.getShaderPack().getFiles().containsKey("shaders/gbuffers_hand_water.fsh"),
                "Must generate gbuffers_hand_water.fsh tagging translucent held items");
        assertTrue(multiRes.getShaderPack().getFile("shaders/gbuffers_hand.fsh").contains("0.027451"),
                "gbuffers_hand.fsh must write material ID 7/255 into colortex1");
        assertTrue(multiRes.getShaderPack().getFile("shaders/gbuffers_hand_water.fsh").contains("0.027451"),
                "gbuffers_hand_water.fsh must write material ID 7/255 into colortex1");
        assertTrue(multiRes.getShaderPack().getFile("shaders/gbuffers_entities.fsh").contains("0.000000"),
                "gbuffers_entities.fsh must keep entity material ID 0.0");
        String multiPass0 = multiRes.getShaderPack().getFile("shaders/composite.fsh");
        String multiPass1 = multiRes.getShaderPack().getFile("shaders/composite1.fsh");
        assertTrue(multiPass0.contains("applyPostBlurDepth"), "SKY_ONLY blur must use applyPostBlurDepth");
        assertTrue(multiPass0.contains("applyPostBlurMat"), "SOLID_BLOCKS blur must use applyPostBlurMat");
        assertTrue(multiPass1.contains("ambTargetMatchMat"), "WATER_ONLY pixelate in pass 1 must check ambTargetMatchMat");
        assertTrue(multiPass1.contains("abs(mat - 7.0) < 0.45"), "Material target matcher must distinguish hand ID 7.0");

        // Spatial post-processing nodes default to NO_HAND so first-person hand stays unaffected out of the box
        for (String spatialId : new String[]{"post_blur", "fx_pixelate", "post_dof", "post_bloom", "post_crt_scanlines"}) {
            Node sp = reg.createNode(spatialId, "def_" + spatialId);
            assertEquals("NO_HAND", sp.getProperty("targetScope", "ALL"),
                    "Spatial post-processing node " + spatialId + " must default to NO_HAND");
        }
        NodeGraph handOnlyG = new NodeGraph();
        handOnlyG.addNode(reg.createNode("input_texture", "tx"));
        Node blurHand = reg.createNode("post_blur", "b_hand");
        blurHand.setProperty("targetScope", "HAND_ONLY");
        handOnlyG.addNode(blurHand);
        handOnlyG.addNode(reg.createNode("output_master", "out"));
        handOnlyG.connect("tx", "rgba", "b_hand", "color");
        handOnlyG.connect("b_hand", "out", "out", "color");
        var handOnlyRes = new ShaderCompiler().compile(handOnlyG, "HandOnlyPost");
        assertTrue(handOnlyRes.isSuccess(), "HAND_ONLY blur failed: " + handOnlyRes.getErrors());
        assertTrue(handOnlyRes.getShaderPack().getFile("shaders/composite.fsh").contains("applyPostBlurMat"),
                "HAND_ONLY must emit applyPostBlurMat");
    }

    @Test
    public void testWorldLockedCoordSpaceOnPostAndPatternNodes() {
        NodeRegistry reg = NodeRegistry.getInstance();
        ShaderCompiler compiler = new ShaderCompiler();
        String[] worldSpaceIds = {
                "fx_pixelate", "post_crt_scanlines", "post_film_grain", "color_dither",
                "post_retro_palette", "post_sketch_blueprint", "post_distortion", "post_glitch_vhs",
                "post_blur", "post_kuwahara_paint", "post_bloom", "post_halation",
                "post_screen_droplets", "post_tilt_shift", "post_vignette", "post_sharpen",
                "post_chromatic_aberration"
        };

        for (String id : worldSpaceIds) {
            Node n = reg.createNode(id, "ws_" + id);
            assertEquals("SCREEN", n.getProperty("coordSpace", "MISSING"),
                    "coordSpace must default to SCREEN on " + id);
            assertTrue(n.getExtraSelectorSpecs().stream().anyMatch(s -> "coordSpace".equals(s.propertyKey())),
                    "Expected coordSpace selector in getExtraSelectorSpecs on " + id);

            n.setProperty("coordSpace", "WORLD");
            Node cloned = n.cloneNode("wc_" + id);
            assertEquals("WORLD", cloned.getProperty("coordSpace", "SCREEN"),
                    "cloneNode must preserve coordSpace=WORLD on " + id);

            NodeGraph g = new NodeGraph();
            g.addNode(reg.createNode("input_texture", "tx"));
            g.addNode(n);
            g.addNode(reg.createNode("output_master", "out"));
            g.connect("tx", "rgba", n.getId(), "color");
            g.connect(n.getId(), n.getOutputs().get(0).getId(), "out", "color");

            var res = compiler.compile(g, "WorldSpace_" + id);
            assertTrue(res.isSuccess(), "WORLD coordSpace failed on " + id + ": " + res.getErrors());
            String comp = res.getShaderPack().getFile("shaders/composite.fsh");
            assertTrue(comp.contains("ambWs"), "Expected ambWs* helper in composite.fsh for " + id);
        }

        // WATER_ONLY + WORLD Pixelate (tangent-plane voxel / sky lock + material gbuffers)
        NodeGraph waterPixG = new NodeGraph();
        waterPixG.addNode(reg.createNode("input_texture", "tx"));
        Node pixWaterWorld = reg.createNode("fx_pixelate", "pix_w");
        pixWaterWorld.setProperty("targetScope", "WATER_ONLY");
        pixWaterWorld.setProperty("coordSpace", "WORLD");
        waterPixG.addNode(pixWaterWorld);
        waterPixG.addNode(reg.createNode("output_master", "out"));
        waterPixG.connect("tx", "rgba", "pix_w", "color");
        waterPixG.connect("pix_w", "outColor", "out", "color");

        var waterPixRes = compiler.compile(waterPixG, "WaterWorldPixelate");
        assertTrue(waterPixRes.isSuccess(), "WATER_ONLY + WORLD pixelate failed: " + waterPixRes.getErrors());
        String waterPixComp = waterPixRes.getShaderPack().getFile("shaders/composite.fsh");
        assertTrue(waterPixComp.contains("ambWsPixelateUv"));
        assertTrue(waterPixComp.contains("ambWsViewNormal"));
        assertTrue(waterPixComp.contains("ambTargetMatchMat"));
        assertTrue(waterPixRes.getShaderPack().getFiles().containsKey("shaders/gbuffers_water.fsh"));
        assertTrue(waterPixRes.getShaderPack().getFiles().containsKey("shaders/gbuffers_hand_water.fsh"));

        // Parallel SCREEN + WORLD Blur in the same pass must coexist cleanly
        NodeGraph parallelBlurG = new NodeGraph();
        parallelBlurG.addNode(reg.createNode("input_texture", "tx"));
        Node blurSc = reg.createNode("post_blur", "b_sc");
        blurSc.setProperty("coordSpace", "SCREEN");
        Node blurWs = reg.createNode("post_blur", "b_ws");
        blurWs.setProperty("mode", "SURFACE");
        blurWs.setProperty("coordSpace", "WORLD");
        Node merge = reg.createNode("color_blend", "bl");
        parallelBlurG.addNode(blurSc);
        parallelBlurG.addNode(blurWs);
        parallelBlurG.addNode(merge);
        parallelBlurG.addNode(reg.createNode("output_master", "out"));
        parallelBlurG.connect("tx", "rgba", "b_sc", "color");
        parallelBlurG.connect("tx", "rgba", "b_ws", "color");
        parallelBlurG.connect("b_sc", "out", "bl", "base");
        parallelBlurG.connect("b_ws", "out", "bl", "blend");
        parallelBlurG.connect("bl", "out", "out", "color");

        var parRes = compiler.compile(parallelBlurG, "ParallelBlurSpaces");
        assertTrue(parRes.isSuccess(), "Parallel SCREEN + WORLD blur failed: " + parRes.getErrors());
        String parComp = parRes.getShaderPack().getFile("shaders/composite.fsh");
        assertTrue(parComp.contains("applyPostBlurDepth"));
        assertTrue(parComp.contains("applyPostBlurDepthWorld"));
    }

    @Test
    public void testRetroSurfaceBlurFiltersWorldTexturesByScopeAndCoexistsWithPbr() {
        NodeRegistry reg = NodeRegistry.getInstance();
        ShaderCompiler compiler = new ShaderCompiler();

        Node bTest = reg.createNode("post_blur", "retro_check");
        assertTrue(bTest.requiresIsolatedPass(), "Screen blur modes must isolate pass");
        bTest.setProperty("mode", "RETRO_SURFACE");
        assertFalse(bTest.requiresIsolatedPass(), "RETRO_SURFACE runs in gbuffers without forcing composite split");
        assertEquals("RETRO_SURFACE", bTest.cloneNode("retro_clone").getProperty("mode", "GAUSSIAN"));

        // 1. NO_HAND (default): blurs blocks, water & entities while keeping first-person hand crisp
        NodeGraph noHandG = new NodeGraph();
        Node tx = reg.createNode("input_texture", "tx");
        Node cc = reg.createNode("color_correction", "cc");
        Node blurNoHand = reg.createNode("post_blur", "retro_nohand");
        blurNoHand.setProperty("mode", "RETRO_SURFACE");
        blurNoHand.getInputPin("radius").setDefaultValue("8.0");
        noHandG.addNode(tx); noHandG.addNode(cc); noHandG.addNode(blurNoHand); noHandG.addNode(reg.createNode("output_master", "out"));
        noHandG.connect("tx", "rgba", "cc", "color");
        noHandG.connect("cc", "out", "retro_nohand", "color");
        noHandG.connect("retro_nohand", "out", "out", "color");

        var noHandRes = compiler.compile(noHandG, "RetroNoHand");
        assertTrue(noHandRes.isSuccess(), "Retro NO_HAND failed: " + noHandRes.getErrors());
        var filesNoHand = noHandRes.getShaderPack().getFiles();
        assertFalse(filesNoHand.containsKey("shaders/composite1.fsh"), "RETRO_SURFACE must not split composite pass");
        assertTrue(filesNoHand.get("shaders/gbuffers_terrain.vsh").contains("retroTileMin"));
        assertTrue(filesNoHand.get("shaders/gbuffers_terrain.fsh").contains("ambSampleRetroTexture("));
        assertTrue(filesNoHand.get("shaders/gbuffers_water.fsh").contains("ambSampleRetroTexture("));
        assertTrue(filesNoHand.get("shaders/gbuffers_entities.fsh").contains("ambSampleRetroTexture("));
        assertFalse(filesNoHand.get("shaders/gbuffers_hand.fsh").contains("ambSampleRetroTexture("), "Hand must remain crisp in NO_HAND");
        assertFalse(filesNoHand.get("shaders/gbuffers_hand_water.fsh").contains("ambSampleRetroTexture("), "Held translucent must remain crisp in NO_HAND");

        // 2. ALL + PBR + POM coexistence
        NodeGraph pbrAllG = new NodeGraph();
        Node pbr = reg.createNode("pbr_material_reader", "pbr");
        Node pom = reg.createNode("pbr_parallax_pom", "pom");
        Node blurAll = reg.createNode("post_blur", "retro_all");
        blurAll.setProperty("mode", "RETRO_SURFACE");
        blurAll.setProperty("targetScope", "ALL");
        blurAll.getInputPin("radius").setDefaultValue("12.0");
        pbrAllG.addNode(reg.createNode("input_texture", "tx"));
        pbrAllG.addNode(pbr); pbrAllG.addNode(pom); pbrAllG.addNode(blurAll); pbrAllG.addNode(reg.createNode("output_master", "out"));
        pbrAllG.connect("tx", "rgba", "pbr", "color");
        pbrAllG.connect("pbr", "out", "pom", "color");
        pbrAllG.connect("pom", "out", "retro_all", "color");
        pbrAllG.connect("retro_all", "out", "out", "color");

        var pbrAllRes = compiler.compile(pbrAllG, "RetroAllPbrPom");
        assertTrue(pbrAllRes.isSuccess(), "Retro ALL + PBR + POM failed: " + pbrAllRes.getErrors());
        var filesAll = pbrAllRes.getShaderPack().getFiles();
        String terrPbr = filesAll.get("shaders/gbuffers_terrain.fsh");
        assertTrue(terrPbr.contains("clampPomUv("));
        assertTrue(terrPbr.contains("ambSampleRetroTexture("));
        assertTrue(filesAll.get("shaders/gbuffers_hand.fsh").contains("ambSampleRetroTexture("), "ALL must also filter hand");
        assertTrue(filesAll.get("shaders/gbuffers_hand.fsh").contains("0.027451"), "Hand ID 7/255 must still be preserved");

        // 3. WATER_ONLY blurs water without filtering solid terrain blocks
        NodeGraph waterG = new NodeGraph();
        Node blurW = reg.createNode("post_blur", "retro_w");
        blurW.setProperty("mode", "RETRO_SURFACE");
        blurW.setProperty("targetScope", "WATER_ONLY");
        waterG.addNode(reg.createNode("input_texture", "tx"));
        waterG.addNode(blurW);
        waterG.addNode(reg.createNode("output_master", "out"));
        waterG.connect("tx", "rgba", "retro_w", "color");
        waterG.connect("retro_w", "out", "out", "color");

        var waterRes = compiler.compile(waterG, "RetroWaterOnly");
        assertTrue(waterRes.isSuccess(), "Retro WATER_ONLY failed: " + waterRes.getErrors());
        assertFalse(waterRes.getShaderPack().getFile("shaders/gbuffers_terrain.fsh").contains("ambSampleRetroTexture("));
        assertTrue(waterRes.getShaderPack().getFile("shaders/gbuffers_water.fsh").contains("(isWaterBlock > 0.5) ? true : false"));
    }
}
