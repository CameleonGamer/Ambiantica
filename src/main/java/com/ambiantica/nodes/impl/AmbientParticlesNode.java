package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Floating 3D depth-occluded ambient particles (fireflies at night, Nether embers, or falling snow motes).
 */
public class AmbientParticlesNode extends Node {

    public enum Mode {
        AUTO_BIOME("Auto (Fireflies / Embers / Snow)", 0),
        FIREFLIES("Night Fireflies", 1),
        SNOWFLAKES("Soft Snow Flakes", 2),
        NETHER_EMBERS("Glowing Embers", 3);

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
        return new SelectorSpec("Particle Type:", "Change Ambient Particles", "mode", vals, labs);
    }

    public AmbientParticlesNode(String id) {
        super(id, "fx_ambient_particles", "Ambient Fireflies & Embers", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("particleColor", "Particle Tint", PinType.COLOR, "vec4(0.75, 1.0, 0.35, 1.0)");
        addInput("density", "Particle Density", PinType.FLOAT, "0.75").withRange(0.0f, 2.0f, 0.05f);
        addInput("size", "Particle Size", PinType.FLOAT, "1.0").withRange(0.2f, 3.0f, 0.05f);
        addInput("speed", "Drift Speed", PinType.FLOAT, "1.0").withRange(0.0f, 4.0f, 0.1f);
        addInput("maxDist", "Max View Distance", PinType.FLOAT, "24.0").withRange(4.0f, 64.0f, 1.0f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("particleMask", "Particle Glow (0..1)", PinType.FLOAT);
        setProperty("mode", "AUTO_BIOME");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "AUTO_BIOME"));
        } catch (IllegalArgumentException e) {
            return Mode.AUTO_BIOME;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform int biome_category;");
        ctx.requireUniform("uniform int biome_precipitation;");
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction(NodeGlslUtil.linearizeDepthFn("partLinDepth"));

        ctx.requireFunction("""
                vec3 partHash32(vec2 p) {
                    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
                    p3 += dot(p3, p3.yxz + 33.33);
                    return fract((p3.xxy + p3.yzz) * p3.zyx);
                }
                vec3 evalAmbientParticles(vec2 coord, float depth, int mode, vec3 customTint,
                                          float dens, float sz, float spd, float maxD, out float outMask) {
                    if (dens <= 0.005) {
                        outMask = 0.0;
                        return vec3(0.0);
                    }
                    int activeType = mode;
                    vec3 tint = customTint;
                    float envGain = 1.0;
                    if (mode == 0) {
                        if (biome_category == 16) {
                            activeType = 3;
                            tint = vec3(1.0, 0.48, 0.12);
                        } else if (biome_precipitation == 2 && rainStrength > 0.05) {
                            activeType = 2;
                            tint = vec3(0.92, 0.96, 1.0);
                            envGain = clamp(rainStrength, 0.0, 1.0);
                        } else {
                            activeType = 1;
                            vec3 sunUp = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
                            float sunEl = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), sunUp) : 0.0;
                            float nightF = hasSkylight ? smoothstep(0.06, -0.18, sunEl) : 0.0;
                            envGain = nightF * (1.0 - rainStrength * 0.85);
                        }
                    }
                    if (envGain <= 0.01) {
                        outMask = 0.0;
                        return vec3(0.0);
                    }
                    float sceneDist = (depth < 0.999995) ? partLinDepth(depth) : max(maxD * 2.0, 64.0);
                    float t = frameTimeCounter * spd;
                    float acc = 0.0;
                    for (int layer = 0; layer < 3; layer++) {
                        float layerDist = mix(4.5, maxD * 0.85, float(layer) * 0.5);
                        if (sceneDist <= layerDist) continue;
                        float scale = (11.0 + float(layer) * 7.0);
                        vec2 drift = (activeType == 2)
                                ? vec2(sin(t * 0.7 + float(layer)) * 0.45, t * (0.9 + float(layer) * 0.25))
                                : ((activeType == 3)
                                    ? vec2(sin(t * 0.9 + float(layer)) * 0.35, -t * (0.75 + float(layer) * 0.2))
                                    : vec2(sin(t * 0.5 + float(layer) * 2.1) * 0.35, cos(t * 0.4 + float(layer)) * 0.25));
                        vec2 st = (coord * vec2(aspectRatio, 1.0)) * scale + cameraPosition.xz * (0.35 / (1.0 + float(layer))) + drift;
                        vec2 cell = floor(st);
                        vec2 f = fract(st) - 0.5;
                        vec3 h = partHash32(cell + float(layer) * 41.0);
                        if (h.z < clamp(0.16 * dens, 0.01, 0.75)) {
                            vec2 off = (h.xy - 0.5) * 0.55 + vec2(sin(t * 1.8 + h.x * 6.28), cos(t * 1.4 + h.y * 6.28)) * 0.14;
                            float d = length(f - off);
                            float rad = clamp(0.11 * sz / (1.0 + float(layer) * 0.35), 0.02, 0.35);
                            float glow = smoothstep(rad, 0.0, d);
                            float blink = (activeType == 1) ? pow(0.5 + 0.5 * sin(t * 2.6 + h.z * 25.0), 2.0) : 1.0;
                            acc += glow * glow * blink;
                        }
                    }
                    outMask = clamp(acc * envGain, 0.0, 1.0);
                    return tint * outMask * ((activeType == 2) ? 0.55 : 0.95);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String pCol = ctx.getInputExpression(this, "particleColor");
        String dens = ctx.getInputExpression(this, "density");
        String sz = ctx.getInputExpression(this, "size");
        String spd = ctx.getInputExpression(this, "speed");
        String maxD = ctx.getInputExpression(this, "maxDist");

        String idSan = getId().replace("-", "_");
        String vMask = "part_m_" + idSan;
        String vRgb = "part_rgb_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalAmbientParticles(uv, rawDepth, " + getMode().getCode() + ", (" + pCol + ").rgb, "
                + dens + ", " + sz + ", " + spd + ", " + maxD + ", " + vMask + ");");

        ctx.setPinExpression(getId(), "out", "vec4((" + col + ").rgb + " + vRgb + ", (" + col + ").a)");
        ctx.setPinExpression(getId(), "particleMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        AmbientParticlesNode node = new AmbientParticlesNode(newId);
        node.setProperty("mode", getProperty("mode", "AUTO_BIOME"));
        return node;
    }
}
