package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Renders 3D animated Minecraft water surfaces with world-anchored ripples,
 * Screen-Space World Reflections (SSR), Schlick Fresnel sky reflections,
 * aquatic tinting, and sun specular glints.
 */
public class WaterSurfaceNode extends Node {

    public WaterSurfaceNode(String id) {
        super(id, "fx_water_surface", "Water 3D Reflections & Waves", NodeCategory.WATER);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("waterTint", "Deep Water Tint", PinType.COLOR, "vec4(0.08, 0.42, 0.62, 1.0)");
        addInput("waveHeight", "Vertex Wave Height", PinType.FLOAT, "0.05").withRange(0.0f, 0.3f, 0.01f);
        addInput("waveSpeed", "Wave Speed", PinType.FLOAT, "1.2").withRange(0.0f, 5.0f, 0.1f);
        addInput("reflectivity", "Reflection Strength", PinType.FLOAT, "0.75").withRange(0.0f, 1.0f, 0.02f);
        addInput("worldReflect", "World SSR Mix", PinType.FLOAT, "0.90").withRange(0.0f, 1.0f, 0.05f);
        addInput("sunGlint", "Sun Glint", PinType.FLOAT, "1.25").withRange(0.0f, 4.0f, 0.1f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("isWater", "Is Water (0/1)", PinType.FLOAT);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.GBUFFERS_WATER);

        String col = ctx.getInputExpression(this, "color");
        String tint = ctx.getInputExpression(this, "waterTint");
        String waveSpd = ctx.getInputExpression(this, "waveSpeed");
        String refl = ctx.getInputExpression(this, "reflectivity");
        String worldRefl = ctx.getInputExpression(this, "worldReflect");
        String glint = ctx.getInputExpression(this, "sunGlint");

        Float constWaveH = ctx.resolveConstantFloat(this, "waveHeight");
        if (constWaveH != null) {
            ctx.setWorldSetting("waterWaveHeight", String.valueOf(Math.max(0.0f, constWaveH)));
        }
        Float constWaveSpd = ctx.resolveConstantFloat(this, "waveSpeed");
        if (constWaveSpd != null) {
            ctx.setWorldSetting("waterWaveSpeed", String.valueOf(Math.max(0.0f, constWaveSpd)));
        }

        ctx.requireFunction("""
                vec3 evalWaterSSR(vec2 coord, vec3 viewPos, vec3 viewWaveN, vec3 geomViewN, vec3 skyFallback) {
                    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
                    vec3 reflView = reflect(viewDir, viewWaveN);
                    if (dot(reflView, geomViewN) < 0.02) {
                        reflView = reflect(viewDir, geomViewN);
                    }
                    reflView = normalize(reflView);

                    float viewDist = length(viewPos);
                    vec3 marchPos = viewPos + geomViewN * (0.06 + viewDist * 0.004);
                    float stepSize = clamp(viewDist * 0.024, 0.24, 2.0);
                    bool hit = false;
                    vec2 hitUV = vec2(0.0);
                    vec3 prevPos = marchPos;

                    for (int i = 0; i < 30; i++) {
                        prevPos = marchPos;
                        marchPos += reflView * stepSize;
                        if (marchPos.z > -max(near, 0.05) * 1.1) break;

                        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
                        if (abs(proj.w) < 0.0001) break;
                        vec3 ndc = proj.xyz / proj.w;
                        vec2 testUV = ndc.xy * 0.5 + 0.5;
                        if (testUV.x <= 0.002 || testUV.x >= 0.998 || testUV.y <= 0.002 || testUV.y >= 0.998) break;

                        float sceneDepth = texture2D(depthtex0, testUV).r;
                        if (sceneDepth < 0.999995) {
                            vec4 sceneViewP = gbufferProjectionInverse * vec4(testUV * 2.0 - 1.0, sceneDepth * 2.0 - 1.0, 1.0);
                            float sceneViewZ = abs(sceneViewP.w) > 0.0001 ? (sceneViewP.z / sceneViewP.w) : -far;
                            float depthDiff = sceneViewZ - marchPos.z;
                            float thickness = max(stepSize * 1.85, 0.75 + abs(marchPos.z) * 0.045);

                            bool isHand = (sceneViewZ > -0.85 && sceneViewZ > viewPos.z + 0.25);
                            if (!isHand && depthDiff > 0.0 && depthDiff < thickness) {
                                float hitMat = texture2D(colortex1, testUV).r * 255.0;
                                if (!(i < 2 && abs(hitMat - 2.0) < 0.45)) {
                                    vec3 lo = prevPos;
                                    vec3 hi = marchPos;
                                    for (int b = 0; b < 5; b++) {
                                        vec3 mid = 0.5 * (lo + hi);
                                        vec4 mp = gbufferProjection * vec4(mid, 1.0);
                                        vec3 mNdc = mp.xyz / max(abs(mp.w), 0.0001);
                                        vec2 mUV = mNdc.xy * 0.5 + 0.5;
                                        float md = texture2D(depthtex0, mUV).r;
                                        vec4 msv = gbufferProjectionInverse * vec4(mUV * 2.0 - 1.0, md * 2.0 - 1.0, 1.0);
                                        float msz = abs(msv.w) > 0.0001 ? (msv.z / msv.w) : -far;
                                        if (msz > mid.z) hi = mid;
                                        else lo = mid;
                                    }
                                    vec4 fp = gbufferProjection * vec4(hi, 1.0);
                                    hitUV = (fp.xyz / max(abs(fp.w), 0.0001)).xy * 0.5 + 0.5;
                                    hit = true;
                                    break;
                                }
                            }
                        }
                        stepSize *= 1.15;
                    }

                    if (hit) {
                        vec2 edge = min(hitUV, 1.0 - hitUV);
                        float edgeFade = clamp(min(edge.x, edge.y) / 0.09, 0.0, 1.0);
                        vec3 ssrCol = texture2D(colortex0, clamp(hitUV, 0.001, 0.999)).rgb;
                        return mix(skyFallback, ssrCol, edgeFade);
                    }

                    vec4 skyClip = gbufferProjection * vec4(viewPos + reflView * max(far * 0.45, 96.0), 1.0);
                    if (skyClip.w > 0.001) {
                        vec2 skyUV = (skyClip.xy / skyClip.w) * 0.5 + 0.5;
                        if (skyUV.x > 0.002 && skyUV.x < 0.998 && skyUV.y > 0.002 && skyUV.y < 0.998) {
                            float skyD = texture2D(depthtex0, skyUV).r;
                            if (skyD >= 0.998) {
                                vec2 edge = min(skyUV, 1.0 - skyUV);
                                float skyFade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                                return mix(skyFallback, texture2D(colortex0, skyUV).rgb, skyFade);
                            }
                        }
                    }
                    return skyFallback;
                }

                vec4 evalRealisticWater(vec2 coord, float depth, vec4 sceneCol, vec4 deepTint, float waveSpeed, float reflStrength, float worldSsrMix, float sunGlint) {
                    if (depth >= 0.999995) return sceneCol;
                    float mat = texture2D(colortex1, coord).r * 255.0;
                    if (abs(mat - 2.0) >= 0.45) return sceneCol;

                    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
                    vec3 feetPos = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
                    vec2 worldXZ = feetPos.xz + cameraPosition.xz;

                    vec3 baseWorldN = texture2D(colortex2, coord).xyz * 2.0 - 1.0;
                    if (dot(baseWorldN, baseWorldN) < 0.01) baseWorldN = vec3(0.0, 1.0, 0.0);
                    baseWorldN = normalize(baseWorldN);

                    float t = frameTimeCounter * waveSpeed;
                    float wx = sin(worldXZ.x * 2.2 + t * 1.9) * cos(worldXZ.y * 1.8 - t * 1.3) * 0.055
                             + cos(worldXZ.x * 5.0 - t * 2.4 + worldXZ.y * 2.1) * 0.024;
                    float wz = cos(worldXZ.y * 2.3 + t * 1.7) * sin(worldXZ.x * 1.9 + t * 1.4) * 0.055
                             + sin(worldXZ.y * 5.2 + t * 2.1 - worldXZ.x * 2.0) * 0.024;
                    vec3 waveRaw = baseWorldN + vec3(wx, 0.0, wz);
                    vec3 waveN = (dot(waveRaw, waveRaw) > 1e-6) ? normalize(waveRaw) : baseWorldN;

                    vec3 viewDirW = (dot(feetPos, feetPos) > 1e-6) ? normalize(-feetPos) : vec3(0.0, 1.0, 0.0);
                    float aboveSurface = smoothstep(-0.05, 0.15, dot(viewDirW, baseWorldN));
                    float fresnel = pow(clamp(1.0 - abs(dot(viewDirW, waveN)), 0.0001, 1.0), 4.0);

                    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
                    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
                    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), upV) : 0.5;
                    float dayMix = clamp(sunElev * 3.0 + 0.15, 0.0, 1.0);
                    vec3 skyFallback = mix(vec3(0.05, 0.09, 0.20), vec3(0.42, 0.72, 0.98), dayMix);

                    vec3 geomViewNraw = mat3(gbufferModelView) * baseWorldN;
                    vec3 geomViewN = (dot(geomViewNraw, geomViewNraw) > 1e-6) ? normalize(geomViewNraw) : vec3(0.0, 0.0, 1.0);
                    vec3 viewWaveNraw = mat3(gbufferModelView) * waveN;
                    vec3 viewWaveN = (dot(viewWaveNraw, viewWaveNraw) > 1e-6) ? normalize(viewWaveNraw) : geomViewN;
                    vec3 reflTarget = skyFallback;
                    if (worldSsrMix > 0.005 && reflStrength > 0.005 && aboveSurface > 0.01) {
                        vec3 worldRefl = evalWaterSSR(coord, viewPos, viewWaveN, geomViewN, skyFallback);
                        reflTarget = mix(skyFallback, worldRefl, clamp(worldSsrMix, 0.0, 1.0) * aboveSurface);
                    }

                    vec3 halfSum = sunDirW + viewDirW;
                    vec3 halfV = (dot(halfSum, halfSum) > 1e-6) ? normalize(halfSum) : waveN;
                    float spec = pow(max(dot(waveN, halfV), 0.0001), 96.0) * sunGlint * max(sunElev, 0.0) * (1.0 - rainStrength * 0.8);

                    vec3 tinted = mix(sceneCol.rgb, sceneCol.rgb * deepTint.rgb * 1.35 + deepTint.rgb * 0.16, 0.50);
                    float reflFactor = clamp(fresnel * reflStrength + 0.12 * reflStrength, 0.0, 0.94);
                    vec3 finalRgb = mix(tinted, reflTarget, reflFactor) + vec3(1.0, 0.95, 0.85) * spec;
                    return vec4(finalRgb, sceneCol.a);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varMask = "wmask_" + idSan;
        String varOut = "res_water_" + idSan;

        ctx.addStatement("float " + varMask + " = step(abs(texture2D(colortex1, uv).r * 255.0 - 2.0), 0.45) * step(rawDepth, 0.999995);");
        ctx.addStatement("vec4 " + varOut + " = evalRealisticWater(uv, rawDepth, " + col + ", " + tint + ", " + waveSpd + ", " + refl + ", " + worldRefl + ", " + glint + ");");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "isWater", varMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new WaterSurfaceNode(newId);
    }
}
