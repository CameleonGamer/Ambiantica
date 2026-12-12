package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Simulates real camera lens chromatic dispersion by offsetting color channels towards the screen corners.
 */
public class ChromaticAberrationNode extends Node {

    public ChromaticAberrationNode(String id) {
        super(id, "post_chromatic_aberration", "Chromatic Aberration", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("offset", "Color Dispersion", PinType.FLOAT, "0.005").withRange(0.0f, 0.05f, 0.001f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "NO_HAND");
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
        String offset = ctx.getInputExpression(this, "offset");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String varCa = "ca_" + idSan;

        ctx.addStatement("float " + varCa + "_m = " + effMask + ";");
        if (space == NodeGlslUtil.CoordSpace.WORLD) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
            ctx.addStatement("vec2 " + varCa + "_dir = (fract(ambWsTriplanarUv(uv, rawDepth) * 0.5) - 0.5) * ((" + offset + ") * 2.0 * ambWsDistScale(rawDepth, 6.0, 0.2, 2.0)) * " + varCa + "_m;");
        } else {
            ctx.addStatement("vec2 " + varCa + "_dir = (uv - vec2(0.5)) * (" + offset + ") * " + varCa + "_m;");
        }
        ctx.addStatement("vec2 " + varCa + "_uR = clamp(uv + " + varCa + "_dir, vec2(0.001), vec2(0.999));");
        ctx.addStatement("vec2 " + varCa + "_uB = clamp(uv - " + varCa + "_dir, vec2(0.001), vec2(0.999));");
        if (target == NodeGlslUtil.PostTarget.ALL) {
            ctx.addStatement("float " + varCa + "_r = texture2D(colortex0, " + varCa + "_uR).r;");
            ctx.addStatement("float " + varCa + "_b = texture2D(colortex0, " + varCa + "_uB).b;");
        } else {
            ctx.addStatement("float " + varCa + "_r = (" + varCa + "_m > 0.001 && " + tb.matchFnName() + "(" + varCa + "_uR, " + tb.modeCode() + ")) ? texture2D(colortex0, " + varCa + "_uR).r : (" + col + ").r;");
            ctx.addStatement("float " + varCa + "_b = (" + varCa + "_m > 0.001 && " + tb.matchFnName() + "(" + varCa + "_uB, " + tb.modeCode() + ")) ? texture2D(colortex0, " + varCa + "_uB).b : (" + col + ").b;");
        }
        ctx.addStatement("vec4 " + varCa + " = vec4(mix((" + col + ").rgb, vec3(" + varCa + "_r, (" + col + ").g, " + varCa + "_b), " + varCa + "_m), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varCa);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        ChromaticAberrationNode node = new ChromaticAberrationNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
