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
                float dimHash21(vec2 p) {
                    p = fract(p * vec2(123.34, 456.21));
                    p += dot(p, p + 45.32);
                    return fract(p.x * p.y);
                }
                float dimNoise(vec2 p) {
                    vec2 i = floor(p);
                    vec2 f = fract(p);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(mix(dimHash21(i), dimHash21(i + vec2(1.0, 0.0)), u.x),
                               mix(dimHash21(i + vec2(0.0, 1.0)), dimHash21(i + vec2(1.0, 1.0)), u.x), u.y);
                }
                vec3 evalDimensionAtmosphere(vec2 coord, float depth, vec3 baseRgb, vec3 netherCol, vec3 endA, vec3 endB,
                                             float netherMix, float endInt, int endMode, out float outMask) {
                    bool isNether = (biome_category == 16);
                    bool isEnd = (biome_category == 8);
                    if (!isNether && !isEnd) {
                        outMask = 0.0;
                        return baseRgb;
                    }
                    vec3 vp = dimViewPos(coord, min(depth, 0.99999));
                    vec3 dirRaw = mat3(gbufferModelViewInverse) * vp;
                    vec3 dirW = (dot(dirRaw, dirRaw) > 1e-6) ? normalize(dirRaw) : vec3(0.0, 1.0, 0.0);
                    float dist = length(vp);
                    if (isNether) {
                        float fog = (depth >= 0.999995) ? 0.85 : (1.0 - exp(-max(dist - 14.0, 0.0) * 0.016));
                        float m = clamp(fog * clamp(netherMix, 0.0, 1.5), 0.0, 0.88);
                        outMask = m;
                        return mix(baseRgb, netherCol, m);
                    }
                    // The End sky & horizon
                    if (depth < 0.999995) {
                        float voidFog = (1.0 - exp(-max(dist - 40.0, 0.0) * 0.008)) * 0.55;
                        outMask = voidFog;
                        return mix(baseRgb, mix(vec3(0.04, 0.02, 0.09), endA, 0.55), voidFog);
                    }
                    float theta = atan(dirW.z, dirW.x);
                    float r = length(dirW.xz) / max(abs(dirW.y) + 0.35, 0.25);
                    float swirl = sin(theta * 3.0 + r * 2.2 - frameTimeCounter * 0.45) * 0.5 + 0.5;
                    float cloud = dimNoise(vec2(theta * 2.0, r * 2.5 - frameTimeCounter * 0.08));
                    vec3 voidBg = mix(vec3(0.02, 0.01, 0.05), endA, clamp(cloud * 0.85, 0.0, 1.0));
                    if (endMode == 0) {
                        float rings = smoothstep(0.35, 0.95, swirl) * exp(-abs(dirW.y - 0.35) * 2.4);
                        voidBg += endB * rings * 0.42;
                    } else if (endMode == 1) {
                        float stars = pow(clamp(dimHash21(floor(dirW.xz * 180.0 + dirW.y * 90.0)), 0.0001, 1.0), 18.0);
                        voidBg += endB * (cloud * 0.45 + stars * 1.8);
                    } else {
                        vec3 bhDir = normalize(vec3(0.45, 0.58, -0.68));
                        float dAng = acos(clamp(dot(dirW, bhDir), -0.99999, 0.99999));
                        float core = smoothstep(0.11, 0.09, dAng);
                        float halo = exp(-abs(dAng - 0.13) * 26.0) * 1.4;
                        voidBg = voidBg * (1.0 - core) + endB * halo;
                    }
                    outMask = 1.0;
                    return mix(baseRgb, voidBg * max(endInt, 0.0), 0.92);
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
