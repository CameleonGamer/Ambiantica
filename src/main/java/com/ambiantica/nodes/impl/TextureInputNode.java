// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Samples a screen buffer texture at a specified UV.
 * Depth buffers are shown as grayscale distance (square root of linear depth / render distance, black = near);
 * the raw hardware depth stays available on the Alpha pin. depthtex0 = everything, depthtex1 = without
 * translucents (water, glass), depthtex2 = also without the first-person hand.
 */
public class TextureInputNode extends Node {

    private static final SelectorSpec SPEC = new SelectorSpec(
            "Sampler Buffer:", "Change Sampler", "sampler",
            new String[]{"colortex0", "colortex1", "colortex2", "depthtex0", "depthtex1", "depthtex2"},
            new String[]{"colortex0", "colortex1", "colortex2", "depthtex0", "depthtex1", "depthtex2"});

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
        if ("colortex1".equals(sampler) || "colortex2".equals(sampler)) {
            // Material IDs/lightmap and normals only exist when our own G-buffer passes are generated
            ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        }
        String varName = "tex_" + getId().replace("-", "_");

        if (sampler.startsWith("depthtex")) {
            // Raw depth is a red-only value above 0.99 for nearly the whole world: unreadable without linearizing
            ctx.requireFunction(NodeGlslUtil.linearizeDepthFn("texInputLinDepth"));
            ctx.addStatement("float " + varName + "_raw = texture2D(" + sampler + ", " + uvExpr + ").r;");
            ctx.addStatement("vec4 " + varName + " = vec4(vec3(sqrt(clamp(texInputLinDepth(" + varName + "_raw) / max(far, 1.0), 0.0, 1.0))), " + varName + "_raw);");
        } else {
            ctx.addStatement("vec4 " + varName + " = texture2D(" + sampler + ", " + uvExpr + ");");
        }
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
