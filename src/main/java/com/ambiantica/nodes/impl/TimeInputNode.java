package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Provides animation time uniforms (elapsed seconds, world ticks, animated sine/cosine waves).
 */
public class TimeInputNode extends Node {

    public TimeInputNode(String id) {
        super(id, "input_time", "Time & Animation", NodeCategory.INPUT);
        addOutput("time", "Time (Seconds)", PinType.FLOAT);
        addOutput("sinTime", "Sin(Time)", PinType.FLOAT);
        addOutput("cosTime", "Cos(Time)", PinType.FLOAT);
        addOutput("worldTicks", "World Ticks", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String varName = "time_" + getId().replace("-", "_");
        ctx.addStatement("float " + varName + " = frameTimeCounter;");
        ctx.setPinExpression(getId(), "time", varName);
        ctx.setPinExpression(getId(), "sinTime", "sin(" + varName + ")");
        ctx.setPinExpression(getId(), "cosTime", "cos(" + varName + ")");
        ctx.setPinExpression(getId(), "worldTicks", "float(worldTime)");
    }

    @Override
    public Node cloneNode(String newId) {
        return new TimeInputNode(newId);
    }
}
