package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Generates ready-to-use 3D environmental masks for terrain slope (top faces vs walls),
 * altitude bands (World Y), shoreline wetness near sea level, and mountain snow zones.
 */
public class SlopeHeightShoreMaskNode extends Node {

    public SlopeHeightShoreMaskNode(String id) {
        super(id, "mask_terrain_zone", "Slope, Height & Shore Mask", NodeCategory.UTILITY);
        addInput("minY", "Altitude Min Y", PinType.FLOAT, "68.0").withRange(-64.0f, 320.0f, 2.0f);
        addInput("maxY", "Altitude Max Y", PinType.FLOAT, "120.0").withRange(-64.0f, 320.0f, 2.0f);
        addInput("slopeMin", "Top Slope Threshold", PinType.FLOAT, "0.65").withRange(0.0f, 0.99f, 0.02f);
        addInput("shoreLevel", "Water / Sea Level Y", PinType.FLOAT, "62.5").withRange(-64.0f, 320.0f, 0.5f);
        addInput("shoreWidth", "Shore Zone (Blocks)", PinType.FLOAT, "3.0").withRange(0.5f, 16.0f, 0.5f);

        addOutput("topSlope", "Top Faces (0..1)", PinType.FLOAT);
        addOutput("altitudeBand", "Height Mask (0..1)", PinType.FLOAT);
        addOutput("shoreMask", "Shore Wetness (0..1)", PinType.FLOAT);
        addOutput("snowZone", "High + Top Snow Mask", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("tzoneReconstructFeet"));

        String minY = ctx.getInputExpression(this, "minY");
        String maxY = ctx.getInputExpression(this, "maxY");
        String slopeMin = ctx.getInputExpression(this, "slopeMin");
        String shoreY = ctx.getInputExpression(this, "shoreLevel");
        String shoreW = ctx.getInputExpression(this, "shoreWidth");

        String idSan = getId().replace("-", "_");
        String vSurf = "tz_surf_" + idSan;
        String vWy = "tz_wy_" + idSan;
        String vTop = "tz_top_" + idSan;
        String vAlt = "tz_alt_" + idSan;
        String vShore = "tz_shr_" + idSan;

        ctx.addStatement("float " + vSurf + " = step(rawDepth, 0.999995);");
        ctx.addStatement("vec3 " + vSurf + "_nraw = texture2D(colortex2, uv).rgb * 2.0 - 1.0;");
        ctx.addStatement("vec3 " + vSurf + "_n = (dot(" + vSurf + "_nraw, " + vSurf + "_nraw) > 1e-6) ? normalize(" + vSurf + "_nraw) : vec3(0.0, 1.0, 0.0);");
        ctx.addStatement("float " + vWy + " = (tzoneReconstructFeet(uv, rawDepth) + cameraPosition).y;");
        ctx.addStatement("float " + vTop + " = smoothstep(" + slopeMin + ", max(" + slopeMin + " + 0.15, 0.98), " + vSurf + "_n.y) * " + vSurf + ";");
        ctx.addStatement("float " + vAlt + " = smoothstep(" + minY + ", max(" + maxY + ", (" + minY + ") + 0.5), " + vWy + ") * " + vSurf + ";");
        ctx.addStatement("float " + vShore + " = (1.0 - smoothstep(0.0, max(" + shoreW + ", 0.2), abs(" + vWy + " - (" + shoreY + ")))) * " + vSurf + ";");

        ctx.setPinExpression(getId(), "topSlope", vTop);
        ctx.setPinExpression(getId(), "altitudeBand", vAlt);
        ctx.setPinExpression(getId(), "shoreMask", vShore);
        ctx.setPinExpression(getId(), "snowZone", "(" + vTop + " * " + vAlt + ")");
    }

    @Override
    public Node cloneNode(String newId) {
        return new SlopeHeightShoreMaskNode(newId);
    }
}
