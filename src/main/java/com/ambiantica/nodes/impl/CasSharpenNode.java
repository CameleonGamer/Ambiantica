package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Contrast Adaptive Sharpening (CAS) post-processing filter that enhances crisp texture detail
 * while clamping high-contrast ringing/halos.
 */
public class CasSharpenNode extends Node {

    public CasSharpenNode(String id) {
        super(id, "post_sharpen", "CAS Sharpen", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("sharpness", "Sharpness", PinType.FLOAT, "0.55").withRange(0.0f, 1.5f, 0.05f);
        addInput("antiHalo", "Anti-Halo Limit", PinType.FLOAT, "0.85").withRange(0.0f, 1.0f, 0.05f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Sharpened Result", PinType.COLOR);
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
        String sharp = ctx.getInputExpression(this, "sharpness");
        String antiHalo = ctx.getInputExpression(this, "antiHalo");
        String mask = ctx.getInputExpression(this, "mask");

        String idSan = getId().replace("-", "_");
        String vRgb = "cas_" + idSan;
        String vOut = "res_cas_" + idSan;

        String matchFn = target == NodeGlslUtil.PostTarget.ALL ? null : tb.matchFnName();
        String fnName = "evalCasSharpen" + tb.fnSuffix() + (isWorld ? "World" : "");
        ctx.requireFunction(buildCasFn(fnName, matchFn, isWorld));

        if (matchFn == null) {
            ctx.addStatement("vec3 " + vRgb + " = " + fnName + "(colortex0, uv, (" + col + ").rgb, " + sharp + ", " + antiHalo + ");");
        } else {
            ctx.addStatement("vec3 " + vRgb + " = " + fnName + "(colortex0, uv, (" + col + ").rgb, " + sharp + ", " + antiHalo + ", " + tb.modeCode() + ");");
        }
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRgb + ", " + NodeGlslUtil.combinedMaskExpr(mask, tb) + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
    }

    private static String buildCasFn(String fnName, String matchFn, boolean isWorld) {
        String targetParam = matchFn != null ? ", int targetMode" : "";
        String centerGuard = matchFn != null ? "if (!" + matchFn + "(coord, targetMode)) return centerRgb;" : "";
        String n = matchFn != null ? matchFn + "(uvN, targetMode) ? texture2D(tex, uvN).rgb : centerRgb" : "texture2D(tex, uvN).rgb";
        String s = matchFn != null ? matchFn + "(uvS, targetMode) ? texture2D(tex, uvS).rgb : centerRgb" : "texture2D(tex, uvS).rgb";
        String e = matchFn != null ? matchFn + "(uvE, targetMode) ? texture2D(tex, uvE).rgb : centerRgb" : "texture2D(tex, uvE).rgb";
        String w = matchFn != null ? matchFn + "(uvW, targetMode) ? texture2D(tex, uvW).rgb : centerRgb" : "texture2D(tex, uvW).rgb";
        String sharpExpr = isWorld
                ? "sharpness * ambWsDistScale(texture2D(depthtex0, coord).r, 8.0, 0.25, 1.4)"
                : "sharpness";
        return """
                vec3 %s(sampler2D tex, vec2 coord, vec3 centerRgb, float sharpness, float antiHalo%s) {
                    %s
                    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
                    vec2 uvN = clamp(coord + vec2(0.0, texel.y), vec2(0.001), vec2(0.999));
                    vec2 uvS = clamp(coord - vec2(0.0, texel.y), vec2(0.001), vec2(0.999));
                    vec2 uvE = clamp(coord + vec2(texel.x, 0.0), vec2(0.001), vec2(0.999));
                    vec2 uvW = clamp(coord - vec2(texel.x, 0.0), vec2(0.001), vec2(0.999));
                    vec3 n = %s;
                    vec3 s = %s;
                    vec3 e = %s;
                    vec3 w = %s;

                    vec3 mn = min(centerRgb, min(min(n, s), min(e, w)));
                    vec3 mx = max(centerRgb, max(max(n, s), max(e, w)));
                    vec3 contrast = max(mx - mn, vec3(0.0001));
                    float adaptW = clamp(1.0 - dot(contrast, vec3(0.333)) * antiHalo, 0.15, 1.0);

                    vec3 avgNeighbors = 0.25 * (n + s + e + w);
                    vec3 sharpened = centerRgb + (centerRgb - avgNeighbors) * (%s * adaptW * 1.65);
                    return mix(sharpened, clamp(sharpened, mn * 0.96, mx * 1.04), clamp(antiHalo, 0.0, 1.0));
                }
                """.formatted(fnName, targetParam, centerGuard, n, s, e, w, sharpExpr);
    }

    @Override
    public Node cloneNode(String newId) {
        CasSharpenNode node = new CasSharpenNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
