package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Enhances placed torches/lanterns, dynamically illuminates nearby terrain when holding a
 * light-emitting item (heldBlockLightValue / heldBlockLightValue2), and boosts glowing ores/lava.
 */
public class TorchEmissiveLightNode extends Node {

    public TorchEmissiveLightNode(String id) {
        super(id, "lighting_torch_emissive", "Torch & Emissive Light", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("torchTint", "Flame Light Tint", PinType.COLOR, "vec4(1.0, 0.58, 0.22, 1.0)");
        addInput("torchWarmth", "Torch Glow", PinType.FLOAT, "0.95").withRange(0.0f, 3.0f, 0.05f);
        addInput("handheldRange", "Held Torch Range", PinType.FLOAT, "12.0").withRange(0.0f, 24.0f, 0.5f);
        addInput("emissiveBoost", "Ore / Lava Glow", PinType.FLOAT, "0.85").withRange(0.0f, 3.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("torchMask", "Torch Light Mask", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireUniform("uniform int heldBlockLightValue;");
        ctx.requireUniform("uniform int heldBlockLightValue2;");
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("torchViewPos"));

        ctx.requireFunction("""
                vec3 evalTorchAndEmissives(vec2 coord, float depth, vec3 baseRgb, vec3 flameTint,
                                           float warmth, float handRange, float emBoost, out float outMask) {
                    if (depth >= 0.999995) {
                        outMask = 0.0;
                        return baseRgb;
                    }
                    vec4 matData = texture2D(colortex1, coord);
                    float matId = matData.r * 255.0;
                    float placedTorch = (matData.g > 0.0001) ? pow(clamp(matData.g, 0.0001, 1.0), 1.45) : 0.0;
                    float isEmissiveBlock = max(step(abs(matId - 3.0), 0.45), step(abs(matId - 6.0), 0.45));

                    float heldRaw = float(max(heldBlockLightValue, heldBlockLightValue2)) / 15.0;
                    float handGlow = 0.0;
                    if (heldRaw > 0.02 && handRange > 0.1) {
                        vec3 viewPos = torchViewPos(coord, depth);
                        float dist = length(viewPos);
                        float falloff = clamp(1.0 - dist / max(handRange * heldRaw, 0.5), 0.0, 1.0);
                        vec3 nRaw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                        vec3 worldN = (dot(nRaw, nRaw) > 1e-6) ? normalize(nRaw) : vec3(0.0, 1.0, 0.0);
                        vec3 worldPosRel = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
                        vec3 toCamW = (dot(worldPosRel, worldPosRel) > 1e-6) ? normalize(-worldPosRel) : vec3(0.0, 1.0, 0.0);
                        float facing = 0.45 + 0.55 * max(dot(worldN, toCamW), 0.0);
                        handGlow = falloff * falloff * heldRaw * facing * smoothstep(0.35, 1.2, dist);
                    }

                    float totalTorch = clamp(placedTorch + handGlow * (1.0 - placedTorch * 0.5), 0.0, 1.4);
                    outMask = clamp(totalTorch, 0.0, 1.0);

                    vec3 lit = baseRgb * mix(vec3(1.0), flameTint * (1.0 + warmth * 0.55), clamp(placedTorch * warmth * 0.65, 0.0, 0.85));
                    lit += (baseRgb + vec3(0.10)) * flameTint * (handGlow * warmth * 0.75);
                    lit += baseRgb * (isEmissiveBlock * emBoost * (0.6 + dot(baseRgb, vec3(0.33)) * 0.6));
                    return lit;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String tint = ctx.getInputExpression(this, "torchTint");
        String warmth = ctx.getInputExpression(this, "torchWarmth");
        String range = ctx.getInputExpression(this, "handheldRange");
        String boost = ctx.getInputExpression(this, "emissiveBoost");

        String idSan = getId().replace("-", "_");
        String vMask = "trch_m_" + idSan;
        String vRgb = "trch_rgb_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalTorchAndEmissives(uv, rawDepth, (" + col + ").rgb, (" + tint + ").rgb, "
                + warmth + ", " + range + ", " + boost + ", " + vMask + ");");

        ctx.setPinExpression(getId(), "out", "vec4(" + vRgb + ", (" + col + ").a)");
        ctx.setPinExpression(getId(), "torchMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new TorchEmissiveLightNode(newId);
    }
}
