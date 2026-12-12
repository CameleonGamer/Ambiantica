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
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("emRadViewPos"));

        ctx.requireFunction("""
                vec3 evalColoredEmissiveRadiance(vec2 coord, float depth, float radiusM, float satBoost, float tapsF) {
                    if (depth >= 0.999995 || radiusM <= 0.2) return vec3(0.0);
                    vec3 cPos = emRadViewPos(coord, depth);
                    vec3 encN = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                    vec3 worldN = (dot(encN, encN) > 1e-6) ? normalize(encN) : vec3(0.0, 1.0, 0.0);
                    vec3 cViewNRaw = mat3(gbufferModelView) * worldN;
                    vec3 cViewN = (dot(cViewNRaw, cViewNRaw) > 1e-6) ? normalize(cViewNRaw) : vec3(0.0, 0.0, 1.0);

                    int taps = int(clamp(tapsF, 4.0, 16.0));
                    float seed = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
                    float maxUvR = clamp(0.18 * (12.0 / max(abs(cPos.z), 2.0)), 0.03, 0.28);
                    vec3 accum = vec3(0.0);
                    float wTotal = 0.0;

                    for (int i = 0; i < 16; i++) {
                        if (i >= taps) break;
                        float frac = (float(i) + seed) / float(taps);
                        float ang = float(i) * 2.399963 + seed * 6.28318;
                        vec2 sUV = coord + vec2(cos(ang), sin(ang)) * (frac * maxUvR * vec2(1.0 / max(aspectRatio, 0.5), 1.0));
                        if (sUV.x <= 0.002 || sUV.x >= 0.998 || sUV.y <= 0.002 || sUV.y >= 0.998) continue;

                        float sD = texture2D(depthtex0, sUV).r;
                        if (sD >= 0.999995) continue;
                        vec4 sMat = texture2D(colortex1, sUV);
                        float mId = sMat.r * 255.0;
                        float pbrEm = texture2D(colortex7, sUV).a;
                        float isEmit = max(max(step(abs(mId - 3.0), 0.45), step(abs(mId - 6.0), 0.45)), smoothstep(0.02, 0.15, pbrEm));
                        if (isEmit <= 0.01) continue;

                        vec3 sPos = emRadViewPos(sUV, sD);
                        vec3 delta = sPos - cPos;
                        float dist = length(delta);
                        if (dist > radiusM || dist < 0.08) continue;
                        vec3 lDir = delta / dist;
                        float ndotl = clamp(dot(cViewN, lDir) * 0.75 + 0.25, 0.0, 1.0);
                        float atten = pow(clamp(1.0 - dist / max(radiusM, 0.5), 0.0, 1.0), 1.8);

                        vec3 eCol = texture2D(colortex0, sUV).rgb;
                        float luma = dot(eCol, vec3(0.2126, 0.7152, 0.0722));
                        eCol = max(mix(vec3(luma), eCol, satBoost), vec3(0.0));
                        accum += eCol * (ndotl * atten * isEmit);
                        wTotal += 1.0;
                    }
                    return (wTotal > 0.0) ? (accum / max(wTotal * 0.6, 1.0)) : vec3(0.0);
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
