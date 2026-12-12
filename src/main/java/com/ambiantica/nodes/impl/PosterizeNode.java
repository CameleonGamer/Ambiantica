package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Reduces the number of colors per channel to create a retro palette or pop-art posterized effect.
 */
public class PosterizeNode extends Node {

    public PosterizeNode(String id) {
        super(id, "color_posterize", "Posterize / Palette", NodeCategory.COLOR);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("levels", "Color Levels", PinType.FLOAT, "6.0").withRange(2.0f, 24.0f, 1.0f);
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
        String levels = ctx.getInputExpression(this, "levels");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String varPost = "post_" + idSan;

        ctx.addStatement("vec3 " + varPost + "_rgb = floor(clamp((" + col + ").rgb, 0.0, 0.9999) * max(" + levels + ", 2.0)) / max(" + levels + " - 1.0, 1.0);");
        ctx.addStatement("vec4 " + varPost + " = vec4(mix((" + col + ").rgb, " + varPost + "_rgb, " + effMask + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varPost);
    }

    @Override
    public Node cloneNode(String newId) {
        PosterizeNode node = new PosterizeNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
