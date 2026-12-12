package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Photographic White Balance (warm/cool Kelvin + green/magenta tint) combined with
 * independent Shadow & Highlight Split Toning for fast cinematic grading.
 */
public class WhiteBalanceSplitToneNode extends Node {

    public WhiteBalanceSplitToneNode(String id) {
        super(id, "color_split_toning", "White Balance & Split Tone", NodeCategory.COLOR);
        addInput("color", "Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("temperature", "Temp (Cool <-> Warm)", PinType.FLOAT, "0.0").withRange(-1.0f, 1.0f, 0.02f);
        addInput("tintShift", "Tint (Green <-> Mag)", PinType.FLOAT, "0.0").withRange(-1.0f, 1.0f, 0.02f);
        addInput("shadowColor", "Shadows Tint", PinType.COLOR, "vec4(0.14, 0.28, 0.56, 1.0)");
        addInput("highlightColor", "Highlights Tint", PinType.COLOR, "vec4(1.0, 0.84, 0.58, 1.0)");
        addInput("splitStrength", "Split Tone Mix", PinType.FLOAT, "0.30").withRange(0.0f, 1.0f, 0.02f);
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
        ctx.requireFunction("""
                vec3 applyWhiteBalanceAndSplitTone(vec3 rgb, float temp, float tintShift, vec3 shCol, vec3 hiCol, float splitStr) {
                    vec3 wb = vec3(1.0 + temp * 0.28 + tintShift * 0.10,
                                   1.0 - tintShift * 0.18,
                                   1.0 - temp * 0.28 + tintShift * 0.10);
                    vec3 balanced = max(rgb * max(wb, vec3(0.25)), vec3(0.0));
                    float lum = dot(balanced, vec3(0.2126, 0.7152, 0.0722));
                    float shadowMask = 1.0 - smoothstep(0.08, 0.52, lum);
                    float highMask = smoothstep(0.45, 0.92, lum);
                    vec3 toned = mix(balanced, balanced * mix(vec3(1.0), shCol * 1.45, shadowMask), clamp(splitStr, 0.0, 1.0));
                    toned = mix(toned, toned * mix(vec3(1.0), hiCol * 1.15, highMask), clamp(splitStr, 0.0, 1.0));
                    return max(toned, vec3(0.0));
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String temp = ctx.getInputExpression(this, "temperature");
        String tint = ctx.getInputExpression(this, "tintShift");
        String shCol = ctx.getInputExpression(this, "shadowColor");
        String hiCol = ctx.getInputExpression(this, "highlightColor");
        String splitStr = ctx.getInputExpression(this, "splitStrength");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String vRgb = "wb_rgb_" + idSan;

        ctx.addStatement("vec3 " + vRgb + " = applyWhiteBalanceAndSplitTone((" + col + ").rgb, " + temp + ", " + tint + ", ("
                + shCol + ").rgb, (" + hiCol + ").rgb, " + splitStr + ");");
        ctx.setPinExpression(getId(), "out", "vec4(mix((" + col + ").rgb, " + vRgb + ", " + effMask + "), (" + col + ").a)");
    }

    @Override
    public Node cloneNode(String newId) {
        WhiteBalanceSplitToneNode node = new WhiteBalanceSplitToneNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
