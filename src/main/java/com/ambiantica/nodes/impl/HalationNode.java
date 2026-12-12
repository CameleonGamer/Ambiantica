package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Analog celluloid film Halation pass adding warm crimson-orange scatter around intense highlights.
 */
public class HalationNode extends Node {

    public HalationNode(String id) {
        super(id, "post_halation", "Film Halation Glow", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("halationColor", "Emulsion Tint", PinType.COLOR, "vec4(1.0, 0.24, 0.08, 1.0)");
        addInput("threshold", "Highlight Threshold", PinType.FLOAT, "0.78").withRange(0.2f, 1.5f, 0.02f);
        addInput("intensity", "Halation Strength", PinType.FLOAT, "0.35").withRange(0.0f, 2.0f, 0.02f);
        addInput("radius", "Spread Radius", PinType.FLOAT, "3.2").withRange(0.5f, 10.0f, 0.2f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("halationLayer", "Halation Only", PinType.COLOR);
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
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public void compile(CompilerContext ctx) {
        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        boolean isWorld = space == NodeGlslUtil.CoordSpace.WORLD;
        if (isWorld) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
        }

        String col = ctx.getInputExpression(this, "color");
        String tint = ctx.getInputExpression(this, "halationColor");
        String thresh = ctx.getInputExpression(this, "threshold");
        String intensity = ctx.getInputExpression(this, "intensity");
        String radius = ctx.getInputExpression(this, "radius");
        String mask = ctx.getInputExpression(this, "mask");

        String idSan = getId().replace("-", "_");
        String vHal = "hal_" + idSan;
        String vOut = "res_hal_" + idSan;

        String matchFn = target == NodeGlslUtil.PostTarget.ALL ? null : tb.matchFnName();
        String fnName = "evalFilmHalation" + tb.fnSuffix() + (isWorld ? "World" : "");
        ctx.requireFunction(buildHalationFn(fnName, matchFn, isWorld));

        if (matchFn == null) {
            ctx.addStatement("vec3 " + vHal + " = " + fnName + "(colortex0, uv, (" + tint + ").rgb, " + thresh + ", " + radius + ") * max(" + intensity + ", 0.0) * clamp(" + mask + ", 0.0, 1.0);");
        } else {
            ctx.addStatement("vec3 " + vHal + " = " + fnName + "(colortex0, uv, (" + tint + ").rgb, " + thresh + ", " + radius + ", " + tb.modeCode() + ") * max(" + intensity + ", 0.0) * clamp(" + mask + ", 0.0, 1.0);");
        }
        ctx.addStatement("vec4 " + vOut + " = vec4((" + col + ").rgb + " + vHal + ", (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "halationLayer", "vec4(" + vHal + ", 1.0)");
    }

    private static String buildHalationFn(String fnName, String matchFn, boolean isWorld) {
        String targetParam = matchFn != null ? ", int targetMode" : "";
        String centerGuard = matchFn != null ? "if (!" + matchFn + "(coord, targetMode)) return vec3(0.0);" : "";
        String pxExpr = isWorld
                ? "vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * max(radius, 0.5) * 4.5 * ambWsDistScale(texture2D(depthtex0, coord).r, 8.0, 0.18, 2.2);"
                : "vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * max(radius, 0.5) * 4.5;";
        String s1Expr = matchFn != null ? matchFn + "(u1, targetMode) ? texture2D(tex, u1).rgb : vec3(0.0)" : "texture2D(tex, u1).rgb";
        String s2Expr = matchFn != null ? matchFn + "(u2, targetMode) ? texture2D(tex, u2).rgb : vec3(0.0)" : "texture2D(tex, u2).rgb";
        return """
                vec3 %s(sampler2D tex, vec2 coord, vec3 halTint, float thresh, float radius%s) {
                    %s
                    %s
                    vec3 acc = vec3(0.0);
                    for (int i = 0; i < 8; i++) {
                        float ang = float(i) * 0.78539816;
                        vec2 dir = vec2(cos(ang), sin(ang)) * px;
                        vec2 u1 = clamp(coord + dir * 0.55, vec2(0.001), vec2(0.999));
                        vec2 u2 = clamp(coord + dir * 1.15, vec2(0.001), vec2(0.999));
                        vec3 s1 = %s;
                        vec3 s2 = %s;
                        float l1 = max(dot(s1, vec3(0.35, 0.55, 0.10)) - thresh, 0.0);
                        float l2 = max(dot(s2, vec3(0.35, 0.55, 0.10)) - thresh, 0.0);
                        acc += s1 * (l1 * 0.65) + s2 * (l2 * 0.35);
                    }
                    return (acc / 8.0) * halTint;
                }
                """.formatted(fnName, targetParam, centerGuard, pxExpr, s1Expr, s2Expr);
    }

    @Override
    public Node cloneNode(String newId) {
        HalationNode node = new HalationNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
