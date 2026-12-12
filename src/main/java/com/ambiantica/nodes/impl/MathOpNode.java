package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Basic mathematical operations (+, -, *, /, pow, min, max).
 */
public class MathOpNode extends Node {

    public enum Op {
        ADD("+", "Add"),
        SUBTRACT("-", "Subtract"),
        MULTIPLY("*", "Multiply"),
        DIVIDE("/", "Divide"),
        POW("pow", "Power"),
        MIN("min", "Minimum"),
        MAX("max", "Maximum");

        private final String symbol;
        private final String label;

        Op(String symbol, String label) {
            this.symbol = symbol;
            this.label = label;
        }

        public String getSymbol() {
            return symbol;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Operator:", "Change Operator", "operator", Op.values(), Enum::name);

    public MathOpNode(String id) {
        super(id, "math_op", "Math Operator", NodeCategory.MATH);
        addInput("a", "A", PinType.FLOAT, "0.0");
        addInput("b", "B", PinType.FLOAT, "1.0");
        addOutput("out", "Result", PinType.FLOAT);
        setProperty("operator", "ADD");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String a = ctx.getInputExpression(this, "a");
        String b = ctx.getInputExpression(this, "b");
        String opStr = getProperty("operator", "ADD");
        Op op;
        try {
            op = Op.valueOf(opStr);
        } catch (IllegalArgumentException e) {
            op = Op.ADD;
        }

        String idSan = getId().replace("-", "_");
        String varName = "math_" + idSan;
        String expr = switch (op) {
            case ADD -> "(" + a + " + " + b + ")";
            case SUBTRACT -> "(" + a + " - " + b + ")";
            case MULTIPLY -> "(" + a + " * " + b + ")";
            case DIVIDE -> "(" + a + " / ((abs(" + b + ") < 0.00001) ? 0.00001 : (" + b + ")))";
            case POW -> "(((" + a + ") > 0.00001) ? pow(max(" + a + ", 0.00001), " + b + ") : ((abs(" + b + ") < 0.00001) ? 1.0 : 0.0))";
            case MIN -> "min(" + a + ", " + b + ")";
            case MAX -> "max(" + a + ", " + b + ")";
        };

        ctx.addStatement("float " + varName + " = " + expr + ";");
        ctx.setPinExpression(getId(), "out", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        MathOpNode node = new MathOpNode(newId);
        node.setProperty("operator", getProperty("operator", "ADD"));
        return node;
    }
}
