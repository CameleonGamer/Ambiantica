package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Scalar linear interpolation (mix(a, b, clamp(t, 0, 1))) for mixing two float values.
 */
public class FloatLerpNode extends Node {

    public FloatLerpNode(String id) {
        super(id, "math_lerp_float", "Float Lerp / Mix", NodeCategory.MATH);
        addInput("a", "Value A", PinType.FLOAT, "0.0").withRange(-10.0f, 10.0f, 0.05f);
        addInput("b", "Value B", PinType.FLOAT, "1.0").withRange(-10.0f, 10.0f, 0.05f);
        addInput("t", "Factor (0..1)", PinType.FLOAT, "0.5").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.FLOAT);
        addOutput("invertedOut", "1 - Result", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String a = ctx.getInputExpression(this, "a");
        String b = ctx.getInputExpression(this, "b");
        String t = ctx.getInputExpression(this, "t");

        String idSan = getId().replace("-", "_");
        String varName = "flerp_" + idSan;

        ctx.addStatement("float " + varName + " = mix(" + a + ", " + b + ", clamp(" + t + ", 0.0, 1.0));");
        ctx.setPinExpression(getId(), "out", varName);
        ctx.setPinExpression(getId(), "invertedOut", "(1.0 - " + varName + ")");
    }

    @Override
    public Node cloneNode(String newId) {
        return new FloatLerpNode(newId);
    }
}
