package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Generates clean 2D UV shapes and gradients (Circle, Rounded Box, Linear X/Y, Checkerboard, Ring)
 * with aspect-ratio-safe centering and configurable edge softness.
 */
public class ProceduralShapesNode extends Node {

    public enum Shape {
        CIRCLE("Circle / Radial", 0),
        BOX("Box / Frame", 1),
        LINEAR_X("Linear Gradient X", 2),
        LINEAR_Y("Linear Gradient Y", 3),
        CHECKER("Checkerboard", 4),
        RING("Ring / Reticle", 5);

        private final String label;
        private final int code;

        Shape(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Shape[] s = Shape.values();
        String[] vals = new String[s.length], labs = new String[s.length];
        for (int i = 0; i < s.length; i++) {
            vals[i] = s[i].name();
            labs[i] = s[i].getLabel();
        }
        return new SelectorSpec("Shape Type:", "Change 2D Shape", "shape", vals, labs);
    }

    public ProceduralShapesNode(String id) {
        super(id, "mask_shape_2d", "Procedural Shapes & Gradients", NodeCategory.UTILITY);
        addInput("uv", "UV Coords", PinType.VEC2, "uv");
        addInput("center", "Center (Vec2)", PinType.VEC2, "vec2(0.5, 0.5)");
        addInput("size", "Radius / Size", PinType.FLOAT, "0.35").withRange(0.02f, 1.5f, 0.02f);
        addInput("softness", "Edge Softness", PinType.FLOAT, "0.06").withRange(0.001f, 0.5f, 0.01f);
        addInput("repeat", "Checker Scale", PinType.FLOAT, "8.0").withRange(1.0f, 64.0f, 1.0f);

        addOutput("mask", "Shape Mask (0..1)", PinType.FLOAT);
        addOutput("inverted", "Inverted (1 - Mask)", PinType.FLOAT);
        setProperty("shape", "CIRCLE");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Shape getShape() {
        try {
            return Shape.valueOf(getProperty("shape", "CIRCLE"));
        } catch (IllegalArgumentException e) {
            return Shape.CIRCLE;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction("""
                float evalShape2D(vec2 coord, vec2 center, int shape, float size, float soft, float repeat) {
                    float s = max(soft, 0.001);
                    vec2 d = coord - center;
                    d.x *= aspectRatio;
                    if (shape == 0) {
                        return 1.0 - smoothstep(max(size - s, 0.0), size + s, length(d));
                    } else if (shape == 1) {
                        float boxD = max(abs(coord.x - center.x), abs(coord.y - center.y));
                        return 1.0 - smoothstep(max(size - s, 0.0), size + s, boxD);
                    } else if (shape == 2) {
                        return clamp(coord.x, 0.0, 1.0);
                    } else if (shape == 3) {
                        return clamp(coord.y, 0.0, 1.0);
                    } else if (shape == 4) {
                        vec2 c = floor(coord * max(repeat, 1.0));
                        return mod(c.x + c.y, 2.0);
                    }
                    float distR = abs(length(d) - size);
                    return 1.0 - smoothstep(0.0, s, distR);
                }
                """);

        String uv = ctx.getInputExpression(this, "uv");
        String center = ctx.getInputExpression(this, "center");
        String size = ctx.getInputExpression(this, "size");
        String soft = ctx.getInputExpression(this, "softness");
        String rep = ctx.getInputExpression(this, "repeat");

        String idSan = getId().replace("-", "_");
        String vMask = "shp_" + idSan;

        ctx.addStatement("float " + vMask + " = evalShape2D(" + uv + ", " + center + ", " + getShape().getCode()
                + ", " + size + ", " + soft + ", " + rep + ");");
        ctx.setPinExpression(getId(), "mask", vMask);
        ctx.setPinExpression(getId(), "inverted", "(1.0 - " + vMask + ")");
    }

    @Override
    public Node cloneNode(String newId) {
        ProceduralShapesNode node = new ProceduralShapesNode(newId);
        node.setProperty("shape", getProperty("shape", "CIRCLE"));
        return node;
    }
}
