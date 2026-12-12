package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * 3-Stop Gradient Color Ramp. Maps a scalar 0..1 input (noise, depth, lighting, rim)
 * to a smooth multi-stop color palette.
 */
public class ColorRampNode extends Node {

    public ColorRampNode(String id) {
        super(id, "color_ramp", "Color Ramp / Gradient", NodeCategory.COLOR);
        addInput("factor", "Factor (0..1)", PinType.FLOAT, "0.5");
        addInput("color0", "Start Color (0.0)", PinType.COLOR, "vec4(0.05, 0.08, 0.25, 1.0)");
        addInput("color1", "Mid Color (0.5)", PinType.COLOR, "vec4(0.85, 0.25, 0.1, 1.0)");
        addInput("color2", "End Color (1.0)", PinType.COLOR, "vec4(1.0, 0.95, 0.4, 1.0)");

        addOutput("out", "Result", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String factor = ctx.getInputExpression(this, "factor");
        String c0 = ctx.getInputExpression(this, "color0");
        String c1 = ctx.getInputExpression(this, "color1");
        String c2 = ctx.getInputExpression(this, "color2");

        ctx.requireFunction("""
                vec4 evalColorRamp(float t, vec4 c0, vec4 c1, vec4 c2) {
                    t = clamp(t, 0.0, 1.0);
                    return (t < 0.5) ? mix(c0, c1, t * 2.0) : mix(c1, c2, (t - 0.5) * 2.0);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varRamp = "ramp_" + idSan;

        ctx.addStatement("vec4 " + varRamp + " = evalColorRamp(" + factor + ", " + c0 + ", " + c1 + ", " + c2 + ");");

        ctx.setPinExpression(getId(), "out", varRamp);
    }

    @Override
    public Node cloneNode(String newId) {
        return new ColorRampNode(newId);
    }
}
