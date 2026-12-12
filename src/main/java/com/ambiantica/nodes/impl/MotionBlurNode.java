package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Reprojection-based Camera Motion Blur using Iris previous-frame matrices
 * (gbufferPreviousModelView / gbufferPreviousProjection / previousCameraPosition),
 * automatically protecting first-person hand rendering from smearing.
 */
public class MotionBlurNode extends Node {

    public MotionBlurNode(String id) {
        super(id, "post_motion_blur", "Camera Motion Blur", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("strength", "Blur Strength", PinType.FLOAT, "0.65").withRange(0.0f, 2.0f, 0.05f);
        addInput("samples", "Sample Taps", PinType.FLOAT, "8.0").withRange(3.0f, 16.0f, 1.0f);
        addInput("maxRadius", "Max Blur UV", PinType.FLOAT, "0.032").withRange(0.004f, 0.09f, 0.002f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "NO_HAND");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform mat4 gbufferPreviousProjection;");
        ctx.requireUniform("uniform mat4 gbufferPreviousModelView;");
        ctx.requireUniform("uniform vec3 previousCameraPosition;");

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");

        String col = ctx.getInputExpression(this, "color");
        String strength = ctx.getInputExpression(this, "strength");
        String samples = ctx.getInputExpression(this, "samples");
        String maxRad = ctx.getInputExpression(this, "maxRadius");
        String mask = ctx.getInputExpression(this, "mask");

        String idSan = getId().replace("-", "_");
        String vRgb = "mblur_" + idSan;
        String vOut = "res_mblur_" + idSan;

        if (!target.usesMaterial()) {
            boolean hasGuard = target != NodeGlslUtil.PostTarget.ALL;
            ctx.requireFunction(buildMotionBlurFn("evalCameraMotionBlur", hasGuard ? tb.matchFnName() : null));
            ctx.addStatement("vec3 " + vRgb + " = evalCameraMotionBlur(colortex0, uv, rawDepth, (" + col + ").rgb, "
                    + strength + ", " + samples + ", " + maxRad + ", " + tb.modeCode() + ");");
        } else {
            String fnName = "evalCameraMotionBlurMat";
            ctx.requireFunction(buildMotionBlurFn(fnName, tb.matchFnName()));
            ctx.addStatement("vec3 " + vRgb + " = " + fnName + "(colortex0, uv, rawDepth, (" + col + ").rgb, "
                    + strength + ", " + samples + ", " + maxRad + ", " + tb.modeCode() + ");");
        }
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRgb + ", " + NodeGlslUtil.combinedMaskExpr(mask, tb) + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
    }

    private static String buildMotionBlurFn(String fnName, String matchFn) {
        String centerCheck = (matchFn != null)
                ? "if (strength <= 0.001 || (targetMode != 0 && !" + matchFn + "(coord, targetMode))) return baseRgb;"
                : "if (strength <= 0.001) return baseRgb;";
        String sampleWeight = (matchFn != null)
                ? "float w = (targetMode == 0 || " + matchFn + "(sUV, targetMode)) ? 1.0 : 0.0;"
                : "float w = 1.0;";
        return """
                vec3 %s(sampler2D tex, vec2 coord, float depth, vec3 baseRgb,
                          float strength, float tapsF, float maxRad, int targetMode) {
                    %s

                    float projD = (depth >= 0.999995) ? 0.9999 : depth;
                    vec4 clip = vec4(coord * 2.0 - 1.0, projD * 2.0 - 1.0, 1.0);
                    vec4 viewH = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(viewH.w) > 0.0001 ? (viewH.xyz / viewH.w) : vec3(0.0, 0.0, -1.0);
                    vec3 feetPos = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
                    vec3 prevFeet = (depth >= 0.999995) ? feetPos : (feetPos + (cameraPosition - previousCameraPosition));

                    vec4 prevView = gbufferPreviousModelView * vec4(prevFeet, 1.0);
                    vec4 prevClip = gbufferPreviousProjection * prevView;
                    if (abs(prevClip.w) < 0.0001) return baseRgb;
                    vec2 prevUV = (prevClip.xy / prevClip.w) * 0.5 + 0.5;

                    vec2 vel = (coord - prevUV) * strength;
                    float speed = length(vel);
                    if (speed < 0.0003) return baseRgb;
                    vel *= min(speed, max(maxRad, 0.002)) / speed;

                    int taps = int(clamp(tapsF, 3.0, 16.0));
                    vec3 acc = vec3(0.0);
                    float wSum = 0.0;
                    for (int i = 0; i < 16; i++) {
                        if (i >= taps) break;
                        float t = (float(i) / max(float(taps - 1), 1.0)) - 0.5;
                        vec2 sUV = clamp(coord + vel * t, vec2(0.001), vec2(0.999));
                        %s
                        acc += texture2D(tex, sUV).rgb * w;
                        wSum += w;
                    }
                    return (wSum > 0.001) ? (acc / wSum) : baseRgb;
                }
                """.formatted(fnName, centerCheck, sampleWeight);
    }

    @Override
    public Node cloneNode(String newId) {
        MotionBlurNode node = new MotionBlurNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
