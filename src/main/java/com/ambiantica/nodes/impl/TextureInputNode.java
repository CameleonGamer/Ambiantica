package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Samples a screen buffer texture (e.g. colortex0, depthtex0) at a specified UV.
 */
public class TextureInputNode extends Node {

    private static final SelectorSpec SPEC = new SelectorSpec(
            "Sampler Buffer:", "Change Sampler", "sampler",
            new String[]{"colortex0", "colortex1", "colortex2", "depthtex0", "depthtex1"},
            new String[]{"colortex0", "colortex1", "colortex2", "depthtex0", "depthtex1"});

    public TextureInputNode(String id) {
        super(id, "input_texture", "Texture Sampler", NodeCategory.INPUT);
        addInput("uv", "UV", PinType.VEC2, "uv");
        addOutput("rgba", "RGBA", PinType.COLOR);
        addOutput("rgb", "RGB", PinType.VEC3);
        addOutput("a", "Alpha", PinType.FLOAT);
        setProperty("sampler", "colortex0");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String uvExpr = ctx.getInputExpression(this, "uv");
        String sampler = getProperty("sampler", "colortex0");
        if (!"colortex0".equals(sampler) && !"depthtex0".equals(sampler)) {
            ctx.requireUniform("uniform sampler2D " + sampler + ";");
        }
        String varName = "tex_" + getId().replace("-", "_");

        ctx.addStatement("vec4 " + varName + " = texture2D(" + sampler + ", " + uvExpr + ");");
        ctx.setPinExpression(getId(), "rgba", varName);
        ctx.setPinExpression(getId(), "rgb", varName + ".rgb");
        ctx.setPinExpression(getId(), "a", varName + ".a");
    }

    @Override
    public Node cloneNode(String newId) {
        TextureInputNode node = new TextureInputNode(newId);
        node.setProperty("sampler", getProperty("sampler", "colortex0"));
        return node;
    }
}
