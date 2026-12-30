// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.Locale;

/**
 * 3D Volumetric Godrays (light shafts) using shadow-map raymarching through water and air
 * with interleaved gradient noise dithering and animated underwater wave streaks.
 */
public class GodraysNode extends Node {

    public enum Mode {
        UNDERWATER("Underwater Only"),
        ALWAYS("Sun + Underwater");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Godrays Mode:", "Change Godrays Mode", "mode", Mode.values(), Mode::getLabel);

    public GodraysNode(String id) {
        super(id, "fx_godrays", "Volumetric Godrays", NodeCategory.WATER);
        setProperty("mode", "UNDERWATER");

        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("rayColor", "Ray Tint", PinType.COLOR, "vec4(0.45, 0.88, 1.0, 1.0)");
        addInput("intensity", "Intensity", PinType.FLOAT, "0.85").withRange(0.0f, 3.0f, 0.05f);
        addInput("maxDistance", "Max Distance (M)", PinType.FLOAT, "42.0").withRange(8.0f, 96.0f, 2.0f);
        addInput("waveStrength", "Streak Shimmer", PinType.FLOAT, "0.55").withRange(0.0f, 1.5f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("rayFactor", "Godray Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        String raw = getProperty("mode", "UNDERWATER");
        try {
            return Mode.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Mode.UNDERWATER;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.SHADOW_MAP);
        ctx.requireUniform("uniform sampler2D shadowtex1;");
        ctx.requireUniform("uniform vec3 shadowLightPosition;");
        ctx.requireUniform("uniform mat4 shadowProjection;");
        ctx.requireUniform("uniform mat4 shadowModelView;");
        ctx.requireUniform("uniform int isEyeInWater;");

        String col = ctx.getInputExpression(this, "color");
        String rayCol = ctx.getInputExpression(this, "rayColor");
        String intensity = ctx.getInputExpression(this, "intensity");
        String maxDist = ctx.getInputExpression(this, "maxDistance");
        String waveStr = ctx.getInputExpression(this, "waveStrength");
        String uwOnlyFlag = (getMode() == Mode.UNDERWATER) ? "1.0" : "0.0";

        ctx.requireFunction("""
                float evalVolumetricGodrays(vec2 coord, float rawD, float maxDist, float waveStr, float underwaterOnly) {
                    if (underwaterOnly > 0.5 && isEyeInWater != 1) return 0.0;

                    vec3 sunDirV = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(sunPosition) : vec3(0.0, 1.0, 0.0);
                    vec3 upDirV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
                    float sunElev = dot(sunDirV, upDirV);
                    float dayFactor = smoothstep(-0.08, 0.18, sunElev) * (1.0 - rainStrength * 0.72);
                    if (dayFactor <= 0.001) return 0.0;

                    float clampedD = min(rawD, 0.99999);
                    vec4 clip = vec4(coord * 2.0 - 1.0, clampedD * 2.0 - 1.0, 1.0);
                    vec4 viewP = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(viewP.w) > 0.0001 ? (viewP.xyz / viewP.w) : vec3(0.0, 0.0, -maxDist);
                    float lenV = length(viewPos);
                    vec3 viewDir = (lenV > 0.0001) ? (viewPos / lenV) : vec3(0.0, 0.0, -1.0);
                    float effMax = max(maxDist, 4.0);
                    float rayLen = (rawD >= 0.999995) ? effMax : min(lenV, effMax);
                    if (rayLen <= 0.05) return 0.0;

                    vec3 feetStart = (gbufferModelViewInverse * vec4(0.0, 0.0, 0.0, 1.0)).xyz;
                    vec3 feetEnd = (gbufferModelViewInverse * vec4(viewDir * rayLen, 1.0)).xyz;

                    vec4 sClip0 = shadowProjection * (shadowModelView * vec4(feetStart, 1.0));
                    vec4 sClip1 = shadowProjection * (shadowModelView * vec4(feetEnd, 1.0));
                    vec3 sNdc0 = abs(sClip0.w) > 0.0001 ? (sClip0.xyz / sClip0.w) : vec3(0.0);
                    vec3 sNdc1 = abs(sClip1.w) > 0.0001 ? (sClip1.xyz / sClip1.w) : vec3(0.0);

                    vec3 rawSunW = mat3(gbufferModelViewInverse) * sunDirV;
                    vec3 sunDirW = (dot(rawSunW, rawSunW) > 0.0001) ? normalize(rawSunW) : vec3(0.0, 1.0, 0.0);
                    vec2 sunSlope = sunDirW.xz / max(abs(sunDirW.y), 0.25);

                    vec2 px = coord * vec2(max(viewWidth, 1.0), max(viewHeight, 1.0));
                    float dither = fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715))));

                    const int GR_STEPS = 14;
                    float accum = 0.0;
                    float wSum = 0.0;
                    float ws = clamp(waveStr, 0.0, 1.5);
                    float tTime = frameTimeCounter;

                    for (int i = 0; i < GR_STEPS; i++) {
                        float t = (float(i) + dither) / float(GR_STEPS);
                        vec3 sNdc = mix(sNdc0, sNdc1, t);
                        sNdc.xy /= mix(1.0, max(length(sNdc.xy), 0.0001), 0.85);
                        vec3 sCoord = sNdc * 0.5 + 0.5;
                        float stepDist = t * rayLen;
                        float distAtten = exp(-stepDist * 0.022);
                        wSum += distAtten;

                        if (sCoord.x > 0.001 && sCoord.x < 0.999 && sCoord.y > 0.001 && sCoord.y < 0.999 && sCoord.z < 1.0) {
                            float sd = texture2D(shadowtex1, sCoord.xy).r;
                            float lit = step(sCoord.z - 0.0011, sd);
                            if (lit > 0.5) {
                                float streak = 1.0;
                                if (ws > 0.005) {
                                    vec3 sampleFeet = mix(feetStart, feetEnd, t);
                                    vec2 rayXZ = sampleFeet.xz + cameraPosition.xz - sunSlope * sampleFeet.y;
                                    float rip = 0.5 + 0.5 * sin(rayXZ.x * 1.15 + tTime * 1.35 + sin(rayXZ.y * 0.90 - tTime * 0.95))
                                                          * cos(rayXZ.y * 1.25 - tTime * 1.15);
                                    float waveBlend = clamp(ws, 0.0, 1.0) + max(0.0, ws - 1.0) * 0.4;
                                    streak = mix(1.0, mix(0.32, 1.72, rip), clamp(waveBlend, 0.0, 1.25));
                                }
                                accum += lit * distAtten * streak;
                            }
                        }
                    }

                    float shaftNorm = (wSum > 0.0001) ? (accum / wSum) : 0.0;
                    float depthBuild = smoothstep(0.5, max(effMax * 0.42, 4.0), rayLen);
                    float sunAlign = pow(max(dot(viewDir, sunDirV), 0.0001), 4.0);
                    float phase = 0.42 + 0.58 * sunAlign;
                    return clamp(shaftNorm * depthBuild * dayFactor * phase, 0.0, 1.25);
                }
                """);

        String idSan = getId().replaceAll("[^A-Za-z0-9_]", "_");
        String varMask = "gr_" + idSan;
        String varOut = "res_gr_" + idSan;

        ctx.addStatement("float " + varMask + " = evalVolumetricGodrays(uv, rawDepth, " + maxDist + ", " + waveStr + ", " + uwOnlyFlag + ");");
        ctx.addStatement("vec4 " + varOut + " = vec4((" + col + ").rgb + (" + rayCol + ").rgb * (" + varMask + " * max(" + intensity + ", 0.0)), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "rayFactor", varMask);
    }

    @Override
    public Node cloneNode(String newId) {
        GodraysNode node = new GodraysNode(newId);
        node.setProperty("mode", getProperty("mode", "UNDERWATER"));
        return node;
    }
}
