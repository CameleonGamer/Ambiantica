package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Retro CRT monitor simulation with cathode-ray scanlines, phosphor tint, and barrel distortion.
 */
public class ScanlinesCRTNode extends Node {

    public ScanlinesCRTNode(String id) {
        super(id, "post_crt_scanlines", "CRT Monitor / Scanlines", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("density", "Line Count", PinType.FLOAT, "320.0").withRange(40.0f, 640.0f, 10.0f);
        addInput("intensity", "Scanline Darkness", PinType.FLOAT, "0.3").withRange(0.0f, 1.0f, 0.02f);
        addInput("curvature", "Screen Curve", PinType.FLOAT, "0.04").withRange(0.0f, 0.3f, 0.01f);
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
        String density = ctx.getInputExpression(this, "density");
        String intensity = ctx.getInputExpression(this, "intensity");
        String curve = ctx.getInputExpression(this, "curvature");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        ctx.requireFunction("""
                vec2 crtDistort(vec2 coord, float bend) {
                    vec2 cc = coord - 0.5;
                    float d = dot(cc, cc);
                    return coord + cc * d * (bend * 4.0);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varCrt = "crt_" + idSan;
        String varOut = "res_crt_" + idSan;

        ctx.addStatement("float " + varCrt + "_m = " + effMask + ";");
        if (space == NodeGlslUtil.CoordSpace.WORLD) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
            ctx.addStatement("float " + varCrt + "_wy = (rawDepth < 0.999995) ? (ambWsFeetPos(uv, rawDepth).y + mod(cameraPosition.y, 256.0)) : (normalize(mat3(gbufferModelViewInverse) * ambWsViewPos(uv, 0.9999)).y * 40.0);");
            ctx.addStatement("vec2 " + varCrt + "_wpat = ambWsTriplanarUv(uv, rawDepth);");
            ctx.addStatement("vec2 " + varCrt + "_uv = clamp(uv + (fract(" + varCrt + "_wpat) - 0.5) * ((" + curve + ") * 0.08 * ambWsDistScale(rawDepth, 6.0, 0.15, 1.5)), vec2(0.001), vec2(0.999));");
            if (target == NodeGlslUtil.PostTarget.ALL) {
                ctx.addStatement("vec4 " + varCrt + "_src = ((" + curve + ") > 0.0001) ? texture2D(colortex0, " + varCrt + "_uv) : " + col + ";");
            } else {
                ctx.addStatement("vec4 " + varCrt + "_src = ((" + curve + ") > 0.0001 && " + varCrt + "_m > 0.001 && " + tb.matchFnName() + "(" + varCrt + "_uv, " + tb.modeCode() + ")) ? texture2D(colortex0, " + varCrt + "_uv) : " + col + ";");
            }
            ctx.addStatement("float " + varCrt + "_scan = sin(" + varCrt + "_wy * ((" + density + ") * 0.05) * 3.1415926) * 0.5 + 0.5;");
            ctx.addStatement("float " + varCrt + "_dark = 1.0 - " + varCrt + "_scan * clamp(" + intensity + ", 0.0, 1.0);");
            ctx.addStatement("vec3 " + varCrt + "_fx = " + varCrt + "_src.rgb * " + varCrt + "_dark;");
            ctx.addStatement("vec4 " + varOut + " = vec4(mix((" + col + ").rgb, " + varCrt + "_fx, " + varCrt + "_m), " + col + ".a);");
        } else {
            ctx.addStatement("vec2 " + varCrt + "_uv = crtDistort(uv, " + curve + ");");
            ctx.addStatement("float " + varCrt + "_bounds = step(0.0, " + varCrt + "_uv.x) * step(" + varCrt + "_uv.x, 1.0) * step(0.0, " + varCrt + "_uv.y) * step(" + varCrt + "_uv.y, 1.0);");
            if (target == NodeGlslUtil.PostTarget.ALL) {
                ctx.addStatement("vec4 " + varCrt + "_src = ((" + curve + ") > 0.0001) ? texture2D(colortex0, clamp(" + varCrt + "_uv, vec2(0.0), vec2(1.0))) : " + col + ";");
            } else {
                ctx.addStatement("vec2 " + varCrt + "_clamped = clamp(" + varCrt + "_uv, vec2(0.0), vec2(1.0));");
                ctx.addStatement("vec4 " + varCrt + "_src = ((" + curve + ") > 0.0001 && " + varCrt + "_m > 0.001 && " + tb.matchFnName() + "(" + varCrt + "_clamped, " + tb.modeCode() + ")) ? texture2D(colortex0, " + varCrt + "_clamped) : " + col + ";");
            }
            ctx.addStatement("float " + varCrt + "_scan = sin(" + varCrt + "_uv.y * (" + density + ") * 3.1415926) * 0.5 + 0.5;");
            ctx.addStatement("float " + varCrt + "_dark = 1.0 - " + varCrt + "_scan * clamp(" + intensity + ", 0.0, 1.0);");
            ctx.addStatement("vec3 " + varCrt + "_fx = " + varCrt + "_src.rgb * " + varCrt + "_dark * " + varCrt + "_bounds;");
            ctx.addStatement("vec4 " + varOut + " = vec4(mix((" + col + ").rgb, " + varCrt + "_fx, " + varCrt + "_m), " + col + ".a);");
        }

        ctx.setPinExpression(getId(), "out", varOut);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        ScanlinesCRTNode node = new ScanlinesCRTNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
