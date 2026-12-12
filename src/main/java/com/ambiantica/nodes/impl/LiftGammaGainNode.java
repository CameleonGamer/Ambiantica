package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * 3-Way Cinema Color Grading wheel controlling Shadow Lift, Midtone Gamma, and Highlight Gain independently.
 */
public class LiftGammaGainNode extends Node {

    public LiftGammaGainNode(String id) {
        super(id, "color_lift_gamma_gain", "Lift / Gamma / Gain Wheels", NodeCategory.COLOR);
        addInput("color", "Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("liftTint", "Shadows Tint (Lift)", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("liftOffset", "Shadows Level", PinType.FLOAT, "0.0").withRange(-0.25f, 0.25f, 0.01f);
        addInput("gammaTint", "Midtones Tint", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("gammaPower", "Midtone Brightness", PinType.FLOAT, "1.0").withRange(0.4f, 2.2f, 0.02f);
        addInput("gainTint", "Highlights Tint", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("gainMult", "Highlight Boost", PinType.FLOAT, "1.0").withRange(0.2f, 2.5f, 0.02f);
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
                vec3 evalLiftGammaGain(vec3 rgb, vec3 liftCol, float liftOff, vec3 gammaCol, float gammaPow, vec3 gainCol, float gainMul) {
                    vec3 c = max(rgb, vec3(0.0));
                    vec3 gained = c * max(gainCol * gainMul, vec3(0.05));
                    vec3 lifted = gained + (liftCol - vec3(1.0)) * 0.22 + vec3(liftOff);
                    vec3 gExp = 1.0 / clamp(gammaCol * gammaPow, vec3(0.25), vec3(2.8));
                    return pow(max(lifted, vec3(0.0001)), gExp);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String liftC = ctx.getInputExpression(this, "liftTint");
        String liftO = ctx.getInputExpression(this, "liftOffset");
        String gamC = ctx.getInputExpression(this, "gammaTint");
        String gamP = ctx.getInputExpression(this, "gammaPower");
        String gainC = ctx.getInputExpression(this, "gainTint");
        String gainM = ctx.getInputExpression(this, "gainMult");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String vRgb = "lgg_" + idSan;

        ctx.addStatement("vec3 " + vRgb + " = evalLiftGammaGain((" + col + ").rgb, (" + liftC + ").rgb, " + liftO
                + ", (" + gamC + ").rgb, " + gamP + ", (" + gainC + ").rgb, " + gainM + ");");
        ctx.setPinExpression(getId(), "out", "vec4(mix((" + col + ").rgb, " + vRgb + ", " + effMask + "), (" + col + ").a)");
    }

    @Override
    public Node cloneNode(String newId) {
        LiftGammaGainNode node = new LiftGammaGainNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
