package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Controls minimum darkness in deep unlit caves, moonlit night ambient lighting, and shadow mood.
 */
public class AmbientDarknessNode extends Node {

    public AmbientDarknessNode(String id) {
        super(id, "lighting_ambient_darkness", "Cave & Night Ambient Controller", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("caveMinLight", "Cave Brightness Floor", PinType.FLOAT, "0.45").withRange(0.02f, 1.2f, 0.02f);
        addInput("nightAmbientTint", "Night Ambient Tint", PinType.COLOR, "vec4(0.18, 0.28, 0.52, 1.0)");
        addInput("nightLift", "Night Sky Light", PinType.FLOAT, "0.85").withRange(0.1f, 2.0f, 0.05f);
        addInput("caveTint", "Cave Shadow Tint", PinType.COLOR, "vec4(0.08, 0.10, 0.16, 1.0)");

        addOutput("out", "Result", PinType.COLOR);
        addOutput("darknessMask", "Unlit Cave Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireUniform("uniform bool hasSkylight;");

        String col = ctx.getInputExpression(this, "color");
        String caveFloor = ctx.getInputExpression(this, "caveMinLight");
        String nTint = ctx.getInputExpression(this, "nightAmbientTint");
        String nLift = ctx.getInputExpression(this, "nightLift");
        String cTint = ctx.getInputExpression(this, "caveTint");

        ctx.requireFunction("""
                vec3 evalAmbientDarkness(vec2 coord, float depth, vec3 baseRgb, float caveFloor, vec3 nTint,
                                         float nLift, vec3 cTint, out float outCaveMask) {
                    if (depth >= 0.999995) {
                        outCaveMask = 0.0;
                        return baseRgb;
                    }
                    vec4 matData = texture2D(colortex1, coord);
                    float matId = matData.r * 255.0;
                    if (abs(matId - 3.0) < 0.45 || abs(matId - 6.0) < 0.45) {
                        outCaveMask = 0.0;
                        return baseRgb;
                    }
                    float torchVis = clamp(matData.g, 0.0, 1.0);
                    float skyVis = hasSkylight ? clamp(matData.b, 0.0, 1.0) : 0.0;
                    float unlit = (1.0 - smoothstep(0.05, 0.55, max(torchVis, skyVis)));
                    outCaveMask = unlit;

                    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
                    float sunEl = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), upV) : 0.0;
                    float nightSkyF = hasSkylight ? smoothstep(0.06, -0.22, sunEl) * skyVis * (1.0 - torchVis * 0.75) : 0.0;

                    vec3 nightShifted = mix(baseRgb, baseRgb * (nTint * 1.45 * max(nLift, 0.05)) + nTint * 0.03 * nLift, clamp(nightSkyF * 0.65, 0.0, 0.85));
                    vec3 caveDark = nightShifted * max(caveFloor, 0.02) + cTint * (0.04 * (1.0 - caveFloor));
                    return mix(nightShifted, caveDark, clamp(unlit * 0.85, 0.0, 0.92));
                }
                """);

        String idSan = getId().replace("-", "_");
        String vMask = "ambd_m_" + idSan;
        String vRgb = "ambd_rgb_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalAmbientDarkness(uv, rawDepth, (" + col + ").rgb, " + caveFloor + ", ("
                + nTint + ").rgb, " + nLift + ", (" + cTint + ").rgb, " + vMask + ");");

        ctx.setPinExpression(getId(), "out", "vec4(" + vRgb + ", (" + col + ").a)");
        ctx.setPinExpression(getId(), "darknessMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new AmbientDarknessNode(newId);
    }
}
