// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Enhances The End sky (cosmic void vortex / nebula / eclipse) and Nether atmosphere
 * (volcanic cavern haze & ember glow) automatically when entering those dimensions.
 */
public class DimensionSkyNode extends Node {

    public enum EndStyle {
        VOID_VORTEX("Cosmic Void Vortex", 0),
        PURPLE_NEBULA("Ender Star Nebula", 1),
        BLACK_HOLE("Void Eclipse Ring", 2);

        private final String label;
        private final int code;

        EndStyle(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        EndStyle[] e = EndStyle.values();
        String[] vals = new String[e.length], labs = new String[e.length];
        for (int i = 0; i < e.length; i++) {
            vals[i] = e[i].name();
            labs[i] = e[i].getLabel();
        }
        return new SelectorSpec("End Sky Style:", "Change End Sky Style", "endStyle", vals, labs);
    }

    public DimensionSkyNode(String id) {
        super(id, "atmosphere_dimension_sky", "Nether & End Atmosphere", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("netherTint", "Nether Heat Haze", PinType.COLOR, "vec4(0.36, 0.08, 0.03, 1.0)");
        addInput("endColorA", "End Nebula A", PinType.COLOR, "vec4(0.18, 0.04, 0.36, 1.0)");
        addInput("endColorB", "End Nebula B", PinType.COLOR, "vec4(0.45, 0.82, 1.0, 1.0)");
        addInput("netherHeat", "Nether Haze Mix", PinType.FLOAT, "0.65").withRange(0.0f, 1.5f, 0.05f);
        addInput("endIntensity", "End Sky Intensity", PinType.FLOAT, "1.10").withRange(0.0f, 2.5f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("dimSkyMask", "Active Dim Mask (0..1)", PinType.FLOAT);
        setProperty("endStyle", "VOID_VORTEX");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public EndStyle getEndStyle() {
        try {
            return EndStyle.valueOf(getProperty("endStyle", "VOID_VORTEX"));
        } catch (IllegalArgumentException e) {
            return EndStyle.VOID_VORTEX;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform int biome_category;");
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("dimViewPos"));

        ctx.requireFunction("""
                // All patterns are functions of the 3D view direction: polar coordinates left a hard seam at +-PI
                float dimHash31(vec3 p) {
                    p = fract(p * 0.1031);
                    p += dot(p, p.zyx + 31.32);
                    return fract((p.x + p.y) * p.z);
                }
                float dimNoise(vec3 p) {
                    vec3 i = floor(p);
                    vec3 f = fract(p);
                    vec3 u = f * f * (3.0 - 2.0 * f);
                    vec2 e = vec2(0.0, 1.0);
                    return mix(mix(mix(dimHash31(i + e.xxx), dimHash31(i + e.yxx), u.x),
                                   mix(dimHash31(i + e.xyx), dimHash31(i + e.yyx), u.x), u.y),
                               mix(mix(dimHash31(i + e.xxy), dimHash31(i + e.yxy), u.x),
                                   mix(dimHash31(i + e.xyy), dimHash31(i + e.yyy), u.x), u.y), u.z);
                }
                float dimFbm(vec3 p) {
                    float sum = 0.0;
                    float amp = 0.5;
                    for (int i = 0; i < 4; i++) {
                        sum += dimNoise(p) * amp;
                        p = p.yzx * 2.03 + vec3(17.1, 9.2, 5.7);
                        amp *= 0.5;
                    }
                    return sum / 0.9375;
                }
                float dimStars(vec3 dir, float scale, float rarity) {
                    vec3 p = dir * scale;
                    vec3 id = floor(p);
                    float h = dimHash31(id + 40.0);
                    if (h < rarity) return 0.0;
                    vec3 jitter = (vec3(dimHash31(id + 71.0), dimHash31(id + 113.0), dimHash31(id + 157.0)) - 0.5) * 0.5;
                    float glow = smoothstep(0.22, 0.0, length(fract(p) - 0.5 - jitter));
                    return glow * glow * (0.7 + 0.3 * sin(frameTimeCounter * 1.7 + h * 900.0));
                }
                vec3 evalEndSky(vec3 dir, vec3 endA, vec3 endB, int endMode) {
                    // Spin around the vertical axis, twisted by elevation: arms wind up towards the zenith
                    float spin = dir.y * 3.2 + frameTimeCounter * 0.025;
                    float cs = cos(spin);
                    float sn = sin(spin);
                    vec3 q = vec3(cs * dir.x - sn * dir.z, dir.y, sn * dir.x + cs * dir.z);
                    vec3 warp = vec3(dimFbm(q * 2.4 + 3.1), dimFbm(q * 2.4 + 11.7), dimFbm(q * 2.4 + 23.5)) - 0.5;
                    float cloud = smoothstep(0.32, 0.78, dimFbm(q * vec3(2.6, 3.8, 2.6) + warp * 1.8));
                    float wisps = smoothstep(0.50, 0.85, dimFbm(q * 5.2 - warp * 2.2));
                    vec3 sky = vec3(0.018, 0.010, 0.045) + endA * (0.18 + cloud * 0.95);
                    sky += dimStars(dir, 70.0, 0.955) * mix(vec3(1.0), endB, 0.5) * 0.9;
                    sky += dimStars(dir, 130.0, 0.965) * vec3(0.55);

                    if (endMode == 0) {
                        // Arms fade at the poles, where the azimuth is undefined
                        float pole = smoothstep(0.02, 0.45, length(dir.xz));
                        float arms = pow(0.5 + 0.5 * sin(atan(q.z, q.x) * 3.0 + warp.x * 5.0), 3.0) * pole;
                        float eye = exp(-(1.0 - clamp(dir.y, 0.0, 1.0)) * 9.0);
                        sky += endB * (arms * (0.12 + cloud * 0.55) * smoothstep(-0.35, 0.35, dir.y) + eye * 0.9);
                        sky += mix(endA, endB, 0.5) * wisps * 0.35;
                    } else if (endMode == 1) {
                        sky += endB * (wisps * 0.60 + cloud * 0.15);
                        sky += vec3(0.75, 0.18, 0.55) * smoothstep(0.55, 0.85, dimFbm(q * 3.1 + 50.0)) * 0.35;
                    } else {
                        vec3 bhDir = normalize(vec3(0.45, 0.58, -0.68));
                        float dAng = acos(clamp(dot(dir, bhDir), -0.99999, 0.99999));
                        vec3 side = normalize(cross(bhDir, vec3(0.0, 1.0, 0.0)));
                        vec3 up = cross(side, bhDir);
                        vec2 disc = vec2(dot(dir, side), dot(dir, up) * 4.5);
                        float ring = exp(-abs(length(disc) - 0.30) * 14.0) * step(0.0, dot(dir, bhDir));
                        float halo = exp(-abs(dAng - 0.125) * 42.0) * 1.6 + exp(-max(dAng - 0.12, 0.0) * 7.0) * 0.35;
                        float core = smoothstep(0.125, 0.105, dAng);
                        sky = sky * (1.0 - core) + endB * halo * (1.0 - core);
                        sky += mix(endB, vec3(1.0, 0.72, 0.42), 0.55) * ring * (0.6 + 0.8 * wisps) * (1.0 - core * step(disc.y, 0.0));
                    }
                    return sky;
                }
                vec3 evalDimensionAtmosphere(vec2 coord, float depth, vec3 baseRgb, vec3 netherCol, vec3 endA, vec3 endB,
                                             float netherMix, float endInt, int endMode, out float outMask) {
                    outMask = 0.0;
                    bool isNether = (biome_category == 16);
                    bool isEnd = (biome_category == 8);
                    if ((!isNether && !isEnd) || depth < 0.563) return baseRgb;

                    bool isSky = depth >= 0.999995;
                    vec3 vp = dimViewPos(coord, isSky ? 0.99 : depth);
                    vec3 dirW = normalize(mat3(gbufferModelViewInverse) * vp);
                    float dist = isSky ? max(far, 64.0) : length(vp);
                    if (isNether) {
                        // Sky and terrain share one fog curve, so the last chunks melt into the background
                        float heat = dimFbm(dirW * 3.0 + vec3(0.0, -frameTimeCounter * 0.06, 0.0));
                        float glow = exp(-abs(dirW.y + 0.08) * 4.0);
                        vec3 haze = netherCol * (0.65 + heat * 0.70) + vec3(1.0, 0.34, 0.08) * glow * heat * heat * 0.38;
                        float fog = 1.0 - exp(-max(dist - 14.0, 0.0) * 0.016);
                        outMask = clamp(fog * clamp(netherMix, 0.0, 1.5), 0.0, 0.92);
                        return mix(baseRgb, haze, outMask);
                    }
                    vec3 sky = evalEndSky(dirW, endA, endB, endMode) * max(endInt, 0.0);
                    float amount = clamp(endInt * 2.0, 0.0, 1.0);
                    if (isSky) {
                        // Full replacement: the vanilla End sky is a textured cube whose edges showed through
                        outMask = amount;
                        return mix(baseRgb, sky, amount);
                    }
                    outMask = (1.0 - exp(-max(dist - 40.0, 0.0) * 0.008)) * 0.55 * amount;
                    return mix(baseRgb, sky * 0.7, outMask);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String nCol = ctx.getInputExpression(this, "netherTint");
        String eA = ctx.getInputExpression(this, "endColorA");
        String eB = ctx.getInputExpression(this, "endColorB");
        String nHeat = ctx.getInputExpression(this, "netherHeat");
        String eInt = ctx.getInputExpression(this, "endIntensity");

        String idSan = getId().replace("-", "_");
        String vMask = "dim_m_" + idSan;
        String vRgb = "dim_rgb_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalDimensionAtmosphere(uv, rawDepth, (" + col + ").rgb, (" + nCol + ").rgb, ("
                + eA + ").rgb, (" + eB + ").rgb, " + nHeat + ", " + eInt + ", " + getEndStyle().getCode() + ", " + vMask + ");");

        ctx.setPinExpression(getId(), "out", "vec4(" + vRgb + ", (" + col + ").a)");
        ctx.setPinExpression(getId(), "dimSkyMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        DimensionSkyNode node = new DimensionSkyNode(newId);
        node.setProperty("endStyle", getProperty("endStyle", "VOID_VORTEX"));
        return node;
    }
}
