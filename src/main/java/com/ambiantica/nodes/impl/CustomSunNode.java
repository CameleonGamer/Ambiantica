package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Replaces Minecraft's default square sun (and optionally moon) with customizable procedural solar discs,
 * corona, eclipse, twin sci-fi suns, or crisp stylized suns, plus sunPathRotation orbit tilt.
 */
public class CustomSunNode extends Node {

    public enum Style {
        REALISTIC_DISC("Realistic Soft Disc", 0),
        CINEMATIC_CORONA("Cinematic Corona", 1),
        ECLIPSE("Solar Eclipse", 2),
        BINARY_SUNS("Twin Binary Suns", 3),
        STYLIZED_CRISP("Crisp Stylized Sun", 4);

        private final String label;
        private final int code;

        Style(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Style[] s = Style.values();
        String[] vals = new String[s.length], labs = new String[s.length];
        for (int i = 0; i < s.length; i++) {
            vals[i] = s[i].name();
            labs[i] = s[i].getLabel();
        }
        return new SelectorSpec("Sun Style:", "Change Sun Style", "style", vals, labs);
    }

    public CustomSunNode(String id) {
        super(id, "atmosphere_custom_sun", "Custom Sun & Orbit", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("sunCoreColor", "Sun Core Color", PinType.COLOR, "vec4(1.0, 0.96, 0.84, 1.0)");
        addInput("sunHaloColor", "Corona / Halo Color", PinType.COLOR, "vec4(1.0, 0.56, 0.22, 1.0)");
        addInput("sunSize", "Sun Size", PinType.FLOAT, "1.0").withRange(0.2f, 4.0f, 0.05f);
        addInput("intensity", "Brightness", PinType.FLOAT, "1.65").withRange(0.2f, 5.0f, 0.05f);
        addInput("orbitTilt", "Orbit Tilt (Deg)", PinType.FLOAT, "-32.0").withRange(-85.0f, 85.0f, 1.0f);
        addInput("moonTint", "Custom Moon Color", PinType.COLOR, "vec4(0.76, 0.86, 1.0, 1.0)");
        addInput("replaceMoon", "Replace Moon (0/1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 1.0f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("sunMask", "Sun Mask (0..1)", PinType.FLOAT);
        setProperty("style", "CINEMATIC_CORONA");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Style getStyle() {
        try {
            return Style.valueOf(getProperty("style", "CINEMATIC_CORONA"));
        } catch (IllegalArgumentException e) {
            return Style.CINEMATIC_CORONA;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.CUSTOM_SUN);
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireUniform("uniform int moonPhase;");

        Float repMoon = ctx.resolveConstantFloat(this, "replaceMoon");
        if (repMoon == null || repMoon >= 0.5f) {
            ctx.requireFeature(ShaderFeature.CUSTOM_MOON);
        }
        Float tilt = ctx.resolveConstantFloat(this, "orbitTilt");
        if (tilt != null) {
            ctx.setWorldSetting("sunPathRotation", String.format(java.util.Locale.US, "%.2f", tilt));
        }

        ctx.requireFunction("""
                void buildSunFrameW(vec3 dirW, out vec3 rightW, out vec3 upW) {
                    vec3 ref = (abs(dirW.y) < 0.92) ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
                    vec3 rRaw = cross(ref, dirW);
                    rightW = (dot(rRaw, rRaw) > 1e-6) ? normalize(rRaw) : vec3(1.0, 0.0, 0.0);
                    upW = normalize(cross(dirW, rightW));
                }
                vec3 renderProceduralSunMoon(vec2 coord, float depth, int style, vec3 coreCol, vec3 haloCol, vec3 moonCol,
                                             float size, float brightness, float customMoonFlag,
                                             out float outSunMask, out float outOcc) {
                    outSunMask = 0.0;
                    outOcc = 0.0;
                    if (depth < 0.999995 || !hasSkylight) return vec3(0.0);

                    vec4 clip = vec4(coord * 2.0 - 1.0, 1.0, 1.0);
                    vec4 viewH = gbufferProjectionInverse * clip;
                    vec3 viewRaw = abs(viewH.w) > 0.0001 ? (viewH.xyz / viewH.w) : vec3(0.0, 0.0, -1.0);
                    vec3 vDirRaw = mat3(gbufferModelViewInverse) * viewRaw;
                    vec3 vDirW = (dot(vDirRaw, vDirRaw) > 1e-6) ? normalize(vDirRaw) : vec3(0.0, 0.0, -1.0);
                    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
                            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
                    vec3 moonDirW = (dot(moonPosition, moonPosition) > 0.0001)
                            ? normalize(mat3(gbufferModelViewInverse) * moonPosition) : -sunDirW;

                    float weatherFade = 1.0 - smoothstep(0.05, 0.85, rainStrength) * 0.92;
                    float horizonVis = smoothstep(-0.10, 0.14, vDirW.y);
                    float ang = acos(clamp(dot(vDirW, sunDirW), -1.0, 1.0));
                    float r = max(0.012, 0.042 * clamp(size, 0.15, 5.0));

                    float sunVis = smoothstep(-0.15, 0.08, sunDirW.y);
                    vec3 skyContrib = vec3(0.0);
                    float discMask = 0.0;

                    if (sunVis > 0.001) {
                        vec3 sRight, sUp;
                        buildSunFrameW(sunDirW, sRight, sUp);
                        if (style == 0) {
                            float disc = 1.0 - smoothstep(r * 0.78, r * 1.10, ang);
                            float limb = pow(clamp(1.0 - ang / (r * 1.15), 0.0001, 1.0), 0.45);
                            float bloomHalo = exp(-ang / max(r * 4.2, 0.04)) * 0.48;
                            discMask = disc;
                            skyContrib = (coreCol * disc * (0.95 + 0.85 * limb) + haloCol * bloomHalo) * brightness;
                        } else if (style == 1) {
                            float disc = 1.0 - smoothstep(r * 0.82, r * 1.08, ang);
                            float limb = pow(clamp(1.0 - ang / (r * 1.12), 0.0001, 1.0), 0.42);
                            float corona = exp(-ang / max(r * 3.0, 0.03)) * 0.82 + exp(-ang / max(r * 8.5, 0.08)) * 0.25;
                            float rayAng = atan(dot(vDirW, sUp), dot(vDirW, sRight));
                            float rays = pow(0.5 + 0.5 * cos(rayAng * 6.0 + frameTimeCounter * 0.12), 4.0)
                                    * exp(-ang / max(r * 5.0, 0.05)) * 0.42;
                            discMask = disc;
                            skyContrib = (coreCol * disc * (1.0 + 0.95 * limb) + haloCol * (corona + rays)) * brightness;
                        } else if (style == 2) {
                            float innerOcc = 1.0 - smoothstep(r * 0.78, r * 0.94, ang);
                            float outerRim = smoothstep(r * 0.78, r * 0.98, ang) * (1.0 - smoothstep(r * 0.98, r * 1.35, ang));
                            float corona = exp(-abs(ang - r * 0.96) / max(r * 2.2, 0.02)) * 0.92;
                            discMask = outerRim;
                            outOcc = innerOcc * sunVis * weatherFade * horizonVis * 0.90;
                            skyContrib = (coreCol * outerRim * 1.85 + haloCol * corona * (1.0 - innerOcc * 0.75)) * brightness;
                        } else if (style == 3) {
                            vec3 sun2Dir = normalize(sunDirW + sRight * 0.13 + sUp * 0.07);
                            float ang2 = acos(clamp(dot(vDirW, sun2Dir), -1.0, 1.0));
                            float d1 = 1.0 - smoothstep(r * 0.82, r * 1.06, ang);
                            float d2 = 1.0 - smoothstep(r * 0.46, r * 0.64, ang2);
                            float h1 = exp(-ang / max(r * 3.8, 0.04)) * 0.55;
                            float h2 = exp(-ang2 / max(r * 2.8, 0.03)) * 0.45;
                            discMask = max(d1, d2);
                            skyContrib = (coreCol * (d1 * 1.65 + h1) + mix(haloCol, vec3(0.45, 0.85, 1.0), 0.55) * (d2 * 1.75 + h2)) * brightness;
                        } else {
                            float front = step(0.0, dot(vDirW, sunDirW));
                            float sqDist = max(abs(dot(vDirW, sRight)), abs(dot(vDirW, sUp)));
                            float sq = (1.0 - smoothstep(r * 0.85, r * 1.02, sqDist)) * front;
                            float softGlow = exp(-ang / max(r * 3.5, 0.04)) * 0.45;
                            discMask = sq;
                            skyContrib = (coreCol * sq * 1.75 + haloCol * softGlow) * brightness;
                        }
                        skyContrib *= sunVis;
                        outSunMask = discMask * sunVis * weatherFade * horizonVis;
                    }

                    if (customMoonFlag >= 0.5) {
                        float mVis = smoothstep(-0.12, 0.10, moonDirW.y);
                        if (mVis > 0.001) {
                            float mAng = acos(clamp(dot(vDirW, moonDirW), -1.0, 1.0));
                            float mr = r * 0.72;
                            float mDisc = 1.0 - smoothstep(mr * 0.86, mr * 1.04, mAng);
                            vec3 mRight, mUp;
                            buildSunFrameW(moonDirW, mRight, mUp);
                            vec2 mLocal = vec2(dot(vDirW, mRight), dot(vDirW, mUp)) / max(mr, 0.001);
                            float sphZ = sqrt(max(1.0 - clamp(dot(mLocal, mLocal), 0.0, 1.0), 0.0));
                            vec3 sphN = normalize(vec3(mLocal, sphZ));
                            float phaseAng = float(moonPhase) * 0.78539816;
                            vec3 phaseL = normalize(vec3(sin(phaseAng), 0.12, cos(phaseAng)));
                            float phaseLit = smoothstep(-0.12, 0.22, dot(sphN, phaseL));
                            float mare = 0.88 + 0.12 * sin(mLocal.x * 5.2 + mLocal.y * 3.7);
                            float mHalo = exp(-mAng / max(mr * 4.5, 0.03)) * 0.28 * (0.35 + 0.65 * phaseLit);
                            skyContrib += moonCol * (mDisc * mix(0.08, 1.15 * mare, phaseLit) + mHalo) * mVis;
                        }
                    }

                    return skyContrib * weatherFade * horizonVis;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String coreCol = ctx.getInputExpression(this, "sunCoreColor");
        String haloCol = ctx.getInputExpression(this, "sunHaloColor");
        String size = ctx.getInputExpression(this, "sunSize");
        String brightness = ctx.getInputExpression(this, "intensity");
        String moonTint = ctx.getInputExpression(this, "moonTint");
        String repMoonExpr = ctx.getInputExpression(this, "replaceMoon");

        String idSan = getId().replace("-", "_");
        String vMask = "sunm_" + idSan;
        String vOcc = "sunocc_" + idSan;
        String vAdd = "sunc_" + idSan;
        String vOut = "res_sun_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("float " + vOcc + " = 0.0;");
        ctx.addStatement("vec3 " + vAdd + " = renderProceduralSunMoon(uv, rawDepth, " + getStyle().getCode() + ", (" + coreCol + ").rgb, ("
                + haloCol + ").rgb, (" + moonTint + ").rgb, " + size + ", " + brightness + ", " + repMoonExpr + ", " + vMask + ", " + vOcc + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4((" + col + ").rgb * (1.0 - " + vOcc + ") + " + vAdd + ", (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "sunMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        CustomSunNode node = new CustomSunNode(newId);
        node.setProperty("style", getProperty("style", "CINEMATIC_CORONA"));
        return node;
    }
}
