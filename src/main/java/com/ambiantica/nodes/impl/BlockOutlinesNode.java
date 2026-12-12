package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Detects 3D geometric block borders & contours using depth buffer edge analysis.
 * Produces crisp cell-shading / comic book outlines around Minecraft blocks and entities.
 */
public class BlockOutlinesNode extends Node {

    public BlockOutlinesNode(String id) {
        super(id, "fx_block_outlines", "Block Outlines", NodeCategory.LIGHTING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("outlineColor", "Outline Color", PinType.COLOR, "vec4(0.05, 0.05, 0.08, 1.0)");
        addInput("thickness", "Line Thickness", PinType.FLOAT, "1.2").withRange(0.2f, 5.0f, 0.1f);
        addInput("sensitivity", "Edge Sensitivity", PinType.FLOAT, "1.0").withRange(0.1f, 5.0f, 0.1f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("edgeMask", "Edge Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String outCol = ctx.getInputExpression(this, "outlineColor");
        String thick = ctx.getInputExpression(this, "thickness");
        String sens = ctx.getInputExpression(this, "sensitivity");

        ctx.requireFunction("""
                float linearizeOutlineDepth(float depth) {
                    if (depth >= 0.999995) return far;
                    float ndcZ = depth * 2.0 - 1.0;
                    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
                }
                float calculateBlockEdges(vec2 coord, float depth, float thickness, float sensitivity) {
                    if (depth >= 0.999995) return 0.0;
                    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * thickness;

                    float lC = linearizeOutlineDepth(depth);
                    float dC = 1.0 / max(lC, 0.05);
                    float dR = 1.0 / max(linearizeOutlineDepth(texture2D(depthtex0, coord + vec2(texel.x, 0.0)).r), 0.05);
                    float dL = 1.0 / max(linearizeOutlineDepth(texture2D(depthtex0, coord - vec2(texel.x, 0.0)).r), 0.05);
                    float dU = 1.0 / max(linearizeOutlineDepth(texture2D(depthtex0, coord + vec2(0.0, texel.y)).r), 0.05);
                    float dD = 1.0 / max(linearizeOutlineDepth(texture2D(depthtex0, coord - vec2(0.0, texel.y)).r), 0.05);

                    float dispLap = (abs(dR + dL - 2.0 * dC) + abs(dU + dD - 2.0 * dC)) * lC;
                    return smoothstep(0.10, 0.42, dispLap * sensitivity);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varEdge = "edge_" + idSan;
        String varOut = "res_edge_" + idSan;

        ctx.addStatement("float " + varEdge + " = calculateBlockEdges(uv, texture2D(depthtex0, uv).r, " + thick + ", " + sens + ");");
        ctx.addStatement("vec4 " + varOut + " = vec4(mix((" + col + ").rgb, (" + outCol + ").rgb, " + varEdge + " * (" + outCol + ").a), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "edgeMask", varEdge);
    }

    @Override
    public Node cloneNode(String newId) {
        return new BlockOutlinesNode(newId);
    }
}
