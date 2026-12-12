package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Raymarches short 3D screen-space rays toward the active sun or moon light vector
 * to generate crisp micro contact shadows beneath grass, fences, slabs, and crevices.
 */
public class RaytracedContactShadowsNode extends Node {

    public RaytracedContactShadowsNode(String id) {
        super(id, "rt_contact_shadows", "Raytraced Contact Shadows", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("shadowTint", "Shadow Tint", PinType.COLOR, "vec4(0.32, 0.38, 0.50, 1.0)");
        addInput("strength", "Shadow Strength", PinType.FLOAT, "0.60").withRange(0.0f, 1.0f, 0.02f);
        addInput("rayLength", "Ray Length (m)", PinType.FLOAT, "2.2").withRange(0.3f, 8.0f, 0.1f);
        addInput("steps", "Ray Steps", PinType.FLOAT, "12.0").withRange(4.0f, 24.0f, 1.0f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("litMask", "Contact Lit (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("rtcsViewPos"));

        ctx.requireFunction("""
                float evalContactShadow(vec2 coord, float depth, float rayLen, float stepsF) {
                    if (depth >= 0.999995) return 1.0;
                    vec3 startPos = rtcsViewPos(coord, depth);
                    float viewDist = length(startPos);
                    if (viewDist > 85.0) return 1.0;

                    vec3 sunV = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(sunPosition) : vec3(0.0, 1.0, 0.0);
                    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
                    vec3 moonV = (dot(moonPosition, moonPosition) > 0.0001) ? normalize(moonPosition) : -sunV;
                    float sunElev = dot(sunV, upV);
                    vec3 lightDirV = (sunElev >= -0.05) ? sunV : moonV;
                    if (dot(lightDirV, lightDirV) < 0.001) return 1.0;

                    int steps = int(clamp(stepsF, 4.0, 24.0));
                    float seed = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
                    float stepLen = clamp(rayLen, 0.25, 8.0) / float(steps);
                    vec3 rayPos = startPos + lightDirV * (0.04 + seed * stepLen * 0.5 + viewDist * 0.002);

                    float minLit = 1.0;
                    float thickness = max(0.18, viewDist * 0.015);
                    for (int i = 0; i < 24; i++) {
                        if (i >= steps) break;
                        rayPos += lightDirV * stepLen;
                        if (rayPos.z > -max(near, 0.05)) break;

                        vec4 proj = gbufferProjection * vec4(rayPos, 1.0);
                        if (abs(proj.w) < 0.0001) break;
                        vec2 sUV = (proj.xy / proj.w) * 0.5 + 0.5;
                        if (sUV.x <= 0.002 || sUV.x >= 0.998 || sUV.y <= 0.002 || sUV.y >= 0.998) break;

                        float sDepth = texture2D(depthtex0, sUV).r;
                        if (sDepth < 0.999995) {
                            vec3 hitPos = rtcsViewPos(sUV, sDepth);
                            float diffZ = hitPos.z - rayPos.z;
                            if (diffZ > 0.015 && diffZ < thickness) {
                                float occ = smoothstep(thickness, 0.015, diffZ);
                                minLit = min(minLit, 1.0 - occ * 0.85);
                            }
                        }
                    }
                    return mix(minLit, 1.0, smoothstep(65.0, 85.0, viewDist));
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String tint = ctx.getInputExpression(this, "shadowTint");
        String strength = ctx.getInputExpression(this, "strength");
        String rayLen = ctx.getInputExpression(this, "rayLength");
        String steps = ctx.getInputExpression(this, "steps");

        String idSan = getId().replace("-", "_");
        String vLit = "rtcs_lit_" + idSan;
        String vOut = "res_rtcs_" + idSan;

        ctx.addStatement("float " + vLit + " = evalContactShadow(uv, rawDepth, " + rayLen + ", " + steps + ");");
        ctx.addStatement("float " + vLit + "_eff = mix(" + vLit + ", 1.0, rainStrength * 0.65);");
        ctx.addStatement("vec3 " + vLit + "_rgb = mix((" + col + ").rgb * (" + tint + ").rgb, (" + col + ").rgb, " + vLit + "_eff);");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vLit + "_rgb, clamp(" + strength + ", 0.0, 1.0)), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "litMask", vLit + "_eff");
    }

    @Override
    public Node cloneNode(String newId) {
        return new RaytracedContactShadowsNode(newId);
    }
}
