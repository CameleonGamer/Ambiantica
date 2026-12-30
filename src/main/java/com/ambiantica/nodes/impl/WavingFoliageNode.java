package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Animates grass, plants, and tree leaves in the wind (vertex displacement in terrain & shadow passes),
 * and optionally tints or isolates foliage surfaces.
 */
public class WavingFoliageNode extends Node {

    public WavingFoliageNode(String id) {
        super(id, "fx_waving_foliage", "Waving Foliage & Wind", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("foliageTint", "Foliage Tint", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("recolor", "Recolor (0..1)", PinType.FLOAT, "0.0").withRange(0.0f, 1.0f, 0.05f);
        addInput("windStrength", "Wind Strength", PinType.FLOAT, "1.0").withRange(0.0f, 3.0f, 0.05f);
        addInput("windSpeed", "Wind Speed", PinType.FLOAT, "1.4").withRange(0.0f, 5.0f, 0.1f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("isFoliage", "Is Foliage (0/1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.WAVING_FOLIAGE);

        String col = ctx.getInputExpression(this, "color");
        String tint = ctx.getInputExpression(this, "foliageTint");

        String recolor = ctx.getInputExpression(this, "recolor");

        Float windStr = ctx.resolveConstantFloat(this, "windStrength");
        if (windStr != null) {
            ctx.setWorldSetting("windStrength", String.valueOf(Math.max(0.0f, windStr) * 0.14f));
        }
        Float windSpd = ctx.resolveConstantFloat(this, "windSpeed");
        if (windSpd != null) {
            ctx.setWorldSetting("windSpeed", String.valueOf(Math.max(0.0f, windSpd)));
        }

        String idSan = getId().replace("-", "_");
        String varMask = "folmask_" + idSan;
        String varOut = "res_fol_" + idSan;

        ctx.addStatement("float " + varMask + "_id = texture2D(colortex1, uv).r * 255.0;");
        ctx.addStatement("float " + varMask + " = max(step(abs(" + varMask + "_id - 1.0), 0.45), step(abs(" + varMask + "_id - 5.0), 0.45)) * step(rawDepth, 0.999995);");
        // A tint only multiplies, so it cannot turn a jungle green amber: recolor first drops the original hue
        ctx.addStatement("vec4 " + varOut + " = mix(" + col + ", vec4(mix((" + col + ").rgb, vec3(dot((" + col + ").rgb, vec3(0.299, 0.587, 0.114))), clamp("
                + recolor + ", 0.0, 1.0)), (" + col + ").a) * (" + tint + "), " + varMask + ");");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "isFoliage", varMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new WavingFoliageNode(newId);
    }
}
