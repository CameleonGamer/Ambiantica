package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Remaps scene brightness onto a custom 4-stop artistic gradient (Thermal, Duotone, Golden Ink, etc.).
 */
public class GradientMapNode extends Node {

    public GradientMapNode(String id) {
        super(id, "color_gradient_map", "Luminance Gradient Map", NodeCategory.COLOR);
        addInput("color", "Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("stop0", "Dark Stop (0.0)", PinType.COLOR, "vec4(0.05, 0.02, 0.16, 1.0)");
        addInput("stop1", "Shadow Mid (0.33)", PinType.COLOR, "vec4(0.58, 0.12, 0.44, 1.0)");
        addInput("stop2", "Light Mid (0.66)", PinType.COLOR, "vec4(0.95, 0.56, 0.16, 1.0)");
        addInput("stop3", "Bright Stop (1.0)", PinType.COLOR, "vec4(1.00, 0.96, 0.78, 1.0)");
        addInput("mixAmount", "Effect Mix (0..1)", PinType.FLOAT, "0.75").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("lumaOut", "Luminance (0..1)", PinType.FLOAT);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction("""
                vec3 evalGradientMap4(vec3 rgb, vec3 c0, vec3 c1, vec3 c2, vec3 c3, out float outLuma) {
                    float t = clamp(dot(rgb, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
                    outLuma = t;
                    float s = t * 3.0;
                    if (s < 1.0) return mix(c0, c1, s);
                    if (s < 2.0) return mix(c1, c2, s - 1.0);
                    return mix(c2, c3, s - 2.0);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String s0 = ctx.getInputExpression(this, "stop0");
        String s1 = ctx.getInputExpression(this, "stop1");
        String s2 = ctx.getInputExpression(this, "stop2");
        String s3 = ctx.getInputExpression(this, "stop3");
        String mix = ctx.getInputExpression(this, "mixAmount");

        String idSan = getId().replace("-", "_");
        String vLuma = "gmap_l_" + idSan;
        String vRgb = "gmap_rgb_" + idSan;
        String vOut = "res_gmap_" + idSan;

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mix, tb);

        ctx.addStatement("float " + vLuma + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalGradientMap4((" + col + ").rgb, (" + s0 + ").rgb, (" + s1 + ").rgb, ("
                + s2 + ").rgb, (" + s3 + ").rgb, " + vLuma + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRgb + ", " + effMask + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "lumaOut", vLuma);
    }

    @Override
    public Node cloneNode(String newId) {
        GradientMapNode node = new GradientMapNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
