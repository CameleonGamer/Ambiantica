package com.ambiantica;

import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.nodes.impl.ScreenDropletsNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ScreenDropletsNodeTest {

    @Test
    public void testOutdoorModeUsesStrictOpenSkyAndFastDecay() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node drop = reg.createNode("post_screen_droplets", "drop");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx);
        g.addNode(drop);
        g.addNode(out);
        g.connect("tx", "rgba", "drop", "color");
        g.connect("drop", "out", "out", "color");

        ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "ScreenDropletsOutdoor");
        assertTrue(res.isSuccess(), "Compilation failed: " + res.getErrors());

        String glsl = res.getGeneratedGlsl();
        String props = res.getShaderPack().getFiles().get("shaders/shaders.properties");
        assertNotNull(props, "shaders.properties must be generated");

        assertTrue(props.contains("uniform.float.ambDropSkyVis=smooth(if(eyeBrightness.y >= 238, 1.0, 0.0), 3.5, 1.2)"),
                "shaders.properties must define strict fast-decay open-sky uniform:\n" + props);
        assertTrue(glsl.contains("uniform float ambDropSkyVis;"));
        assertTrue(glsl.contains("uniform ivec2 eyeBrightness;"));
        assertTrue(glsl.contains("clamp(ambDropSkyVis, 0.0, 1.0)"));
        assertFalse(glsl.contains("eyeBrightnessSmooth"),
                "Droplets must not rely on slow 10s-halflife eyeBrightnessSmooth");
        assertFalse(glsl.contains("smoothstep(90.0, 210.0"),
                "Droplets must not trigger at indoor window/door skylight levels");
    }

    @Test
    public void testAllModesCompileAndClonePreservesMode() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        Node tx = reg.createNode("input_texture", "tx");
        Node drop = reg.createNode("post_screen_droplets", "drop");
        Node out = reg.createNode("output_master", "out");

        g.addNode(tx);
        g.addNode(drop);
        g.addNode(out);
        g.connect("tx", "rgba", "drop", "color");
        g.connect("drop", "out", "out", "color");

        ScreenDropletsNode.Mode[] modes = ScreenDropletsNode.Mode.values();
        int[] expectedCodes = {0, 1, 2};
        for (int i = 0; i < modes.length; i++) {
            drop.setProperty("mode", modes[i].name());
            Node cloned = drop.cloneNode("drop_clone");
            assertEquals(modes[i].name(), cloned.getProperty("mode", "OUTDOOR_RAIN"),
                    "cloneNode must preserve ScreenDroplets mode");

            ShaderCompiler.CompilationResult res = new ShaderCompiler().compile(g, "DropMode_" + modes[i].name());
            assertTrue(res.isSuccess(), "Mode " + modes[i] + " failed: " + res.getErrors());
            assertTrue(res.getGeneratedGlsl().contains(", " + expectedCodes[i] + ");"),
                    "Expected mode code " + expectedCodes[i] + " for " + modes[i]);
        }
    }
}
