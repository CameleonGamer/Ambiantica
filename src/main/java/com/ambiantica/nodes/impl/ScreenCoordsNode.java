package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Screen texture coordinates and viewport resolution.
 */
public class ScreenCoordsNode extends Node {

    public ScreenCoordsNode(String id) {
        super(id, "input_screen", "Screen & UV", NodeCategory.INPUT);
        addOutput("uv", "UV (0..1)", PinType.VEC2);
        addOutput("pixelSize", "Pixel Size (1/res)", PinType.VEC2);
        addOutput("resolution", "Resolution (W, H)", PinType.VEC2);
        addOutput("aspectRatio", "Aspect Ratio", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.setPinExpression(getId(), "uv", "uv");
        ctx.setPinExpression(getId(), "pixelSize", "vec2(1.0 / viewWidth, 1.0 / viewHeight)");
        ctx.setPinExpression(getId(), "resolution", "vec2(viewWidth, viewHeight)");
        ctx.setPinExpression(getId(), "aspectRatio", "aspectRatio");
    }

    @Override
    public Node cloneNode(String newId) {
        return new ScreenCoordsNode(newId);
    }
}
