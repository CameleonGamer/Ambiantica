// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Physically oriented optical Rainbow appearing opposite the sun when rain/post-rain wetness
 * is present alongside sunlight, with optional double secondary bow. The bow is anchored to the world on a
 * large sphere, so it stays in place while the player walks, and only ever draws in the sky behind blocks.
 */
public class RainbowNode extends Node {

    public RainbowNode(String id) {
        super(id, "atmosphere_rainbow", "Dynamic Rainbow", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("intensity", "Rainbow Strength", PinType.FLOAT, "0.75").withRange(0.0f, 2.0f, 0.05f);
        addInput("radius", "Arc Angle (Deg)", PinType.FLOAT, "42.0").withRange(20.0f, 65.0f, 0.5f);
        addInput("width", "Band Width (Deg)", PinType.FLOAT, "3.8").withRange(1.0f, 10.0f, 0.2f);
        addInput("doubleArc", "Secondary Bow (0..1)", PinType.FLOAT, "0.45").withRange(0.0f, 1.0f, 0.05f);
        addInput("minRain", "Min Wetness Trigger", PinType.FLOAT, "0.10").withRange(0.0f, 0.9f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("rainbowMask", "Rainbow Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform bool hasSkylight;");
        NodeGlslUtil.requireGroundMoisture(ctx);
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("rbViewPos"));

        ctx.requireFunction("""
                vec3 evalRainbowSpectrum(float t) {
                    vec3 r = vec3(1.0, 0.16, 0.08);
                    vec3 y = vec3(1.0, 0.85, 0.12);
                    vec3 g = vec3(0.20, 0.95, 0.34);
                    vec3 c = vec3(0.16, 0.78, 1.0);
                    vec3 v = vec3(0.55, 0.22, 0.96);
                    float s = clamp((t - 0.18) / 0.64, 0.0, 1.0) * 4.0; // the band edges are faded: keep red and violet inside the visible part
                    if (s < 1.0) return mix(v, c, s);
                    if (s < 2.0) return mix(c, g, s - 1.0);
                    if (s < 3.0) return mix(g, y, s - 2.0);
                    return mix(y, r, s - 3.0);
                }
                float rainbowAngleDeg(vec3 rayW, vec3 antiSunW, vec2 anchorXZ) {
                    const float BOW_DIST = 1280.0;
                    vec3 off = vec3(cameraPosition.x - anchorXZ.x, 0.0, cameraPosition.z - anchorXZ.y);
                    float b = dot(off, rayW);
                    float c = dot(off, off) - BOW_DIST * BOW_DIST;
                    vec3 hit = (off + rayW * (-b + sqrt(max(b * b - c, 0.0)))) / BOW_DIST;
                    return acos(clamp(dot(hit, antiSunW), -0.99999, 0.99999)) * 57.2957795;
                }
                vec3 evalDynamicRainbow(vec2 coord, float depth, float radiusDeg, float widthDeg, float doubleArc, float minWet, out float outMask) {
                    if (depth < 0.999995 || !hasSkylight || dot(sunPosition, sunPosition) <= 0.0001) {
                        outMask = 0.0;
                        return vec3(0.0);
                    }
                    float moisture = groundMoisture();
                    float wetVis = smoothstep(minWet, min(minWet + 0.35, 0.99), moisture);
                    vec3 sunDirV = normalize(sunPosition);
                    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
                    float sunElev = dot(sunDirV, upV);
                    float sunVis = smoothstep(-0.02, 0.14, sunElev) * smoothstep(0.85, 0.35, sunElev);
                    float envVis = wetVis * sunVis;
                    if (envVis <= 0.002) {
                        outMask = 0.0;
                        return vec3(0.0);
                    }
                    vec3 vp = rbViewPos(coord, 0.99);
                    vec3 vDir = (dot(vp, vp) > 1e-6) ? normalize(vp) : vec3(0.0, 0.0, -1.0);
                    float elevFade = smoothstep(-0.02, 0.12, dot(vDir, upV));
                    vec3 rayW = normalize(mat3(gbufferModelViewInverse) * vDir);
                    vec3 antiSunW = normalize(mat3(gbufferModelViewInverse) * -sunDirV);
                    float hw = max(widthDeg, 0.5) * 0.5;
                    float secAng = radiusDeg + max(widthDeg, 1.0) * 2.1;

                    // One anchor per 1024-block cell, centered on x=0 z=0 where players usually spawn. The bow fades out before a cell border and back in after it:
                    // it neither jumps nor shows twice. Height is ignored so it keeps its size when climbing.
                    vec2 grid = cameraPosition.xz / 1024.0;
                    vec2 cell = floor(grid + 0.5);
                    vec2 border = 1.0 - smoothstep(vec2(0.44), vec2(0.495), abs(grid - cell));
                    float cellFade = border.x * border.y;
                    float angDeg = rainbowAngleDeg(rayW, antiSunW, cell * 1024.0);
                    float pNorm = clamp((angDeg - (radiusDeg - hw)) / (2.0 * hw), 0.0, 1.0);
                    float pMask = sin(pNorm * 3.14159265) * cellFade;
                    float sNorm = clamp((angDeg - (secAng - hw)) / (2.0 * hw), 0.0, 1.0);
                    float sMask = sin(sNorm * 3.14159265) * clamp(doubleArc, 0.0, 1.0) * 0.42 * cellFade;
                    vec3 spec = evalRainbowSpectrum(pNorm) * pMask + evalRainbowSpectrum(1.0 - sNorm) * sMask;
                    float maskSum = pMask + sMask;
                    outMask = clamp(maskSum * envVis * elevFade, 0.0, 1.0);
                    return spec / max(maskSum, 0.0001);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String intensity = ctx.getInputExpression(this, "intensity");
        String radius = ctx.getInputExpression(this, "radius");
        String width = ctx.getInputExpression(this, "width");
        String dbl = ctx.getInputExpression(this, "doubleArc");
        String minWet = ctx.getInputExpression(this, "minRain");

        String idSan = getId().replace("-", "_");
        String vMask = "rb_m_" + idSan;
        String vRgb = "rb_rgb_" + idSan;
        String vOut = "res_rb_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalDynamicRainbow(uv, rawDepth, " + radius + ", " + width + ", "
                + dbl + ", " + minWet + ", " + vMask + ");");
        // Adding light to an already saturated blue sky only gives white and cyan: blend toward the bow color instead
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRgb + " * clamp(dot((" + col
                + ").rgb, vec3(0.299, 0.587, 0.114)) * 1.2 + 0.25, 0.35, 1.0), clamp(" + vMask + " * max(" + intensity + ", 0.0) * 0.60, 0.0, 0.90)), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "rainbowMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new RainbowNode(newId);
    }
}
