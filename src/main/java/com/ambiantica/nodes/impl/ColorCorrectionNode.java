package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Color grading node: exposure, brightness, contrast, saturation, and color tint.
 */
public class ColorCorrectionNode extends Node {

    public ColorCorrectionNode(String id) {
        super(id, "color_correction", "Color Grading", NodeCategory.COLOR);
        addInput("color", "Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("exposure", "Exposure", PinType.FLOAT, "1.0").withRange(0.0f, 3.0f, 0.05f);
        addInput("contrast", "Contrast", PinType.FLOAT, "1.0").withRange(0.0f, 3.0f, 0.05f);
        addInput("saturation", "Saturation", PinType.FLOAT, "1.0").withRange(0.0f, 3.0f, 0.05f);
        addInput("tint", "Color Tint", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);
        addOutput("out", "Result", PinType.COLOR);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String exp = ctx.getInputExpression(this, "exposure");
        String con = ctx.getInputExpression(this, "contrast");
        String sat = ctx.getInputExpression(this, "saturation");
        String tint = ctx.getInputExpression(this, "tint");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        ctx.requireFunction("""
                vec4 applyColorGrading(vec4 col, float exp, float con, float sat, vec4 tint) {
                    vec3 rgb = col.rgb * exp;
                    rgb = (rgb - 0.5) * con + 0.5;
                    float luminance = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
                    rgb = mix(vec3(luminance), rgb, sat);
                    rgb *= tint.rgb;
                    return vec4(max(rgb, vec3(0.0)), col.a);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varName = "grade_" + idSan;
        ctx.addStatement("vec4 " + varName + "_fx = applyColorGrading(" + col + ", " + exp + ", " + con + ", " + sat + ", " + tint + ");");
        ctx.addStatement("vec4 " + varName + " = vec4(mix((" + col + ").rgb, " + varName + "_fx.rgb, " + effMask + "), (" + col + ").a);");
        ctx.setPinExpression(getId(), "out", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        ColorCorrectionNode node = new ColorCorrectionNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
