// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Floating world-anchored, depth-occluded ambient particles (fireflies at night, Nether embers, or falling snow motes).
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
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("partViewPos"));

        ctx.requireFunction("""
                vec3 partHash33(vec3 p) {
                    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
                    p += dot(p, p.yxz + 33.33);
                    return fract((p.xxy + p.yxx) * p.zyx);
                }
                vec3 evalAmbientParticles(vec2 coord, float depth, int mode, vec3 customTint,
                                          float dens, float sz, float spd, float maxD, out float outMask) {
                    if (dens <= 0.005 || depth < 0.563) {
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
                    // Particles live in a 3-block world grid walked along the view ray (3D DDA): screen-space cells
                    // followed the camera, world cells have true parallax and occlusion.
                    vec3 vp = partViewPos(coord, min(depth, 0.99));
                    vec3 rd = normalize(mat3(gbufferModelViewInverse) * vp);
                    float sceneDist = (depth < 0.999995) ? length(partViewPos(coord, depth)) : 1.0e5;
                    float t = frameTimeCounter * spd;
                    float flow = (activeType == 2) ? (t * 0.9) : ((activeType == 3) ? (-t * 0.75) : 0.0);
                    const float CELL = 3.0;
                    vec3 ro = (cameraPosition + vec3(0.0, flow, 0.0)) / CELL;
                    vec3 safeRd = vec3(abs(rd.x) < 1e-5 ? 1e-5 : rd.x, abs(rd.y) < 1e-5 ? 1e-5 : rd.y, abs(rd.z) < 1e-5 ? 1e-5 : rd.z);
                    vec3 cell = floor(ro);
                    vec3 stepDir = sign(safeRd);
                    vec3 tDelta = abs(1.0 / safeRd);
                    vec3 tNext = (cell + max(stepDir, 0.0) - ro) / safeRd;
                    float limit = min(sceneDist, maxD) / CELL;
                    float prob = clamp(0.16 * dens, 0.01, 0.75);
                    float acc = 0.0;
                    float tEnter = 0.0;
                    for (int i = 0; i < 48; i++) {
                        if (tEnter > limit) break;
                        vec3 h = partHash33(cell);
                        if (h.z < prob) {
                            float phase = h.z / prob;
                            vec3 wobble = vec3(sin(t * 0.8 + h.x * 6.28), sin(t * 1.1 + phase * 6.28), cos(t * 0.7 + h.y * 6.28)) * 0.08;
                            vec3 rel = cell + 0.5 + (vec3(h.xy, phase) - 0.5) * 0.44 + wobble - ro;
                            float along = dot(rel, rd);
                            if (along > 0.0 && along < limit) {
                                float meters = along * CELL;
                                // Never thinner than a few pixels, otherwise distant particles flicker
                                float rad = clamp(max(0.12 * sz, meters * 0.009) / CELL, 0.004, 0.19);
                                float glow = smoothstep(rad, 0.0, length(rel - rd * along));
                                float blink = (activeType == 1) ? pow(0.5 + 0.5 * sin(t * 2.6 + phase * 25.0), 2.0) : 1.0;
                                float fade = smoothstep(0.4, 1.5, meters) * (1.0 - smoothstep(maxD * 0.7, maxD, meters));
                                acc += glow * glow * blink * fade;
                            }
                        }
                        vec3 pick = step(tNext, min(tNext.yzx, tNext.zxy));
                        if (pick.x > 0.5) pick = vec3(1.0, 0.0, 0.0);
                        else if (pick.y > 0.5) pick = vec3(0.0, 1.0, 0.0);
                        else pick = vec3(0.0, 0.0, 1.0);
                        tEnter = dot(tNext, pick);
                        cell += pick * stepDir;
                        tNext += pick * tDelta;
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
