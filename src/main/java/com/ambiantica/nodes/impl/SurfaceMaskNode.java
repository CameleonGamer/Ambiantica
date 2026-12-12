package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Distinguishes solid world surfaces (terrain, blocks, entities) from the sky/background
 * using the hardware depth buffer.
 *
 * In Minecraft Iris shaders, pixels with depth < 1.0 are solid surfaces,
 * while pixels with depth == 1.0 represent the sky, sun, moon, and void.
 */
public class SurfaceMaskNode extends Node {

    public SurfaceMaskNode(String id) {
        super(id, "mask_surface", "Surface / Sky Mask", NodeCategory.UTILITY);
        addInput("surfaceColor", "Surface Color", PinType.COLOR, "baseColor");
        addInput("skyColor", "Sky Color", PinType.COLOR, "baseColor");
        addInput("threshold", "Sky Threshold", PinType.FLOAT, "0.999995");

        addOutput("out", "Masked Color", PinType.COLOR);
        addOutput("isSurface", "Is Surface (0 or 1)", PinType.FLOAT);
        addOutput("isSky", "Is Sky (0 or 1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String surf = ctx.getInputExpression(this, "surfaceColor");
        String sky = ctx.getInputExpression(this, "skyColor");
        String thresh = ctx.getInputExpression(this, "threshold");

        String idSan = getId().replace("-", "_");
        String varMask = "mask_surf_" + idSan;
        String varRes = "res_surf_" + idSan;

        ctx.addStatement("float " + varMask + " = step(texture2D(depthtex0, uv).r, " + thresh + ");");
        ctx.addStatement("vec4 " + varRes + " = mix(" + sky + ", " + surf + ", " + varMask + ");");

        ctx.setPinExpression(getId(), "out", varRes);
        ctx.setPinExpression(getId(), "isSurface", varMask);
        ctx.setPinExpression(getId(), "isSky", "(1.0 - " + varMask + ")");
    }

    @Override
    public Node cloneNode(String newId) {
        return new SurfaceMaskNode(newId);
    }
}
