package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Fast Luma-based FXAA edge Anti-Aliasing pass that smooths jagged staircase edges on
 * blocks, leaves, and horizons without blurring interior textures.
 */
public class AntiAliasingNode extends Node {

    public enum Quality {
        FAST("FXAA Fast", 0),
        HIGH_FXAA("FXAA Quality", 1);

        private final String label;
        private final int code;

        Quality(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Quality[] q = Quality.values();
        String[] vals = new String[q.length], labs = new String[q.length];
        for (int i = 0; i < q.length; i++) {
            vals[i] = q[i].name();
            labs[i] = q[i].getLabel();
        }
        return new SelectorSpec("FXAA Quality:", "Change Anti-Aliasing Quality", "quality", vals, labs);
    }

    public AntiAliasingNode(String id) {
        super(id, "post_anti_aliasing", "Anti-Aliasing (FXAA)", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("strength", "AA Strength (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);
        addInput("edgeThreshold", "Edge Threshold", PinType.FLOAT, "0.125").withRange(0.03f, 0.35f, 0.01f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty("quality", "HIGH_FXAA");
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "NO_HAND");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    public Quality getQuality() {
        try {
            return Quality.valueOf(getProperty("quality", "HIGH_FXAA"));
        } catch (IllegalArgumentException e) {
            return Quality.HIGH_FXAA;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");

        String col = ctx.getInputExpression(this, "color");
        String str = ctx.getInputExpression(this, "strength");
        String thr = ctx.getInputExpression(this, "edgeThreshold");

        String idSan = getId().replace("-", "_");
        String vOut = "fxaa_" + idSan;

        if (target == NodeGlslUtil.PostTarget.ALL) {
            ctx.requireFunction("""
                    vec4 evalFxaaPass(sampler2D tex, vec2 coord, vec4 baseCol, float strength, float thresh, int highQ) {
                        if (strength <= 0.002) return baseCol;
                        vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
                        vec3 lumaW = vec3(0.299, 0.587, 0.114);
                        float lM = dot(baseCol.rgb, lumaW);
                        float lNW = dot(texture2D(tex, clamp(coord + vec2(-px.x,  px.y), vec2(0.001), vec2(0.999))).rgb, lumaW);
                        float lNE = dot(texture2D(tex, clamp(coord + vec2( px.x,  px.y), vec2(0.001), vec2(0.999))).rgb, lumaW);
                        float lSW = dot(texture2D(tex, clamp(coord + vec2(-px.x, -px.y), vec2(0.001), vec2(0.999))).rgb, lumaW);
                        float lSE = dot(texture2D(tex, clamp(coord + vec2( px.x, -px.y), vec2(0.001), vec2(0.999))).rgb, lumaW);

                        float lMin = min(lM, min(min(lNW, lNE), min(lSW, lSE)));
                        float lMax = max(lM, max(max(lNW, lNE), max(lSW, lSE)));
                        float contrast = lMax - lMin;
                        if (contrast < max(0.0312, lMax * clamp(thresh, 0.03, 0.35))) return baseCol;

                        vec2 dir;
                        dir.x = -((lNW + lNE) - (lSW + lSE));
                        dir.y =  ((lNW + lSW) - (lNE + lSE));
                        float dirReduce = max((lNW + lNE + lSW + lSE) * (0.25 * 0.125), 0.0078125);
                        float rcpDirMin = 1.0 / (min(abs(dir.x), abs(dir.y)) + dirReduce);
                        dir = clamp(dir * rcpDirMin, vec2(-8.0), vec2(8.0)) * px;

                        vec3 rgbA = 0.5 * (
                            texture2D(tex, clamp(coord + dir * (1.0 / 3.0 - 0.5), vec2(0.001), vec2(0.999))).rgb +
                            texture2D(tex, clamp(coord + dir * (2.0 / 3.0 - 0.5), vec2(0.001), vec2(0.999))).rgb);
                        if (highQ == 0) {
                            return vec4(mix(baseCol.rgb, rgbA, clamp(strength, 0.0, 1.0)), baseCol.a);
                        }
                        vec3 rgbB = rgbA * 0.5 + 0.25 * (
                            texture2D(tex, clamp(coord + dir * -0.5, vec2(0.001), vec2(0.999))).rgb +
                            texture2D(tex, clamp(coord + dir *  0.5, vec2(0.001), vec2(0.999))).rgb);
                        float lB = dot(rgbB, lumaW);
                        vec3 aaRgb = (lB < lMin || lB > lMax) ? rgbA : rgbB;
                        return vec4(mix(baseCol.rgb, aaRgb, clamp(strength, 0.0, 1.0)), baseCol.a);
                    }
                    """);
            ctx.addStatement("vec4 " + vOut + " = evalFxaaPass(colortex0, uv, " + col + ", " + str + ", " + thr + ", " + getQuality().getCode() + ");");
        } else {
            String fnName = "evalFxaaPass" + tb.fnSuffix();
            String matchFn = tb.matchFnName();
            ctx.requireFunction("""
                    vec4 %s(sampler2D tex, vec2 coord, vec4 baseCol, float strength, float thresh, int highQ, int targetMode) {
                        if (strength <= 0.002 || !%s(coord, targetMode)) return baseCol;
                        vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
                        vec3 lumaW = vec3(0.299, 0.587, 0.114);
                        float lM = dot(baseCol.rgb, lumaW);
                        vec2 uNW = clamp(coord + vec2(-px.x,  px.y), vec2(0.001), vec2(0.999));
                        vec2 uNE = clamp(coord + vec2( px.x,  px.y), vec2(0.001), vec2(0.999));
                        vec2 uSW = clamp(coord + vec2(-px.x, -px.y), vec2(0.001), vec2(0.999));
                        vec2 uSE = clamp(coord + vec2( px.x, -px.y), vec2(0.001), vec2(0.999));
                        float lNW = %s(uNW, targetMode) ? dot(texture2D(tex, uNW).rgb, lumaW) : lM;
                        float lNE = %s(uNE, targetMode) ? dot(texture2D(tex, uNE).rgb, lumaW) : lM;
                        float lSW = %s(uSW, targetMode) ? dot(texture2D(tex, uSW).rgb, lumaW) : lM;
                        float lSE = %s(uSE, targetMode) ? dot(texture2D(tex, uSE).rgb, lumaW) : lM;

                        float lMin = min(lM, min(min(lNW, lNE), min(lSW, lSE)));
                        float lMax = max(lM, max(max(lNW, lNE), max(lSW, lSE)));
                        float contrast = lMax - lMin;
                        if (contrast < max(0.0312, lMax * clamp(thresh, 0.03, 0.35))) return baseCol;

                        vec2 dir;
                        dir.x = -((lNW + lNE) - (lSW + lSE));
                        dir.y =  ((lNW + lSW) - (lNE + lSE));
                        float dirReduce = max((lNW + lNE + lSW + lSE) * (0.25 * 0.125), 0.0078125);
                        float rcpDirMin = 1.0 / (min(abs(dir.x), abs(dir.y)) + dirReduce);
                        dir = clamp(dir * rcpDirMin, vec2(-8.0), vec2(8.0)) * px;

                        vec2 uA1 = clamp(coord + dir * (1.0 / 3.0 - 0.5), vec2(0.001), vec2(0.999));
                        vec2 uA2 = clamp(coord + dir * (2.0 / 3.0 - 0.5), vec2(0.001), vec2(0.999));
                        vec3 tA1 = %s(uA1, targetMode) ? texture2D(tex, uA1).rgb : baseCol.rgb;
                        vec3 tA2 = %s(uA2, targetMode) ? texture2D(tex, uA2).rgb : baseCol.rgb;
                        vec3 rgbA = 0.5 * (tA1 + tA2);
                        if (highQ == 0) {
                            return vec4(mix(baseCol.rgb, rgbA, clamp(strength, 0.0, 1.0)), baseCol.a);
                        }
                        vec2 uB1 = clamp(coord + dir * -0.5, vec2(0.001), vec2(0.999));
                        vec2 uB2 = clamp(coord + dir *  0.5, vec2(0.001), vec2(0.999));
                        vec3 tB1 = %s(uB1, targetMode) ? texture2D(tex, uB1).rgb : baseCol.rgb;
                        vec3 tB2 = %s(uB2, targetMode) ? texture2D(tex, uB2).rgb : baseCol.rgb;
                        vec3 rgbB = rgbA * 0.5 + 0.25 * (tB1 + tB2);
                        float lB = dot(rgbB, lumaW);
                        vec3 aaRgb = (lB < lMin || lB > lMax) ? rgbA : rgbB;
                        return vec4(mix(baseCol.rgb, aaRgb, clamp(strength, 0.0, 1.0)), baseCol.a);
                    }
                    """.formatted(fnName, matchFn, matchFn, matchFn, matchFn, matchFn, matchFn, matchFn, matchFn, matchFn));
            ctx.addStatement("vec4 " + vOut + " = " + fnName + "(colortex0, uv, " + col + ", " + str + ", " + thr + ", " + getQuality().getCode() + ", " + tb.modeCode() + ");");
        }
        ctx.setPinExpression(getId(), "out", vOut);
    }

    @Override
    public Node cloneNode(String newId) {
        AntiAliasingNode node = new AntiAliasingNode(newId);
        node.setProperty("quality", getProperty("quality", "HIGH_FXAA"));
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
