// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Screen-Space Ambient Occlusion (SSAO) adding soft realistic contact shading
 * inside block corners, caves, overhangs, and structural crevices.
 */
public class SsaoNode extends Node {

    public SsaoNode(String id) {
        super(id, "lighting_ssao", "Ambient Occlusion (SSAO)", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("aoColor", "AO Shadow Tint", PinType.COLOR, "vec4(0.06, 0.08, 0.14, 1.0)");
        addInput("intensity", "AO Strength", PinType.FLOAT, "0.85").withRange(0.0f, 2.0f, 0.05f);
        addInput("radius", "Sample Radius (m)", PinType.FLOAT, "1.35").withRange(0.2f, 5.0f, 0.05f);
        addInput("bias", "Depth Bias", PinType.FLOAT, "0.03").withRange(0.002f, 0.15f, 0.002f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("aoFactor", "AO Factor (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("ssaoViewPos"));
        ctx.requireFunction(NodeGlslUtil.gbufferWorldNormalFn("ssaoWorldNormal"));

        // Same spiral for every pixel and a continuous occlusion term: no per-pixel random rotation, hence no grain
        // and no pattern sliding over the world when the camera moves.
        ctx.requireFunction("""
                float evalSceneSSAO(vec2 coord, float depth, float radiusM, float bias) {
                    // First-person hand depth is squeezed: it must neither receive nor cast world occlusion
                    if (depth >= 0.999995 || depth < 0.563) return 1.0;
                    vec3 pos = ssaoViewPos(coord, depth);
                    float dist = length(pos);
                    if (dist > 95.0) return 1.0;

                    vec3 norm = normalize(mat3(gbufferModelView) * ssaoWorldNormal(coord));
                    float effRadius = clamp(radiusM, 0.15, 6.0);
                    float rUv = min(0.5 * abs(gbufferProjection[1][1]) * effRadius / max(-pos.z, 0.1), 0.30);
                    vec2 aspectFix = vec2(1.0 / max(aspectRatio, 0.5), 1.0);
                    float lift = max(bias, 0.0) + dist * 0.002;

                    float occ = 0.0;
                    for (int i = 0; i < 24; i++) {
                        float r = rUv * (float(i) + 0.5) / 24.0;
                        float ang = float(i) * 2.3999632;
                        vec2 sUV = coord + vec2(cos(ang), sin(ang)) * r * aspectFix;
                        if (sUV.x <= 0.002 || sUV.x >= 0.998 || sUV.y <= 0.002 || sUV.y >= 0.998) continue;
                        float sDepth = texture2D(depthtex0, sUV).r;
                        if (sDepth >= 0.999995 || sDepth < 0.563) continue;

                        vec3 v = ssaoViewPos(sUV, sDepth) - pos;
                        float d2 = dot(v, v);
                        float falloff = max(1.0 - d2 / (effRadius * effRadius), 0.0);
                        occ += max((dot(v, norm) - lift) / sqrt(d2 + 0.0001) - 0.10, 0.0) * falloff;
                    }
                    float ao = clamp(1.0 - occ * (2.4 / 24.0), 0.0, 1.0);
                    return mix(ao, 1.0, smoothstep(75.0, 95.0, dist));
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String aoCol = ctx.getInputExpression(this, "aoColor");
        String intensity = ctx.getInputExpression(this, "intensity");
        String radius = ctx.getInputExpression(this, "radius");
        String bias = ctx.getInputExpression(this, "bias");

        String idSan = getId().replace("-", "_");
        String vAo = "ssao_" + idSan;
        String vOut = "res_ssao_" + idSan;

        ctx.addStatement("float " + vAo + " = evalSceneSSAO(uv, rawDepth, " + radius + ", " + bias + ");");
        ctx.addStatement("float " + vAo + "_str = clamp((1.0 - " + vAo + ") * max(" + intensity + ", 0.0), 0.0, 0.92);");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, (" + col + ").rgb * (" + aoCol + ").rgb, " + vAo + "_str), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "aoFactor", vAo);
    }

    @Override
    public Node cloneNode(String newId) {
        return new SsaoNode(newId);
    }
}
