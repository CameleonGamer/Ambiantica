package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Real-time Screen-Space Reflections (SSR) using depth raymarching + binary refinement
 * across glossy, wet, metallic, or LabPBR smooth surfaces.
 */
public class RaytracedSSRNode extends Node {

    public enum Mode {
        AUTO_PBR("PBR / Smoothness Auto", 0),
        WET_GROUND("Wet / Shiny Top Faces", 1),
        MIRROR_MASK("Custom Mask Only", 2);

        private final String label;
        private final int code;

        Mode(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Mode[] m = Mode.values();
        String[] vals = new String[m.length], labs = new String[m.length];
        for (int i = 0; i < m.length; i++) {
            vals[i] = m[i].name();
            labs[i] = m[i].getLabel();
        }
        return new SelectorSpec("Reflection Target:", "Change SSR Reflection Mode", "mode", vals, labs);
    }

    public RaytracedSSRNode(String id) {
        super(id, "rt_ssr_reflections", "Raytraced Reflections (SSR)", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("mask", "Reflectivity Mask", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);
        addInput("roughness", "Base Roughness", PinType.FLOAT, "0.18").withRange(0.0f, 0.90f, 0.02f);
        addInput("strength", "Reflection Mix", PinType.FLOAT, "0.75").withRange(0.0f, 1.5f, 0.05f);
        addInput("skyFallback", "Sky Fallback", PinType.FLOAT, "0.55").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("reflection", "Reflection Layer", PinType.COLOR);
        setProperty("mode", "AUTO_PBR");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "AUTO_PBR"));
        } catch (IllegalArgumentException e) {
            return Mode.AUTO_PBR;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.PBR_TEXTURES);
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("ssrViewPos"));

        ctx.requireFunction("""
                vec4 evalGenericSSR(vec2 coord, float depth, int mode, float maskIn, float baseRough, float skyMix) {
                    if (depth >= 0.999995) return vec4(0.0);
                    vec4 matData = texture2D(colortex1, coord);
                    float matId = matData.r * 255.0;
                    // Skip water blocks (already handled by WaterSurfaceNode)
                    if (abs(matId - 2.0) < 0.45) return vec4(0.0);

                    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
                    vec3 vnRaw = mat3(gbufferModelView) * worldN;
                    vec3 viewN = (dot(vnRaw, vnRaw) > 1e-6) ? normalize(vnRaw) : vec3(0.0, 0.0, 1.0);
                    vec4 pbr = texture2D(colortex7, coord);

                    float reflWeight = clamp(maskIn, 0.0, 1.0);
                    float effRough = clamp(baseRough, 0.02, 0.95);
                    if (mode == 0) {
                        bool isIceGlass = abs(matId - 4.0) < 0.45;
                        float smoothVal = max(pbr.r, isIceGlass ? 0.85 : 0.0);
                        reflWeight *= max(smoothVal, step(0.15, pbr.g) * 0.55);
                        effRough = mix(effRough, clamp(1.0 - smoothVal, 0.02, 0.85), step(0.05, smoothVal));
                    } else if (mode == 1) {
                        float upness = smoothstep(0.55, 0.88, worldN.y);
                        float skyExp = smoothstep(0.55, 0.90, matData.b);
                        reflWeight *= upness * skyExp;
                    }
                    if (reflWeight <= 0.01) return vec4(0.0);

                    vec3 viewPos = ssrViewPos(coord, depth);
                    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
                    vec3 rRaw = reflect(viewDir, viewN);
                    vec3 reflDir = (dot(rRaw, rRaw) > 1e-6) ? normalize(rRaw) : viewN;
                    if (dot(reflDir, viewN) < 0.02) return vec4(0.0);

                    float viewDist = length(viewPos);
                    float jitter = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
                    vec3 marchPos = viewPos + viewN * (0.04 + viewDist * 0.003);
                    float stepLen = clamp(viewDist * 0.032, 0.20, 1.8);
                    bool hit = false;
                    vec2 hitUV = vec2(0.0);
                    vec3 prevPos = marchPos;

                    for (int i = 0; i < 24; i++) {
                        prevPos = marchPos;
                        marchPos += reflDir * stepLen * (1.0 + float(i) * 0.06 + jitter * effRough * 0.35);
                        if (marchPos.z > -max(near, 0.05)) break;

                        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
                        if (abs(proj.w) < 0.0001) break;
                        vec2 testUV = (proj.xy / proj.w) * 0.5 + 0.5;
                        if (testUV.x <= 0.003 || testUV.x >= 0.997 || testUV.y <= 0.003 || testUV.y >= 0.997) break;

                        float sDepth = texture2D(depthtex0, testUV).r;
                        if (sDepth < 0.999995) {
                            vec3 sPos = ssrViewPos(testUV, sDepth);
                            float diffZ = sPos.z - marchPos.z;
                            float thick = max(stepLen * 2.0, 0.55 + viewDist * 0.04);
                            if (diffZ > 0.0 && diffZ < thick) {
                                vec3 lo = prevPos;
                                vec3 hi = marchPos;
                                for (int b = 0; b < 4; b++) {
                                    vec3 mid = 0.5 * (lo + hi);
                                    vec4 mp = gbufferProjection * vec4(mid, 1.0);
                                    vec2 muv = (mp.xy / max(abs(mp.w), 0.0001)) * 0.5 + 0.5;
                                    float md = texture2D(depthtex0, muv).r;
                                    vec3 ms = ssrViewPos(muv, md);
                                    if (md < 0.999995 && (ms.z - mid.z) > 0.0) { hi = mid; hitUV = muv; }
                                    else lo = mid;
                                }
                                hit = (hitUV.x > 0.003 && hitUV.x < 0.997 && hitUV.y > 0.003 && hitUV.y < 0.997);
                                break;
                            }
                        }
                    }

                    float fresnel = clamp(0.05 + 0.95 * pow(clamp(1.0 - max(dot(viewN, -viewDir), 0.0), 0.0001, 1.0), 4.0), 0.0, 1.0);
                    vec3 wReflRaw = mat3(gbufferModelViewInverse) * reflDir;
                    vec3 wRefl = (dot(wReflRaw, wReflRaw) > 1e-6) ? normalize(wReflRaw) : vec3(0.0, 1.0, 0.0);
                    vec3 skyCol = mix(vec3(0.45, 0.65, 0.92), vec3(0.14, 0.34, 0.72), clamp(wRefl.y, 0.0, 1.0));
                    vec3 reflRgb = skyCol * skyMix * matData.b;
                    float alpha = fresnel * reflWeight * skyMix * matData.b;
                    if (hit) {
                        vec2 edgeFadeV = smoothstep(0.0, 0.08, hitUV) * (1.0 - smoothstep(0.92, 1.0, hitUV));
                        float edgeFade = edgeFadeV.x * edgeFadeV.y;
                        vec3 sceneHit = texture2D(colortex0, hitUV).rgb;
                        reflRgb = mix(reflRgb, sceneHit, edgeFade);
                        alpha = max(alpha, fresnel * reflWeight * edgeFade);
                    }
                    return vec4(reflRgb, clamp(alpha * (1.0 - effRough * 0.65), 0.0, 0.95));
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String mask = ctx.getInputExpression(this, "mask");
        String rough = ctx.getInputExpression(this, "roughness");
        String strength = ctx.getInputExpression(this, "strength");
        String skyFallback = ctx.getInputExpression(this, "skyFallback");

        String idSan = getId().replace("-", "_");
        String vRef = "ssr_" + idSan;
        String vOut = "res_ssr_" + idSan;

        ctx.addStatement("vec4 " + vRef + " = evalGenericSSR(uv, rawDepth, " + getMode().getCode() + ", "
                + mask + ", " + rough + ", " + skyFallback + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRef + ".rgb, clamp("
                + vRef + ".a * " + strength + ", 0.0, 0.95)), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "reflection", "vec4(" + vRef + ".rgb * " + vRef + ".a, 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        RaytracedSSRNode node = new RaytracedSSRNode(newId);
        node.setProperty("mode", getProperty("mode", "AUTO_PBR"));
        return node;
    }
}
