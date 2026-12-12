package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Physically oriented optical Rainbow appearing opposite the sun when rain/post-rain wetness
 * is present alongside sunlight, with optional double secondary bow.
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
        ctx.requireUniform("uniform float wetness;");
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("rbViewPos"));

        ctx.requireFunction("""
                vec3 evalRainbowSpectrum(float t) {
                    vec3 r = vec3(1.0, 0.16, 0.08);
                    vec3 y = vec3(1.0, 0.85, 0.12);
                    vec3 g = vec3(0.20, 0.95, 0.34);
                    vec3 c = vec3(0.16, 0.78, 1.0);
                    vec3 v = vec3(0.55, 0.22, 0.96);
                    float s = clamp(t, 0.0, 1.0) * 4.0;
                    if (s < 1.0) return mix(v, c, s);
                    if (s < 2.0) return mix(c, g, s - 1.0);
                    if (s < 3.0) return mix(g, y, s - 2.0);
                    return mix(y, r, s - 3.0);
                }
                vec3 evalDynamicRainbow(vec2 coord, float depth, float radiusDeg, float widthDeg, float doubleArc, float minWet, out float outMask) {
                    if (!hasSkylight || dot(sunPosition, sunPosition) <= 0.0001) {
                        outMask = 0.0;
                        return vec3(0.0);
                    }
                    float moisture = max(rainStrength, wetness);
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
                    vec3 vp = rbViewPos(coord, min(depth, 0.99999));
                    vec3 vDir = (dot(vp, vp) > 1e-6) ? normalize(vp) : vec3(0.0, 0.0, -1.0);
                    float elevFade = smoothstep(-0.02, 0.12, dot(vDir, upV));
                    float distFade = (depth >= 0.999995) ? 1.0 : smoothstep(32.0, 110.0, length(vp)) * 0.55;
                    float antiCos = clamp(dot(vDir, -sunDirV), -0.99999, 0.99999);
                    float angDeg = acos(antiCos) * 57.2957795;

                    float hw = max(widthDeg, 0.5) * 0.5;
                    float pNorm = clamp((angDeg - (radiusDeg - hw)) / max(2.0 * hw, 0.5), 0.0, 1.0);
                    float pMask = sin(pNorm * 3.14159265) * step(0.001, pNorm) * step(pNorm, 0.999);
                    float secAng = radiusDeg + max(widthDeg, 1.0) * 2.1;
                    float sNorm = clamp((angDeg - (secAng - hw)) / max(2.0 * hw, 0.5), 0.0, 1.0);
                    float sMask = sin(sNorm * 3.14159265) * step(0.001, sNorm) * step(sNorm, 0.999) * clamp(doubleArc, 0.0, 1.0) * 0.42;

                    vec3 spec = evalRainbowSpectrum(pNorm) * pMask + evalRainbowSpectrum(1.0 - sNorm) * sMask;
                    float totalM = clamp((pMask + sMask) * envVis * elevFade * distFade, 0.0, 1.0);
                    outMask = totalM;
                    return spec * (envVis * elevFade * distFade * 0.45);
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

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalDynamicRainbow(uv, rawDepth, " + radius + ", " + width + ", "
                + dbl + ", " + minWet + ", " + vMask + ") * max(" + intensity + ", 0.0);");

        ctx.setPinExpression(getId(), "out", "vec4((" + col + ").rgb + " + vRgb + ", (" + col + ").a)");
        ctx.setPinExpression(getId(), "rainbowMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new RainbowNode(newId);
    }
}
