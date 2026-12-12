package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * HDR Auto-Exposure / Eye Adaptation: dynamically lifts dark caves and shadows while
 * moderating over-bright sunlit exteriors using smooth eye-light adaptation.
 */
public class AutoExposureNode extends Node {

    public AutoExposureNode(String id) {
        super(id, "post_auto_exposure", "Auto-Exposure (HDR)", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("targetKey", "Target Brightness", PinType.FLOAT, "1.0").withRange(0.3f, 2.0f, 0.05f);
        addInput("minExposure", "Min Exposure", PinType.FLOAT, "0.78").withRange(0.2f, 1.5f, 0.02f);
        addInput("maxExposure", "Max Exposure", PinType.FLOAT, "1.85").withRange(1.0f, 4.0f, 0.05f);
        addInput("adaptMix", "Adapt Strength", PinType.FLOAT, "0.85").withRange(0.0f, 1.0f, 0.02f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Exposed Result", PinType.COLOR);
        addOutput("exposure", "Exposure Multiplier", PinType.FLOAT);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.registerCustomFloatUniform("ambAutoExpLight",
                "smooth(if(eyeBrightness.x > eyeBrightness.y, eyeBrightness.x, eyeBrightness.y) / 240.0, 8.0, 5.0)");
        ctx.requireFunction("""
                float evalAutoExposureFactor(float targetKey, float minExp, float maxExp, float mixStr) {
                    float adaptedLight = clamp(ambAutoExpLight, 0.0, 1.0);
                    float loE = min(minExp, maxExp);
                    float hiE = max(minExp, maxExp);
                    float rawExp = mix(hiE, loE, smoothstep(0.08, 0.95, adaptedLight)) * max(targetKey, 0.1);
                    return mix(1.0, clamp(rawExp, loE, hiE), clamp(mixStr, 0.0, 1.0));
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String target = ctx.getInputExpression(this, "targetKey");
        String minE = ctx.getInputExpression(this, "minExposure");
        String maxE = ctx.getInputExpression(this, "maxExposure");
        String mixS = ctx.getInputExpression(this, "adaptMix");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String vExp = "aexp_" + idSan;
        String vOut = "res_aexp_" + idSan;

        ctx.addStatement("float " + vExp + " = mix(1.0, evalAutoExposureFactor(" + target + ", " + minE + ", " + maxE + ", " + mixS + "), " + effMask + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4(max((" + col + ").rgb * " + vExp + ", vec3(0.0)), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "exposure", vExp);
    }

    @Override
    public Node cloneNode(String newId) {
        AutoExposureNode node = new AutoExposureNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
