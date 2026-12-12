package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Combines separate scalar floating-point values into Vec2, Vec3, or Color/Vec4 vectors.
 */
public class VectorCombineNode extends Node {

    public VectorCombineNode(String id) {
        super(id, "vec_combine", "Combine Vector / Color", NodeCategory.MATH);
        addInput("x", "X / Red", PinType.FLOAT, "0.0");
        addInput("y", "Y / Green", PinType.FLOAT, "0.0");
        addInput("z", "Z / Blue", PinType.FLOAT, "0.0");
        addInput("w", "W / Alpha", PinType.FLOAT, "1.0");

        addOutput("vec2", "Result (Vec2)", PinType.VEC2);
        addOutput("vec3", "Result (Vec3)", PinType.VEC3);
        addOutput("color", "Result (Color / Vec4)", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String x = ctx.getInputExpression(this, "x");
        String y = ctx.getInputExpression(this, "y");
        String z = ctx.getInputExpression(this, "z");
        String w = ctx.getInputExpression(this, "w");

        String idSan = getId().replace("-", "_");
        String varV2 = "v_comb2_" + idSan;
        String varV3 = "v_comb3_" + idSan;
        String varV4 = "v_comb4_" + idSan;

        ctx.addStatement("vec2 " + varV2 + " = vec2(" + x + ", " + y + ");");
        ctx.addStatement("vec3 " + varV3 + " = vec3(" + x + ", " + y + ", " + z + ");");
        ctx.addStatement("vec4 " + varV4 + " = vec4(" + x + ", " + y + ", " + z + ", " + w + ");");

        ctx.setPinExpression(getId(), "vec2", varV2);
        ctx.setPinExpression(getId(), "vec3", varV3);
        ctx.setPinExpression(getId(), "color", varV4);
    }

    @Override
    public Node cloneNode(String newId) {
        return new VectorCombineNode(newId);
    }
}
