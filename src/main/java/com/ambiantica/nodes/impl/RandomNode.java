package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Deterministic pseudo-random / white-noise generator supporting screen pixels,
 * per-block world coordinates (voxel grid), smooth 3D world positions, and 1D seed inputs.
 */
public class RandomNode extends Node {

    public enum Mode {
        SCREEN_PIXEL("Screen Pixel (2D)", 0),
        WORLD_BLOCK("World Block Grid (3D)", 1),
        WORLD_EXACT("World Smooth (3D)", 2),
        SCALAR_1D("Seed Value (1D)", 3);

        private final String label;
        private final int code;

        Mode(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Mode[] m = Mode.values();
        String[] vals = new String[m.length], labs = new String[m.length];
        for (int i = 0; i < m.length; i++) {
            vals[i] = m[i].name();
            labs[i] = m[i].getLabel();
        }
        return new SelectorSpec("Random Space:", "Change Random Space", "mode", vals, labs);
    }

    public RandomNode(String id) {
        super(id, "math_random", "Random (White Noise)", NodeCategory.MATH);
        addInput("coords", "Custom Coords (Vec3)", PinType.VEC3, "vec3(0.0, 0.0, 0.0)");
        addInput("seed", "Seed", PinType.FLOAT, "1.0").withRange(-1000.0f, 1000.0f, 1.0f);
        addInput("minVal", "Min Output", PinType.FLOAT, "0.0").withRange(-10.0f, 10.0f, 0.05f);
        addInput("maxVal", "Max Output", PinType.FLOAT, "1.0").withRange(-10.0f, 10.0f, 0.05f);
        addInput("timeSpeed", "Animate Speed", PinType.FLOAT, "0.0").withRange(0.0f, 10.0f, 0.1f);

        addOutput("value", "Random [Min..Max]", PinType.FLOAT);
        addOutput("normalized", "Random (0..1)", PinType.FLOAT);
        addOutput("randomVec3", "Random Vec3", PinType.VEC3);
        addOutput("randomColor", "Random Color", PinType.COLOR);
        setProperty("mode", "SCREEN_PIXEL");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "SCREEN_PIXEL"));
        } catch (IllegalArgumentException e) {
            return Mode.SCREEN_PIXEL;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        Mode mode = getMode();
        boolean customCoords = ctx.getIncomingConnection(getId(), "coords") != null;
        if (!customCoords && (mode == Mode.WORLD_BLOCK || mode == Mode.WORLD_EXACT)) {
            ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("randReconstructFeet"));
        }

        ctx.requireFunction("""
                vec3 hashRandVec3(vec3 p) {
                    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
                    p += dot(p, p.yxz + 33.33);
                    return fract((p.xxy + p.yxx) * p.zyx);
                }
                """);

        String coords = ctx.getInputExpression(this, "coords");
        String seed = ctx.getInputExpression(this, "seed");
        String minVal = ctx.getInputExpression(this, "minVal");
        String maxVal = ctx.getInputExpression(this, "maxVal");
        String timeSpd = ctx.getInputExpression(this, "timeSpeed");

        String idSan = getId().replace("-", "_");
        String vInput = "rnd_in_" + idSan;
        String vVec = "rnd_v3_" + idSan;
        String vVal = "rnd_val_" + idSan;

        String timeTerm = "((abs(" + timeSpd + ") > 0.0001) ? floor(frameTimeCounter * (" + timeSpd + ") * 15.0) * 0.137 : 0.0)";
        if (customCoords) {
            String src = switch (mode) {
                case SCREEN_PIXEL -> "vec3(floor((" + coords + ").xy), 0.0)";
                case WORLD_BLOCK -> "floor(" + coords + ")";
                case WORLD_EXACT -> "(" + coords + ")";
                case SCALAR_1D -> "vec3((" + coords + ").x, 0.0, 0.0)";
            };
            ctx.addStatement("vec3 " + vInput + " = " + src + " + vec3((" + seed + ") * 0.371, " + timeTerm + ", (" + seed + ") * 0.719);");
        } else if (mode == Mode.WORLD_BLOCK || mode == Mode.WORLD_EXACT) {
            String wpExpr = "randReconstructFeet(uv, rawDepth) + cameraPosition";
            String baseExpr = (mode == Mode.WORLD_BLOCK) ? "floor(" + wpExpr + " + 0.001)" : wpExpr;
            ctx.addStatement("vec3 " + vInput + " = (" + baseExpr + ") + vec3((" + seed + ") * 0.371, " + timeTerm + ", (" + seed + ") * 0.719);");
        } else if (mode == Mode.SCALAR_1D) {
            ctx.addStatement("vec3 " + vInput + " = vec3(" + seed + ", " + timeTerm + ", (" + seed + ") * 1.618);");
        } else {
            ctx.addStatement("vec3 " + vInput + " = vec3(floor(gl_FragCoord.xy), (" + seed + ") * 0.371 + " + timeTerm + ");");
        }

        ctx.addStatement("vec3 " + vVec + " = hashRandVec3(" + vInput + ");");
        ctx.addStatement("float " + vVal + " = mix(" + minVal + ", " + maxVal + ", " + vVec + ".x);");

        ctx.setPinExpression(getId(), "value", vVal);
        ctx.setPinExpression(getId(), "normalized", vVec + ".x");
        ctx.setPinExpression(getId(), "randomVec3", vVec);
        ctx.setPinExpression(getId(), "randomColor", "vec4(" + vVec + ", 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        RandomNode node = new RandomNode(newId);
        node.setProperty("mode", getProperty("mode", "SCREEN_PIXEL"));
        return node;
    }
}
