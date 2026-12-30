// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Detects the 3D orientation of block faces (Top faces, Vertical walls, Ceilings)
 * from the world-space surface normal stored in the G-buffer.
 *
 * Allows applying effects exclusively to the top of blocks (snow, moss, gold glow)
 * or to vertical cliff/wall faces!
 */
public class BlockSurfaceDirectionNode extends Node {

    public BlockSurfaceDirectionNode(String id) {
        super(id, "fx_block_direction", "Block Face Direction", NodeCategory.LIGHTING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("topTint", "Top Face Tint", PinType.COLOR, "vec4(1.05, 1.05, 1.0, 1.0)");
        addInput("sideTint", "Side Walls Tint", PinType.COLOR, "vec4(0.75, 0.80, 0.92, 1.0)");
        addInput("topThreshold", "Top Face Angle", PinType.FLOAT, "0.65").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("topMask", "Top Face Mask (0..1)", PinType.FLOAT);
        addOutput("sideMask", "Side Walls Mask (0..1)", PinType.FLOAT);
        addOutput("worldNormal", "World Normal", PinType.VEC3);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String topTint = ctx.getInputExpression(this, "topTint");
        String sideTint = ctx.getInputExpression(this, "sideTint");
        String topThresh = ctx.getInputExpression(this, "topThreshold");

        // Depth-derived normals break on block edges, foliage and distant faces, cutting the mask into pieces
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFunction(NodeGlslUtil.gbufferWorldNormalFn("blockGbufferNormal"));
        ctx.requireFunction("""
                vec3 reconstructBlockNormal(vec2 coord, float depth) {
                    if (depth >= 0.999995 || depth < 0.563) return vec3(0.0, 0.0, 0.0);
                    return blockGbufferNormal(coord);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varNorm = "norm_" + idSan;
        String varTop = "top_" + idSan;
        String varSide = "side_" + idSan;
        String varOut = "res_dir_" + idSan;

        ctx.addStatement("float " + varNorm + "_d = texture2D(depthtex0, uv).r;");
        ctx.addStatement("float " + varNorm + "_isSurf = step(" + varNorm + "_d, 0.999995) * step(0.563, " + varNorm + "_d);");
        ctx.addStatement("vec3 " + varNorm + " = reconstructBlockNormal(uv, " + varNorm + "_d);");
        ctx.addStatement("float " + varTop + " = smoothstep(min(" + topThresh + ", 0.98) - 0.05, min(" + topThresh + ", 0.98) + 0.01, " + varNorm + ".y) * " + varNorm + "_isSurf;");
        ctx.addStatement("float " + varSide + " = clamp(1.0 - abs(" + varNorm + ".y), 0.0, 1.0) * " + varNorm + "_isSurf;");
        ctx.addStatement("vec3 " + varOut + "_rgb = mix(mix((" + col + ").rgb, (" + sideTint + ").rgb * (" + col + ").rgb, " + varSide + "), (" + topTint + ").rgb * (" + col + ").rgb, " + varTop + ");");
        ctx.addStatement("vec4 " + varOut + " = vec4(" + varOut + "_rgb, (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "topMask", varTop);
        ctx.setPinExpression(getId(), "sideMask", varSide);
        ctx.setPinExpression(getId(), "worldNormal", varNorm);
    }

    @Override
    public Node cloneNode(String newId) {
        return new BlockSurfaceDirectionNode(newId);
    }
}
