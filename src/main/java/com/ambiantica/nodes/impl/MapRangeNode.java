package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Remaps an input scalar from [From Min .. From Max] into [To Min .. To Max]
 * with optional clamping or Hermite smoothstep easing.
 */
public class MapRangeNode extends Node {

    public enum Mode {
        LINEAR("Linear Clamped", 0),
        SMOOTHSTEP("Smoothstep Curve", 1),
        UNCLAMPED("Linear Unclamped", 2);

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
        return new SelectorSpec("Interpolation:", "Change Map Range Mode", "mode", vals, labs);
    }

    public MapRangeNode(String id) {
        super(id, "math_map_range", "Map Range (Remap)", NodeCategory.MATH);
        addInput("value", "Value", PinType.FLOAT, "0.5");
        addInput("fromMin", "From Min", PinType.FLOAT, "0.0");
        addInput("fromMax", "From Max", PinType.FLOAT, "1.0");
        addInput("toMin", "To Min", PinType.FLOAT, "0.0");
        addInput("toMax", "To Max", PinType.FLOAT, "1.0");

        addOutput("result", "Mapped Value", PinType.FLOAT);
        setProperty("mode", "LINEAR");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "LINEAR"));
        } catch (IllegalArgumentException e) {
            return Mode.LINEAR;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction("""
                float evalMapRange(float v, float fMin, float fMax, float tMin, float tMax, int mode) {
                    float span = fMax - fMin;
                    float safeSpan = (abs(span) < 0.00001) ? 0.00001 : span;
                    float t = (v - fMin) / safeSpan;
                    if (mode == 0) {
                        t = clamp(t, 0.0, 1.0);
                    } else if (mode == 1) {
                        t = clamp(t, 0.0, 1.0);
                        t = t * t * (3.0 - 2.0 * t);
                    }
                    return mix(tMin, tMax, t);
                }
                """);

        String v = ctx.getInputExpression(this, "value");
        String fMin = ctx.getInputExpression(this, "fromMin");
        String fMax = ctx.getInputExpression(this, "fromMax");
        String tMin = ctx.getInputExpression(this, "toMin");
        String tMax = ctx.getInputExpression(this, "toMax");

        String idSan = getId().replace("-", "_");
        String varName = "remap_" + idSan;

        ctx.addStatement("float " + varName + " = evalMapRange(" + v + ", " + fMin + ", " + fMax + ", " + tMin + ", " + tMax
                + ", " + getMode().getCode() + ");");
        ctx.setPinExpression(getId(), "result", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        MapRangeNode node = new MapRangeNode(newId);
        node.setProperty("mode", getProperty("mode", "LINEAR"));
        return node;
    }
}
