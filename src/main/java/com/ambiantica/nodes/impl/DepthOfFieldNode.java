package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Depth of Field (DoF) / Bokeh blur focusing at a specific block distance with falloff range.
 */
public class DepthOfFieldNode extends Node {

    public DepthOfFieldNode(String id) {
        super(id, "post_dof", "Depth of Field (DoF)", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("focusDist", "Focal Distance (Blocks)", PinType.FLOAT, "12.0").withRange(1.0f, 128.0f, 1.0f);
        addInput("focusRange", "Focal Sharpness Range", PinType.FLOAT, "8.0").withRange(1.0f, 64.0f, 1.0f);
        addInput("maxBlur", "Max Blur Radius", PinType.FLOAT, "3.0").withRange(0.0f, 10.0f, 0.25f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("blurFactor", "Blur Amount (0..1)", PinType.FLOAT);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "NO_HAND");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String fDist = ctx.getInputExpression(this, "focusDist");
        String fRange = ctx.getInputExpression(this, "focusRange");
        String maxBlur = ctx.getInputExpression(this, "maxBlur");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        ctx.requireFunction("""
                float getLinearEyeDepth(float d) {
                    if (d >= 0.999995) return 1000.0;
                    vec4 clip = vec4(0.0, 0.0, d * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    return abs(view.w) > 0.0001 ? abs(view.z / view.w) : 1000.0;
                }
                """);

        String idSan = getId().replace("-", "_");
        String varDof = "dof_" + idSan;
        String varOut = "res_dof_" + idSan;

        ctx.addStatement("float " + varDof + "_m = " + effMask + ";");
        ctx.addStatement("float " + varDof + "_lin = getLinearEyeDepth(rawDepth);");
        ctx.addStatement("float " + varDof + "_factor = clamp(abs(" + varDof + "_lin - (" + fDist + ")) / max(" + fRange + ", 0.5), 0.0, 1.0) * " + varDof + "_m;");

        if (target == NodeGlslUtil.PostTarget.ALL) {
            ctx.requireFunction("""
                    vec4 sampleDofBlur(sampler2D tex, vec2 coord, vec4 baseCol, float centerLin, float fDist, float fRange, float maxBlur) {
                        float centerFactor = clamp(abs(centerLin - fDist) / max(fRange, 0.5), 0.0, 1.0);
                        float blurRad = centerFactor * maxBlur;
                        if (blurRad < 0.2) return baseCol;
                        vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * blurRad;
                        vec2 offsets[8] = vec2[](
                            vec2(1.0, 0.0), vec2(-1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, -1.0),
                            vec2(0.707, 0.707), vec2(-0.707, -0.707), vec2(-0.707, 0.707), vec2(0.707, -0.707)
                        );
                        vec4 sum = baseCol * 2.0;
                        for (int i = 0; i < 8; i++) {
                            vec2 suv = clamp(coord + offsets[i] * texel, 0.001, 0.999);
                            float nd = getLinearEyeDepth(texture2D(depthtex0, suv).r);
                            float nFactor = clamp(abs(nd - fDist) / max(fRange, 0.5), 0.0, 1.0);
                            vec4 s = (nd < centerLin - 0.5 && nFactor < centerFactor * 0.65) ? baseCol : texture2D(tex, suv);
                            sum += s;
                        }
                        return vec4(sum.rgb / 10.0, baseCol.a);
                    }
                    """);
            ctx.addStatement("vec4 " + varOut + "_blur = sampleDofBlur(colortex0, uv, " + col + ", " + varDof + "_lin, " + fDist + ", " + fRange + ", " + maxBlur + ");");
        } else {
            String fnName = "sampleDofBlur" + tb.fnSuffix();
            String matchFn = tb.matchFnName();
            ctx.requireFunction("""
                    vec4 %s(sampler2D tex, vec2 coord, vec4 baseCol, float centerLin, float fDist, float fRange, float maxBlur, int targetMode) {
                        if (!%s(coord, targetMode)) return baseCol;
                        float centerFactor = clamp(abs(centerLin - fDist) / max(fRange, 0.5), 0.0, 1.0);
                        float blurRad = centerFactor * maxBlur;
                        if (blurRad < 0.2) return baseCol;
                        vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * blurRad;
                        vec2 offsets[8] = vec2[](
                            vec2(1.0, 0.0), vec2(-1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, -1.0),
                            vec2(0.707, 0.707), vec2(-0.707, -0.707), vec2(-0.707, 0.707), vec2(0.707, -0.707)
                        );
                        vec4 sum = baseCol * 2.0;
                        float wSum = 2.0;
                        for (int i = 0; i < 8; i++) {
                            vec2 suv = clamp(coord + offsets[i] * texel, 0.001, 0.999);
                            if (!%s(suv, targetMode)) continue;
                            float nd = getLinearEyeDepth(texture2D(depthtex0, suv).r);
                            float nFactor = clamp(abs(nd - fDist) / max(fRange, 0.5), 0.0, 1.0);
                            vec4 s = (nd < centerLin - 0.5 && nFactor < centerFactor * 0.65) ? baseCol : texture2D(tex, suv);
                            sum += s;
                            wSum += 1.0;
                        }
                        return vec4(sum.rgb / wSum, baseCol.a);
                    }
                    """.formatted(fnName, matchFn, matchFn));
            ctx.addStatement("vec4 " + varOut + "_blur = " + fnName + "(colortex0, uv, " + col + ", " + varDof + "_lin, " + fDist + ", " + fRange + ", " + maxBlur + ", " + tb.modeCode() + ");");
        }
        ctx.addStatement("vec4 " + varOut + " = vec4(mix((" + col + ").rgb, " + varOut + "_blur.rgb, " + varDof + "_m), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "blurFactor", varDof + "_factor");
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        DepthOfFieldNode node = new DepthOfFieldNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
