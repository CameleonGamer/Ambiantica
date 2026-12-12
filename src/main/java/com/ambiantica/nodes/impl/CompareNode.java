package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Compares two scalar inputs (A > B, <, >=, <=, ==, !=) and outputs a 0/1 or boolean condition.
 */
public class CompareNode extends Node {

    public enum Op {
        GREATER(">"),
        LESS("<"),
        GREATER_EQ(">="),
        LESS_EQ("<="),
        EQUAL("=="),
        NOT_EQUAL("!=");

        private final String symbol;

        Op(String symbol) {
            this.symbol = symbol;
        }

        public String getSymbol() {
            return symbol;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Comparison:", "Change Comparison", "operator", Op.values(), o -> o.name() + " (" + o.getSymbol() + ")");

    public CompareNode(String id) {
        super(id, "logic_compare", "Compare (A vs B)", NodeCategory.LOGIC);
        setProperty("operator", "GREATER");

        addInput("a", "Value A", PinType.FLOAT, "0.0");
        addInput("b", "Value B", PinType.FLOAT, "0.5");
        addInput("epsilon", "Tolerance (==)", PinType.FLOAT, "0.05").withRange(0.001f, 1.0f, 0.01f);

        addOutput("result", "Condition (0/1)", PinType.FLOAT);
        addOutput("inverted", "Not (0/1)", PinType.FLOAT);
        addOutput("boolOut", "Boolean", PinType.BOOLEAN);
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Op getOperator() {
        String raw = getProperty("operator", "GREATER");
        try {
            return Op.valueOf(raw.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Op.GREATER;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        String a = ctx.getInputExpression(this, "a");
        String b = ctx.getInputExpression(this, "b");
        String eps = ctx.getInputExpression(this, "epsilon");
        Op op = getOperator();

        String condExpr = switch (op) {
            case GREATER -> "((" + a + ") > (" + b + "))";
            case LESS -> "((" + a + ") < (" + b + "))";
            case GREATER_EQ -> "((" + a + ") >= (" + b + "))";
            case LESS_EQ -> "((" + a + ") <= (" + b + "))";
            case EQUAL -> "(abs((" + a + ") - (" + b + ")) <= max(" + eps + ", 0.0001))";
            case NOT_EQUAL -> "(abs((" + a + ") - (" + b + ")) > max(" + eps + ", 0.0001))";
        };

        String idSan = getId().replace("-", "_");
        String varBool = "cmp_b_" + idSan;
        String varFloat = "cmp_f_" + idSan;

        ctx.addStatement("bool " + varBool + " = " + condExpr + ";");
        ctx.addStatement("float " + varFloat + " = " + varBool + " ? 1.0 : 0.0;");

        ctx.setPinExpression(getId(), "result", varFloat);
        ctx.setPinExpression(getId(), "inverted", "(1.0 - " + varFloat + ")");
        ctx.setPinExpression(getId(), "boolOut", varBool);
    }

    @Override
    public Node cloneNode(String newId) {
        CompareNode node = new CompareNode(newId);
        node.setProperty("operator", getProperty("operator", "GREATER"));
        return node;
    }
}
