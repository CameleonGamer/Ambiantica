package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Combines two 0..1 / boolean conditions using boolean / fuzzy logic gates (AND, OR, XOR, NAND, NOR, NOT A).
 */
public class LogicGateNode extends Node {

    public enum Gate {
        AND, OR, XOR, NAND, NOR, NOT_A
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Logic Gate:", "Change Logic Gate", "gate", Gate.values(), Enum::name);

    public LogicGateNode(String id) {
        super(id, "logic_gate", "Logic Gate (AND/OR)", NodeCategory.LOGIC);
        setProperty("gate", "AND");

        addInput("a", "Condition A", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);
        addInput("b", "Condition B", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result (0..1)", PinType.FLOAT);
        addOutput("inverted", "Not Result", PinType.FLOAT);
        addOutput("boolOut", "Boolean", PinType.BOOLEAN);
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Gate getGate() {
        String raw = getProperty("gate", "AND");
        try {
            return Gate.valueOf(raw.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Gate.AND;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        String a = ctx.getInputExpression(this, "a");
        String b = ctx.getInputExpression(this, "b");
        Gate gate = getGate();

        String idSan = getId().replace("-", "_");
        String varA = "lg_a_" + idSan;
        String varB = "lg_b_" + idSan;
        String varOut = "lg_res_" + idSan;

        ctx.addStatement("float " + varA + " = clamp(" + a + ", 0.0, 1.0);");
        ctx.addStatement("float " + varB + " = clamp(" + b + ", 0.0, 1.0);");

        String expr = switch (gate) {
            case AND -> "min(" + varA + ", " + varB + ")";
            case OR -> "max(" + varA + ", " + varB + ")";
            case XOR -> "abs(" + varA + " - " + varB + ")";
            case NAND -> "(1.0 - min(" + varA + ", " + varB + "))";
            case NOR -> "(1.0 - max(" + varA + ", " + varB + "))";
            case NOT_A -> "(1.0 - " + varA + ")";
        };

        ctx.addStatement("float " + varOut + " = " + expr + ";");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "inverted", "(1.0 - " + varOut + ")");
        ctx.setPinExpression(getId(), "boolOut", "(" + varOut + " > 0.5)");
    }

    @Override
    public Node cloneNode(String newId) {
        LogicGateNode node = new LogicGateNode(newId);
        node.setProperty("gate", getProperty("gate", "AND"));
        return node;
    }
}
