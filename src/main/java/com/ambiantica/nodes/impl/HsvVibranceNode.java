package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Hue shift, smart Vibrance (boosts muted tones without clipping vivid colors),
 * Saturation, Brightness Value, and Color Invert controls.
 */
public class HsvVibranceNode extends Node {

    public HsvVibranceNode(String id) {
        super(id, "color_hsv_vibrance", "HSV & Vibrance Adjust", NodeCategory.COLOR);
        addInput("color", "Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("hueShift", "Hue Shift (-0.5..0.5)", PinType.FLOAT, "0.0").withRange(-0.5f, 0.5f, 0.01f);
        addInput("vibrance", "Vibrance", PinType.FLOAT, "0.25").withRange(-1.0f, 2.0f, 0.05f);
        addInput("saturation", "Saturation", PinType.FLOAT, "1.0").withRange(0.0f, 2.5f, 0.05f);
        addInput("valueGain", "Brightness (Value)", PinType.FLOAT, "1.0").withRange(0.0f, 2.5f, 0.05f);
        addInput("invert", "Invert (0..1)", PinType.FLOAT, "0.0").withRange(0.0f, 1.0f, 0.05f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("hsv", "HSV (Vec3)", PinType.VEC3);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction("""
                vec3 rgbToHsvUtil(vec3 c) {
                    vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
                    vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
                    vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
                    float d = q.x - min(q.w, q.y);
                    float e = 1.0e-6;
                    return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
                }
                vec3 hsvToRgbUtil(vec3 c) {
                    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
                    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
                    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
                }
                vec3 applyHsvAndVibrance(vec3 rgb, float hueShift, float vibrance, float sat, float valGain, float invertAmt, out vec3 outHsv) {
                    vec3 hsv = rgbToHsvUtil(max(rgb, vec3(0.0)));
                    hsv.x = fract(hsv.x + hueShift);
                    float vibFactor = 1.0 + vibrance * (1.0 - smoothstep(0.0, 1.0, hsv.y));
                    hsv.y = clamp(hsv.y * max(sat, 0.0) * max(vibFactor, 0.0), 0.0, 1.5);
                    hsv.z = max(hsv.z * max(valGain, 0.0), 0.0);
                    outHsv = hsv;
                    vec3 res = hsvToRgbUtil(hsv);
                    res = mix(res, max(vec3(1.0) - res, vec3(0.0)), clamp(invertAmt, 0.0, 1.0));
                    return res;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String hue = ctx.getInputExpression(this, "hueShift");
        String vib = ctx.getInputExpression(this, "vibrance");
        String sat = ctx.getInputExpression(this, "saturation");
        String val = ctx.getInputExpression(this, "valueGain");
        String inv = ctx.getInputExpression(this, "invert");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String vHsv = "hsv_v_" + idSan;
        String vRgb = "hsv_rgb_" + idSan;

        ctx.addStatement("vec3 " + vHsv + " = vec3(0.0);");
        ctx.addStatement("vec3 " + vRgb + " = applyHsvAndVibrance((" + col + ").rgb, " + hue + ", " + vib + ", " + sat + ", " + val + ", " + inv + ", " + vHsv + ");");

        ctx.setPinExpression(getId(), "out", "vec4(mix((" + col + ").rgb, " + vRgb + ", " + effMask + "), (" + col + ").a)");
        ctx.setPinExpression(getId(), "hsv", vHsv);
    }

    @Override
    public Node cloneNode(String newId) {
        HsvVibranceNode node = new HsvVibranceNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
