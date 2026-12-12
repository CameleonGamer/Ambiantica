package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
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
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("ssaoViewPos"));
        ctx.requireFunction(NodeGlslUtil.edgeAwareViewNormalFn("ssaoViewNormal"));

        ctx.requireFunction("""
                float evalSceneSSAO(vec2 coord, float depth, float radiusM, float bias) {
                    if (depth >= 0.999995) return 1.0;
                    vec3 pos = ssaoViewPos(coord, depth);
                    float dist = length(pos);
                    if (dist > 95.0) return 1.0;

                    vec3 norm = ssaoViewNormal(coord, depth);
                    float seed = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
                    vec3 randVec = normalize(vec3(cos(seed * 6.28318), sin(seed * 6.28318), 0.35));
                    vec3 tRaw = randVec - norm * dot(randVec, norm);
                    if (dot(tRaw, tRaw) <= 1e-6) {
                        tRaw = abs(norm.y) < 0.9 ? cross(norm, vec3(0.0, 1.0, 0.0)) : cross(norm, vec3(1.0, 0.0, 0.0));
                    }
                    vec3 tangent = normalize(tRaw);
                    vec3 bitangent = cross(norm, tangent);

                    float occ = 0.0;
                    float effRadius = clamp(radiusM, 0.15, 6.0);
                    for (int i = 0; i < 10; i++) {
                        float fi = (float(i) + 0.5) / 10.0;
                        float ang = float(i) * 2.3999632 + seed * 6.28318;
                        vec3 hemi = normalize(tangent * (cos(ang) * 0.75) + bitangent * (sin(ang) * 0.75) + norm * (0.25 + 0.75 * fi));
                        vec3 sPos = pos + hemi * (effRadius * mix(0.25, 1.0, fi));

                        vec4 proj = gbufferProjection * vec4(sPos, 1.0);
                        if (abs(proj.w) < 0.0001) continue;
                        vec2 sUV = (proj.xy / proj.w) * 0.5 + 0.5;
                        if (sUV.x <= 0.002 || sUV.x >= 0.998 || sUV.y <= 0.002 || sUV.y >= 0.998) continue;

                        float sDepth = texture2D(depthtex0, sUV).r;
                        if (sDepth < 0.999995) {
                            vec3 occPos = ssaoViewPos(sUV, sDepth);
                            float rangeCheck = smoothstep(0.0, 1.0, effRadius / max(abs(pos.z - occPos.z), 0.001));
                            occ += step(sPos.z + bias, occPos.z) * rangeCheck;
                        }
                    }
                    float ao = clamp(1.0 - (occ / 10.0), 0.0, 1.0);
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
