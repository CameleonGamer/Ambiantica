package com.ambiantica;

import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.core.graph.Pin;
import com.ambiantica.core.graph.PinType;
import com.ambiantica.nodes.impl.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ExtendedNodesTest {

    @Test
    public void testAll27NewNodesRegisteredAndDocumented() {
        NodeRegistry reg = NodeRegistry.getInstance();
        List<String> expectedIds = List.of(
                "pbr_material_reader", "pbr_parallax_pom", "pbr_surface_lighting",
                "rt_global_illumination", "rt_ssr_reflections", "rt_contact_shadows",
                "lighting_ssao", "lighting_torch_emissive", "lighting_subsurface",
                "atmosphere_custom_sun", "atmosphere_sky_gradient", "atmosphere_clouds", "atmosphere_stars_aurora",
                "color_hsv_vibrance", "color_split_toning", "color_dither",
                "post_sharpen", "post_lens_flare", "post_auto_exposure", "post_motion_blur",
                "math_random", "math_map_range", "math_extended", "math_vector",
                "mask_terrain_zone", "mask_shape_2d", "util_surface_geometry"
        );
        assertEquals(27, expectedIds.size());
        for (String id : expectedIds) {
            Node n = reg.createNode(id, "n_" + id);
            assertNotNull(n, "Missing node in registry: " + id);
            assertNotNull(com.ambiantica.ui.NodeDocumentation.get(n), "Missing documentation for " + id);
            assertFalse(com.ambiantica.ui.NodeDocumentation.get(n).description().isBlank(), "Blank description for " + id);
        }
    }

    @Test
    public void testPbrTexturesPomAndRaytracingCompile() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node pbr = reg.createNode("pbr_material_reader", "pbr");
        Node pom = reg.createNode("pbr_parallax_pom", "pom");
        Node pbrLit = reg.createNode("pbr_surface_lighting", "pbr_lit");
        Node gi = reg.createNode("rt_global_illumination", "gi");
        Node ssr = reg.createNode("rt_ssr_reflections", "ssr");
        Node cs = reg.createNode("rt_contact_shadows", "cs");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx);
        g.addNode(pbr);
        g.addNode(pom);
        g.addNode(pbrLit);
        g.addNode(gi);
        g.addNode(ssr);
        g.addNode(cs);
        g.addNode(out);

        g.connect("tx", "rgba", "pbr", "color");
        g.connect("pbr", "out", "pom", "color");
        g.connect("pom", "out", "pbr_lit", "color");
        g.connect("pbr_lit", "out", "gi", "color");
        g.connect("gi", "out", "ssr", "color");
        g.connect("ssr", "out", "cs", "color");
        g.connect("cs", "out", "out", "color");

        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "PbrRtTest");
        assertTrue(res.isSuccess(), "PBR + RT compile failed: " + res.getErrors());

        Map<String, String> files = res.getShaderPack().getFiles();
        String props = files.get("shaders/shaders.properties");
        String terrainVsh = files.get("shaders/gbuffers_terrain.vsh");
        String terrainFsh = files.get("shaders/gbuffers_terrain.fsh");
        String waterFsh = files.get("shaders/gbuffers_water.fsh");
        String composite = files.get("shaders/composite.fsh");

        assertNotNull(terrainVsh);
        assertNotNull(terrainFsh);
        assertTrue(props.contains("colortex7.clear=true"), "PBR must clear colortex7:\n" + props);
        assertTrue(terrainVsh.contains("attribute vec4 at_tangent;"), "PBR terrain must declare at_tangent");
        assertTrue(terrainFsh.contains("/* DRAWBUFFERS:0127 */"), "PBR terrain must write DRAWBUFFERS 0127");
        assertTrue(terrainFsh.contains("uniform sampler2D normals;") && terrainFsh.contains("uniform sampler2D specular;"));
        assertTrue(terrainFsh.contains("clampPomUv("), "POM must emit bounded clampPomUv raymarching");
        assertFalse(terrainFsh.contains("dFdx(lum)"), "Terrain PBR must not use screen-quad dFdx luminance markings");
        assertTrue(terrainFsh.contains("isDummyFlat"), "Terrain PBR must guard dummy normal detection");
        assertTrue(composite.contains("colortex2ClearColor"), "Terrain G-Buffer packs must clear colortex2 safely");
        assertTrue(waterFsh.contains("/* DRAWBUFFERS:0127 */"));
        assertTrue(composite.contains("uniform sampler2D colortex7;"));
        assertTrue(res.getGeneratedGlsl().contains("evalContactShadow("));
        assertTrue(files.containsKey("shaders/composite1.fsh"), "SSGI downstream of PBR lighting should split pass cleanly");
        assertTrue(files.containsKey("shaders/composite2.fsh"), "SSR downstream of SSGI should split pass cleanly");
    }

    @Test
    public void testCustomSunSkyCloudsAndAuroraCompileWithoutUnneededTerrainGbuffers() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node sky = reg.createNode("atmosphere_sky_gradient", "sky");
        Node sun = reg.createNode("atmosphere_custom_sun", "sun");
        Node aur = reg.createNode("atmosphere_stars_aurora", "aur");
        Node cld = reg.createNode("atmosphere_clouds", "cld");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx);
        g.addNode(sky);
        g.addNode(sun);
        g.addNode(aur);
        g.addNode(cld);
        g.addNode(out);

        g.connect("tx", "rgba", "sky", "color");
        g.connect("sky", "out", "sun", "color");
        g.connect("sun", "out", "aur", "color");
        g.connect("aur", "out", "cld", "color");
        g.connect("cld", "out", "out", "color");

        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "SkySunClouds");
        assertTrue(res.isSuccess(), "Sky/Sun/Clouds compile failed: " + res.getErrors());

        Map<String, String> files = res.getShaderPack().getFiles();
        String props = files.get("shaders/shaders.properties");
        String glsl = res.getGeneratedGlsl();

        assertTrue(props.contains("sun=false"), "Custom Sun must disable vanilla square sun:\n" + props);
        assertTrue(props.contains("moon=false"), "Custom Sun replaceMoon=1.0 must disable vanilla moon:\n" + props);
        assertTrue(props.contains("clouds=off"), "Procedural Clouds must disable vanilla clouds:\n" + props);
        assertTrue(glsl.contains("const float sunPathRotation = -32.00;"), "Custom Sun orbitTilt must set sunPathRotation");
        assertTrue(glsl.contains("renderProceduralSunMoon("));
        assertTrue(glsl.contains("evalAtmosphereSkyGradient("));
        assertTrue(glsl.contains("evalStarsAndAurora("));
        assertTrue(glsl.contains("renderProceduralClouds("));
        assertFalse(files.containsKey("shaders/gbuffers_terrain.fsh"),
                "Sky-only nodes must not force unnecessary terrain G-Buffers");
    }

    @Test
    public void testRandomExtendedVectorMathAndAutoExposureCompile() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node geom = reg.createNode("util_surface_geometry", "geom");
        Node vmath = reg.createNode("math_vector", "vmath");
        Node rnd = reg.createNode("math_random", "rnd");
        Node mapR = reg.createNode("math_map_range", "map");
        Node extM = reg.createNode("math_extended", "ext");
        Node shp = reg.createNode("mask_shape_2d", "shp");
        Node hsv = reg.createNode("color_hsv_vibrance", "hsv");
        Node wb = reg.createNode("color_split_toning", "wb");
        Node dith = reg.createNode("color_dither", "dith");
        Node ae = reg.createNode("post_auto_exposure", "ae");
        Node sharp = reg.createNode("post_sharpen", "sharp");
        Node flare = reg.createNode("post_lens_flare", "flare");
        Node mblur = reg.createNode("post_motion_blur", "mblur");
        Node out = reg.createNode("output_master", "out");

        for (Node n : List.of(tx, geom, vmath, rnd, mapR, extM, shp, hsv, wb, dith, ae, sharp, flare, mblur, out)) {
            g.addNode(n);
        }

        rnd.setProperty("mode", "WORLD_BLOCK");
        vmath.setProperty("operator", "DOT");
        extM.setProperty("operator", "MOD");

        g.connect("geom", "worldNormal", "vmath", "a");
        g.connect("vmath", "val", "map", "value");
        g.connect("map", "result", "ext", "a");
        g.connect("ext", "out", "hsv", "vibrance");
        g.connect("rnd", "normalized", "wb", "splitStrength");
        g.connect("shp", "mask", "sharp", "mask");

        g.connect("tx", "rgba", "hsv", "color");
        g.connect("hsv", "out", "wb", "color");
        g.connect("wb", "out", "dith", "color");
        g.connect("dith", "out", "ae", "color");
        g.connect("ae", "out", "sharp", "color");
        g.connect("sharp", "out", "flare", "color");
        g.connect("flare", "out", "mblur", "color");
        g.connect("mblur", "out", "out", "color");

        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "AdvancedChainTest");
        assertTrue(res.isSuccess(), "Advanced node chain compile failed: " + res.getErrors());

        String props = res.getShaderPack().getFiles().get("shaders/shaders.properties");
        assertTrue(props.contains("uniform.float.ambAutoExpLight="), "AutoExposure must register Iris custom uniform:\n" + props);
        assertTrue(res.getGeneratedGlsl().contains("evalCameraMotionBlur("));

        // Verify clone preserves selector properties on new nodes
        for (Node n : List.of(rnd, vmath, extM, mapR, shp, dith)) {
            Node.SelectorSpec spec = n.getSelectorSpec();
            assertNotNull(spec, "Expected SelectorSpec on " + n.getTypeId());
            String val = n.getProperty(spec.propertyKey(), "");
            assertEquals(val, n.cloneNode("c_" + n.getId()).getProperty(spec.propertyKey(), ""));
        }
    }

    @Test
    public void testWorldUpSpaceConsistencyAndFoliageSunCloudsFixes() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node sky = reg.createNode("atmosphere_sky_gradient", "sky");
        Node sun = reg.createNode("atmosphere_custom_sun", "sun");
        Node aur = reg.createNode("atmosphere_stars_aurora", "aur");
        Node cld = reg.createNode("atmosphere_clouds", "cld");
        Node sss = reg.createNode("lighting_subsurface", "sss");
        Node pbrLit = reg.createNode("pbr_surface_lighting", "pbr");
        Node gi = reg.createNode("rt_global_illumination", "gi");
        Node flare = reg.createNode("post_lens_flare", "flare");
        Node out = reg.createNode("output_master", "out");

        for (Node n : List.of(tx, sky, sun, aur, cld, sss, pbrLit, gi, flare, out)) {
            g.addNode(n);
        }
        g.connect("tx", "rgba", "sky", "color");
        g.connect("sky", "out", "sun", "color");
        g.connect("sun", "out", "aur", "color");
        g.connect("aur", "out", "cld", "color");
        g.connect("cld", "out", "sss", "color");
        g.connect("sss", "out", "pbr", "color");
        g.connect("pbr", "out", "gi", "color");
        g.connect("gi", "out", "flare", "color");
        g.connect("flare", "out", "out", "color");

        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "WorldSpaceAudit");
        assertTrue(res.isSuccess(), "WorldSpaceAudit failed: " + res.getErrors());
        String glsl = res.getGeneratedGlsl();

        // Must never mix world-space direction vectors with view-space upPosition
        assertFalse(glsl.contains("dot(sunDirW, upW)"), "sunDirW must use world Y instead of view-space upPosition");
        assertFalse(glsl.contains("dot(sunDirW, normalize(upPosition))"), "sunDirW must use world Y");
        assertFalse(glsl.contains("dot(worldDir, upW)"), "worldDir must use world Y");
        assertFalse(glsl.contains("dot(worldN, normalize(upPosition))"), "worldN must use world Y");

        // Verify specific node fixes
        assertTrue(glsl.contains("buildSunFrameW("), "CustomSun must build tangent frame in world space");
        assertTrue(glsl.contains("outOcc"), "CustomSun Eclipse mode must support darkening sky disc");
        assertTrue(glsl.contains("domeInv"), "ProceduralClouds must use curved sky dome projection");
        assertTrue(glsl.contains("nightCloudCol"), "ProceduralClouds must dim night clouds cleanly");
        assertTrue(glsl.contains("smoothstep(0.14, 0.72, matData.b)"), "SubsurfaceScattering must illuminate interior tree leaves");
        assertTrue(glsl.contains("leafShape"), "SubsurfaceScattering must preserve leaf silhouette texture shapes");
        assertTrue(glsl.contains("isPlant"), "SubsurfaceScattering must separate grass/vines from tree leaves");
    }

    @Test
    public void testLeafShapedShadowsAndPlantFoliageIsolation() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node shadow = reg.createNode("lighting_shadow_map", "sh");
        Node sss = reg.createNode("lighting_subsurface", "sss");
        Node pbr = reg.createNode("pbr_material_reader", "pbr");
        Node out = reg.createNode("output_master", "out");

        for (Node n : List.of(tx, pbr, shadow, sss, out)) {
            g.addNode(n);
        }
        g.connect("tx", "rgba", "pbr", "color");
        g.connect("pbr", "out", "sh", "color");
        g.connect("sh", "out", "sss", "color");
        g.connect("sss", "out", "out", "color");

        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "LeafShadowPlantTest");
        assertTrue(res.isSuccess(), "LeafShadowPlantTest failed: " + res.getErrors());

        Map<String, String> files = res.getShaderPack().getFiles();
        String terrainVsh = files.get("shaders/gbuffers_terrain.vsh");
        String terrainFsh = files.get("shaders/gbuffers_terrain.fsh");
        String shadowVsh = files.get("shaders/shadow.vsh");
        String shadowFsh = files.get("shaders/shadow.fsh");
        String composite = res.getGeneratedGlsl();

        assertTrue(terrainVsh.contains("5.0 / 255.0"), "Terrain vertex shader must split grass/vines (5.0) from leaves (1.0)");
        assertTrue(terrainFsh.contains("isFoliageOrPlant"), "Terrain fragment shader must skip autoBump on cutout foliage and plants");
        assertTrue(shadowVsh.contains("mix(1.0, max(sDist, 0.0001), 0.85)"), "Shadow vertex shader must apply near-player leaf distortion");
        assertTrue(shadowFsh.contains("textureGrad(gtexture, texcoord.st, vec2(0.0), vec2(0.0))"), "Shadow fragment shader must sample mip-0 alpha so leaf holes stay open");
        assertTrue(composite.contains("isPlant ? 1.0"), "ShadowLight must keep cross-mesh grass and vines double-sided");
        assertTrue(composite.contains("mix(1.0, max(sDist, 0.0001), 0.85)"), "ShadowLight must match shadow.vsh distortion");
    }

    @Test
    public void testShaderPackExportRemovesStaleShaderFiles(@TempDir Path tempDir) throws IOException {
        NodeRegistry reg = NodeRegistry.getInstance();

        NodeGraph multiPassGraph = new NodeGraph();
        Node tx1 = reg.createNode("input_texture", "tx");
        Node grade = reg.createNode("color_correction", "grade");
        Node bloom = reg.createNode("post_bloom", "bloom");
        Node sss = reg.createNode("lighting_subsurface", "sss");
        Node out1 = reg.createNode("output_master", "out");
        multiPassGraph.addNode(tx1);
        multiPassGraph.addNode(grade);
        multiPassGraph.addNode(bloom);
        multiPassGraph.addNode(sss);
        multiPassGraph.addNode(out1);
        multiPassGraph.connect("tx", "rgba", "grade", "color");
        multiPassGraph.connect("grade", "out", "bloom", "color");
        multiPassGraph.connect("bloom", "out", "sss", "color");
        multiPassGraph.connect("sss", "out", "out", "color");

        ShaderCompiler.CompilationResult firstRes = new ShaderCompiler().compile(multiPassGraph, "ExportCleanTest");
        assertTrue(firstRes.isSuccess());
        firstRes.getShaderPack().exportToDirectory(tempDir);
        assertTrue(Files.exists(tempDir.resolve("shaders/composite1.fsh")));
        assertTrue(Files.exists(tempDir.resolve("shaders/gbuffers_terrain.fsh")));

        NodeGraph singlePassGraph = new NodeGraph();
        Node tx2 = reg.createNode("input_texture", "tx");
        Node out2 = reg.createNode("output_master", "out");
        singlePassGraph.addNode(tx2);
        singlePassGraph.addNode(out2);
        singlePassGraph.connect("tx", "rgba", "out", "color");

        ShaderCompiler.CompilationResult secondRes = new ShaderCompiler().compile(singlePassGraph, "ExportCleanTest");
        assertTrue(secondRes.isSuccess());
        secondRes.getShaderPack().exportToDirectory(tempDir);

        assertTrue(Files.exists(tempDir.resolve("shaders/composite.fsh")));
        assertFalse(Files.exists(tempDir.resolve("shaders/composite1.fsh")), "Stale composite1.fsh must be removed on export");
        assertFalse(Files.exists(tempDir.resolve("shaders/gbuffers_terrain.fsh")), "Stale gbuffers_terrain.fsh must be removed on export");
    }

    @Test
    public void testEveryRegisteredNodeCompilesCleanlyToOutput() {
        NodeRegistry reg = NodeRegistry.getInstance();
        ShaderCompiler compiler = new ShaderCompiler();
        for (Node template : reg.getAllTemplates()) {
            String typeId = template.getTypeId();
            if ("output_master".equals(typeId)) continue;
            NodeGraph g = new NodeGraph();
            Node n = reg.createNode(typeId, "n");
            Node out = reg.createNode("output_master", "out");
            g.addNode(n);
            g.addNode(out);

            if (!n.getOutputs().isEmpty()) {
                Pin outPin = n.getOutputs().get(0);
                if (outPin.getType().canConnectTo(PinType.COLOR)) {
                    g.connect("n", outPin.getId(), "out", "color");
                } else {
                    Node mix = reg.createNode("color_correction", "grade");
                    g.addNode(mix);
                    if (outPin.getType().canConnectTo(PinType.FLOAT)) {
                        g.connect("n", outPin.getId(), "grade", "exposure");
                    } else if (outPin.getType() == PinType.VEC3 && n.getCategory() != NodeCategory.OUTPUT) {
                        Node split = reg.createNode("vec_split", "split");
                        g.addNode(split);
                        g.connect("n", outPin.getId(), "split", "vec");
                        g.connect("split", "x", "grade", "exposure");
                    }
                    g.connect("grade", "out", "out", "color");
                }
            } else {
                Node tx = reg.createNode("input_texture", "tx");
                g.addNode(tx);
                g.connect("tx", "rgba", "out", "color");
            }

            ShaderCompiler.CompilationResult res = compiler.compile(g, "Audit_" + typeId);
            assertTrue(res.isSuccess(), "Node failed standalone compile: " + typeId + " errors=" + res.getErrors());
            // Also verify no unguarded normalize(texture2D(colortex2, ...)) remains anywhere
            String glsl = res.getGeneratedGlsl();
            assertFalse(glsl.contains("normalize(texture2D(colortex2"),
                    "Unguarded normalize(colortex2) in node: " + typeId);
        }
    }
}
