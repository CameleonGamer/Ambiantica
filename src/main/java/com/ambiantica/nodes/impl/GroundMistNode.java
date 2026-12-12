package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Low-lying 3D valley and swamp ground mist hugging terrain below a configurable Y altitude.
 */
public class GroundMistNode extends Node {

    public GroundMistNode(String id) {
        super(id, "atmosphere_ground_mist", "3D Ground & Valley Mist", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("mistColor", "Mist Color", PinType.COLOR, "vec4(0.80, 0.88, 0.96, 1.0)");
        addInput("topY", "Ceiling Altitude Y", PinType.FLOAT, "70.0").withRange(16.0f, 256.0f, 2.0f);
        addInput("thickness", "Mist Falloff Height", PinType.FLOAT, "12.0").withRange(2.0f, 48.0f, 1.0f);
        addInput("density", "Mist Density", PinType.FLOAT, "0.42").withRange(0.0f, 1.5f, 0.02f);
        addInput("windSpeed", "Drift Speed", PinType.FLOAT, "0.55").withRange(0.0f, 4.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("mistMask", "Mist Factor (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("mistFeetPos"));
        ctx.requireFunction("""
                float mistHash21(vec2 p) {
                    p = fract(p * vec2(127.1, 311.7));
                    p += dot(p, p + 41.2);
                    return fract(p.x * p.y);
                }
                float mistNoise2(vec2 p) {
                    vec2 i = floor(p);
                    vec2 f = fract(p);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(mix(mistHash21(i), mistHash21(i + vec2(1.0, 0.0)), u.x),
                               mix(mistHash21(i + vec2(0.0, 1.0)), mistHash21(i + vec2(1.0, 1.0)), u.x), u.y);
                }
                float evalGroundMistFactor(vec2 coord, float depth, float topY, float thickness, float density, float windSpd) {
                    if (density <= 0.001) return 0.0;
                    vec3 feet = (depth < 0.999995) ? mistFeetPos(coord, depth) : (normalize(mistFeetPos(coord, 0.999)) * min(far, 180.0));
                    float dist = length(feet);
                    float wY = feet.y + cameraPosition.y;
                    float heightFactor = 1.0 - smoothstep(topY - max(thickness, 1.0), topY, wY);
                    if (depth >= 0.999995) {
                        vec3 dirW = (dist > 0.001) ? (feet / dist) : vec3(0.0, 1.0, 0.0);
                        heightFactor *= smoothstep(0.18, -0.02, dirW.y);
                    }
                    vec2 wxz = (feet.xz + cameraPosition.xz) * 0.035;
                    float t = frameTimeCounter * windSpd * 0.18;
                    float patchN = mistNoise2(wxz + vec2(t, t * 0.6)) * 0.65 + mistNoise2(wxz * 2.3 - vec2(t * 0.8, 0.0)) * 0.35;
                    float distBuild = 1.0 - exp(-max(dist - 8.0, 0.0) * (0.016 * max(density, 0.0)));
                    return clamp(heightFactor * distBuild * (0.45 + patchN * 0.70), 0.0, 0.85);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String mistCol = ctx.getInputExpression(this, "mistColor");
        String topY = ctx.getInputExpression(this, "topY");
        String thick = ctx.getInputExpression(this, "thickness");
        String dens = ctx.getInputExpression(this, "density");
        String wind = ctx.getInputExpression(this, "windSpeed");

        String idSan = getId().replace("-", "_");
        String vMask = "gmist_m_" + idSan;
        String vOut = "res_gmist_" + idSan;

        ctx.addStatement("float " + vMask + " = evalGroundMistFactor(uv, rawDepth, " + topY + ", " + thick + ", " + dens + ", " + wind + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, (" + mistCol + ").rgb, " + vMask + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "mistMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new GroundMistNode(newId);
    }
}
