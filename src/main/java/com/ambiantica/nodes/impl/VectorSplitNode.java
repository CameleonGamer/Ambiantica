package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Splits a Color or Vector into its individual components (X/R, Y/G, Z/B, W/A) and RGB vector.
 */
public class VectorSplitNode extends Node {

    public VectorSplitNode(String id) {
        super(id, "vec_split", "Split Vector / Color", NodeCategory.MATH);
        addInput("vector", "Input Vector/Color", PinType.COLOR, "baseColor");

        addOutput("r", "X / Red", PinType.FLOAT);
        addOutput("g", "Y / Green", PinType.FLOAT);
        addOutput("b", "Z / Blue", PinType.FLOAT);
        addOutput("a", "W / Alpha", PinType.FLOAT);
        addOutput("rgb", "RGB Vector (Vec3)", PinType.VEC3);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String vec = ctx.getInputExpression(this, "vector");

        String idSan = getId().replace("-", "_");
        String varV = "v_split_" + idSan;

        ctx.addStatement("vec4 " + varV + " = " + vec + ";");

        ctx.setPinExpression(getId(), "r", varV + ".r");
        ctx.setPinExpression(getId(), "g", varV + ".g");
        ctx.setPinExpression(getId(), "b", varV + ".b");
        ctx.setPinExpression(getId(), "a", varV + ".a");
        ctx.setPinExpression(getId(), "rgb", varV + ".rgb");
    }

    @Override
    public Node cloneNode(String newId) {
        return new VectorSplitNode(newId);
    }
}
