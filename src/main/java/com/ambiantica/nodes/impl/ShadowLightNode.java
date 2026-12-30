// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Computes real-time 3D shadow mapping from Iris shadowtex0 using 3x3 PCF soft filtering,
 * surface normal bias, and customizable shadow color tinting.
 */
public class ShadowLightNode extends Node {

    public ShadowLightNode(String id) {
        super(id, "lighting_shadow_map", "Realtime Sun Shadows", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("shadowColor", "Shadow Tint", PinType.COLOR, "vec4(0.32, 0.38, 0.52, 1.0)");
        addInput("strength", "Shadow Darkness", PinType.FLOAT, "0.70").withRange(0.0f, 1.0f, 0.02f);
        addInput("softness", "PCF Softness", PinType.FLOAT, "1.5").withRange(0.0f, 4.0f, 0.1f);
        addInput("sunBoost", "Sunlit Brightness", PinType.FLOAT, "1.15").withRange(0.5f, 2.5f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("shadowFactor", "Lit Factor (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.SHADOW_MAP);
        ctx.requireUniform("uniform sampler2D shadowtex1;");
        ctx.requireUniform("uniform vec3 shadowLightPosition;");
        ctx.requireUniform("uniform mat4 shadowProjection;");
        ctx.requireUniform("uniform mat4 shadowModelView;");

        String col = ctx.getInputExpression(this, "color");
        String shadowCol = ctx.getInputExpression(this, "shadowColor");
        String strength = ctx.getInputExpression(this, "strength");
        String softness = ctx.getInputExpression(this, "softness");
        String sunBoost = ctx.getInputExpression(this, "sunBoost");

        ctx.requireFunction("""
                float sampleRealtimeShadows(vec2 coord, float depth, float softness) {
                    if (depth >= 0.999995 || depth < 0.563) return 1.0;
                    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
                    vec4 feetPos = gbufferModelViewInverse * vec4(viewPos, 1.0);
                    float dist = length(feetPos.xyz);

                    vec4 matData = texture2D(colortex1, coord);
                    if (matData.a < 0.5) return 1.0;
                    float matId = matData.r * 255.0;
                    bool isLeaf = abs(matId - 1.0) < 0.45;
                    bool isPlant = abs(matId - 5.0) < 0.45;

                    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
                    vec3 lightDirW = (dot(shadowLightPosition, shadowLightPosition) > 0.0001)
                            ? normalize(mat3(gbufferModelViewInverse) * shadowLightPosition)
                            : vec3(0.0, 1.0, 0.0);
                    float NdotL = max(dot(worldN, lightDirW), 0.0);
                    vec3 plantBiasDir = normalize(lightDirW * 0.8 + vec3(0.0, 0.4, 0.0));
                    vec3 biasDir = isPlant ? plantBiasDir : (isLeaf ? normalize(mix(worldN, lightDirW, 0.65)) : worldN);
                    float biasAmt = isPlant ? (0.06 + min(dist, 200.0) * 0.002) : (0.025 + min(dist, 200.0) * 0.002);
                    // Keep grass/vines double-sided (no X-quad half-black NdotL cutoff) and soften leaves
                    float normalLit = isPlant ? 1.0
                            : (isLeaf ? mix(smoothstep(0.0, 0.15, NdotL), 0.72 + 0.28 * NdotL, 0.75) : smoothstep(0.0, 0.15, NdotL));
                    // Beyond the shadow map: face orientation and sky access keep the shading going to the horizon
                    float farLit = normalLit * smoothstep(0.55, 0.93, matData.b);
                    vec3 biasedFeet = feetPos.xyz + biasDir * biasAmt;

                    vec4 shadowClip = shadowProjection * (shadowModelView * vec4(biasedFeet, 1.0));
                    vec3 shadowNDC = abs(shadowClip.w) > 0.0001 ? (shadowClip.xyz / shadowClip.w) : vec3(0.0);
                    float sDist = length(shadowNDC.xy);
                    float distort = mix(1.0, max(sDist, 0.0001), 0.85);
                    shadowNDC.xy /= distort;
                    vec3 shadowCoord = shadowNDC * 0.5 + 0.5;
                    if (shadowCoord.x < 0.001 || shadowCoord.x > 0.999 || shadowCoord.y < 0.001 || shadowCoord.y > 0.999 || shadowCoord.z >= 1.0) {
                        return farLit;
                    }

                    float biasScale = clamp(distort, 0.18, 1.25);
                    float bias = (isPlant || isLeaf)
                            ? (0.00025 * biasScale)
                            : ((0.00016 + 0.00085 * (1.0 - NdotL)) * biasScale);
                    float lit = 0.0;
                    float texel = max(softness, 0.25) / 3072.0;
                    for (int x = -1; x <= 1; x++) {
                        for (int y = -1; y <= 1; y++) {
                            vec2 suv = clamp(shadowCoord.xy + vec2(float(x), float(y)) * texel, vec2(0.0005), vec2(0.9995));
                            float sd = texture2D(shadowtex1, suv).r;
                            lit += step(shadowCoord.z - bias, sd);
                        }
                    }
                    lit = min(lit / 9.0, normalLit);
                    return mix(lit, farLit, smoothstep(0.85, 0.98, sDist));
                }
                """);

        String idSan = getId().replace("-", "_");
        String varSh = "shad_" + idSan;
        String varOut = "res_shad_" + idSan;

        ctx.addStatement("float " + varSh + "_raw = sampleRealtimeShadows(uv, rawDepth, " + softness + ");");
        ctx.addStatement("float " + varSh + " = mix(" + varSh + "_raw, 0.7, rainStrength * 0.7);");
        ctx.addStatement("float " + varSh + "_isSurf = step(rawDepth, 0.999995) * step(0.563, rawDepth);");
        ctx.addStatement("vec3 " + varSh + "_shaded = mix((" + col + ").rgb * (" + shadowCol + ").rgb, (" + col + ").rgb * (" + sunBoost + "), " + varSh + ");");
        ctx.addStatement("vec3 " + varSh + "_blended = mix((" + col + ").rgb, " + varSh + "_shaded, clamp(" + strength + ", 0.0, 1.0) * " + varSh + "_isSurf);");
        ctx.addStatement("vec4 " + varOut + " = vec4(" + varSh + "_blended, (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "shadowFactor", varSh);
    }

    @Override
    public Node cloneNode(String newId) {
        return new ShadowLightNode(newId);
    }
}
