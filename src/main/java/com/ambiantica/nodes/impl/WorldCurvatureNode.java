package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Curves Minecraft chunks and entities with distance in vertex shaders (Spherical Planet,
 * Animal Crossing Cylinder, or Acid Wave distortion), synchronized across shadow maps.
 */
public class WorldCurvatureNode extends Node {

    public enum Mode {
        SPHERE_PLANET("Spherical Planet", 0),
        CYLINDER_HORIZON("Rolling Cylinder", 1),
        ACID_WAVE("Wobbly Wave World", 2);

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
        return new SelectorSpec("Curvature Mode:", "Change Curvature Mode", "mode", vals, labs);
    }

    public WorldCurvatureNode(String id) {
        super(id, "fx_world_curvature", "World Horizon Curvature", NodeCategory.ATMOSPHERE);
        addInput("color", "Pass-Through Color", PinType.COLOR, "baseColor");
        addInput("curvature", "Curvature Strength", PinType.FLOAT, "0.0012").withRange(-0.01f, 0.01f, 0.0002f);
        addInput("startDist", "Safe Flat Radius (m)", PinType.FLOAT, "12.0").withRange(0.0f, 64.0f, 1.0f);
        addInput("waveSpeed", "Wave Speed (Acid)", PinType.FLOAT, "1.5").withRange(0.0f, 6.0f, 0.1f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty("mode", "SPHERE_PLANET");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "SPHERE_PLANET"));
        } catch (IllegalArgumentException e) {
            return Mode.SPHERE_PLANET;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.GBUFFERS_WATER);
        ctx.requireFeature(ShaderFeature.WORLD_CURVATURE);

        ctx.setWorldSetting("worldCurveMode", String.valueOf(getMode().getCode()));
        Float strength = ctx.resolveConstantFloat(this, "curvature");
        if (strength != null) ctx.setWorldSetting("worldCurveStrength", String.valueOf(strength));
        Float start = ctx.resolveConstantFloat(this, "startDist");
        if (start != null) ctx.setWorldSetting("worldCurveStart", String.valueOf(Math.max(0.0f, start)));
        Float speed = ctx.resolveConstantFloat(this, "waveSpeed");
        if (speed != null) ctx.setWorldSetting("worldCurveSpeed", String.valueOf(Math.max(0.0f, speed)));

        String col = ctx.getInputExpression(this, "color");
        ctx.setPinExpression(getId(), "out", col);
    }

    @Override
    public Node cloneNode(String newId) {
        WorldCurvatureNode node = new WorldCurvatureNode(newId);
        node.setProperty("mode", getProperty("mode", "SPHERE_PLANET"));
        return node;
    }
}
