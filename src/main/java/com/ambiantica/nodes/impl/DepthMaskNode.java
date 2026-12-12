package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Isolates a specific distance range in 3D world space (e.g. close-up hand, medium range, or distant horizon).
 */
public class DepthMaskNode extends Node {

    public DepthMaskNode(String id) {
        super(id, "mask_depth_range", "Depth Range Mask", NodeCategory.UTILITY);
        addInput("nearDist", "Near Distance (Blocks)", PinType.FLOAT, "2.0").withRange(0.0f, 150.0f, 1.0f);
        addInput("farDist", "Far Distance (Blocks)", PinType.FLOAT, "32.0").withRange(1.0f, 250.0f, 2.0f);
        addInput("feather", "Feather / Transition", PinType.FLOAT, "4.0").withRange(0.1f, 32.0f, 0.5f);

        addOutput("mask", "Mask (0..1)", PinType.FLOAT);
        addOutput("inverted", "Inverted Mask", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String nearD = ctx.getInputExpression(this, "nearDist");
        String farD = ctx.getInputExpression(this, "farDist");
        String feather = ctx.getInputExpression(this, "feather");

        ctx.requireFunction("""
                float evalDepthRangeMask(float depth, float nearD, float farD, float feather) {
                    if (depth >= 0.999995) return 0.0;
                    vec4 clip = vec4(0.0, 0.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    float dist = abs(view.w) > 0.0001 ? abs(view.z / view.w) : 1000.0;
                    float f = max(feather, 0.001);
                    float mNear = smoothstep(nearD - f, nearD, dist);
                    float mFar = 1.0 - smoothstep(farD, farD + f, dist);
                    return clamp(mNear * mFar, 0.0, 1.0);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varMask = "dmask_" + idSan;

        ctx.addStatement("float " + varMask + " = evalDepthRangeMask(texture2D(depthtex0, uv).r, " + nearD + ", " + farD + ", " + feather + ");");

        ctx.setPinExpression(getId(), "mask", varMask);
        ctx.setPinExpression(getId(), "inverted", "(1.0 - " + varMask + ")");
    }

    @Override
    public Node cloneNode(String newId) {
        return new DepthMaskNode(newId);
    }
}
