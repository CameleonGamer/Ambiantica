// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
// Written by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica;

import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Guards the root causes behind in-game reports BUG-001 to BUG-016. */
public class BugFixRegressionTest {

    private static final String[] PBR_PROGRAMS = {"gbuffers_terrain", "gbuffers_water", "gbuffers_entities", "gbuffers_hand"};

    private static Map<String, String> compile(String typeId, String... props) {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();
        Node node = reg.createNode(typeId, "n");
        for (int i = 0; i < props.length; i += 2) {
            node.setProperty(props[i], props[i + 1]);
        }
        g.addNode(node);
        g.addNode(reg.createNode("output_master", "out"));
        assertTrue(g.connect("n", node.getOutputs().get(0).getId(), "out", "color"));
        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "BugFix");
        assertTrue(res.isSuccess(), typeId + ": " + res.getErrors());
        return res.getShaderPack().getFiles();
    }

    private static String composite(String typeId, String... props) {
        return compile(typeId, props).get("shaders/composite.fsh");
    }

    @Test
    public void bug001_gbufferSamplersGenerateTheGbuffers() {
        for (String sampler : new String[]{"colortex1", "colortex2"}) {
            Map<String, String> files = compile("input_texture", "sampler", sampler);
            assertTrue(files.containsKey("shaders/gbuffers_terrain.fsh"), sampler + " is black without G-buffer passes");
            String glsl = files.get("shaders/composite.fsh");
            assertEquals(2, glsl.split("uniform sampler2D " + sampler + ";", -1).length, sampler + " must be declared once");
        }
        assertFalse(compile("input_texture").containsKey("shaders/gbuffers_terrain.fsh"));
    }

    @Test
    public void bug002_depthSamplersAreLinearizedAndDepthtex2Exists() {
        for (String sampler : new String[]{"depthtex0", "depthtex1", "depthtex2"}) {
            String glsl = composite("input_texture", "sampler", sampler);
            assertTrue(glsl.contains("texture2D(" + sampler + ", uv).r"));
            assertTrue(glsl.contains("texInputLinDepth(tex_n_raw)"));
        }
        assertTrue(java.util.List.of(NodeRegistry.getInstance().createNode("input_texture", "t")
                .getSelectorSpec().values()).contains("depthtex2"));
    }

    @Test
    public void bug003_004_008_011_useGbufferNormalsAndSkipTheHand() {
        for (String type : new String[]{"lighting_fresnel", "lighting_specular", "lighting_ssao", "fx_block_direction"}) {
            Map<String, String> files = compile(type);
            String glsl = files.get("shaders/composite.fsh");
            assertTrue(files.containsKey("shaders/gbuffers_terrain.fsh"), type);
            assertTrue(glsl.contains("texture2D(colortex2, coord)"), type + " must read stored normals");
            assertTrue(glsl.contains("depth < 0.563"), type + " must ignore the first-person hand");
            assertFalse(glsl.contains("_norm.z"), type + " must not depend on the camera axis");
        }
        assertTrue(composite("lighting_specular").contains("normalize(shadowLightPosition)"));
    }

    @Test
    public void bug005_shadowsReachFarTerrain() {
        String glsl = composite("lighting_shadow_map");
        assertTrue(glsl.contains("const float shadowDistance = 256.0;"));
        assertTrue(glsl.contains("const float shadowNearPlane = -300.0;"));
        assertTrue(glsl.contains("const float shadowFarPlane = 300.0;"));
        assertTrue(glsl.contains("return mix(lit, farLit,"), "Must fade to shading, not to fully lit");
        assertFalse(glsl.contains("dist >= 120.0"));
        // PCF texel size must follow the shadow map resolution
        assertTrue(glsl.contains("const int shadowMapResolution = 3072;") && glsl.contains("/ 3072.0"));
    }

    @Test
    public void bug006_007_glassShadowsIgnoreOpaqueAcneHandAndEntityHoles() {
        Map<String, String> files = compile("shadow_colored_glass");
        String glsl = files.get("shaders/composite.fsh");
        assertTrue(glsl.contains("d0 < d1 - 0.00001"), "Opaque blockers must not count as glass");
        assertTrue(glsl.contains("depth < 0.563"));
        assertTrue(glsl.contains("texture2D(shadowcolor1, suv).r > 0.01"));
        assertTrue(files.get("shaders/shadow.fsh").contains("gl_FragData[1] = vec4(0.0,"));
        assertTrue(files.get("shaders/shadow_entities.fsh").contains("gl_FragData[1] = vec4(1.0,"));
        String glass = files.get("shaders/shadow_water.fsh");
        assertTrue(glass.contains("/* DRAWBUFFERS:0 */") && !glass.contains("gl_FragData[1]"));
        assertTrue(glass.contains("if (isWaterBlock > 0.5) discard;"));
    }

    @Test
    public void bug008_010_noPerPixelRandomNoise() {
        for (String type : new String[]{"lighting_ssao", "rt_colored_emissive_light"}) {
            assertFalse(composite(type).contains("43758.5453"), type + " must not use white noise");
        }
        Map<String, String> files = compile("rt_colored_emissive_light");
        String glsl = files.get("shaders/composite.fsh");
        assertTrue(glsl.contains("const bool colortex8MipmapEnabled = true;") && glsl.contains("textureLod(colortex8,"));
        assertTrue(files.get("shaders/gbuffers_terrain.fsh").contains("/* DRAWBUFFERS:01278 */"));
        assertTrue(files.get("shaders/gbuffers_terrain.fsh").contains("gl_FragData[4] = vec4(radiance,"));
    }

    @Test
    public void fragDataIndicesStayInsideDrawBuffers() {
        for (String type : new String[]{"rt_colored_emissive_light", "pbr_surface_lighting", "lighting_shadow_map"}) {
            Map<String, String> files = compile(type);
            for (String program : PBR_PROGRAMS) {
                String src = files.get("shaders/" + program + ".fsh");
                Matcher buffers = Pattern.compile("DRAWBUFFERS:(\\d+)").matcher(src);
                assertTrue(buffers.find());
                Matcher index = Pattern.compile("gl_FragData\\[(\\d+)]").matcher(src);
                while (index.find()) {
                    assertTrue(Integer.parseInt(index.group(1)) < buffers.group(1).length(),
                            type + "/" + program + " writes gl_FragData[" + index.group(1) + "] with DRAWBUFFERS:" + buffers.group(1));
                }
            }
        }
    }

    @Test
    public void translucentMaterialsAreNotBlendedIntoColortex7() {
        String props = compile("pbr_surface_lighting").get("shaders/shaders.properties");
        assertTrue(props.contains("blend.gbuffers_water.colortex7=off"));
        assertTrue(props.contains("blend.gbuffers_entities.colortex7=off"));
        assertFalse(props.contains(".colortex8=off"), "Emitters behind glass must stay visible to the light pass");
        assertFalse(compile("lighting_shadow_map").get("shaders/shaders.properties").contains("blend."));
    }

    @Test
    public void bug009_014_leavesAreMappedWithIrisTagSyntax() {
        String props = compile("fx_waving_foliage").get("shaders/block.properties");
        for (String line : props.split("\n")) {
            if (line.startsWith("block.")) {
                assertFalse(line.contains("#"), "Iris tags use %, not #: " + line);
            }
        }
        String leaves = props.lines().filter(l -> l.startsWith("block.10002")).findFirst().orElseThrow();
        assertTrue(leaves.contains("minecraft:oak_leaves") && leaves.contains("%minecraft:leaves"));
        String plants = props.lines().filter(l -> l.startsWith("block.10001")).findFirst().orElseThrow();
        assertFalse(plants.contains("%minecraft:flowers"), "#flowers contains cherry and azalea leaves");
    }

    @Test
    public void bug012_rainbowIsWorldAnchoredAndSkyOnly() {
        String glsl = composite("atmosphere_rainbow");
        assertTrue(glsl.contains("if (depth < 0.999995 || !hasSkylight"));
        assertTrue(glsl.contains("cameraPosition.xz / 1024.0"));
        assertTrue(glsl.contains("floor(grid + 0.5)"), "The bow must be visible around the world origin");
        assertFalse(glsl.contains("cameraPosition.y"), "Climbing must not shrink the bow");
    }

    @Test
    public void bug013_dimensionSkyHasNoPolarNoiseSeam() {
        for (String style : new String[]{"VOID_VORTEX", "PURPLE_NEBULA", "BLACK_HOLE"}) {
            String glsl = composite("atmosphere_dimension_sky", "endStyle", style);
            assertTrue(glsl.contains("float dimNoise(vec3 p)"));
            assertFalse(glsl.contains("theta"));
        }
    }

    @Test
    public void bug015_particlesLiveInWorldCells() {
        String glsl = composite("fx_ambient_particles");
        assertTrue(glsl.contains("(cameraPosition + vec3(0.0, flow, 0.0)) / CELL"));
        assertFalse(glsl.contains("coord * vec2(aspectRatio, 1.0)"));
    }

    @Test
    public void bug016_overlayPassesFollowTheCurvature() {
        Map<String, String> files = compile("fx_world_curvature");
        for (String program : new String[]{"spidereyes", "armor_glint", "beaconbeam", "particles"}) {
            String vsh = files.get("shaders/gbuffers_" + program + ".vsh");
            assertNotNull(vsh, program);
            assertTrue(vsh.contains("float curveOffset = evalWorldCurvatureOffset("), program);
            assertTrue(files.get("shaders/gbuffers_" + program + ".fsh").contains("/* DRAWBUFFERS:0 */"), program);
        }
        assertFalse(files.containsKey("shaders/gbuffers_line.vsh"), "Iris cannot link a custom line program");
        assertFalse(compile("fx_waving_foliage").containsKey("shaders/gbuffers_spidereyes.vsh"));
    }
}
