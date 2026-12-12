package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Extended scalar math functions complementary to MathOperator and TrigMath:
 * 1 - x, Modulo, Ceil, Round, Sign, Exp, Log, Tan, Atan2.
 */
public class ExtendedMathNode extends Node {

    public enum Op {
        ONE_MINUS("1 - A (Invert)"),
        MOD("Modulo (A mod B)"),
        CEIL("Ceil(A)"),
        ROUND("Round(A)"),
        SIGN("Sign(A) (-1/0/+1)"),
        EXP("Exp(A)"),
        LOG("Log(A)"),
        TAN("Tan(A)"),
        ATAN2("Atan2(A, B)");

        private final String label;

        Op(String label) {
            this.label = label;
        }

        public String getLabel() { return label; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Op[] ops = Op.values();
        String[] vals = new String[ops.length], labs = new String[ops.length];
        for (int i = 0; i < ops.length; i++) {
            vals[i] = ops[i].name();
            labs[i] = ops[i].getLabel();
        }
        return new SelectorSpec("Function:", "Change Extended Math Op", "operator", vals, labs);
    }

    public ExtendedMathNode(String id) {
        super(id, "math_extended", "Math Extended (1-x / Mod)", NodeCategory.MATH);
        addInput("a", "A", PinType.FLOAT, "0.5");
        addInput("b", "B", PinType.FLOAT, "1.0");
        addOutput("out", "Result", PinType.FLOAT);
        setProperty("operator", "ONE_MINUS");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Op getOp() {
        try {
            return Op.valueOf(getProperty("operator", "ONE_MINUS"));
        } catch (IllegalArgumentException e) {
            return Op.ONE_MINUS;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        String a = ctx.getInputExpression(this, "a");
        String b = ctx.getInputExpression(this, "b");
        Op op = getOp();

        String expr = switch (op) {
            case ONE_MINUS -> "(1.0 - (" + a + "))";
            case MOD -> "mod(" + a + ", ((abs(" + b + ") < 0.00001) ? 1.0 : (" + b + ")))";
            case CEIL -> "ceil(" + a + ")";
            case ROUND -> "floor((" + a + ") + 0.5)";
            case SIGN -> "sign(" + a + ")";
            case EXP -> "exp(clamp(" + a + ", -20.0, 20.0))";
            case LOG -> "log(max(" + a + ", 0.00001))";
            case TAN -> "tan(" + a + ")";
            case ATAN2 -> "atan(" + a + ", ((abs(" + b + ") < 0.00001 && abs(" + a + ") < 0.00001) ? 0.00001 : (" + b + ")))";
        };

        String idSan = getId().replace("-", "_");
        String varName = "xmath_" + idSan;
        ctx.addStatement("float " + varName + " = " + expr + ";");
        ctx.setPinExpression(getId(), "out", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        ExtendedMathNode node = new ExtendedMathNode(newId);
        node.setProperty("operator", getProperty("operator", "ONE_MINUS"));
        return node;
    }
}
