package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Conditional If / Else switch node routing either the True or False branch
 * cleanly (in SMOOTH continuous blend or HARD binary cutoff).
 */
public class IfBranchNode extends Node {

    private static final SelectorSpec SPEC = new SelectorSpec(
            "Switch Mode:", "Change Branch Mode", "mode",
            new String[]{"SMOOTH", "HARD"},
            new String[]{"SMOOTH (Mix 0..1)", "HARD (Strict >= 0.5)"});

    public IfBranchNode(String id) {
        super(id, "logic_if_branch", "If / Else Branch", NodeCategory.LOGIC);
        setProperty("mode", "SMOOTH");

        addInput("condition", "If Condition (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);
        addInput("trueColor", "Then (Color)", PinType.COLOR, "baseColor");
        addInput("falseColor", "Else (Color)", PinType.COLOR, "baseColor");
        addInput("trueFloat", "Then (Float)", PinType.FLOAT, "1.0");
        addInput("falseFloat", "Else (Float)", PinType.FLOAT, "0.0");

        addOutput("out", "Result Color", PinType.COLOR);
        addOutput("outFloat", "Result Float", PinType.FLOAT);
        addOutput("inverted", "Else Weight (1-c)", PinType.FLOAT);
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public boolean isHardMode() {
        return "HARD".equalsIgnoreCase(getProperty("mode", "SMOOTH"));
    }

    @Override
    public void compile(CompilerContext ctx) {
        String cond = ctx.getInputExpression(this, "condition");
        String tCol = ctx.getInputExpression(this, "trueColor");
        String fCol = ctx.getInputExpression(this, "falseColor");
        String tFl = ctx.getInputExpression(this, "trueFloat");
        String fFl = ctx.getInputExpression(this, "falseFloat");

        String idSan = getId().replace("-", "_");
        String varW = "if_w_" + idSan;
        String varCol = "if_col_" + idSan;
        String varFl = "if_fl_" + idSan;

        if (isHardMode()) {
            ctx.addStatement("float " + varW + " = step(0.5, " + cond + ");");
            ctx.addStatement("vec4 " + varCol + " = (" + varW + " > 0.5) ? (" + tCol + ") : (" + fCol + ");");
            ctx.addStatement("float " + varFl + " = (" + varW + " > 0.5) ? (" + tFl + ") : (" + fFl + ");");
        } else {
            ctx.addStatement("float " + varW + " = clamp(" + cond + ", 0.0, 1.0);");
            ctx.addStatement("vec4 " + varCol + " = mix(" + fCol + ", " + tCol + ", " + varW + ");");
            ctx.addStatement("float " + varFl + " = mix(" + fFl + ", " + tFl + ", " + varW + ");");
        }

        ctx.setPinExpression(getId(), "out", varCol);
        ctx.setPinExpression(getId(), "outFloat", varFl);
        ctx.setPinExpression(getId(), "inverted", "(1.0 - " + varW + ")");
    }

    @Override
    public Node cloneNode(String newId) {
        IfBranchNode node = new IfBranchNode(newId);
        node.setProperty("mode", getProperty("mode", "SMOOTH"));
        return node;
    }
}
