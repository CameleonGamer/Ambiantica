// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Adds world-anchored rain puddles and wet surface sheen onto open-sky flat ground blocks
 * with animated raindrop ripple rings and Screen-Space Reflections (SSR).
 */
public class RainPuddlesNode extends Node {

    public enum Mode {
        RAIN_AUTO("During Rain (Auto)"),
        ALWAYS("Always Puddles");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Puddle Trigger:", "Change Puddle Mode", "mode", Mode.values(), Mode::getLabel);

    public RainPuddlesNode(String id) {
        super(id, "fx_rain_puddles", "Rain Puddles & Wetness", NodeCategory.WATER);
        setProperty("mode", "RAIN_AUTO");
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("coverage", "Puddle Coverage", PinType.FLOAT, "0.55").withRange(0.0f, 1.0f, 0.02f);
        addInput("reflection", "Reflectivity", PinType.FLOAT, "0.78").withRange(0.0f, 1.0f, 0.02f);
        addInput("rippleSpeed", "Raindrop Ripples", PinType.FLOAT, "1.0").withRange(0.0f, 3.0f, 0.05f);
        addInput("wetDarken", "Wet Darkening", PinType.FLOAT, "0.35").withRange(0.0f, 0.8f, 0.02f);
        addInput("amount", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("puddleMask", "Puddle Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        String raw = getProperty("mode", "RAIN_AUTO");
        for (Mode m : Mode.values()) {
            if (m.name().equalsIgnoreCase(raw)) {
                return m;
            }
        }
        return Mode.RAIN_AUTO;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        NodeGlslUtil.requireGroundMoisture(ctx);
        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("reconstructPuddleFeetPos"));

        String col = ctx.getInputExpression(this, "color");
        String coverage = ctx.getInputExpression(this, "coverage");
        String reflectivity = ctx.getInputExpression(this, "reflection");
        String rippleSpeed = ctx.getInputExpression(this, "rippleSpeed");
        String wetDarken = ctx.getInputExpression(this, "wetDarken");
        String amount = ctx.getInputExpression(this, "amount");
        String rainGate = (getMode() == Mode.RAIN_AUTO) ? "1.0" : "0.0";

        ctx.requireFunction("""
                vec2 puddleHash22(vec2 p) {
                    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
                    p3 += dot(p3, p3.yzx + 33.33);
                    return fract((p3.xx + p3.yz) * p3.zy);
                }
                float puddleNoise(vec2 p) {
                    vec2 i = floor(p);
                    vec2 f = fract(p);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(mix(puddleHash22(i).x, puddleHash22(i + vec2(1.0, 0.0)).x, u.x),
                               mix(puddleHash22(i + vec2(0.0, 1.0)).x, puddleHash22(i + vec2(1.0, 1.0)).x, u.x), u.y);
                }
                float puddleFbm(vec2 p) {
                    float v = 0.0;
                    float a = 0.5;
                    for (int i = 0; i < 3; i++) {
                        v += a * puddleNoise(p);
                        p = p * 2.05 + vec2(17.3, 9.2);
                        a *= 0.5;
                    }
                    return v;
                }
                vec2 evalPuddleRipples(vec2 worldXZ, float t) {
                    vec2 totalN = vec2(0.0);
                    for (int layer = 0; layer < 2; layer++) {
                        vec2 sc = worldXZ * (layer == 0 ? 2.4 : 3.7) + float(layer) * vec2(11.3, 7.1);
                        vec2 cell = floor(sc);
                        vec2 f = fract(sc) - 0.5;
                        vec2 rnd = puddleHash22(cell + float(layer) * 53.0);
                        float phase = fract(t * 0.85 + rnd.x);
                        vec2 center = (rnd - 0.5) * 0.45;
                        vec2 delta = f - center;
                        float dist = length(delta);
                        float ringR = phase * 0.45;
                        float ring = exp(-abs(dist - ringR) * 28.0) * sin((dist - ringR) * 42.0)
                                   * (1.0 - phase) * smoothstep(0.0, 0.12, phase);
                        vec2 dir = dist > 0.001 ? (delta / dist) : vec2(0.0);
                        totalN += dir * ring;
                    }
                    return totalN;
                }
                vec3 evalPuddleSSR(vec2 coord, vec3 viewPos, vec3 reflView, vec3 geomViewN, vec3 skyFallback) {
                    float viewDist = length(viewPos);
                    vec3 marchPos = viewPos + geomViewN * (0.04 + viewDist * 0.003);
                    float stepSize = clamp(viewDist * 0.032, 0.20, 1.6);
                    for (int i = 0; i < 16; i++) {
                        marchPos += reflView * stepSize;
                        if (marchPos.z > -max(near, 0.05) * 1.1) break;
                        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
                        if (abs(proj.w) < 0.0001) break;
                        vec2 testUV = (proj.xy / proj.w) * 0.5 + 0.5;
                        if (testUV.x <= 0.003 || testUV.x >= 0.997 || testUV.y <= 0.003 || testUV.y >= 0.997) break;
                        float sd = texture2D(depthtex0, testUV).r;
                        if (sd < 0.999995) {
                            vec4 sv = gbufferProjectionInverse * vec4(testUV * 2.0 - 1.0, sd * 2.0 - 1.0, 1.0);
                            float sz = abs(sv.w) > 0.0001 ? (sv.z / sv.w) : -far;
                            float diff = sz - marchPos.z;
                            float thick = max(stepSize * 2.0, 0.65 + abs(marchPos.z) * 0.05);
                            bool isHand = (sz > -0.85 && sz > viewPos.z + 0.25);
                            if (!isHand && diff > 0.0 && diff < thick) {
                                vec2 edge = min(testUV, 1.0 - testUV);
                                float fade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                                return mix(skyFallback, texture2D(colortex0, testUV).rgb, fade);
                            }
                        }
                        stepSize *= 1.18;
                    }
                    vec4 skyClip = gbufferProjection * vec4(viewPos + reflView * max(far * 0.45, 96.0), 1.0);
                    if (skyClip.w > 0.001) {
                        vec2 skyUV = (skyClip.xy / skyClip.w) * 0.5 + 0.5;
                        if (skyUV.x > 0.003 && skyUV.x < 0.997 && skyUV.y > 0.003 && skyUV.y < 0.997) {
                            if (texture2D(depthtex0, skyUV).r >= 0.998) {
                                vec2 edge = min(skyUV, 1.0 - skyUV);
                                float skyFade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                                return mix(skyFallback, texture2D(colortex0, skyUV).rgb, skyFade);
                            }
                        }
                    }
                    return skyFallback;
                }
                vec2 evalRainPuddleMasks(vec2 coord, float depth, float coverage, float amount, float rainOnly) {
                    float amt = clamp(amount, 0.0, 1.0);
                    float fill = (rainOnly > 0.5) ? smoothstep(0.0, 0.60, groundMoisture()) : 1.0;
                    float wetTrigger = fill * amt;
                    if (wetTrigger <= 0.002 || depth >= 0.999995) return vec2(0.0);

                    vec4 matData = texture2D(colortex1, coord);
                    float mat = matData.r * 255.0;
                    if (abs(mat - 2.0) < 0.45 || abs(mat - 3.0) < 0.45 || abs(mat - 6.0) < 0.45) return vec2(0.0);

                    vec3 wNorm = texture2D(colortex2, coord).xyz * 2.0 - 1.0;
                    if (dot(wNorm, wNorm) < 0.01) return vec2(0.0);
                    wNorm = normalize(wNorm);

                    float flatTop = smoothstep(0.72, 0.92, wNorm.y);
                    float skyExposed = smoothstep(0.60, 0.92, matData.b);
                    float isFoliage = max(step(abs(mat - 1.0), 0.45), step(abs(mat - 5.0), 0.45));
                    float baseWet = skyExposed * wetTrigger;
                    if (flatTop <= 0.01) return vec2(0.0, baseWet * 0.6);

                    vec3 feetPos = reconstructPuddleFeetPos(coord, depth);
                    vec2 worldXZ = feetPos.xz + cameraPosition.xz;
                    float distFade = 1.0 - smoothstep(42.0, 96.0, length(feetPos));
                    float n = puddleFbm(worldXZ * 0.16);
                    // Puddles shrink toward their deepest point while drying instead of turning transparent
                    float thresh = mix(0.88, mix(0.88, 0.24, clamp(coverage, 0.0, 1.0)), fill);
                    float pool = smoothstep(thresh - 0.05, thresh + 0.05, n)
                               * flatTop * skyExposed * smoothstep(0.0, 0.15, fill) * amt * distFade * (1.0 - isFoliage * 0.85);
                    return vec2(clamp(pool, 0.0, 1.0), clamp(baseWet, 0.0, 1.0));
                }
                vec4 evalRainPuddlesColor(vec2 coord, float depth, vec4 sceneCol, vec2 masks,
                                          float reflectivity, float rippleSpeed, float wetDarken, float rainOnly) {
                    float pool = masks.x;
                    float wet = masks.y;
                    if (pool <= 0.002 && wet <= 0.002) return sceneCol;

                    vec3 darkCol = mix(sceneCol.rgb, sceneCol.rgb * (1.0 - clamp(wetDarken, 0.0, 0.8) * 0.65), wet);
                    if (pool <= 0.002) return vec4(darkCol, sceneCol.a);

                    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
                    vec3 feetPos = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
                    vec2 worldXZ = feetPos.xz + cameraPosition.xz;

                    // Puddles outlive the rain while the ground dries, raindrop rings do not
                    float rippleAmt = (rainOnly > 0.5) ? smoothstep(0.0, 0.3, rainStrength) : 1.0;
                    vec2 ripOff = (rippleSpeed > 0.01) ? evalPuddleRipples(worldXZ, frameTimeCounter * rippleSpeed) * (0.14 * rippleAmt) : vec2(0.0);
                    vec3 puddleN = normalize(vec3(ripOff.x, 1.0, ripOff.y));
                    vec3 vpRaw = mat3(gbufferModelView) * puddleN;
                    vec3 viewPuddleN = (dot(vpRaw, vpRaw) > 1e-6) ? normalize(vpRaw) : vec3(0.0, 1.0, 0.0);
                    vec3 viewDirW = (dot(feetPos, feetPos) > 1e-6) ? normalize(-feetPos) : vec3(0.0, 1.0, 0.0);

                    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
                    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), upV) : 0.5;
                    // Same curve as the vanilla sky brightness, so near puddles match the real sky reflected by far ones at dusk and dawn
                    float dayMix = clamp(sunElev * 2.0 + 0.5, 0.0, 1.0);
                    vec3 skyFallback = mix(vec3(0.010, 0.013, 0.022), vec3(0.45, 0.56, 0.68), dayMix);
                    // The rain sky is dark at night too: a puddle must never outshine the sky it reflects
                    skyFallback = mix(skyFallback, vec3(0.32, 0.37, 0.44) * mix(0.03, 1.0, dayMix), clamp(rainStrength * 0.7, 0.0, 0.7));

                    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
                    vec3 gvnRaw = mat3(gbufferModelView) * vec3(0.0, 1.0, 0.0);
                    vec3 geomViewN = (dot(gvnRaw, gvnRaw) > 1e-6) ? normalize(gvnRaw) : vec3(0.0, 1.0, 0.0);
                    vec3 reflView = reflect(viewDir, viewPuddleN);
                    if (dot(reflView, geomViewN) < 0.02) reflView = reflect(viewDir, geomViewN);
                    vec3 reflDir = (dot(reflView, reflView) > 1e-6) ? normalize(reflView) : geomViewN;
                    vec3 reflRgb = evalPuddleSSR(coord, viewPos, reflDir, geomViewN, skyFallback);

                    float fresnel = pow(clamp(1.0 - max(dot(viewDirW, puddleN), 0.0), 0.0001, 1.0), 3.2);
                    float reflWeight = clamp((0.42 + fresnel * 0.55) * clamp(reflectivity, 0.0, 1.0) * pool, 0.0, 0.92);
                    return vec4(mix(darkCol * mix(1.0, 0.68, pool), reflRgb, reflWeight), sceneCol.a);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varMask = "pud_mask_" + idSan;
        String varOut = "res_pud_" + idSan;

        ctx.addStatement("vec2 " + varMask + "_v = evalRainPuddleMasks(uv, rawDepth, " + coverage + ", " + amount + ", " + rainGate + ");");
        ctx.addStatement("vec4 " + varOut + " = evalRainPuddlesColor(uv, rawDepth, " + col + ", " + varMask + "_v, "
                + reflectivity + ", " + rippleSpeed + ", " + wetDarken + ", " + rainGate + ");");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "puddleMask", varMask + "_v.x");
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        RainPuddlesNode node = new RainPuddlesNode(newId);
        node.setProperty("mode", getProperty("mode", "RAIN_AUTO"));
        return node;
    }
}
