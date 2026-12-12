package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Multi-way selector node switching among 4 Color and Float branches using an integer index (0..3).
 */
public class MultiSwitchNode extends Node {

    public MultiSwitchNode(String id) {
        super(id, "logic_switch", "Multi-Switch (0..3)", NodeCategory.LOGIC);
        addInput("selector", "Index (0..3)", PinType.FLOAT, "0.0").withRange(0.0f, 3.0f, 1.0f);
        addInput("color0", "Color 0", PinType.COLOR, "baseColor");
        addInput("color1", "Color 1", PinType.COLOR, "baseColor");
        addInput("color2", "Color 2", PinType.COLOR, "baseColor");
        addInput("color3", "Color 3", PinType.COLOR, "baseColor");
        addInput("float0", "Float 0", PinType.FLOAT, "0.0");
        addInput("float1", "Float 1", PinType.FLOAT, "1.0");
        addInput("float2", "Float 2", PinType.FLOAT, "0.5");
        addInput("float3", "Float 3", PinType.FLOAT, "0.0");

        addOutput("outColor", "Selected Color", PinType.COLOR);
        addOutput("outFloat", "Selected Float", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String sel = ctx.getInputExpression(this, "selector");
        String c0 = ctx.getInputExpression(this, "color0");
        String c1 = ctx.getInputExpression(this, "color1");
        String c2 = ctx.getInputExpression(this, "color2");
        String c3 = ctx.getInputExpression(this, "color3");
        String f0 = ctx.getInputExpression(this, "float0");
        String f1 = ctx.getInputExpression(this, "float1");
        String f2 = ctx.getInputExpression(this, "float2");
        String f3 = ctx.getInputExpression(this, "float3");

        String idSan = getId().replace("-", "_");
        String vIdx = "sw_i_" + idSan;
        String vCol = "sw_c_" + idSan;
        String vFl = "sw_f_" + idSan;

        ctx.addStatement("int " + vIdx + " = int(clamp(floor(" + sel + " + 0.5), 0.0, 3.0));");
        ctx.addStatement("vec4 " + vCol + " = (" + vIdx + " == 0) ? (" + c0 + ") : ((" + vIdx + " == 1) ? (" + c1 + ") : ((" + vIdx + " == 2) ? (" + c2 + ") : (" + c3 + ")));");
        ctx.addStatement("float " + vFl + " = (" + vIdx + " == 0) ? (" + f0 + ") : ((" + vIdx + " == 1) ? (" + f1 + ") : ((" + vIdx + " == 2) ? (" + f2 + ") : (" + f3 + ")));");

        ctx.setPinExpression(getId(), "outColor", vCol);
        ctx.setPinExpression(getId(), "outFloat", vFl);
    }

    @Override
    public Node cloneNode(String newId) {
        return new MultiSwitchNode(newId);
    }
}
