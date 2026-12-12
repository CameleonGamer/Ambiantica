package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Fractal Brownian Motion (FBM) multi-octave procedural noise generator.
 * Generates natural textures like clouds, smoke, marble, and organic details.
 */
public class FBMNoiseNode extends Node {

    public FBMNoiseNode(String id) {
        super(id, "noise_fbm", "FBM Fractal Noise", NodeCategory.NOISE);
        addInput("uv", "Coordinates", PinType.VEC2, "uv");
        addInput("scale", "Scale", PinType.FLOAT, "6.0").withRange(0.5f, 40.0f, 0.5f);
        addInput("octaves", "Octaves (1..6)", PinType.FLOAT, "4.0").withRange(1.0f, 6.0f, 1.0f);
        addInput("gain", "Persistence / Gain", PinType.FLOAT, "0.5").withRange(0.1f, 0.9f, 0.05f);
        addInput("speed", "Animation Speed", PinType.FLOAT, "0.1").withRange(0.0f, 5.0f, 0.05f);

        addOutput("noise", "Noise (0..1)", PinType.FLOAT);
        addOutput("color", "Color (Grayscale)", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String uv = ctx.getInputExpression(this, "uv");
        String scale = ctx.getInputExpression(this, "scale");
        String octaves = ctx.getInputExpression(this, "octaves");
        String gain = ctx.getInputExpression(this, "gain");
        String speed = ctx.getInputExpression(this, "speed");

        ctx.requireFunction("""
                float fbmHash(vec2 p) {
                    p = 50.0 * fract(p * 0.3183099 + vec2(0.71, 0.113));
                    return -1.0 + 2.0 * fract(p.x * p.y * (p.x + p.y));
                }
                float fbmNoise(vec2 p) {
                    vec2 i = floor(p);
                    vec2 f = fract(p);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(mix(fbmHash(i + vec2(0.0, 0.0)), fbmHash(i + vec2(1.0, 0.0)), u.x),
                               mix(fbmHash(i + vec2(0.0, 1.0)), fbmHash(i + vec2(1.0, 1.0)), u.x), u.y);
                }
                float computeFBM(vec2 p, float octaves, float gain, float speed) {
                    p += frameTimeCounter * speed;
                    float value = 0.0;
                    float amplitude = 0.5;
                    mat2 rot = mat2(0.87758, 0.47942, -0.47942, 0.87758);
                    int oct = int(clamp(octaves, 1.0, 6.0));
                    for (int i = 0; i < 6; i++) {
                        if (i >= oct) break;
                        value += amplitude * fbmNoise(p);
                        p = rot * p * 2.0 + vec2(100.0);
                        amplitude *= gain;
                    }
                    return clamp(value * 0.5 + 0.5, 0.0, 1.0);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varFbm = "fbm_" + idSan;

        ctx.addStatement("float " + varFbm + " = computeFBM((" + uv + ") * " + scale + ", " + octaves + ", " + gain + ", " + speed + ");");

        ctx.setPinExpression(getId(), "noise", varFbm);
        ctx.setPinExpression(getId(), "color", "vec4(vec3(" + varFbm + "), 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        return new FBMNoiseNode(newId);
    }
}
