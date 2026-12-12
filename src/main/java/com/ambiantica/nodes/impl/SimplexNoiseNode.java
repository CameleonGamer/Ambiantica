package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Procedural Simplex / Perlin Noise Generator.
 */
public class SimplexNoiseNode extends Node {

    public SimplexNoiseNode(String id) {
        super(id, "noise_simplex", "Procedural Noise", NodeCategory.NOISE);
        addInput("uv", "Coordinates", PinType.VEC2, "uv");
        addInput("scale", "Scale", PinType.FLOAT, "10.0").withRange(0.5f, 50.0f, 0.5f);
        addInput("speed", "Speed", PinType.FLOAT, "0.5").withRange(0.0f, 5.0f, 0.1f);
        addOutput("noise", "Noise (0..1)", PinType.FLOAT);
        addOutput("signedNoise", "Noise (-1..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String coords = ctx.getInputExpression(this, "uv");
        String scale = ctx.getInputExpression(this, "scale");
        String speed = ctx.getInputExpression(this, "speed");

        ctx.requireFunction("""
                float hash21(vec2 p) {
                    p = fract(p * vec2(123.34, 456.21));
                    p += dot(p, p + 45.32);
                    return fract(p.x * p.y);
                }
                float valueNoise(vec2 p) {
                    vec2 i = floor(p);
                    vec2 f = fract(p);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(mix(hash21(i + vec2(0.0,0.0)), hash21(i + vec2(1.0,0.0)), u.x),
                               mix(hash21(i + vec2(0.0,1.0)), hash21(i + vec2(1.0,1.0)), u.x), u.y);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varName = "noise_" + idSan;

        ctx.addStatement("vec2 " + varName + "_coord = (" + coords + ") * (" + scale + ") + vec2(frameTimeCounter * (" + speed + "));");
        ctx.addStatement("float " + varName + "_val = valueNoise(" + varName + "_coord);");

        ctx.setPinExpression(getId(), "noise", varName + "_val");
        ctx.setPinExpression(getId(), "signedNoise", "(" + varName + "_val * 2.0 - 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        return new SimplexNoiseNode(newId);
    }
}
