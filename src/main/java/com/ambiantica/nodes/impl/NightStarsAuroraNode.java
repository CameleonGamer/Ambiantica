package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Adds twinkling procedural starfields, subtle Milky Way band, and flowing animated Aurora Borealis
 * ribbons across the night sky without affecting foreground terrain.
 */
public class NightStarsAuroraNode extends Node {

    public NightStarsAuroraNode(String id) {
        super(id, "atmosphere_stars_aurora", "Night Stars & Aurora", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("starDensity", "Star Density", PinType.FLOAT, "1.0").withRange(0.0f, 2.5f, 0.05f);
        addInput("twinkleSpeed", "Twinkle Speed", PinType.FLOAT, "1.2").withRange(0.0f, 4.0f, 0.1f);
        addInput("auroraIntensity", "Aurora Strength", PinType.FLOAT, "0.75").withRange(0.0f, 2.5f, 0.05f);
        addInput("auroraColorA", "Aurora Green/Cyan", PinType.COLOR, "vec4(0.14, 0.95, 0.56, 1.0)");
        addInput("auroraColorB", "Aurora Violet", PinType.COLOR, "vec4(0.55, 0.24, 0.95, 1.0)");

        addOutput("out", "Result", PinType.COLOR);
        addOutput("nightSkyMask", "Stars + Aurora Mask", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction("""
                vec3 skyHash33(vec3 p) {
                    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
                    p += dot(p, p.yxz + 33.33);
                    return fract((p.xxy + p.yxx) * p.zyx);
                }
                float auroraWave(vec2 p) {
                    return sin(p.x * 1.4 + sin(p.y * 0.9)) * cos(p.y * 1.2 + cos(p.x * 0.7));
                }
                vec3 evalStarsAndAurora(vec2 coord, float depth, float density, float twinkle,
                                        float auroraStr, vec3 colA, vec3 colB, out float outMask) {
                    outMask = 0.0;
                    if (depth < 0.999995 || !hasSkylight) return vec3(0.0);

                    vec4 clip = vec4(coord * 2.0 - 1.0, 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 vPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
                    vec3 worldRaw = mat3(gbufferModelViewInverse) * vPos;
                    vec3 worldDir = (dot(worldRaw, worldRaw) > 1e-6) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
                    float horizonVis = smoothstep(0.02, 0.26, worldDir.y);
                    if (horizonVis <= 0.001) return vec3(0.0);

                    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
                            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
                    float sunElev = sunDirW.y;
                    float nightWeight = clamp((-sunElev - 0.02) * 5.0, 0.0, 1.0) * (1.0 - smoothstep(0.05, 0.85, rainStrength) * 0.95);
                    if (nightWeight <= 0.001) return vec3(0.0);

                    vec3 cellPos = floor(worldDir * 190.0);
                    vec3 h = skyHash33(cellPos);
                    float starProb = step(max(0.996 - density * 0.012, 0.92), h.x);
                    vec3 cellFrac = fract(worldDir * 190.0) - (0.3 + h.yzx * 0.4);
                    float starShape = smoothstep(0.28, 0.02, length(cellFrac)) * starProb;
                    float tw = 0.65 + 0.35 * sin(frameTimeCounter * twinkle * (1.5 + h.z * 3.0) + h.y * 6.28318);
                    vec3 starCol = mix(vec3(0.75, 0.86, 1.0), vec3(1.0, 0.90, 0.72), h.y) * (starShape * tw * 1.45);

                    vec3 aurRgb = vec3(0.0);
                    if (auroraStr > 0.001) {
                        vec2 skyUV = (worldDir.xz / max(worldDir.y + 0.18, 0.12)) * 1.15;
                        float t = frameTimeCounter * 0.22;
                        float band1 = auroraWave(skyUV + vec2(t * 0.45, -t * 0.28));
                        float band2 = auroraWave(skyUV * 1.85 - vec2(t * 0.35, t * 0.52));
                        float curtain = smoothstep(0.18, 0.92, 0.55 + 0.35 * band1 + 0.25 * band2);
                        float heightMix = clamp(worldDir.y * 1.6, 0.0, 1.0);
                        vec3 aurTint = mix(colA, colB, heightMix * (0.5 + 0.5 * band2));
                        float altitudeFade = smoothstep(0.04, 0.25, worldDir.y) * smoothstep(0.98, 0.35, worldDir.y);
                        aurRgb = aurTint * (curtain * altitudeFade * auroraStr * 0.65);
                    }

                    vec3 total = (starCol + aurRgb) * (nightWeight * horizonVis);
                    outMask = clamp(dot(total, vec3(0.333)), 0.0, 1.0);
                    return total;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String dens = ctx.getInputExpression(this, "starDensity");
        String twk = ctx.getInputExpression(this, "twinkleSpeed");
        String aur = ctx.getInputExpression(this, "auroraIntensity");
        String colA = ctx.getInputExpression(this, "auroraColorA");
        String colB = ctx.getInputExpression(this, "auroraColorB");

        String idSan = getId().replace("-", "_");
        String vMask = "aur_m_" + idSan;
        String vAdd = "aur_rgb_" + idSan;
        String vOut = "res_aur_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vAdd + " = evalStarsAndAurora(uv, rawDepth, " + dens + ", " + twk + ", "
                + aur + ", (" + colA + ").rgb, (" + colB + ").rgb, " + vMask + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4((" + col + ").rgb + " + vAdd + ", (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "nightSkyMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new NightStarsAuroraNode(newId);
    }
}
