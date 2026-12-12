package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Pixelates the screen resolution to create retro 8-bit, 16-bit, or PS1 aesthetics.
 */
public class PixelateNode extends Node {

    public PixelateNode(String id) {
        super(id, "fx_pixelate", "Pixelate / Mosaic", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("pixelSize", "Pixel Block Size", PinType.FLOAT, "6.0").withRange(1.0f, 32.0f, 1.0f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("outColor", "Pixelated Color", PinType.COLOR);
        addOutput("outUv", "Pixelated UV", PinType.VEC2);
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
        String pixSize = ctx.getInputExpression(this, "pixelSize");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String varMask = "pix_m_" + idSan;
        String varCand = "pix_cand_" + idSan;
        String varUv = "pix_uv_" + idSan;
        String varCol = "pix_col_" + idSan;

        ctx.addStatement("float " + varMask + " = " + effMask + ";");
        if (space == NodeGlslUtil.CoordSpace.WORLD) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
            ctx.addStatement("vec2 " + varCand + " = (" + varMask + " > 0.001) ? ambWsPixelateUv(uv, rawDepth, " + pixSize + ") : uv;");
        } else {
            ctx.addStatement("vec2 " + varUv + "_res = vec2(max(viewWidth, 1.0), max(viewHeight, 1.0)) / max(" + pixSize + ", 1.0);");
            ctx.addStatement("vec2 " + varCand + " = clamp((floor(uv * " + varUv + "_res) + 0.5) / " + varUv + "_res, vec2(0.0005), vec2(0.9995));");
        }
        if (target == NodeGlslUtil.PostTarget.ALL) {
            ctx.addStatement("vec2 " + varUv + " = (" + varMask + " > 0.5) ? " + varCand + " : uv;");
        } else {
            ctx.addStatement("vec2 " + varUv + " = (" + varMask + " > 0.5 && " + tb.matchFnName() + "(" + varCand + ", " + tb.modeCode() + ")) ? " + varCand + " : uv;");
        }
        ctx.addStatement("vec4 " + varCol + " = (" + varMask + " > 0.001) ? mix(" + col + ", texture2D(colortex0, " + varUv + "), " + varMask + ") : (" + col + ");");

        ctx.setPinExpression(getId(), "outUv", varUv);
        ctx.setPinExpression(getId(), "outColor", varCol);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        PixelateNode node = new PixelateNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
