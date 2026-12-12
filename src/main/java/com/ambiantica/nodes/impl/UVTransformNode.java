package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Transforms UV texture coordinates with scale/tiling, offset, animated scrolling, and rotation.
 */
public class UVTransformNode extends Node {

    public UVTransformNode(String id) {
        super(id, "uv_transform", "UV Transform & Panning", NodeCategory.UTILITY);
        addInput("uv", "UV Coords", PinType.VEC2, "uv");
        addInput("tiling", "Tiling (Vec2)", PinType.VEC2, "vec2(1.0, 1.0)");
        addInput("offset", "Offset (Vec2)", PinType.VEC2, "vec2(0.0, 0.0)");
        addInput("scrollSpeed", "Scroll Speed (Vec2)", PinType.VEC2, "vec2(0.0, 0.0)");
        addInput("rotation", "Rotation Angle", PinType.FLOAT, "0.0");

        addOutput("outUv", "Transformed UV", PinType.VEC2);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String uv = ensureVec2Expr(ctx.getInputExpression(this, "uv"));
        String tiling = ensureVec2Expr(ctx.getInputExpression(this, "tiling"));
        String offset = ensureVec2Expr(ctx.getInputExpression(this, "offset"));
        String scroll = ensureVec2Expr(ctx.getInputExpression(this, "scrollSpeed"));
        String rot = ctx.getInputExpression(this, "rotation");

        ctx.requireFunction("""
                vec2 applyUvTransform(vec2 coord, vec2 tiling, vec2 offset, vec2 scroll, float angle) {
                    vec2 centered = (coord - 0.5) * tiling;
                    float s = sin(angle);
                    float c = cos(angle);
                    vec2 rotated = mat2(c, -s, s, c) * centered + 0.5;
                    return rotated + offset + scroll * frameTimeCounter;
                }
                """);

        String idSan = getId().replace("-", "_");
        String varUv = "uv_trans_" + idSan;

        ctx.addStatement("vec2 " + varUv + " = applyUvTransform(" + uv + ", " + tiling + ", " + offset + ", " + scroll + ", " + rot + ");");

        ctx.setPinExpression(getId(), "outUv", varUv);
    }

    private static String ensureVec2Expr(String expr) {
        if (expr == null) return "vec2(0.0)";
        String trimmed = expr.trim();
        try {
            Double.parseDouble(trimmed);
            return "vec2(" + trimmed + ")";
        } catch (NumberFormatException ignored) {
            return expr;
        }
    }

    @Override
    public Node cloneNode(String newId) {
        return new UVTransformNode(newId);
    }
}
