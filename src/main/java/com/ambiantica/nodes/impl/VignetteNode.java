package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Cinematic vignette lens darkening effect based on normalized screen-corner distance.
 */
public class VignetteNode extends Node {

    public VignetteNode(String id) {
        super(id, "post_vignette", "Vignette Effect", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("radius", "Radius", PinType.FLOAT, "0.75").withRange(0.1f, 1.5f, 0.02f);
        addInput("softness", "Softness", PinType.FLOAT, "0.45").withRange(0.05f, 1.0f, 0.02f);
        addInput("vignetteColor", "Tint Color", PinType.COLOR, "vec4(0.0, 0.0, 0.0, 1.0)");
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);
        addOutput("out", "Result", PinType.COLOR);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
        setProperty(NodeGlslUtil.SPACE_PROP_KEY, "SCREEN");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public List<SelectorSpec> getExtraSelectorSpecs() {
        return NodeGlslUtil.TARGET_AND_SPACE_SPECS;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String rad = ctx.getInputExpression(this, "radius");
        String soft = ctx.getInputExpression(this, "softness");
        String vigCol = ctx.getInputExpression(this, "vignetteColor");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String varName = "vig_" + idSan;

        if (space == NodeGlslUtil.CoordSpace.WORLD) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
            ctx.addStatement("float " + varName + "_dist = (rawDepth < 0.999995) ? clamp(length(ambWsFeetPos(uv, rawDepth)) / 48.0, 0.0, 1.5) : 1.0;");
        } else {
            // Normalize radial distance so 0.0 = center, ~0.707 = screen edges, 1.0 = corners
            ctx.addStatement("float " + varName + "_dist = length(uv - vec2(0.5)) * 1.41421356;");
        }
        ctx.addStatement("float " + varName + "_soft = max(" + soft + ", 0.01);");
        ctx.addStatement("float " + varName + "_lo = max(0.0, (" + rad + ") - " + varName + "_soft * 0.65);");
        ctx.addStatement("float " + varName + "_hi = max((" + rad + ") + " + varName + "_soft * 0.35, " + varName + "_lo + 0.001);");
        ctx.addStatement("float " + varName + "_factor = smoothstep(" + varName + "_lo, " + varName + "_hi, " + varName + "_dist);");
        ctx.addStatement("vec4 " + varName + " = vec4(mix((" + col + ").rgb, (" + vigCol + ").rgb, clamp(" + varName + "_factor * (" + vigCol + ").a * " + effMask + ", 0.0, 1.0)), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        VignetteNode node = new VignetteNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
