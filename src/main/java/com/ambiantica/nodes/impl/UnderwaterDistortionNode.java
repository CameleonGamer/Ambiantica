package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Underwater wobble refraction, heat shimmer, and aquatic tinting.
 */
public class UnderwaterDistortionNode extends Node {

    public UnderwaterDistortionNode(String id) {
        super(id, "fx_underwater_wobble", "Underwater / Heat Wobble", NodeCategory.WATER);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("speed", "Wave Speed", PinType.FLOAT, "2.5").withRange(0.0f, 10.0f, 0.2f);
        addInput("frequency", "Wave Frequency", PinType.FLOAT, "14.0").withRange(1.0f, 50.0f, 1.0f);
        addInput("strength", "Distortion Amount", PinType.FLOAT, "0.008").withRange(0.0f, 0.05f, 0.001f);
        addInput("tintColor", "Aquatic Tint", PinType.COLOR, "vec4(0.12, 0.55, 0.85, 1.0)");
        addInput("tintMix", "Tint Mix (0..1)", PinType.FLOAT, "0.25").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("wobbleUv", "Distorted UV (Vec2)", PinType.VEC2);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String speed = ctx.getInputExpression(this, "speed");
        String freq = ctx.getInputExpression(this, "frequency");
        String strength = ctx.getInputExpression(this, "strength");
        String tint = ctx.getInputExpression(this, "tintColor");
        String tintMix = ctx.getInputExpression(this, "tintMix");

        String idSan = getId().replace("-", "_");
        String varUv = "wob_uv_" + idSan;
        String varOut = "res_wob_" + idSan;

        ctx.addStatement("vec2 " + varUv + " = clamp(uv + vec2(sin(uv.y * (" + freq + ") + frameTimeCounter * (" + speed + ")), cos(uv.x * (" + freq + ") + frameTimeCounter * (" + speed + "))) * (" + strength + "), 0.001, 0.999);");
        ctx.addStatement("vec4 " + varOut + "_sampled = texture2D(colortex0, " + varUv + ");");
        ctx.addStatement("vec4 " + varOut + " = vec4(mix(" + varOut + "_sampled.rgb, (" + tint + ").rgb, clamp(" + tintMix + ", 0.0, 1.0)), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "wobbleUv", varUv);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        return new UnderwaterDistortionNode(newId);
    }
}
