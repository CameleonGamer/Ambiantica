package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Mathematical thresholding and Hermite interpolation: Step, Smoothstep, and Clamping.
 */
public class StepSmoothstepNode extends Node {

    public StepSmoothstepNode(String id) {
        super(id, "math_smoothstep", "Smoothstep / Step / Clamp", NodeCategory.MATH);
        addInput("value", "Input Value", PinType.FLOAT, "0.5");
        addInput("edge0", "Lower Edge (Min)", PinType.FLOAT, "0.0");
        addInput("edge1", "Upper Edge (Max)", PinType.FLOAT, "1.0");

        addOutput("smoothstep", "Smoothstep (0..1)", PinType.FLOAT);
        addOutput("step", "Hard Step (0 or 1)", PinType.FLOAT);
        addOutput("clamped", "Clamped Value", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String val = ctx.getInputExpression(this, "value");
        String e0 = ctx.getInputExpression(this, "edge0");
        String e1 = ctx.getInputExpression(this, "edge1");

        String idSan = getId().replace("-", "_");
        String varSmooth = "ss_" + idSan;
        String varStep = "step_" + idSan;
        String varClamp = "clamp_" + idSan;

        ctx.addStatement("float " + varSmooth + " = smoothstep(" + e0 + ", max(" + e1 + ", (" + e0 + ") + 0.0001), " + val + ");");
        ctx.addStatement("float " + varStep + " = step(" + e0 + ", " + val + ");");
        ctx.addStatement("float " + varClamp + " = clamp(" + val + ", min(" + e0 + ", " + e1 + "), max(" + e0 + ", " + e1 + "));");

        ctx.setPinExpression(getId(), "smoothstep", varSmooth);
        ctx.setPinExpression(getId(), "step", varStep);
        ctx.setPinExpression(getId(), "clamped", varClamp);
    }

    @Override
    public Node cloneNode(String newId) {
        return new StepSmoothstepNode(newId);
    }
}
