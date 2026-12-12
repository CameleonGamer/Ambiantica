package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Linear interpolation (mix) between two values or colors based on a factor t (0..1).
 */
public class LerpNode extends Node {

    public LerpNode(String id) {
        super(id, "math_lerp", "Mix / Lerp", NodeCategory.MATH);
        addInput("a", "A", PinType.COLOR, "vec4(0.0, 0.0, 0.0, 1.0)");
        addInput("b", "B", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("t", "Factor (0..1)", PinType.FLOAT, "0.5").withRange(0.0f, 1.0f, 0.02f);
        addOutput("out", "Result", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String a = ctx.getInputExpression(this, "a");
        String b = ctx.getInputExpression(this, "b");
        String t = ctx.getInputExpression(this, "t");

        String idSan = getId().replace("-", "_");
        String varName = "mix_" + idSan;

        ctx.addStatement("vec4 " + varName + " = mix(" + a + ", " + b + ", clamp(" + t + ", 0.0, 1.0));");
        ctx.setPinExpression(getId(), "out", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        return new LerpNode(newId);
    }
}
