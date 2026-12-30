// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
// Written by AI (Claude) for Ambiantica built-in presets. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica;

import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.Pin;
import com.ambiantica.core.preset.PresetLibrary;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

public class ChainPresetsTest {

    private static final List<String> IDS = List.of(
            "golden_autumn_rays", "aurora_firefly_night", "thunderstorm_rainbow", "tiny_planet_diorama",
            "pencil_sketchbook", "void_and_inferno", "stained_glass_cathedral", "found_footage_horror");

    @Test
    public void presetIdsAreUniqueAndEveryListedPresetHasItsOwnGraph() {
        Set<String> ids = new HashSet<>();
        Set<String> graphs = new HashSet<>();
        for (PresetLibrary.Preset p : PresetLibrary.getAvailablePresets()) {
            assertTrue(ids.add(p.id()), "Duplicate preset id " + p.id());
            String types = PresetLibrary.createPresetGraph(p.id()).getNodes().stream()
                    .map(Node::getTypeId).collect(Collectors.joining(","));
            assertTrue(graphs.add(types), p.id() + " falls back to, or duplicates, another preset: " + types);
        }
        assertTrue(ids.containsAll(IDS));
        assertEquals(18, ids.size());
    }

    @Test
    public void chainPresetsAreFullyConnectedValidAndCompile() {
        for (String id : IDS) {
            NodeGraph g = PresetLibrary.createPresetGraph(id);
            assertEquals(g.getNodes().size() - 1, g.getConnections().size(), id + " must be one unbroken chain");

            for (Node node : g.getNodes()) {
                assertFalse(node.getTypeId().startsWith("rt_") && !node.getTypeId().equals("rt_colored_emissive_light"),
                        id + " uses a noisy raytraced node");
                for (Pin pin : node.getInputs()) {
                    if (!pin.hasExplicitRange()) continue;
                    float value = Float.parseFloat(pin.getDefaultValue());
                    assertTrue(value >= pin.getMinValue() && value <= pin.getMaxValue(),
                            id + "/" + node.getTypeId() + "." + pin.getId() + " out of slider range: " + value);
                }
                for (Node.SelectorSpec spec : node.getExtraSelectorSpecs()) checkSelector(id, node, spec);
                if (node.getSelectorSpec() != null) checkSelector(id, node, node.getSelectorSpec());
            }

            var res = new ShaderCompiler().compile(g, id);
            assertTrue(res.isSuccess(), id + ": " + res.getErrors());
            assertTrue(res.getWarnings().isEmpty(), id + ": " + res.getWarnings());
        }
    }

    @Test
    public void flashlightLightsUnlitAlbedoInsteadOfTheDarkScene() {
        var files = new ShaderCompiler().compile(PresetLibrary.createPresetGraph("found_footage_horror"), "t")
                .getShaderPack().getFiles();
        for (String program : List.of("gbuffers_terrain", "gbuffers_water", "gbuffers_entities", "gbuffers_hand")) {
            String src = files.get("shaders/" + program + ".fsh");
            assertTrue(src.contains("DRAWBUFFERS:0129") && src.contains("gl_FragData[3] = albedo;"), program);
        }
        assertTrue(files.get("shaders/composite.fsh").contains("+ texture2D(colortex9, uv).rgb *"));
        assertTrue(files.get("shaders/composite.fsh").contains("= pow(1.0 - clamp(dot("), "daylight must dim the beam");
        assertFalse(new ShaderCompiler().compile(PresetLibrary.createPresetGraph("tiny_planet_diorama"), "t")
                .getShaderPack().getFile("shaders/gbuffers_terrain.fsh").contains("DRAWBUFFERS:0129"));
    }

    @Test
    public void puddlesAndRainbowOutliveTheRain() {
        String glsl = new ShaderCompiler().compile(PresetLibrary.createPresetGraph("thunderstorm_rainbow"), "t").getGeneratedGlsl();
        assertTrue(glsl.contains("smoothstep(0.0, 0.60, groundMoisture())"));
        assertTrue(glsl.contains("float moisture = groundMoisture();"));
        // Iris 1.8.14-beta.1 stores drynessHalflife into the wetting half-life: emitting it slows down wetting
        assertFalse(glsl.contains("drynessHalflife"));
        assertTrue(glsl.contains("vec3(0.32, 0.37, 0.44) * mix(0.03, 1.0, dayMix)"), "rain puddles must darken at night");
        assertTrue(glsl.contains("dayMix = clamp(sunElev * 2.0 + 0.5, 0.0, 1.0)"), "puddles must follow the vanilla sky brightness");
        // Iris raises wetness with a 60 s half-life by default: a short shower would leave no puddle
        assertTrue(glsl.contains("const float wetnessHalflife = 50.0;"));
        assertTrue(glsl.contains("= vec4(mix(("), "the bow must blend, not add light to a saturated sky");
    }

    @Test
    public void autumnRecolorsGreenLeavesInsteadOfOnlyTintingThem() {
        String glsl = new ShaderCompiler().compile(PresetLibrary.createPresetGraph("golden_autumn_rays"), "t").getGeneratedGlsl();
        assertTrue(glsl.contains("clamp(0.85, 0.0, 1.0)"));
    }

    @Test
    public void worldHatchingAdaptsToTheScreenAndMapsTheSky() {
        String glsl = new ShaderCompiler().compile(PresetLibrary.createPresetGraph("pencil_sketchbook"), "t").getGeneratedGlsl();
        assertTrue(glsl.contains("skyDir.xz / (1.0 + abs(skyDir.y))"));
        assertTrue(glsl.contains("fwidth(sc.x + sc.y)"));
    }

    private static void checkSelector(String id, Node node, Node.SelectorSpec spec) {
        String value = node.getProperty(spec.propertyKey(), spec.values()[0]);
        assertTrue(List.of(spec.values()).contains(value), id + "/" + node.getTypeId() + " unknown mode " + value);
    }
}
