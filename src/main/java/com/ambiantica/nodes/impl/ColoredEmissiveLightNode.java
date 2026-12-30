// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Real-time Screen-Space Colored Area/Emissive Light: samples nearby luminous blocks
 * (soul torches, redstone, sea lanterns, portals, glowstone, lava) and projects true
 * colored diffuse bounce onto neighboring surfaces.
 */
public class ColoredEmissiveLightNode extends Node {

    public ColoredEmissiveLightNode(String id) {
        super(id, "rt_colored_emissive_light", "Colored Emissive Radiance", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("intensity", "Glow Strength", PinType.FLOAT, "0.85").withRange(0.0f, 3.0f, 0.05f);
        addInput("radius", "Light Radius (m)", PinType.FLOAT, "10.0").withRange(2.0f, 24.0f, 0.5f);
        addInput("saturation", "Color Purity", PinType.FLOAT, "1.35").withRange(0.5f, 2.5f, 0.05f);
        addInput("samples", "Tap Samples", PinType.FLOAT, "10.0").withRange(4.0f, 16.0f, 1.0f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("emissiveLight", "Colored Light Layer", PinType.COLOR);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.PBR_TEXTURES);
        ctx.requireFeature(ShaderFeature.EMISSIVE_BUFFER);
        ctx.requireUniform("uniform sampler2D colortex8;");
        // Radiance is stored as float and mip-mapped: each tap reads an area average instead of one random pixel
        ctx.requireConstant("/*\nconst int colortex8Format = RGBA16F;\n*/");
        ctx.requireConstant("const bool colortex8Clear = true;");
        ctx.requireConstant("const vec4 colortex8ClearColor = vec4(0.0, 0.0, 0.0, 0.0);");
        ctx.requireConstant("const bool colortex8MipmapEnabled = true;");
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("emRadViewPos"));

        ctx.requireFunction("""
                vec3 evalColoredEmissiveRadiance(vec2 coord, float depth, float radiusM, float satBoost, float tapsF) {
                    if (depth >= 0.999995 || depth < 0.563 || radiusM <= 0.2) return vec3(0.0);
                    vec3 cPos = emRadViewPos(coord, depth);
                    vec3 encN = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                    vec3 worldN = (dot(encN, encN) > 1e-6) ? normalize(encN) : vec3(0.0, 1.0, 0.0);
                    vec3 cViewNRaw = mat3(gbufferModelView) * worldN;
                    vec3 cViewN = (dot(cViewNRaw, cViewNRaw) > 1e-6) ? normalize(cViewNRaw) : vec3(0.0, 0.0, 1.0);

                    int taps = int(clamp(tapsF, 4.0, 16.0)) * 4;
                    float proj = max(abs(gbufferProjection[1][1]), 0.1);
                    float maxR = clamp(0.5 * proj * radiusM / max(-cPos.z, 1.0), 0.04, 0.45);
                    // Emitters are already bright: do not light them with themselves
                    float cMat = texture2D(colortex1, coord).r * 255.0;
                    float selfLit = (abs(cMat - 3.0) < 0.45 || abs(cMat - 6.0) < 0.45) ? 0.15 : 1.0;
                    vec3 accum = vec3(0.0);

                    for (int i = 0; i < 64; i++) {
                        if (i >= taps) break;
                        float r = maxR * (float(i) + 0.5) / float(taps);
                        float ang = float(i) * 2.399963;
                        vec2 sUV = coord + vec2(cos(ang), sin(ang)) * r * vec2(1.0 / max(aspectRatio, 0.5), 1.0);
                        vec2 border = min(sUV, 1.0 - sUV);
                        float inside = smoothstep(0.0, 0.04, min(border.x, border.y));
                        if (inside <= 0.0) continue;

                        // Screen area represented by this tap picks the mip level, one level up so neighbouring taps overlap
                        float area = 6.2831853 * r * maxR / float(taps);
                        float lod = clamp(0.5 * log2(max(area * viewHeight * viewHeight, 1.0)) + 1.0, 0.0, 9.0);
                        vec4 em = textureLod(colortex8, sUV, lod);
                        float weight = em.r + em.g + em.b;
                        if (weight <= 0.0001) continue;

                        // alpha / weight is the brightness-weighted mean view distance of the emitters
                        float emZ = em.a / weight;
                        vec3 ray = emRadViewPos(sUV, 0.9);
                        vec3 delta = ray * (emZ / max(-ray.z, 0.0001)) - cPos;
                        float dist = max(length(delta), 0.0001);
                        if (dist >= radiusM) continue;
                        float ndotl = clamp(dot(cViewN, delta / dist) * 0.75 + 0.25, 0.0, 1.0);
                        float atten = pow(max(1.0 - dist / radiusM, 0.0001), 1.8);
                        // Convert to world m2 so the light does not change with the viewing distance
                        float metersPerUv = 2.0 * emZ / proj;
                        accum += em.rgb * (area * metersPerUv * metersPerUv * ndotl * atten * inside);
                    }
                    float luma = dot(accum, vec3(0.2126, 0.7152, 0.0722));
                    accum = max(mix(vec3(luma), accum, satBoost), vec3(0.0));
                    float peak = max(accum.r, max(accum.g, accum.b));
                    // Soft saturation: a torch already glows, a lava lake never blows out
                    return (peak > 0.0001) ? accum * ((1.0 - exp(-peak * 2.5)) * selfLit / peak) : vec3(0.0);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String intensity = ctx.getInputExpression(this, "intensity");
        String radius = ctx.getInputExpression(this, "radius");
        String sat = ctx.getInputExpression(this, "saturation");
        String samples = ctx.getInputExpression(this, "samples");

        String idSan = getId().replace("-", "_");
        String vLight = "emrad_" + idSan;
        String vOut = "res_emrad_" + idSan;

        ctx.addStatement("vec3 " + vLight + " = evalColoredEmissiveRadiance(uv, rawDepth, " + radius + ", " + sat + ", " + samples + ") * max(" + intensity + ", 0.0);");
        ctx.addStatement("vec4 " + vOut + " = vec4((" + col + ").rgb + " + vLight + " * (0.45 + (" + col + ").rgb * 0.55), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "emissiveLight", "vec4(" + vLight + ", 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        return new ColoredEmissiveLightNode(newId);
    }
}
