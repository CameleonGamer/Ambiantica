package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Trigonometric and advanced math functions: Sin, Cos, Abs, Fract, Floor, Sqrt.
 */
public class TrigMathNode extends Node {

    public TrigMathNode(String id) {
        super(id, "math_trig", "Trig & Functions (Sin/Cos)", NodeCategory.MATH);
        addInput("x", "Input X", PinType.FLOAT, "0.0");
        addInput("freq", "Frequency Multiplier", PinType.FLOAT, "1.0");

        addOutput("sin", "Sine", PinType.FLOAT);
        addOutput("cos", "Cosine", PinType.FLOAT);
        addOutput("abs", "Absolute Value", PinType.FLOAT);
        addOutput("fract", "Fractional Part (fract)", PinType.FLOAT);
        addOutput("floor", "Floor", PinType.FLOAT);
        addOutput("sqrt", "Square Root", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String x = ctx.getInputExpression(this, "x");
        String freq = ctx.getInputExpression(this, "freq");

        String idSan = getId().replace("-", "_");
        String varX = "trig_x_" + idSan;

        ctx.addStatement("float " + varX + " = (" + x + ") * (" + freq + ");");

        ctx.setPinExpression(getId(), "sin", "sin(" + varX + ")");
        ctx.setPinExpression(getId(), "cos", "cos(" + varX + ")");
        ctx.setPinExpression(getId(), "abs", "abs(" + x + ")");
        ctx.setPinExpression(getId(), "fract", "fract(" + x + ")");
        ctx.setPinExpression(getId(), "floor", "floor(" + x + ")");
        ctx.setPinExpression(getId(), "sqrt", "sqrt(max(" + x + ", 0.0))");
    }

    @Override
    public Node cloneNode(String newId) {
        return new TrigMathNode(newId);
    }
}
