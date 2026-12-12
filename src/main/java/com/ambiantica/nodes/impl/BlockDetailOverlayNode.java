package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Overlays procedural details (moss, mineral veins, cracks, glowing dust) directly onto blocks.
 */
public class BlockDetailOverlayNode extends Node {

    public BlockDetailOverlayNode(String id) {
        super(id, "fx_block_overlay", "Block Detail Overlay", NodeCategory.NOISE);
        addInput("color", "Block Color", PinType.COLOR, "baseColor");
        addInput("overlayColor", "Detail Color", PinType.COLOR, "vec4(0.3, 0.75, 0.35, 1.0)");
        addInput("scale", "Pattern Scale", PinType.FLOAT, "25.0").withRange(1.0f, 80.0f, 1.0f);
        addInput("density", "Detail Density", PinType.FLOAT, "0.55").withRange(0.0f, 1.0f, 0.02f);
        addInput("topOnly", "Top Faces Only (0/1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("mask", "Detail Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String overCol = ctx.getInputExpression(this, "overlayColor");
        String scale = ctx.getInputExpression(this, "scale");
        String dens = ctx.getInputExpression(this, "density");
        String topOnly = ctx.getInputExpression(this, "topOnly");

        ctx.requireFunction(NodeGlslUtil.edgeAwareViewNormalFn("reconstructDetailViewN"));
        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("reconstructDetailFeetPos"));
        ctx.requireFunction("""
                float hash21Detail(vec2 p) {
                    p = fract(p * vec2(123.34, 456.21));
                    p += dot(p, p + 45.32);
                    return fract(p.x * p.y);
                }
                float valueNoiseDetail(vec2 p) {
                    vec2 i = floor(p);
                    vec2 f = fract(p);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(mix(hash21Detail(i + vec2(0.0,0.0)), hash21Detail(i + vec2(1.0,0.0)), u.x),
                               mix(hash21Detail(i + vec2(0.0,1.0)), hash21Detail(i + vec2(1.0,1.0)), u.x), u.y);
                }
                vec3 reconstructDetailNormal(vec2 coord, float depth) {
                    if (depth >= 0.999995) return vec3(0.0, 0.0, 0.0);
                    vec3 viewN = reconstructDetailViewN(coord, depth);
                    vec3 worldN = mat3(gbufferModelViewInverse) * viewN;
                    return (dot(worldN, worldN) > 1e-8) ? normalize(worldN) : vec3(0.0, 1.0, 0.0);
                }
                float sampleTriplanarBlockDetail(vec3 wpos, vec3 wnorm, float sc) {
                    vec3 blend = abs(wnorm);
                    blend /= max(blend.x + blend.y + blend.z, 0.0001);
                    float nXY = valueNoiseDetail(wpos.xy * sc);
                    float nXZ = valueNoiseDetail(wpos.xz * sc);
                    float nZY = valueNoiseDetail(wpos.zy * sc);
                    return nZY * blend.x + nXZ * blend.y + nXY * blend.z;
                }
                """);

        String idSan = getId().replace("-", "_");
        String varMask = "det_mask_" + idSan;
        String varOut = "res_det_" + idSan;

        ctx.addStatement("float " + varMask + "_d = texture2D(depthtex0, uv).r;");
        ctx.addStatement("vec3 " + varMask + "_wnorm = reconstructDetailNormal(uv, " + varMask + "_d);");
        ctx.addStatement("vec3 " + varMask + "_wpos = reconstructDetailFeetPos(uv, " + varMask + "_d) + cameraPosition;");
        ctx.addStatement("float " + varMask + "_noise = sampleTriplanarBlockDetail(" + varMask + "_wpos, " + varMask + "_wnorm, (" + scale + ") * 0.25);");
        ctx.addStatement("float " + varMask + "_isSurf = step(" + varMask + "_d, 0.999995);");
        ctx.addStatement("float " + varMask + "_isTop = step(0.65, " + varMask + "_wnorm.y);");
        ctx.addStatement("float " + varMask + "_dirFilter = mix(1.0, " + varMask + "_isTop, clamp(" + topOnly + ", 0.0, 1.0));");
        ctx.addStatement("float " + varMask + " = step(1.0 - " + dens + ", " + varMask + "_noise) * " + varMask + "_isSurf * " + varMask + "_dirFilter;");
        ctx.addStatement("vec4 " + varOut + " = vec4(mix((" + col + ").rgb, (" + overCol + ").rgb, " + varMask + " * (" + overCol + ").a), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "mask", varMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new BlockDetailOverlayNode(newId);
    }
}
