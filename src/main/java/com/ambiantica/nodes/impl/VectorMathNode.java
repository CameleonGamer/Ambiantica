package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * 3D Vector mathematics node (Dot, Cross, Normalize, Length, Distance, Reflect, Add, Subtract, Scale).
 */
public class VectorMathNode extends Node {

    public enum Op {
        DOT("Dot Product (Float)"),
        CROSS("Cross Product (Vec3)"),
        NORMALIZE("Normalize (Vec3)"),
        LENGTH("Length (Float)"),
        DISTANCE("Distance (Float)"),
        REFLECT("Reflect (Vec3)"),
        ADD("Add (A + B)"),
        SUBTRACT("Subtract (A - B)"),
        SCALE("Scale (A * S)");

        private final String label;

        Op(String label) {
            this.label = label;
        }

        public String getLabel() { return label; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Op[] ops = Op.values();
        String[] vals = new String[ops.length], labs = new String[ops.length];
        for (int i = 0; i < ops.length; i++) {
            vals[i] = ops[i].name();
            labs[i] = ops[i].getLabel();
        }
        return new SelectorSpec("Vector Op:", "Change Vector Operation", "operator", vals, labs);
    }

    public VectorMathNode(String id) {
        super(id, "math_vector", "Vector Math (Vec3)", NodeCategory.MATH);
        addInput("a", "Vector A", PinType.VEC3, "vec3(0.0, 1.0, 0.0)");
        addInput("b", "Vector B / Normal", PinType.VEC3, "vec3(1.0, 0.0, 0.0)");
        addInput("scale", "Scale Factor", PinType.FLOAT, "1.0");

        addOutput("vec", "Vector Result", PinType.VEC3);
        addOutput("val", "Scalar Result", PinType.FLOAT);
        setProperty("operator", "DOT");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Op getOp() {
        try {
            return Op.valueOf(getProperty("operator", "DOT"));
        } catch (IllegalArgumentException e) {
            return Op.DOT;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        String a = ctx.getInputExpression(this, "a");
        String b = ctx.getInputExpression(this, "b");
        String scale = ctx.getInputExpression(this, "scale");

        String idSan = getId().replace("-", "_");
        String varVec = "vmath_v_" + idSan;
        String varVal = "vmath_f_" + idSan;

        Op op = getOp();
        switch (op) {
            case DOT -> {
                ctx.addStatement("float " + varVal + " = dot(" + a + ", " + b + ");");
                ctx.addStatement("vec3 " + varVec + " = vec3(" + varVal + ");");
            }
            case CROSS -> {
                ctx.addStatement("vec3 " + varVec + " = cross(" + a + ", " + b + ");");
                ctx.addStatement("float " + varVal + " = length(" + varVec + ");");
            }
            case NORMALIZE -> {
                ctx.addStatement("vec3 " + varVec + "_raw = " + a + ";");
                ctx.addStatement("vec3 " + varVec + " = (dot(" + varVec + "_raw, " + varVec + "_raw) > 1e-8) ? normalize(" + varVec + "_raw) : vec3(0.0, 1.0, 0.0);");
                ctx.addStatement("float " + varVal + " = length(" + varVec + "_raw);");
            }
            case LENGTH -> {
                ctx.addStatement("vec3 " + varVec + " = " + a + ";");
                ctx.addStatement("float " + varVal + " = length(" + varVec + ");");
            }
            case DISTANCE -> {
                ctx.addStatement("vec3 " + varVec + " = (" + a + ") - (" + b + ");");
                ctx.addStatement("float " + varVal + " = length(" + varVec + ");");
            }
            case REFLECT -> {
                ctx.addStatement("vec3 " + varVec + "_n = (dot(" + b + ", " + b + ") > 1e-8) ? normalize(" + b + ") : vec3(0.0, 1.0, 0.0);");
                ctx.addStatement("vec3 " + varVec + " = reflect(" + a + ", " + varVec + "_n);");
                ctx.addStatement("float " + varVal + " = length(" + varVec + ");");
            }
            case ADD -> {
                ctx.addStatement("vec3 " + varVec + " = (" + a + ") + (" + b + ");");
                ctx.addStatement("float " + varVal + " = length(" + varVec + ");");
            }
            case SUBTRACT -> {
                ctx.addStatement("vec3 " + varVec + " = (" + a + ") - (" + b + ");");
                ctx.addStatement("float " + varVal + " = length(" + varVec + ");");
            }
            case SCALE -> {
                ctx.addStatement("vec3 " + varVec + " = (" + a + ") * (" + scale + ");");
                ctx.addStatement("float " + varVal + " = length(" + varVec + ");");
            }
        }

        ctx.setPinExpression(getId(), "vec", varVec);
        ctx.setPinExpression(getId(), "val", varVal);
    }

    @Override
    public Node cloneNode(String newId) {
        VectorMathNode node = new VectorMathNode(newId);
        node.setProperty("operator", getProperty("operator", "DOT"));
        return node;
    }
}
