package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Physically Based Rendering (Cook-Torrance GGX specular + Schlick Fresnel + PBR emissive)
 * lighting node driven automatically by LabPBR channels (colortex7) or uniform fallback controls.
 */
public class PbrSurfaceLightingNode extends Node {

    public PbrSurfaceLightingNode(String id) {
        super(id, "pbr_surface_lighting", "PBR Surface Lighting", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("roughnessMult", "Roughness Scale", PinType.FLOAT, "1.0").withRange(0.1f, 2.5f, 0.05f);
        addInput("sunIntensity", "Direct Specular", PinType.FLOAT, "1.15").withRange(0.0f, 4.0f, 0.05f);
        addInput("ambientGlow", "Sky Specular", PinType.FLOAT, "0.45").withRange(0.0f, 2.0f, 0.05f);
        addInput("emissiveBoost", "PBR Emissive", PinType.FLOAT, "1.35").withRange(0.0f, 4.0f, 0.05f);

        addOutput("out", "Lit Result", PinType.COLOR);
        addOutput("specular", "Specular Layer", PinType.COLOR);
        addOutput("emissiveGlow", "Emissive Mask", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.PBR_TEXTURES);
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("pbrReconstructViewPos"));

        ctx.requireFunction("""
                void evalCookTorrancePBR(vec2 coord, float depth, vec3 baseRgb, float rScale, float sunInt, float skyInt, float emBoost,
                                         out vec3 outRgb, out vec3 outSpec, out float outEmissive) {
                    if (depth >= 0.999995) {
                        outRgb = baseRgb;
                        outSpec = vec3(0.0);
                        outEmissive = 0.0;
                        return;
                    }
                    vec4 pbr = texture2D(colortex7, coord);
                    vec4 matData = texture2D(colortex1, coord);
                    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                    vec3 N = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
                    vec3 viewPos = pbrReconstructViewPos(coord, depth);
                    vec3 worldFrag = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
                    vec3 V = (dot(worldFrag, worldFrag) > 1e-6) ? normalize(-worldFrag) : vec3(0.0, 1.0, 0.0);

                    float smoothness = pbr.r;
                    float rough = clamp(pow(clamp(1.0 - smoothness, 0.04, 0.98), 2.0) * max(rScale, 0.05), 0.045, 0.98);
                    float metal = step(229.5 / 255.0, pbr.g);
                    float hasGloss = max(smoothstep(0.015, 0.14, smoothness), metal);
                    vec3 F0 = mix(vec3(clamp(pbr.g, 0.04, 0.25)), max(baseRgb, vec3(0.04)), metal);

                    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
                            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
                    float sunElev = sunDirW.y;
                    vec3 L = (sunElev >= -0.05) ? sunDirW
                            : ((dot(moonPosition, moonPosition) > 0.0001) ? normalize(mat3(gbufferModelViewInverse) * moonPosition) : -sunDirW);
                    vec3 Hsum = L + V;
                    vec3 H = (dot(Hsum, Hsum) > 1e-6) ? normalize(Hsum) : N;

                    float NdotL = clamp(dot(N, L), 0.0, 1.0);
                    float NdotV = clamp(dot(N, V), 0.001, 1.0);
                    float NdotH = clamp(dot(N, H), 0.0, 1.0);
                    float VdotH = clamp(dot(V, H), 0.0, 1.0);

                    float a = rough * rough;
                    float a2 = a * a;
                    float denom = NdotH * NdotH * (a2 - 1.0) + 1.0;
                    float D = a2 / max(3.14159265 * denom * denom, 0.0001);
                    float k = ((rough + 1.0) * (rough + 1.0)) * 0.125;
                    float G = (NdotL / max(NdotL * (1.0 - k) + k, 0.0001)) * (NdotV / max(NdotV * (1.0 - k) + k, 0.0001));
                    vec3 F = F0 + (1.0 - F0) * pow(max(1.0 - VdotH, 0.0001), 5.0);

                    float skyAccess = hasSkylight ? smoothstep(0.18, 0.88, matData.b) : 0.25;
                    float dayMix = clamp(sunElev * 3.0 + 0.25, 0.0, 1.0);
                    vec3 sunLight = mix(vec3(0.32, 0.42, 0.68), mix(vec3(1.0, 0.62, 0.30), vec3(1.0, 0.98, 0.92), clamp(sunElev * 3.0, 0.0, 1.0)), step(-0.05, sunElev));
                    sunLight *= (1.0 - rainStrength * 0.72) * skyAccess * max(sunInt, 0.0);

                    vec3 directSpec = ((D * G) * F) / max(4.0 * NdotV * max(NdotL, 0.01), 0.05) * NdotL * sunLight * hasGloss;
                    vec3 Fview = F0 + (max(vec3(1.0 - rough), F0) - F0) * pow(max(1.0 - NdotV, 0.0001), 5.0);
                    vec3 envSpec = Fview * mix(vec3(0.16, 0.22, 0.32), vec3(0.40, 0.56, 0.80), clamp(N.y * 0.5 + 0.5, 0.0, 1.0)) * skyAccess * dayMix * max(skyInt, 0.0) * hasGloss * mix(0.25, 1.0, smoothness);

                    vec3 diffuse = baseRgb * mix(1.0, 0.38, metal);
                    float isEmissiveMat = max(step(abs(matData.r * 255.0 - 3.0), 0.45), step(abs(matData.r * 255.0 - 6.0), 0.45));
                    float emissive = max(pbr.a, isEmissiveMat * 0.35);
                    outSpec = min(directSpec + envSpec, vec3(3.0));
                    outEmissive = emissive;
                    outRgb = diffuse + outSpec + baseRgb * (emissive * max(emBoost, 0.0));
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String rScale = ctx.getInputExpression(this, "roughnessMult");
        String sunInt = ctx.getInputExpression(this, "sunIntensity");
        String skyInt = ctx.getInputExpression(this, "ambientGlow");
        String emBoost = ctx.getInputExpression(this, "emissiveBoost");

        String idSan = getId().replace("-", "_");
        String vRgb = "pbr_rgb_" + idSan;
        String vSpec = "pbr_spc_" + idSan;
        String vEm = "pbr_em_" + idSan;

        ctx.addStatement("vec3 " + vRgb + "; vec3 " + vSpec + "; float " + vEm + ";");
        ctx.addStatement("evalCookTorrancePBR(uv, rawDepth, (" + col + ").rgb, " + rScale + ", " + sunInt + ", " + skyInt + ", " + emBoost
                + ", " + vRgb + ", " + vSpec + ", " + vEm + ");");

        ctx.setPinExpression(getId(), "out", "vec4(" + vRgb + ", (" + col + ").a)");
        ctx.setPinExpression(getId(), "specular", "vec4(" + vSpec + ", 1.0)");
        ctx.setPinExpression(getId(), "emissiveGlow", vEm);
    }

    @Override
    public Node cloneNode(String newId) {
        return new PbrSurfaceLightingNode(newId);
    }
}
