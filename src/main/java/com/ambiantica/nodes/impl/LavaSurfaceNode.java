package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Enhances lava and magma blocks with animated world-space magma convection currents,
 * white-hot molten cores, and glowing crust fissures.
 */
public class LavaSurfaceNode extends Node {

    public LavaSurfaceNode(String id) {
        super(id, "fx_lava_surface", "Molten Lava & Magma", NodeCategory.WATER);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("coreColor", "Molten Core Color", PinType.COLOR, "vec4(1.0, 0.90, 0.38, 1.0)");
        addInput("crustColor", "Cool Crust Color", PinType.COLOR, "vec4(0.24, 0.05, 0.02, 1.0)");
        addInput("glowIntensity", "Heat Glow", PinType.FLOAT, "1.35").withRange(0.0f, 3.5f, 0.05f);
        addInput("crustContrast", "Crust Veins", PinType.FLOAT, "0.65").withRange(0.0f, 1.5f, 0.05f);
        addInput("flowSpeed", "Magma Speed", PinType.FLOAT, "0.95").withRange(0.0f, 4.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("isLava", "Is Lava/Magma (0/1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("lavaFeetPos"));

        ctx.requireFunction("""
                float lavaHash21(vec2 p) {
                    p = fract(p * vec2(234.12, 567.89));
                    p += dot(p, p + 31.7);
                    return fract(p.x * p.y);
                }
                float lavaNoise(vec2 p) {
                    vec2 i = floor(p);
                    vec2 f = fract(p);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(mix(lavaHash21(i), lavaHash21(i + vec2(1.0, 0.0)), u.x),
                               mix(lavaHash21(i + vec2(0.0, 1.0)), lavaHash21(i + vec2(1.0, 1.0)), u.x), u.y);
                }
                vec3 evalLavaSurface(vec2 coord, float depth, vec3 baseRgb, vec3 coreCol, vec3 crustCol,
                                     float glow, float crustCtrl, float speed, out float outIsLava) {
                    if (depth >= 0.999995) {
                        outIsLava = 0.0;
                        return baseRgb;
                    }
                    float mat = texture2D(colortex1, coord).r * 255.0;
                    if (abs(mat - 6.0) >= 0.45) {
                        outIsLava = 0.0;
                        return baseRgb;
                    }
                    outIsLava = 1.0;
                    vec3 wpos = lavaFeetPos(coord, depth) + cameraPosition;
                    float t = frameTimeCounter * speed;
                    vec2 p = wpos.xz * 1.15 + wpos.y * 0.45;
                    vec2 warp = vec2(lavaNoise(p * 0.9 + vec2(t * 0.25, -t * 0.18)),
                                     lavaNoise(p * 0.9 + vec2(-t * 0.20, t * 0.30) + 7.1));
                    float n1 = lavaNoise(p * 1.8 + warp * 1.4 + t * 0.22);
                    float n2 = lavaNoise(p * 3.6 - warp * 1.1 - t * 0.30);
                    float vein = clamp(n1 * 0.65 + n2 * 0.35, 0.0, 1.0);
                    float hot = smoothstep(0.28, 0.82, vein);
                    vec3 magmaCol = mix(crustCol, mix(baseRgb * 1.25, coreCol, hot), clamp(1.0 - (1.0 - hot) * crustCtrl * 0.65, 0.0, 1.0));
                    vec3 finalLava = mix(baseRgb, magmaCol + coreCol * (hot * glow * 0.48), 0.72);
                    return finalLava;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String coreCol = ctx.getInputExpression(this, "coreColor");
        String crustCol = ctx.getInputExpression(this, "crustColor");
        String glow = ctx.getInputExpression(this, "glowIntensity");
        String crust = ctx.getInputExpression(this, "crustContrast");
        String speed = ctx.getInputExpression(this, "flowSpeed");

        String idSan = getId().replace("-", "_");
        String vIsLava = "lava_m_" + idSan;
        String vRgb = "lava_rgb_" + idSan;

        ctx.addStatement("float " + vIsLava + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalLavaSurface(uv, rawDepth, (" + col + ").rgb, (" + coreCol + ").rgb, ("
                + crustCol + ").rgb, " + glow + ", " + crust + ", " + speed + ", " + vIsLava + ");");

        ctx.setPinExpression(getId(), "out", "vec4(" + vRgb + ", (" + col + ").a)");
        ctx.setPinExpression(getId(), "isLava", vIsLava);
    }

    @Override
    public Node cloneNode(String newId) {
        return new LavaSurfaceNode(newId);
    }
}
