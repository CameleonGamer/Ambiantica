package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Accesses depth buffer and linearizes depth into eye-space meters.
 */
public class DepthInputNode extends Node {

    public DepthInputNode(String id) {
        super(id, "input_depth", "Depth & Distance", NodeCategory.INPUT);
        addInput("uv", "UV", PinType.VEC2, "uv");
        addOutput("rawDepth", "Raw Depth (0..1)", PinType.FLOAT);
        addOutput("linearDepth", "Linear Depth (Meters)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String uv = ctx.getInputExpression(this, "uv");
        String idSan = getId().replace("-", "_");
        String rawVar = "rawDepth_" + idSan;
        String linVar = "linDepth_" + idSan;

        ctx.requireFunction("""
                float linearizeDepth(float depth) {
                    if (depth >= 0.999995) return far;
                    float ndcZ = depth * 2.0 - 1.0;
                    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
                }
                """);

        ctx.addStatement("float " + rawVar + " = texture2D(depthtex0, " + uv + ").r;");
        ctx.addStatement("float " + linVar + " = linearizeDepth(" + rawVar + ");");

        ctx.setPinExpression(getId(), "rawDepth", rawVar);
        ctx.setPinExpression(getId(), "linearDepth", linVar);
    }

    @Override
    public Node cloneNode(String newId) {
        return new DepthInputNode(newId);
    }
}
