package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Bounds or wraps scalar float signals (Clamp, Saturate 0..1, Repeat Wrap, Ping-Pong).
 */
public class MathClampNode extends Node {

    public enum Mode {
        CLAMP("Clamp [Min..Max]", 0),
        SATURATE("Saturate [0..1]", 1),
        WRAP_REPEAT("Wrap / Repeat", 2),
        PING_PONG("Ping-Pong Mirror", 3);

        private final String label;
        private final int code;

        Mode(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Mode[] m = Mode.values();
        String[] vals = new String[m.length], labs = new String[m.length];
        for (int i = 0; i < m.length; i++) {
            vals[i] = m[i].name();
            labs[i] = m[i].getLabel();
        }
        return new SelectorSpec("Clamp Mode:", "Change Clamp Mode", "mode", vals, labs);
    }

    public MathClampNode(String id) {
        super(id, "math_clamp", "Clamp & Bounds", NodeCategory.MATH);
        addInput("value", "Value", PinType.FLOAT, "0.5");
        addInput("minVal", "Min Bound", PinType.FLOAT, "0.0").withRange(-10.0f, 10.0f, 0.05f);
        addInput("maxVal", "Max Bound", PinType.FLOAT, "1.0").withRange(-10.0f, 10.0f, 0.05f);

        addOutput("out", "Result", PinType.FLOAT);
        addOutput("wasClamped", "Out of Bounds (0/1)", PinType.FLOAT);
        setProperty("mode", "CLAMP");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "CLAMP"));
        } catch (IllegalArgumentException e) {
            return Mode.CLAMP;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        String val = ctx.getInputExpression(this, "value");
        String lo = ctx.getInputExpression(this, "minVal");
        String hi = ctx.getInputExpression(this, "maxVal");

        String idSan = getId().replace("-", "_");
        String varLo = "clp_lo_" + idSan;
        String varHi = "clp_hi_" + idSan;
        String varOut = "clp_out_" + idSan;

        ctx.addStatement("float " + varLo + " = min(" + lo + ", " + hi + ");");
        ctx.addStatement("float " + varHi + " = max(" + lo + ", " + hi + ");");
        ctx.addStatement("float " + varOut + "_span = max(" + varHi + " - " + varLo + ", 0.0001);");
        String expr = switch (getMode()) {
            case SATURATE -> "clamp(" + val + ", 0.0, 1.0)";
            case WRAP_REPEAT -> "(" + varLo + " + mod(" + val + " - " + varLo + ", " + varOut + "_span))";
            case PING_PONG -> "(" + varLo + " + abs(mod((" + val + " - " + varLo + "), " + varOut + "_span * 2.0) - " + varOut + "_span))";
            default -> "clamp(" + val + ", " + varLo + ", " + varHi + ")";
        };
        ctx.addStatement("float " + varOut + " = " + expr + ";");
        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "wasClamped",
                "((" + val + " < " + varLo + " || " + val + " > " + varHi + ") ? 1.0 : 0.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        MathClampNode node = new MathClampNode(newId);
        node.setProperty("mode", getProperty("mode", "CLAMP"));
        return node;
    }
}
