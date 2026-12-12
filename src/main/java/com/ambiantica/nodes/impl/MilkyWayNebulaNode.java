package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Renders a tilted 3D Galactic Milky Way band and glowing cosmic dust nebula clouds across clear night skies.
 */
public class MilkyWayNebulaNode extends Node {

    public MilkyWayNebulaNode(String id) {
        super(id, "atmosphere_milkyway_nebula", "Milky Way & Nebula Sky", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("nebulaColorA", "Core Glow Color", PinType.COLOR, "vec4(0.32, 0.52, 0.96, 1.0)");
        addInput("nebulaColorB", "Cosmic Dust Accent", PinType.COLOR, "vec4(0.84, 0.34, 0.72, 1.0)");
        addInput("intensity", "Brightness", PinType.FLOAT, "0.95").withRange(0.0f, 3.0f, 0.05f);
        addInput("tiltDeg", "Galactic Tilt (Deg)", PinType.FLOAT, "36.0").withRange(-85.0f, 85.0f, 1.0f);
        addInput("dustDensity", "Dust Rifts", PinType.FLOAT, "0.70").withRange(0.0f, 1.5f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("milkyWayMask", "Galactic Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.CUSTOM_SUN);
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("mwFeetPos"));

        ctx.requireFunction("""
                float mwHash(vec3 p) {
                    p = fract(p * 0.1031);
                    p += dot(p, p.zyx + 31.32);
                    return fract((p.x + p.y) * p.z);
                }
                float mwNoise3(vec3 x) {
                    vec3 i = floor(x);
                    vec3 f = fract(x);
                    vec3 u = f * f * (3.0 - 2.0 * f);
                    return mix(
                        mix(mix(mwHash(i + vec3(0.0, 0.0, 0.0)), mwHash(i + vec3(1.0, 0.0, 0.0)), u.x),
                            mix(mwHash(i + vec3(0.0, 1.0, 0.0)), mwHash(i + vec3(1.0, 1.0, 0.0)), u.x), u.y),
                        mix(mix(mwHash(i + vec3(0.0, 0.0, 1.0)), mwHash(i + vec3(1.0, 0.0, 1.0)), u.x),
                            mix(mwHash(i + vec3(0.0, 1.0, 1.0)), mwHash(i + vec3(1.0, 1.0, 1.0)), u.x), u.y),
                        u.z
                    );
                }
                float mwFbm3(vec3 p) {
                    float s = 0.0, a = 0.5;
                    for (int i = 0; i < 4; i++) {
                        s += mwNoise3(p) * a;
                        p = p * 2.05 + vec3(11.3, 5.7, 17.1);
                        a *= 0.5;
                    }
                    return s;
                }
                vec3 evalMilkyWaySky(vec2 coord, float depth, vec3 colA, vec3 colB, float tiltDeg, float dustStr, out float outMask) {
                    if (!hasSkylight || depth < 0.999995) {
                        outMask = 0.0;
                        return vec3(0.0);
                    }
                    vec3 upW = vec3(0.0, 1.0, 0.0);
                    vec3 dirRaw = mwFeetPos(coord, 0.999);
                    vec3 dirW = (dot(dirRaw, dirRaw) > 1e-6) ? normalize(dirRaw) : upW;
                    if (dirW.y <= -0.02) {
                        outMask = 0.0;
                        return vec3(0.0);
                    }
                    vec3 sunUp = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : upW;
                    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), sunUp) : 0.0;
                    float nightVis = smoothstep(0.04, -0.22, sunElev) * (1.0 - clamp(rainStrength, 0.0, 1.0) * 0.90) * smoothstep(-0.02, 0.25, dirW.y);
                    if (nightVis <= 0.002) {
                        outMask = 0.0;
                        return vec3(0.0);
                    }
                    float rad = tiltDeg * 0.01745329;
                    float cs = cos(rad), sn = sin(rad);
                    vec3 gDir = vec3(dirW.x, dirW.y * cs - dirW.z * sn, dirW.y * sn + dirW.z * cs);
                    float band = exp(-pow(max(abs(gDir.y) * 3.8, 0.0001), 1.6));
                    float coreBulge = exp(-length(vec2(gDir.x - 0.35, gDir.y) * vec2(1.4, 2.8)) * 2.4);
                    float cloudF = mwFbm3(gDir * 3.4);
                    float detailF = mwFbm3(gDir * 8.2 + vec3(4.1, -2.3, 1.7));
                    float dustLane = smoothstep(0.38, 0.68, mwFbm3(gDir * vec3(4.5, 11.0, 4.5))) * clamp(dustStr, 0.0, 1.5);
                    float bandEnergy = clamp((band * 0.72 + coreBulge * 0.45) * (0.45 + cloudF * 0.75 + detailF * 0.35) * (1.0 - dustLane * 0.62), 0.0, 1.2);
                    vec3 neb = mix(colA, colB, clamp(cloudF * 1.15 - 0.15, 0.0, 1.0));
                    vec3 coreWhite = mix(neb, vec3(0.95, 0.94, 1.0), coreBulge * 0.45);
                    outMask = clamp(bandEnergy * nightVis, 0.0, 1.0);
                    return coreWhite * outMask * 0.48;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String colA = ctx.getInputExpression(this, "nebulaColorA");
        String colB = ctx.getInputExpression(this, "nebulaColorB");
        String intensity = ctx.getInputExpression(this, "intensity");
        String tilt = ctx.getInputExpression(this, "tiltDeg");
        String dust = ctx.getInputExpression(this, "dustDensity");

        String idSan = getId().replace("-", "_");
        String vMask = "mw_m_" + idSan;
        String vRgb = "mw_rgb_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalMilkyWaySky(uv, rawDepth, (" + colA + ").rgb, (" + colB + ").rgb, "
                + tilt + ", " + dust + ", " + vMask + ") * max(" + intensity + ", 0.0);");

        ctx.setPinExpression(getId(), "out", "vec4((" + col + ").rgb + " + vRgb + ", (" + col + ").a)");
        ctx.setPinExpression(getId(), "milkyWayMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new MilkyWayNebulaNode(newId);
    }
}
